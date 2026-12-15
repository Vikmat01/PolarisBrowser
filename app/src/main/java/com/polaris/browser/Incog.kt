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
    private val session = PrivateSession()
    private val profileName get() = session.profile()

    fun cookie(incognito: Boolean, url: String): String? = try {
        when {
            !incognito -> CookieManager.getInstance().getCookie(url)
            WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE) ->
                ProfileStore.getInstance().getOrCreateProfile(profileName).cookieManager.getCookie(url)
            else -> null
        }
    } catch (_: Exception) { null }

    fun attach(w: WebView): Boolean = SecurityPolicy.attachPrivate(profileName) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return@attachPrivate ""
        ProfileStore.getInstance().getOrCreateProfile(profileName)
        WebViewCompat.setProfile(w, profileName)
        val profile = WebViewCompat.getProfile(w)
        check(profile.name == profileName)
        profile.cookieManager.setAcceptThirdPartyCookies(w, false)
        profile.name
    }

    fun wipe() {
        val old = session.retire() ?: return
        delete(old)
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ delete(old) }, 800)
    }

    private fun delete(name: String) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return
        runCatching { ProfileStore.getInstance().deleteProfile(name) }
    }

    fun cleanStartup() {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return
        runCatching {
            ProfileStore.getInstance().allProfileNames.toList()
                .filter { it == "polaris-incognito" || it.startsWith("polaris-incognito-") }
                .forEach { delete(it) }
        }
    }

    /** Block screenshots/screen recording and blank the Recents thumbnail. */
    fun secure(w: Window?, on: Boolean) {
        w ?: return
        if (on) w.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else w.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    fun isSecure(w: Window?) = w != null && (w.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
}
