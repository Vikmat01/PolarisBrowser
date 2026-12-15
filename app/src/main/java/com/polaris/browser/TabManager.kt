package com.polaris.browser

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.*
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject

internal fun MainActivity.newTab(url: String?, incognito: Boolean, background: Boolean = false, parent: Long = -1L, blank: Boolean = false): Tab {
    val t = Tab(Tab.nextId(), incognito, url, if (parent == -2L) -1L else parent)
    t.noAutoLoad = blank
    val idx = cur?.let { tabs.indexOf(it) + 1 } ?: tabs.size
    tabs.add(idx.coerceIn(0, tabs.size), t)
    if (background) {
        toast(this, "Открыто в фоновой вкладке")
        updateChrome()
    } else selectTab(t)
    return t
}

internal fun MainActivity.selectTab(t: Tab) {
    val w = t.web ?: createWeb(t)?.also { t.web = it }
    if (w == null) {
        tabs.remove(t)
        if (t.incognito && tabs.none { it.incognito }) Incog.wipe()
        toast(this, "Не удалось открыть приватный профиль WebView")
        if (cur == null) tabs.lastOrNull()?.let { selectTab(it) } ?: newTab(null, false)
        else updateChrome()
        return
    }
    val old = cur
    if (old != null && old !== t) {
        prompts.cancel(old)
        capture(old)
        old.web?.onPause()
    }
    cur = t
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
        if (u.isNullOrEmpty()) loadHome(t) else load(t, u)
    }
    showBar(true, force = true)
    updateChrome()
    scheduleSample(320)
    glassBar.kick(900)
}

internal fun MainActivity.closeTab(t: Tab) {
    val i = tabs.indexOf(t)
    if (i < 0) return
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
    tabs.filter { it.incognito == incognito }.forEach {
        it.access.replace(emptyMap())
        prompts.cancel(it)
        it.web?.let { w -> holder.removeView(w); w.destroy() }
        it.web = null
    }
    tabs.removeAll { it.incognito == incognito }
    if (incognito) Incog.wipe()
    cur = null
    val next = tabs.maxByOrNull { it.lastActive }
    if (next != null) selectTab(next) else newTab(null, false)
}

private fun MainActivity.capture(t: Tab) {
    val w = t.web ?: return
    if (w.width <= 0 || w.height <= 0) return
    try {
        val s = 0.35f
        val b = Bitmap.createBitmap((w.width * s).toInt(), (w.height * s).toInt(), Bitmap.Config.RGB_565)
        val c = Canvas(b)
        c.scale(s, s)
        c.translate(-w.scrollX.toFloat(), -w.scrollY.toFloat())
        w.draw(c)
        t.thumb = b
    } catch (_: Throwable) {}
}

internal fun MainActivity.captureCurrent() { cur?.let { capture(it) } }

internal fun MainActivity.saveSession() {
    val arr = JSONArray()
    tabs.filter { !it.incognito }.forEach {
        val u = it.web?.url ?: it.pendingUrl ?: it.url
        arr.put(JSONObject().put("u", if (u.startsWith(Tab.HOME)) "" else u).put("t", it.title).put("a", cur === it))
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
            val o = arr.getJSONObject(i)
            val t = Tab(Tab.nextId(), false, o.optString("u"))
            t.title = o.optString("t")
            tabs.add(t)
            if (o.optBoolean("a")) active = t
        }
        (active ?: tabs.lastOrNull())?.let { selectTab(it) }
    } catch (_: Exception) {}
}
