package com.polaris.browser

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

class Prefs(ctx: Context) {
    val sp: SharedPreferences = ctx.getSharedPreferences("polaris", Context.MODE_PRIVATE)

    var navigationMode: String
        get() = sp.getString("navigationMode", "auto") ?: "auto"
        set(v) = sp.edit { putString("navigationMode", v) }

    var engine: String
        get() = sp.getString("engine", "google")!!.let { e -> if (ENGINES.any { it.first == e }) e else "google" }
        set(v) = sp.edit { putString("engine", v) }
    var accent: String
        get() = sp.getString("accent", "ocean")!!
        set(v) = sp.edit { putString("accent", v) }
    /** clear | frost | solid */
    var effects: String
        get() = sp.getString("effects", "auto") ?: "auto"
        set(v) = sp.edit { putString("effects", v) }
    var glass: String
        get() = sp.getString("glass", "frost")!!
        set(v) = sp.edit { putString("glass", v) }
    /** 0 = aurora; otherwise timestamp of the saved home_bg.jpg */
    var homeBgVer: Long
        get() = sp.getLong("homeBgVer", 0)
        set(v) = sp.edit { putLong("homeBgVer", v) }
    var homeAnim: Boolean
        get() = sp.getBoolean("homeAnim", true)
        set(v) = sp.edit { putBoolean("homeAnim", v) }
    /** Astra AI features: tr(R.string.ui_ask_astra) in the menu and in the text selection menu. */
    var astra: Boolean
        get() = Updater.githubBuild && sp.getBoolean("astra", true)
        set(v) = sp.edit { putBoolean("astra", v) }
    var adblock: Boolean
        get() = sp.getBoolean("adblock", true)
        set(v) = sp.edit { putBoolean("adblock", v) }
    var cosmetic: Boolean
        get() = sp.getBoolean("cosmetic", true)
        set(v) = sp.edit { putBoolean("cosmetic", v) }
    /** auto | system | light | dark */
    var forceDark: Boolean
        get() = sp.getBoolean("forceDark", false)
        set(v) = sp.edit { putBoolean("forceDark", v) }
    var javascript: Boolean
        get() = sp.getBoolean("js", true)
        set(v) = sp.edit { putBoolean("js", v) }
    var textZoom: Int
        get() = sp.getInt("textZoom", 100)
        set(v) = sp.edit { putInt("textZoom", v) }
    var closeDays: Int
        get() = sp.getInt("closeDays", 0)
        set(v) = sp.edit { putInt("closeDays", v) }

    var saveHistory: Boolean
        get() = sp.getBoolean("saveHistory", true)
        set(v) {
            if (!v) RecentlyClosed.pages.clear()
            sp.edit { putBoolean("saveHistory", v) }
        }
    var block3p: Boolean
        get() = sp.getBoolean("block3p", true)
        set(v) = sp.edit { putBoolean("block3p", v) }
    var httpsOnly: Boolean
        get() = sp.getBoolean("httpsOnly", true)
        set(v) = sp.edit { putBoolean("httpsOnly", v) }
    var suggestions: Boolean
        get() = sp.getBoolean("suggestions", Updater.githubBuild)
        set(v) = sp.edit { putBoolean("suggestions", v) }
    var gpc: Boolean
        get() = sp.getBoolean("gpc", true)
        set(v) = sp.edit { putBoolean("gpc", v) }
    var pullToRefresh: Boolean
        get() = sp.getBoolean("pullToRefresh", true)
        set(v) = sp.edit { putBoolean("pullToRefresh", v) }
    var autoHideBar: Boolean
        get() = sp.getBoolean("autoHideBar", true)
        set(v) = sp.edit { putBoolean("autoHideBar", v) }
    var blockPopups: Boolean
        get() = sp.getBoolean("blockPopups", true)
        set(v) = sp.edit { putBoolean("blockPopups", v) }
    var listsUpdated: Long
        get() = sp.getLong("listsUpdated", 0)
        set(v) = sp.edit { putLong("listsUpdated", v) }
    var blockedTotal: Long
        get() = sp.getLong("blockedTotal", 0)
        set(v) = sp.edit { putLong("blockedTotal", v) }
    var session: String
        get() = sp.getString("session", "")!!
        set(v) = sp.edit { putString("session", v) }
    var readerSize: Int
        get() = sp.getInt("readerSize", 19)
        set(v) = sp.edit { putInt("readerSize", v) }
    var readerSerif: Boolean
        get() = sp.getBoolean("readerSerif", true)
        set(v) = sp.edit { putBoolean("readerSerif", v) }
    var playerSpeed: Float
        get() = sp.getFloat("playerSpeed", 1f)
        set(v) = sp.edit { putFloat("playerSpeed", v) }

    fun searchUrl(q: String): String {
        val e = java.net.URLEncoder.encode(q, "UTF-8")
        return when (engine) {
            "ddg" -> "https://duckduckgo.com/?q=$e"
            "bing" -> "https://www.bing.com/search?q=$e"
            "brave" -> "https://search.brave.com/search?q=$e"
            "startpage" -> "https://www.startpage.com/do/search?query=$e"
            else -> "https://www.google.com/search?q=$e"
        }
    }

    companion object {
        val ENGINES = listOf("google" to "Google", "ddg" to "DuckDuckGo", "brave" to "Brave Search", "bing" to "Bing", "startpage" to "Startpage")
    }
}

internal val protectionModes get() = listOf("standard" to tr(R.string.ui_standard), "strict" to tr(R.string.ui_enhanced), "custom" to tr(R.string.ui_custom))
internal var Prefs.mode: String
    get() = sp.getString("protectionMode", "standard") ?: "standard"
    set(value) = sp.edit { putString("protectionMode", value) }
internal val Prefs.usePrivacy get() = mode != "custom" || sp.getBoolean("easyPrivacy", true)
internal val Prefs.firstPartyPrivacy get() = mode == "strict" || mode == "custom" && sp.getBoolean("ownTrackers", false)
internal val Prefs.useCustom get() = mode == "custom" && sp.getBoolean("useCustom", true)
internal val Prefs.cleanLinks get() = adblock && (mode == "strict" || mode == "custom" && sp.getBoolean("cleanLinks", true))
internal fun Prefs.exceptions(): Set<String> = sp.getStringSet("allowSites", emptySet()).orEmpty()
internal fun Prefs.toggleException(host: String) {
    val set = exceptions().toMutableSet()
    val key = host.lowercase().trimEnd('.')
    val matched = matchingSite(key, set)
    if (matched == null) set.add(key) else set.remove(matched)
    sp.edit { putStringSet("allowSites", set) }
}
