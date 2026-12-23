package com.polaris.browser

import android.webkit.*
import androidx.core.net.toUri
import org.json.JSONArray
import org.json.JSONObject

internal fun MainActivity.resolve(input: String): String {
    val s = input.trim()
    if (s.isEmpty()) return ""
    val lower = s.lowercase()
    if (Regex("^[a-z][a-z0-9+.-]*:").containsMatchIn(lower) && !lower.contains(' ') &&
        (lower.startsWith("http") || lower.startsWith("file:") || lower.startsWith("about:") ||
                lower.startsWith("data:") || lower.startsWith("view-source:") || lower.startsWith("chrome:") || lower.startsWith("javascript:"))
    ) return s
    val looksHost = !s.contains(' ') && (
            Regex("^[\\p{L}0-9-]+(\\.[\\p{L}0-9-]+)+(:\\d+)?(/.*)?$").matches(s) ||
                    Regex("^localhost(:\\d+)?(/.*)?$").matches(lower) ||
                    Regex("^\\d{1,3}(\\.\\d{1,3}){3}(:\\d+)?(/.*)?$").matches(s))
    if (looksHost) {
        val tld = s.substringBefore('/').substringBefore(':').substringAfterLast('.')
        if (tld.length >= 2 && !tld.all { it.isDigit() } || s.first().isDigit() || lower.startsWith("localhost"))
            return if (lower.startsWith("localhost") || s.first().isDigit()) "http://$s" else "https://$s"
    }
    return prefs.searchUrl(s)
}

internal fun MainActivity.load(t: Tab, url: String) {
    val w = t.web
    if (w == null) { t.pendingUrl = url; t.url = url; return }
    if (url.isEmpty()) { loadHome(t); return }
    val u = upgrade(t, cleanNavigation(t, url))
    t.url = u
    w.loadUrl(u, privacyHeaders())
    updateChrome()
}


internal fun MainActivity.privacyHeaders(): Map<String, String> = if (prefs.gpc) mapOf("Sec-GPC" to "1", "DNT" to "1") else emptyMap()

/** HTTPS-first: plain http addresses of public sites are tried over https first. */
internal fun MainActivity.upgrade(t: Tab, url: String): String {
    if (!prefs.httpsOnly || !url.startsWith("http://", true)) return url
    val host = url.toUri().host?.lowercase() ?: return url
    if (host in httpOk || !host.contains('.') || host.endsWith(".local") || host.endsWith(".lan") ||
        host.endsWith(".home") || host.endsWith(".internal") || Regex("^[0-9.]+$|:").containsMatchIn(host)) return url
    t.upgrading = host
    return "https://" + url.substring(7)
}

internal fun MainActivity.offerHttp(t: Tab, view: WebView, httpsUrl: String) {
    val host = t.upgrading ?: return
    t.upgrading = null
    val plain = "http://" + httpsUrl.substringAfter("://")
    confirm(tr(R.string.ui_connection_is_not_secure),
        tr(R.string.ui_does_not_support_https_anything_you_enter, host),
        tr(R.string.ui_continue_insecurely), tr(R.string.ui_back), danger = true,
        onYes = { httpOk.add(host); t.url = plain; view.loadUrl(plain, privacyHeaders()) },
        onNo = { if (view.canGoBack()) view.goBack() else loadHome(t) })
}

internal fun MainActivity.loadHome(t: Tab) {
    t.url = Tab.HOME
    t.title = ""
    t.web?.loadUrl(Tab.HOME + homeHash(t))
    updateChrome()
}

/** Theme passed in the URL so the very first frame of a new home page is already in the right colours. */
private fun MainActivity.homeHash(t: Tab): String {
    fun hx(c: Int) = String.format("%06X", c and 0xFFFFFF)
    val pal = if (t.incognito) Palette.build(true, "graphite", prefs.glass) else p
    return "#d=${if (pal.dark) 1 else 0}&i=${if (t.incognito) 1 else 0}&a=${pal.aurora.joinToString(",") { hx(it) }}&c=${hx(pal.accent)}"
}

internal fun MainActivity.feedHome(t: Tab) {
    if (!isLocalHome(t.web?.url)) return
    fun hex(c: Int) = String.format("#%06X", c and 0xFFFFFF)
    val pal = if (t.incognito) Palette.build(true, "graphite", prefs.glass) else p
    val aur = JSONArray().apply { pal.aurora.forEach { put(hex(it)) } }
    val o = JSONObject().put("dark", pal.dark).put("incognito", t.incognito)
        .put("lang", interfaceLanguage).put("newTab", tr(R.string.ui_new_tab))
        .put("search", tr(R.string.ui_search)).put("privateInfo", tr(R.string.private_info))
        .put("aurora", aur).put("accent", hex(pal.accent))
        .put("top", (statusTop / density).toInt())
        .put("anim", prefs.homeAnim && Performance.config?.noHome != true && Effects.level != Quality.ECO)
    if (!t.incognito && prefs.homeBgVer > 0 && java.io.File(filesDir, "home_bg.jpg").exists())
        o.put("bg", "https://polaris.local/home-bg?v=${prefs.homeBgVer}")
    t.thumb = null // home look may have changed; recapture when leaving the tab
    t.web?.evaluateJavascript("window.setData&&setData($o)", null)
}

internal fun MainActivity.cleanNavigation(t: Tab, url: String): String {
    if (!prefs.cleanLinks || '?' !in url || !isWebUrl(url)) return url
    val uri = url.toUri()
    if (siteAllowed(t, uri.host) || UserScripts.isScriptUrl(uri.path)) return url
    return CleanLink.clean(url)
}
