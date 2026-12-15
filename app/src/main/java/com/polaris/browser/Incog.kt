package com.polaris.browser

import android.view.Window
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.WebView
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

/** Everything incognito-specific in one place: profile, cookies, screenshot protection. */
object Incog {
    const val PROFILE = "polaris-incognito"

    fun cookie(incognito: Boolean, url: String): String? = try {
        when {
            !incognito -> CookieManager.getInstance().getCookie(url)
            WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) ->
                ProfileStore.getInstance().getOrCreateProfile(PROFILE).cookieManager.getCookie(url)
            else -> null
        }
    } catch (_: Exception) { null }

    fun attach(w: WebView): Boolean = SecurityPolicy.attachPrivate(PROFILE) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return@attachPrivate ""
        ProfileStore.getInstance().getOrCreateProfile(PROFILE)
        WebViewCompat.setProfile(w, PROFILE)
        val profile = WebViewCompat.getProfile(w)
        check(profile.name == PROFILE)
        profile.cookieManager.setAcceptThirdPartyCookies(w, false)
        profile.name
    }

    /** Delete the whole incognito profile (cookies, storage, cache). Safe when no incognito WebView exists. */
    fun wipe() {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return
        try { ProfileStore.getInstance().deleteProfile(PROFILE) } catch (_: Exception) {}
    }

    /** Block screenshots/screen recording and blank the Recents thumbnail. */
    fun secure(w: Window?, on: Boolean) {
        w ?: return
        if (on) w.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else w.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    fun isSecure(w: Window?) = w != null && (w.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
}
