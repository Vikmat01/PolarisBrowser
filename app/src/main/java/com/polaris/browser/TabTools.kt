package com.polaris.browser

internal data class TabSection(val pinned: Boolean, val group: String)
internal fun Tab.section() = TabSection(pinned, if (pinned) "" else group)

internal fun List<Tab>.sections(privateMode: Boolean, query: String): Map<TabSection, List<Tab>> {
    val term = query.trim()
    return filter { t ->
        t.incognito == privateMode && (term.isEmpty() || t.displayTitle.contains(term, true) ||
            t.url.contains(term, true) || t.group.contains(term, true))
    }.sortedBy { if (it.pinned) 0 else if (it.group.isNotEmpty()) 1 else 2 }.groupBy { it.section() }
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
