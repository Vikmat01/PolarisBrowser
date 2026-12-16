package com.polaris.browser

internal data class TabCardState(
    val tab: Tab,
    val active: Boolean,
    val title: String = tab.displayTitle,
    val favicon: android.graphics.Bitmap? = tab.favicon,
    val thumb: android.graphics.Bitmap? = tab.thumb
)

internal data class TabSection(val pinned: Boolean, val group: String)
internal fun Tab.section() = TabSection(pinned, if (pinned) "" else group)

internal fun List<Tab>.sections(privateMode: Boolean, query: String): Map<TabSection, List<Tab>> {
    val term = query.trim()
    val pinned = TabSection(true, "")
    val plain = TabSection(false, "")
    val sections = linkedMapOf<TabSection, MutableList<Tab>>()
    // Reserve the first slot and move ungrouped tabs to the end without sorting tabs.
    sections[pinned] = mutableListOf()
    for (tab in this) {
        if (tab.incognito != privateMode) continue
        if (term.isNotEmpty() && !tab.displayTitle.contains(term, true) &&
            !tab.url.contains(term, true) && !tab.group.contains(term, true)) continue
        val key = when {
            tab.pinned -> pinned
            tab.group.isEmpty() -> plain
            else -> tab.section()
        }
        sections.getOrPut(key) { mutableListOf() }.add(tab)
    }
    if (sections.getValue(pinned).isEmpty()) sections.remove(pinned)
    sections.remove(plain)?.let { sections[plain] = it }
    return sections
}

internal fun Tab.expired(days: Int, now: Long, active: Boolean): Boolean =
    days in setOf(1, 7, 30) && !pinned && !active && !incognito && lastActive > 0 &&
        now - lastActive >= days * 86_400_000L

internal fun MutableList<Tab>.moveCard(from: Tab, to: Tab): Boolean {
    if (from === to || from.incognito != to.incognito || (to.incognito && to.pinned)) return false
    val index = indexOf(to)
    if (index < 0 || !remove(from)) return false
    from.pinned = to.pinned
    if (!to.pinned) {
        from.group = to.group
        from.groupColor = if (to.group.isEmpty()) 0 else to.groupColor
    }
    add(index, from)
    return true
}

// Process-local only. Never retain WebViews, thumbnails, request headers or private tabs.
internal data class ClosedPage(val url: String, val title: String, val group: String,
                              val color: Int, val desktop: Boolean, val y: Int)

internal object RecentlyClosed {
    val pages = ArrayDeque<ClosedPage>()
    fun remember(t: Tab, enabled: Boolean, y: Int) {
        if (!enabled || t.incognito || !isWebUrl(t.url)) return
        pages.addFirst(ClosedPage(t.url, t.title, t.group, t.groupColor, t.desktop, y))
        if (pages.size > 20) pages.removeLast()
    }
}

internal fun Tab.canPairWith(second: Tab): Boolean = this !== second && incognito == second.incognito

internal fun List<Tab>.bulkCloseTargets(privateMode: Boolean) =
    filter { it.incognito == privateMode && (!it.pinned || privateMode) }

internal fun List<Tab>.updateGroup(privateMode: Boolean, old: String, name: String, color: Int) {
    if (old.isBlank()) return
    filter { it.incognito == privateMode && it.group == old }.forEach {
        it.group = name
        it.groupColor = if (name.isEmpty()) 0 else color
    }
}
