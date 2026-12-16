package com.polaris.browser

import android.app.ActivityManager
import android.os.Bundle
import android.os.Parcel
import android.os.SystemClock
import android.webkit.WebView

// Skip pages where a reload could interrupt work, playback, embedded content or a call.
// Only a boolean leaves the page. A failed or unsupported probe keeps the WebView alive.
private const val CAN_SLEEP = """(function(){
    return document.readyState === 'complete' && !document.designMode.match(/on/i) &&
        !document.querySelector('input,textarea,select,form,[contenteditable],iframe,frame,video,audio,canvas,embed,object');
})()"""

internal class TabLifecycle(private val activity: MainActivity) {
    private val lowRam by lazy { activity.getSystemService(ActivityManager::class.java).isLowRamDevice }
    private val sweep = Runnable { trim(false) }
    private var stopped = false

    // WebView.draw must run on the UI thread. Debounce input and use an idle
    // slot instead of blocking the tab button or drawing the entire window.
    private var generation = 0L
    private var lastPreview = 0L
    private var pending: Runnable? = null

    fun cancelPreview() {
        generation++
        pending?.let { activity.main.removeCallbacks(it) }
        pending = null
    }

    fun queuePreview(t: Tab) {
        if (stopped || activity.cur !== t) return
        cancelPreview()
        val token = generation
        val epoch = t.epoch
        val delay = maxOf(650L, lastPreview + 1800L - SystemClock.uptimeMillis())
        val task = Runnable {
            pending = null
            android.os.Looper.myQueue().addIdleHandler {
                val web = t.web
                if (!stopped && token == generation && activity.cur === t && epoch == t.epoch &&
                    web != null && web.isShown && web.hasWindowFocus() && t.progress == 100 &&
                    activity.videoFrame == null && activity.autoRun == null && !activity.isFinishing) {
                    capturePreview(t, web)
                    lastPreview = SystemClock.uptimeMillis()
                    schedule()
                }
                false
            }
        }
        pending = task
        activity.main.postDelayed(task, delay)
    }

    fun schedule() {
        trimPreviews(TabMemory.previewBudget(lowRam, false))
        if (!stopped && !activity.main.hasCallbacks(sweep) && activity.tabs.count { it.web != null } > TabMemory.target(lowRam, false))
            activity.main.postDelayed(sweep, TabMemory.IDLE_MS)
    }

    fun dispose() {
        cancelPreview()
        stopped = true
        activity.main.removeCallbacks(sweep)
    }

    fun onUiHidden() {
        if (!stopped) trimPreviews(TabMemory.previewBudget(lowRam, true))
    }

    private fun trimPreviews(max: Int) {
        if (max == 0) {
            activity.tabs.forEach { it.thumb = null }
            return
        }
        if (activity.tabs.sumOf { it.thumb?.allocationByteCount?.toLong() ?: 0L } <= max) return
        var budget = max
        for (t in activity.tabs.sortedByDescending { it.lastActive }) {
            val size = t.thumb?.allocationByteCount ?: continue
            if (size > budget) t.thumb = null else budget -= size
        }
    }

    fun trim(pressure: Boolean) {
        if (stopped) return
        val tabs = activity.tabs.sortedByDescending { it.lastActive }
        if (pressure) trimPreviews(0)
        val limit = TabMemory.target(lowRam, pressure)
        val loaded = tabs.filter { it.web != null }
        if (loaded.size <= limit) return
        val candidates = loaded.drop(limit)
        if (!pressure && candidates.any { SystemClock.elapsedRealtime() - it.backgroundSince < TabMemory.IDLE_MS })
            schedule()
        // Stagger native history snapshots instead of processing every tab in one frame.
        for ((index, t) in candidates.asReversed().withIndex()) {
            activity.main.postDelayed({ probe(t, pressure, limit) }, index * 80L)
        }
    }

    private fun probe(t: Tab, pressure: Boolean, limit: Int) {
        if (stopped || activity.tabs.count { it.web != null } <= limit) return
        val w = t.web ?: return
        if (!eligible(t, w, pressure) || t.probing) return
        val epoch = t.epoch
        val url = w.url ?: return
        if (!isWebUrl(url) && !url.startsWith(Tab.HOME)) return
        if (url.startsWith(Tab.HOME)) {
            suspendPage(t, w, url)
            return
        }
        t.probing = true
        w.evaluateJavascript(CAN_SLEEP) { result ->
            t.probing = false
            if (result == "true" && t.epoch == epoch && eligible(t, w, pressure) &&
                w.url == url && activity.tabs.count { it.web != null } > limit) {
                suspendPage(t, w, url)
            }
        }
    }

    private fun eligible(t: Tab, w: WebView, pressure: Boolean): Boolean {
        if (stopped || t.web !== w || w.parent != null || t !in activity.tabs) return false
        return TabMemory.eligible(SystemClock.elapsedRealtime() - t.backgroundSince,
            activity.cur === t, t.incognito, t.progress != 100 || t.noAutoLoad ||
                activity.videoFrame != null || activity.prompts.current?.owner === t ||
                t.protectedPage || !w.settings.javaScriptEnabled, pressure)
    }

    private fun suspendPage(t: Tab, w: WebView, url: String) {
        // Keep navigation history only in RAM. Never serialize a WebView bundle into preferences.
        val state = Bundle()
        val size = runCatching {
            if (w.saveState(state) == null) return
            val parcel = Parcel.obtain()
            try { parcel.writeBundle(state); parcel.dataSize() } finally { parcel.recycle() }
        }.getOrNull() ?: return
        if (size > TabMemory.HISTORY_BYTES / 4 ||
            activity.tabs.sumOf { it.historyBytes } + size > TabMemory.HISTORY_BYTES) return
        t.history = state
        t.historyBytes = size
        t.pendingUrl = url
        t.url = url
        t.rememberPosition(url, w.scrollY)
        activity.detachScripts(w, t)
        t.web = null
        w.destroy()
    }
}

internal fun Tab.rememberPosition(page: String, y: Int) {
    if (restoreUrl == null && isWebUrl(page) && y > 0) {
        restoreUrl = page
        restoreY = y
    }
}

internal fun Tab.restorePosition(activity: MainActivity, view: WebView, page: String) {
    val target = TabMemory.restoreY(restoreUrl, page, restoreY)
    if (target == 0 || view.url != page) return
    val token = epoch
    fun attempt(left: Int) {
        if (web !== view || epoch != token || restoreUrl != page || view.url != page || activity.isDestroyed) return
        if (activity.cur !== this) return
        view.scrollTo(view.scrollX, target)
        if (view.scrollY >= target - 1 || left == 0) restoreUrl = null
        else activity.main.postDelayed({ attempt(left - 1) }, 250)
    }
    activity.main.post { attempt(8) }
}
