package com.polaris.browser

import android.view.Gravity
import android.widget.*

internal val groupColors = intArrayOf(0xff78adff.toInt(), 0xffffb664.toInt(), 0xff72dbb1.toInt(),
    0xffc7a2ff.toInt(), 0xffff8d9f.toInt())

internal fun MainActivity.closedTabs(overview: GlassSheet) {
    if (!prefs.saveHistory || RecentlyClosed.pages.isEmpty()) {
        toast(this, "Нет недавно закрытых вкладок")
        return
    }
    val sheet = GlassSheet(this).title("Недавно закрытые")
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
    if (!t.incognito) sheet.row(Ic.STAR, if (t.pinned) "Открепить" else "Закрепить") {
        t.pinned = !t.pinned
        sheet.dismiss()
        changed()
    }
    sheet.row(Ic.FOLDER, "Группа вкладок", t.group.ifEmpty { "Без группы" }) {
        sheet.dismiss()
        chooseGroup(t, changed)
    }
    if (canSplit() && cur?.canPairWith(t) == true) {
        sheet.row(Ic.PIP, "Открыть рядом с текущей") {
            sheet.dismiss()
            overview.dismiss()
            split.start(t)
        }
    }
    sheet.row(Ic.CLOSE, "Закрыть вкладку") {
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
    val sheet = GlassSheet(this).title(if (edit) "Изменить группу" else "Группа вкладок")
    if (t.incognito) Incog.secure(sheet.window, true)
    val existing = tabs.filter { it.incognito == t.incognito && it.group.isNotEmpty() }.distinctBy { it.group }
    val field = EditText(this).apply {
        hint = "Название группы"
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
            contentDescription = listOf("Голубой", "Оранжевый", "Зелёный", "Сиреневый", "Розовый")[index]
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
    option(if (edit) "Сохранить" else "＋ Создать и переместить", p.accent) {
        val name = field.text.toString().trim()
        val match = existing.firstOrNull { it.group.equals(name, true) }
        when {
            name.isEmpty() -> field.error = "Введите название"
            edit && match != null && match.group != old -> field.error = "Название уже занято"
            !edit && match != null -> assign(match.group, match.groupColor)
            else -> assign(name, color)
        }
    }
    if (t.group.isNotEmpty()) option(if (edit) "Разгруппировать без закрытия" else "Убрать из группы", p.text) { assign("", 0) }
    if (!edit) existing.forEach { tab -> option("●  " + tab.group, groupColors[tab.groupColor]) { assign(tab.group, tab.groupColor) } }
    sheet.content.addView(ScrollView(this).apply { addView(list) }, lp(MATCH, WRAP))
    sheet.show()
}
