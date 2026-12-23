package com.polaris.browser

import android.view.Gravity
import android.widget.*

internal val groupColors = intArrayOf(0xff78adff.toInt(), 0xffffb664.toInt(), 0xff72dbb1.toInt(),
    0xffc7a2ff.toInt(), 0xffff8d9f.toInt())

internal fun MainActivity.closedTabs(overview: GlassSheet) {
    if (!prefs.saveHistory || RecentlyClosed.pages.isEmpty()) {
        toast(this, tr(R.string.ui_no_recently_closed_tabs))
        return
    }
    val sheet = GlassSheet(this).title(tr(R.string.ui_recently_closed))
    val rows = vbox(this)
    RecentlyClosed.pages.toList().forEach { page ->
        val item = vbox(this).apply {
            setPadding(dp(12), dp(10), dp(12), dp(10))
            addView(label(this@closedTabs, page.title.ifBlank { page.url }, 15f))
            addView(label(this@closedTabs, page.url, 12f, p.dim).apply { maxLines = 1 })
            setOnClickListener {
                if (!RecentlyClosed.pages.remove(page)) return@setOnClickListener
                sheet.dismiss()
                overview.dismiss()
                val tab = Tab(Tab.nextId(), false, page.url)
                tab.title = page.title
                tab.group = page.group
                tab.groupColor = page.color
                tab.desktop = page.desktop
                tab.rememberPosition(page.url, page.y)
                tabs.add(tab)
                selectTab(tab)
            }
        }
        rows.addView(item, lp(MATCH, WRAP))
    }
    sheet.content.addView(ScrollView(this).apply { addView(rows) }, lp(MATCH, WRAP))
    sheet.show()
}

internal fun MainActivity.tabActions(t: Tab, overview: GlassSheet, changed: () -> Unit) {
    val sheet = GlassSheet(this).title(t.displayTitle)
    if (t.incognito) Incog.secure(sheet.window, true)
    if (!t.incognito) sheet.row(Ic.STAR, if (t.pinned) tr(R.string.ui_unpin) else tr(R.string.ui_pin)) {
        t.pinned = !t.pinned
        sheet.dismiss()
        changed()
    }
    sheet.row(Ic.FOLDER, tr(R.string.ui_tab_group), t.group.ifEmpty { tr(R.string.ui_ungrouped) }) {
        sheet.dismiss()
        chooseGroup(t, changed)
    }
    if (canSplit() && cur?.canPairWith(t) == true) {
        sheet.row(Ic.PIP, tr(R.string.ui_open_beside_current_tab)) {
            sheet.dismiss()
            overview.dismiss()
            split.start(t)
        }
    }
    sheet.row(Ic.CLOSE, tr(R.string.ui_close_tab_459)) {
        sheet.dismiss()
        closeTab(t)
        changed()
    }
    val actions = vbox(this)
    while (sheet.content.childCount > 1) {
        val action = sheet.content.getChildAt(1)
        sheet.content.removeView(action)
        actions.addView(action)
    }
    sheet.content.addView(ScrollView(this).apply { addView(actions) }, lp(MATCH, WRAP))
    sheet.show()
}

internal fun MainActivity.chooseGroup(t: Tab, changed: () -> Unit, edit: Boolean = false) {
    val old = t.group
    val sheet = GlassSheet(this).title(if (edit) tr(R.string.ui_edit_group) else tr(R.string.ui_tab_group))
    if (t.incognito) Incog.secure(sheet.window, true)
    val existing = tabs.filter { it.incognito == t.incognito && it.group.isNotEmpty() }.distinctBy { it.group }
    val field = EditText(this).apply {
        hint = tr(R.string.ui_group_name)
        if (edit) setText(old)
        setSingleLine()
        setTextColor(p.text)
        setHintTextColor(p.dim)
        filters = arrayOf(android.text.InputFilter.LengthFilter(40))
        imeOptions = android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
    }
    val list = vbox(this)
    list.addView(field, lp(MATCH, WRAP))
    var color = if (edit) t.groupColor else 0
    val choices = hbox(this)
    fun paintChoices() {
        for (i in groupColors.indices) (choices.getChildAt(i) as TextView).text = if (i == color) "◉" else "●"
    }
    groupColors.forEachIndexed { index, value ->
        choices.addView(label(this, "●", 24f, value).apply {
            gravity = Gravity.CENTER
            contentDescription = listOf(tr(R.string.ui_sky_blue), tr(R.string.ui_orange), tr(R.string.ui_green), tr(R.string.ui_lilac), tr(R.string.ui_pink))[index]
            setOnClickListener { color = index; paintChoices() }
        }, lp(0, dp(46), 1f))
    }
    paintChoices()
    list.addView(choices)
    fun assign(name: String, shade: Int) {
        if (edit) tabs.updateGroup(t.incognito, old, name, shade)
        else {
            t.group = name
            t.groupColor = shade
            if (name.isNotEmpty()) t.pinned = false
        }
        sheet.dismiss()
        changed()
    }
    fun option(title: String, tint: Int, onClick: () -> Unit) {
        list.addView(label(this, title, 16f, tint).apply {
            setPadding(dp(10), dp(13), dp(10), dp(13))
            setOnClickListener { onClick() }
        }, lp(MATCH, WRAP))
    }
    option(if (edit) tr(R.string.ui_save) else tr(R.string.ui_create_and_move), p.accent) {
        val name = field.text.toString().trim()
        val match = existing.firstOrNull { it.group.equals(name, true) }
        when {
            name.isEmpty() -> field.error = tr(R.string.ui_enter_a_name)
            edit && match != null && match.group != old -> field.error = tr(R.string.ui_name_already_taken)
            !edit && match != null -> assign(match.group, match.groupColor)
            else -> assign(name, color)
        }
    }
    if (t.group.isNotEmpty()) option(if (edit) tr(R.string.ui_ungroup_without_closing) else tr(R.string.ui_remove_from_group), p.text) { assign("", 0) }
    if (!edit) existing.forEach { tab -> option("●  " + tab.group, groupColors[tab.groupColor]) { assign(tab.group, tab.groupColor) } }
    sheet.content.addView(ScrollView(this).apply { addView(list) }, lp(MATCH, WRAP))
    sheet.show()
}
