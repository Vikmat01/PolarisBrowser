package com.polaris.browser

import android.content.Context
import androidx.core.content.edit
import androidx.core.database.sqlite.transaction
import org.json.JSONArray
import org.json.JSONObject

internal object BrowserBackup {
    const val PENDING = "restoredTabsV1"
    private val flags = setOf("homeAnim", "forceDark", "pullToRefresh", "autoHideBar", "readerSerif")
    private val choices = mapOf(
        "engine" to Prefs.ENGINES.map { it.first },
        "glass" to listOf("clear", "frost", "solid"),
        "accent" to ACCENTS.map { it.key },
        "textZoom" to listOf("80", "90", "100", "110", "120", "135", "150")
    )

    fun snapshot(ctx: Context): BrowserCopy {
        val prefs = Prefs(ctx)
        val marks = Db(ctx).use { db ->
            db.bookmarks().filter { BackupFormat.safeAddress(it.url) }.map { SavedLink(it.url, it.title) }
        }
        val session = JSONArray(prefs.session.ifEmpty { "[]" })
        val tabs = (0 until session.length()).mapNotNull { i ->
            val t = session.getJSONObject(i)
            val url = t.optString("u")
            if (t.optBoolean("incognito") || (url.isNotEmpty() && !BackupFormat.safeAddress(url))) null
            else SavedLink(url, t.optString("t"), t.optString("group"), t.optInt("color").coerceIn(0,4),
                t.optBoolean("pin"), t.optBoolean("desktop"), t.optInt("y").coerceAtLeast(0))
        }
        val options = mapOf("engine" to prefs.engine, "glass" to prefs.glass, "accent" to prefs.accent,
            "textZoom" to prefs.textZoom.toString(), "homeAnim" to prefs.homeAnim.toString(),
            "forceDark" to prefs.forceDark.toString(), "pullToRefresh" to prefs.pullToRefresh.toString(),
            "autoHideBar" to prefs.autoHideBar.toString(), "readerSerif" to prefs.readerSerif.toString())
        val scripts = ScriptStore(ctx).use { db -> db.all().map { it.kind to it.source } }
        return BrowserCopy(marks, tabs, options, scripts)
    }

    @Synchronized fun restore(ctx: Context, data: BrowserCopy, selected: BooleanArray) {
        val prefs = Prefs(ctx)
        val edit = prefs.sp.edit()
        if (selected[1]) {
            val pending = JSONArray(prefs.sp.getString(PENDING, "[]"))
            data.tabs.forEach { t ->
                pending.put(JSONObject().put("u", t.url).put("t", t.title).put("group", t.group)
                    .put("color", t.color).put("pin", t.pinned).put("desktop", t.desktop).put("y", t.y))
            }
            require(pending.length() <= 1000)
            edit.putString(PENDING, pending.toString())
        }
        if (selected[2]) data.options.forEach { (k, v) ->
            when {
                k in flags -> edit.putBoolean(k, v.toBooleanStrict())
                v in choices[k].orEmpty() -> if (k == "textZoom") edit.putInt(k, v.toInt()) else edit.putString(k, v)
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
        check(edit.commit())
    }
}

// Add lazy tabs to the live activity, without navigating or replacing an open session.
internal fun MainActivity.acceptRestoredTabs() {
    val raw = prefs.sp.getString(BrowserBackup.PENDING, null) ?: return
    val array = JSONArray(raw)
    val existing = tabs.filterNot { it.incognito }.mapTo(mutableSetOf()) {
        (it.web?.url ?: it.pendingUrl ?: it.url) to it.group
    }
    for (i in 0 until array.length()) {
        val o = array.getJSONObject(i)
        val url = o.getString("u")
        val group = o.getString("group")
        if (!existing.add(url to group)) continue
        tabs.add(Tab(Tab.nextId(), false, url).apply {
            title = o.getString("t")
            this.group = group
            groupColor = o.getInt("color")
            pinned = o.getBoolean("pin")
            desktop = o.getBoolean("desktop")
            rememberPosition(url, o.getInt("y"))
        })
    }
    saveSession()
    prefs.sp.edit { remove(BrowserBackup.PENDING) }
    updateChrome()
}
