package com.polaris.browser

import android.annotation.SuppressLint
import android.graphics.Color
import android.view.*
import android.webkit.*
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

@SuppressLint("SetJavaScriptEnabled")
internal fun MainActivity.configuredWeb(t: Tab): WebView? {
    // Sites keep their own look; only the explicit tr(R.string.ui_dark_websites) switch darkens them.
    val darkWeb = prefs.forceDark
    val ctx = ContextThemeWrapper(this, if (darkWeb) android.R.style.Theme_Material_NoActionBar else android.R.style.Theme_Material_Light_NoActionBar)
    val w = WebView(ctx)
    if (t.incognito && !Incog.attach(w)) {
        w.destroy()
        return null
    }
    w.setBackgroundColor(if (darkWeb || p.dark || t.incognito) 0xFF0A0D15.toInt() else Color.WHITE)
    val s = w.settings
    if (mobileUa.isEmpty()) {
        mobileUa = s.userAgentString.replace("; wv", "").replace(Regex("Version/\\S+ "), "")
        val chrome = Regex("Chrome/[\\d.]+").find(mobileUa)?.value ?: "Chrome/130.0.0.0"
        desktopUa = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) $chrome Safari/537.36"
    }
    s.domStorageEnabled = true
    s.setSupportZoom(true)
    s.builtInZoomControls = true
    s.displayZoomControls = false
    s.useWideViewPort = true
    s.loadWithOverviewMode = true
    s.setSupportMultipleWindows(true)
    s.javaScriptCanOpenWindowsAutomatically = true
    s.mediaPlaybackRequiresUserGesture = true
    s.setGeolocationEnabled(true)
    t.appliedSettings = null
    applySettings(w, t)
    if (prefs.gpc && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
        try { WebViewCompat.addDocumentStartJavaScript(w, GPC_JS, setOf("*")) } catch (_: Exception) {}
    }

    // Apply cosmetic rules at page commit, when the actual site's exception is known.
    return w
}

internal data class WebOptions(
    val httpsOnly: Boolean, val block3p: Boolean, val javascript: Boolean,
    val textZoom: Int, val forceDark: Boolean, val desktop: Boolean
)

internal fun MainActivity.applySettings(w: WebView, t: Tab) {
    val options = WebOptions(prefs.httpsOnly, prefs.block3p, prefs.javascript,
        prefs.textZoom, prefs.forceDark, t.desktop)
    if (t.appliedSettings == options) return
    val s = w.settings
    s.mixedContentMode = if (options.httpsOnly) WebSettings.MIXED_CONTENT_NEVER_ALLOW else WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
    if (!t.incognito) CookieManager.getInstance().setAcceptThirdPartyCookies(w, !options.block3p)
    s.javaScriptEnabled = options.javascript
    s.textZoom = options.textZoom
    s.userAgentString = if (options.desktop) desktopUa else mobileUa
    if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
        WebSettingsCompat.setAlgorithmicDarkeningAllowed(s, options.forceDark)
    }
    t.appliedSettings = options
}
