package com.polaris.browser

private data class TabKey(val url: String, val group: String, val pinned: Boolean, val desktop: Boolean)
private fun SavedLink.key() = TabKey(url, group, pinned, desktop)

// Match each live tab only once. Prefer the same reading position, but scrolling
// after restore must not cause another copy of a tab on a repeated import.
internal fun missingTabs(existing: List<SavedLink>, incoming: List<SavedLink>): List<SavedLink> {
    val positions = existing.groupBy { it.key() }.mapValues { (_, tabs) ->
        tabs.groupingBy { it.y }.eachCount().toMutableMap()
    }
    val unmatched = incoming.filter { tab ->
        val counts = positions[tab.key()] ?: return@filter true
        val count = counts[tab.y] ?: return@filter true
        if (count == 1) counts.remove(tab.y) else counts[tab.y] = count - 1
        false
    }
    val remaining = positions.mapValues { it.value.values.sum() }.toMutableMap()
    return unmatched.filter { tab ->
        val key = tab.key()
        val n = remaining[key] ?: 0
        if (n > 0) remaining[key] = n - 1
        n == 0
    }
}
