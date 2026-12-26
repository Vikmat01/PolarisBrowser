package com.polaris.browser

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.core.database.sqlite.transaction
import org.json.JSONArray
import org.json.JSONObject

internal object BrowserBackup {
    const val PENDING = "restoredTabsV1"
    private val flags = setOf("homeAnim", "forceDark", "pullToRefresh", "autoHideBar", "readerSerif")
    private val choices = mapOf(
        "engine" to Prefs.ENGINES.map { it.first },
        "effects" to Quality.choices.map { it.first },
        "glass" to listOf("clear", "frost", "solid"),
        "accent" to ACCENTS.map { it.key },
        "textZoom" to listOf("80", "90", "100", "110", "120", "135", "150")
    )

    fun snapshot(ctx: Context): BrowserCopy {
        val prefs = Prefs(ctx)
        val marks = Db(ctx).use { db ->
            db.bookmarks().filter { BackupFormat.safeAddress(it.url) }.map { SavedLink(it.url, it.title) }
        }
        val tabs = savedTabs(JSONArray(prefs.session.ifEmpty { "[]" }))
            .filter { it.url.isEmpty() || BackupFormat.safeAddress(it.url) }
        val options = mapOf("effects" to prefs.effects, "engine" to prefs.engine, "glass" to prefs.glass, "accent" to prefs.accent,
            "textZoom" to prefs.textZoom.toString(), "homeAnim" to prefs.homeAnim.toString(),
            "forceDark" to prefs.forceDark.toString(), "pullToRefresh" to prefs.pullToRefresh.toString(),
            "autoHideBar" to prefs.autoHideBar.toString(), "readerSerif" to prefs.readerSerif.toString())
        val scripts = ScriptStore(ctx).use { db -> db.all().map { it.kind to it.source } }
        return BrowserCopy(marks, tabs, options, scripts)
    }

    @Synchronized fun restore(ctx: Context, data: BrowserCopy, selected: BooleanArray) {
        val prefs = Prefs(ctx)
        prefs.sp.commitChecked {
            if (selected[1]) {
                val pending = JSONArray(prefs.sp.getString(PENDING, "[]"))
                missingTabs(savedTabs(pending), data.tabs).forEach { t ->
                    pending.put(JSONObject().put("u", t.url).put("t", t.title).put("group", t.group)
                        .put("color", t.color).put("pin", t.pinned).put("desktop", t.desktop).put("y", t.y))
                }
                require(pending.length() <= 1000)
                putString(PENDING, pending.toString())
            }
            if (selected[2]) data.options.forEach { (k, v) ->
                when {
                    k in flags -> putBoolean(k, v.toBooleanStrict())
                    v in choices[k].orEmpty() -> if (k == "textZoom") putInt(k, v.toInt()) else putString(k, v)
                    else -> error("Invalid setting")
                }
            }
            val imports = if (!selected[3]) emptyList() else data.scripts.map { (kind, src) ->
                val script = requireNotNull(UserScripts.parse(src, if (kind == "css") "style.user.css" else ""))
                require(script.kind == kind)
                script.copy(enabled = false, updateUrl = "")
            }
            if (selected[0]) Db(ctx).use { db ->
                db.writableDatabase.transaction {
                    for (m in data.bookmarks) if (!db.isBookmarked(m.url)) {
                        execSQL("INSERT INTO bookmarks(url,title,ts) VALUES(?,?,?)",
                            arrayOf<Any>(m.url, m.title, System.currentTimeMillis()))
                    }
                }
            }
            if (imports.isNotEmpty()) ScriptStore(ctx).use { db ->
                db.writableDatabase.transaction {
                    val known = db.all().mapTo(mutableSetOf()) { it.name to it.namespace }
                    for (script in imports) if (known.add(script.name to script.namespace)) {
                        check(db.save(script) > 0)
                    }
                }
            }
        }
    }
}

// SharedPreferences.edit(commit = true) discards the result. A failed backup write must propagate.
internal inline fun SharedPreferences.commitChecked(change: SharedPreferences.Editor.() -> Unit) {
    edit().run {
        change()
        check(commit()) { "Could not persist backup preferences" }
    }
}

private fun savedTabs(array: JSONArray): List<SavedLink> =
    (0 until array.length()).mapNotNull { i ->
        val t = array.getJSONObject(i)
        if (t.optBoolean("incognito")) null else SavedLink(t.optString("u"), t.optString("t"),
            t.optString("group").take(40), t.optInt("color").coerceIn(0, 4), t.optBoolean("pin"),
            t.optBoolean("desktop"), t.optInt("y").coerceAtLeast(0))
    }

// Apply pending tabs to the live activity without navigating or replacing the current page.
internal fun MainActivity.acceptRestoredTabs() {
    val raw = prefs.sp.getString(BrowserBackup.PENDING, null) ?: return
    val existing = tabs.filterNot { it.incognito }.map { t ->
        val url = (t.web?.url ?: t.pendingUrl ?: t.url).takeIf(::isWebUrl).orEmpty()
        SavedLink(url, t.title, t.group, t.groupColor, t.pinned, t.desktop,
            if (t.restoreUrl == url) t.restoreY else t.web?.scrollY ?: 0)
    }
    for (saved in missingTabs(existing, savedTabs(JSONArray(raw)))) {
        tabs.add(Tab(Tab.nextId(), false, saved.url).apply {
            title = saved.title
            group = saved.group
            groupColor = saved.color
            pinned = saved.pinned
            desktop = saved.desktop
            rememberPosition(saved.url, saved.y)
        })
    }
    saveSession()
    prefs.sp.edit { remove(BrowserBackup.PENDING) }
    updateChrome()
}
