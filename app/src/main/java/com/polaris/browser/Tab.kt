package com.polaris.browser

import android.graphics.Bitmap
import android.webkit.WebView
import androidx.core.net.toUri

class Tab(
    val id: Long,
    val incognito: Boolean,
    var pendingUrl: String? = null,
    var parentId: Long = -1,
) {
    internal var backgroundSince = 0L // Set when the live WebView leaves the foreground.
    internal var epoch = 0L
    internal var probing = false
    internal var protectedPage = false
    internal var history: android.os.Bundle? = null
    internal var historyBytes = 0
    internal var restoreUrl: String? = null
    internal var restoreY = 0
    internal val access = ScriptAccess()
    internal val scriptCallbackKey = java.util.UUID.randomUUID().toString()
    internal var appliedSettings: WebOptions? = null
    var web: WebView? = null
    /** Host we silently moved from http to https; if https fails we offer plain http. */
    var upgrading: String? = null
    var url: String = pendingUrl ?: ""
    var title: String = ""
    var progress: Int = 100
    var favicon: Bitmap? = null
    var thumb: Bitmap? = null
    @Volatile internal var hits = HitCounts()
    val blocked get() = hits.total
    internal val privateExceptions = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    var group = ""
    var groupColor = 0
    var pinned = false
    var desktop: Boolean = false
    var readerable: Boolean = false
    var themeColor: Int? = null
    var lastActive: Long = System.currentTimeMillis()
    /** Popup target: WebView must stay empty until the opener hands over the transport. */
    var noAutoLoad = false
    /** GM_registerMenuCommand names registered by userscripts on the current page */
    val cmds = mutableListOf<String>()

    val isHome get() = url.isEmpty() || url.startsWith(HOME)

    val host: String
        get() = try { url.toUri().host?.removePrefix("www.") ?: "" } catch (_: Exception) { "" }

    val displayTitle: String
        get() = when {
            isHome -> if (incognito) tr(R.string.ui_incognito) else tr(R.string.ui_new_tab)
            title.isNotBlank() -> title
            else -> host.ifEmpty { url }
        }

    companion object {
        const val HOME = "file:///android_asset/home.html"
        private var seq = System.currentTimeMillis()
        fun nextId() = ++seq
    }
}

/** Only real web pages: keeps javascript:, file: and data: out of anything that didn't come from the user's own address bar. */
internal fun isWebUrl(url: String) = url.startsWith("http://", true) || url.startsWith("https://", true)
