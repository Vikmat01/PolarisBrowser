package com.polaris.browser

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.*
import android.widget.*
import androidx.core.graphics.createBitmap
import org.json.JSONArray
import org.json.JSONObject

internal fun MainActivity.newTab(url: String?, incognito: Boolean, background: Boolean = false, parent: Long = -1L, blank: Boolean = false): Tab {
    Performance.action(PerfEvent.TAB_NEW)
    val t = Tab(Tab.nextId(), incognito, url, if (parent == -2L) -1L else parent)
    t.noAutoLoad = blank
    val idx = cur?.let { tabs.indexOf(it) + 1 } ?: tabs.size
    tabs.add(idx.coerceIn(0, tabs.size), t)
    if (background) {
        toast(this, tr(R.string.ui_opened_in_background_tab))
        updateChrome()
    } else selectTab(t)
    return t
}

internal fun MainActivity.selectTab(t: Tab) {
    Performance.action(PerfEvent.TAB_SELECT)
    if (t !in tabs) return
    val wasSplit = split.other != null
    split.exit()
    val w = t.web ?: createWeb(t)?.also { t.web = it }
    if (w == null) {
        tabs.remove(t)
        if (t.incognito && tabs.none { it.incognito }) Incog.wipe()
        toast(this, tr(R.string.ui_could_not_open_private_webview_profile))
        if (cur == null) tabs.lastOrNull()?.let { selectTab(it) } ?: newTab(null, false)
        else updateChrome()
        return
    }
    val old = cur
    if (old != null && old !== t) {
        prompts.cancel(old)
        old.backgroundSince = android.os.SystemClock.elapsedRealtime()
        old.web?.onPause()
    }
    if (old !== t || wasSplit) glassBar.switchPage()
    cur = t
    t.epoch++
    t.lastActive = System.currentTimeMillis()
    holder.removeAllViews()
    (w.parent as? ViewGroup)?.removeView(w)
    holder.addView(w, FrameLayout.LayoutParams(MATCH, MATCH))
    if (old != null && old !== t) {
        w.alpha = 0f; w.scaleX = 0.95f; w.scaleY = 0.95f
        w.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(EASE_OUT).start()
    }
    w.onResume()
    if (t.noAutoLoad) t.noAutoLoad = false
    else if (w.url == null) {
        val u = t.pendingUrl
        t.pendingUrl = null
        val saved = t.history
        t.history = null
        t.historyBytes = 0
        if (saved == null || runCatching { w.restoreState(saved) }.getOrNull() == null) {
            if (u.isNullOrEmpty() || u.startsWith(Tab.HOME)) loadHome(t) else load(t, u)
        }
    } else if (t.restoreUrl != null && t.progress == 100) {
        t.restorePosition(this, w, w.url.orEmpty())
    }
    tabLifecycle.schedule()
    showBar(true, force = true)
    updateChrome()
    tabLifecycle.queuePreview(t)
    scheduleSample(320)
    glassBar.kick(900)
}

internal fun MainActivity.closeTab(t: Tab) {
    val i = tabs.indexOf(t)
    if (i < 0) return
    if (t === split.other || t === cur) split.exit()
    RecentlyClosed.remember(t, prefs.saveHistory, t.web?.scrollY ?: t.restoreY)
    prompts.cancel(t)
    tabs.removeAt(i)
    t.access.replace(emptyMap())
    t.web?.let { holder.removeView(it); it.stopLoading(); it.destroy() }
    t.web = null
    if (t.incognito && tabs.none { it.incognito }) Incog.wipe()
    if (cur === t) {
        cur = null
        val next = tabs.firstOrNull { it.id == t.parentId }
            ?: tabs.filter { it.incognito == t.incognito }.maxByOrNull { it.lastActive }
            ?: tabs.maxByOrNull { it.lastActive }
        if (next != null) selectTab(next) else newTab(null, false)
    } else updateChrome()
}

internal fun MainActivity.closeAll(incognito: Boolean) {
    val closing = tabs.bulkCloseTargets(incognito)
    if (closing.isEmpty()) return
    split.exit()
    closing.forEach {
        RecentlyClosed.remember(it, prefs.saveHistory, it.web?.scrollY ?: it.restoreY)
        it.access.replace(emptyMap())
        prompts.cancel(it)
        it.web?.let { w -> holder.removeView(w); w.destroy() }
        it.web = null
    }
    tabs.removeAll(closing.toSet())
    if (incognito) Incog.wipe()
    if (cur in closing) {
        cur = null
        tabs.maxByOrNull { it.lastActive }?.let { selectTab(it) } ?: newTab(null, false)
    } else updateChrome()
}

internal fun capturePreview(t: Tab, w: View) {
    if (Performance.config?.noThumbs == true) return
    if (w.width <= 0 || w.height <= 0) return
    val started = Performance.mark()
    try {
        val s = TabMemory.previewScale(w.width, w.height)
        val b = createBitmap((w.width * s).toInt(), (w.height * s).toInt(), Bitmap.Config.RGB_565)
        val c = Canvas(b)
        c.scale(s, s)
        c.translate(-w.scrollX.toFloat(), -w.scrollY.toFloat())
        w.draw(c)
        t.thumb = b
    } catch (_: Throwable) {
    } finally { Performance.end(PerfEvent.THUMBNAIL, started) }
}

internal fun MainActivity.saveSession() {
    val arr = JSONArray()
    val normal = tabs.filter { !it.incognito }
    val active = cur?.takeUnless { it.incognito } ?: normal.maxByOrNull { it.lastActive }
    normal.forEach {
        val u = it.web?.url ?: it.pendingUrl ?: it.url
        val page = u.takeIf(::isWebUrl).orEmpty()
        val y = if (it.restoreUrl == page) it.restoreY else it.web?.scrollY ?: 0
        arr.put(JSONObject().put("u", page).put("t", it.title).put("a", active === it)
            .put("y", if (page.isEmpty()) 0 else y).put("desktop", it.desktop)
            .put("pin", it.pinned).put("group", it.group).put("color", it.groupColor)
            .put("last", if (it === active || it === split.other) System.currentTimeMillis() else it.lastActive))
    }
    prefs.session = arr.toString()
}

internal fun MainActivity.restoreSession() {
    val s = prefs.session
    if (s.isEmpty()) return
    try {
        val arr = JSONArray(s)
        var active: Tab? = null
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val page = o.optString("u").takeIf(::isWebUrl).orEmpty()
            val t = Tab(Tab.nextId(), false, page)
            t.desktop = o.optBoolean("desktop")
            t.rememberPosition(page, o.optInt("y"))
            t.title = o.optString("t")
            t.pinned = o.optBoolean("pin")
            t.group = o.optString("group").take(40)
            t.groupColor = o.optInt("color").coerceIn(0, 4)
            t.lastActive = o.optLong("last", t.lastActive)
            if (t.expired(prefs.closeDays, System.currentTimeMillis(), o.optBoolean("a"))) {
                RecentlyClosed.remember(t, prefs.saveHistory, t.restoreY)
                continue
            }
            tabs.add(t)
            if (o.optBoolean("a")) active = t
        }
        (active ?: tabs.lastOrNull())?.let { selectTab(it) }
    } catch (_: Exception) {}
}
