package com.polaris.browser

import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class TabToolsTest {
    private fun tab(n: Int, privateMode: Boolean = false) =
        Tab(n.toLong(), privateMode, "https://example.org/$n").apply { title = "Страница $n" }

    @After fun reset() = RecentlyClosed.pages.clear()

    @Test fun pinnedFirstThenGroupsThenPlain() {
        val pages = listOf(tab(1), tab(2).apply { group = "Чтение" }, tab(3).apply { pinned = true })
        assertEquals(listOf(3L, 2L, 1L), pages.sections(false, "").values.flatten().map { it.id })
    }

    @Test fun searchNeverMixesProfiles() {
        val pages = listOf(tab(1), tab(2, true))
        assertEquals(listOf(pages[1]), pages.sections(true, "СТРАНИЦА").values.flatten())
        assertTrue(pages.sections(false, "org/2").isEmpty())
        assertEquals(1, pages.sections(false, "org/1").size)
    }

    @Test fun groupSearchIgnoresCase() {
        val t = tab(1).apply { group = "Работа" }
        assertEquals(t, listOf(t).sections(false, "  РАБОТА ").values.single().single())
    }

    @Test fun reorderAcrossGroupsRespectsPrivateBoundary() {
        val pages = mutableListOf(tab(1), tab(2), tab(3, true), tab(4).apply { group = "A" })
        assertTrue(pages.moveCard(pages[0], pages[1]))
        assertEquals(2L, pages.first().id)
        assertFalse(pages.moveCard(pages[1], pages[2]))
        assertTrue(pages.moveCard(pages[1], pages[3]))
        assertEquals("A", pages.last().group)
        assertEquals(4, pages.size)
    }

    @Test fun privateDisabledAndLocalPagesAreNeverRecorded() {
        RecentlyClosed.remember(tab(1, true), true, 0)
        RecentlyClosed.remember(tab(2), false, 0)
        RecentlyClosed.remember(tab(3).apply { url = Tab.HOME }, true, 0)
        assertTrue(RecentlyClosed.pages.isEmpty())
    }

    @Test fun newestTwentyRetainPosition() {
        repeat(23) { RecentlyClosed.remember(tab(it), true, it) }
        assertEquals(20, RecentlyClosed.pages.size)
        assertEquals(22, RecentlyClosed.pages.first().y)
        assertEquals(3, RecentlyClosed.pages.last().y)
    }

    @Test fun expiryIsOptInAndProtectsCurrentPrivateAndPinned() {
        val t = tab(1).apply { lastActive = 1 }
        val now = 7 * 86400000L + 1
        assertTrue(t.expired(7, now, false))
        assertFalse(t.expired(7, now - 1, false))
        assertFalse(t.expired(0, now, false))
        assertFalse(t.expired(1, now, true))
        t.pinned = true
        assertFalse(t.expired(1, now, false))
        assertFalse(tab(2, true).apply { lastActive = 1 }.expired(1, now, false))
    }

    @Test fun splitRequiresDifferentPagesInOneProfile() {
        val t = tab(1)
        assertFalse(t.canPairWith(t))
        assertFalse(t.canPairWith(tab(2, true)))
        assertTrue(t.canPairWith(tab(2)))
        assertTrue(tab(3, true).canPairWith(tab(4, true)))
    }

    @Test fun closeAllPreservesPinsAndOtherMode() {
        val normal = tab(1)
        val privateTab = tab(2, true)
        val tabs = listOf(normal, privateTab, tab(3).apply { pinned = true })
        assertEquals(listOf(normal), tabs.bulkCloseTargets(false))
        assertEquals(listOf(privateTab), tabs.bulkCloseTargets(true))
    }

    @Test fun renameAndUngroupNeverAffectAnotherProfile() {
        val pages = listOf(tab(1), tab(2), tab(3, true))
        pages.forEach { it.group = "Карты" }
        pages.updateGroup(false, "Карты", "Поездка", 3)
        assertEquals(listOf("Поездка", "Поездка", "Карты"), pages.map { it.group })
        assertEquals(listOf(3, 3, 0), pages.map { it.groupColor })
        pages.updateGroup(false, "Поездка", "", 0)
        assertEquals(listOf("", "", "Карты"), pages.map { it.group })
    }

    @Test fun moveAdoptsGroupAndClearsPinThenUngroups() {
        val source = tab(1).apply { pinned = true; group = "Old" }
        val target = tab(2).apply { group = "A"; groupColor = 3 }
        val plain = tab(3)
        val pages = mutableListOf(source, target, plain)
        assertTrue(pages.moveCard(source, target))
        assertFalse(source.pinned)
        assertEquals("A", source.group)
        assertEquals(3, source.groupColor)
        assertTrue(pages.moveCard(source, plain))
        assertEquals("", source.group)
        assertEquals(0, source.groupColor)
        assertEquals(3, pages.distinct().size)
    }

    @Test fun staleOrInvalidDragDoesNotChangeTabs() {
        val source = tab(1, true)
        val target = tab(2, true).apply { group = "A" }
        val pages = mutableListOf(source, target)
        assertFalse(pages.moveCard(source, source))
        assertFalse(pages.moveCard(source, tab(3, true)))
        assertFalse(pages.moveCard(tab(4, true), target))
        target.pinned = true
        assertFalse(pages.moveCard(source, target))
        assertEquals(listOf(source, target), pages)
        assertEquals("", source.group)
        target.pinned = false
        assertTrue(pages.moveCard(source, target))
        assertEquals("A", source.group)
    }

    @Test fun reusingCardRequiresSameTabSelectionAndTitle() {
        val page = tab(1)
        val state = TabCardState(page, false)
        page.group = "Книги"
        assertEquals(state, TabCardState(page, false))
        assertNotEquals(state, TabCardState(page, true))
        assertNotEquals(state, TabCardState(tab(1, true), false))
        page.title = "Обновлено"
        assertNotEquals(state, TabCardState(page, false))
    }

    @Test fun manyTabsKeepGroupAndMemberOrderAcrossFilters() {
        val pages = List(200) { n -> tab(n, n % 7 == 0).apply {
            pinned = n % 11 == 0
            if (n % 3 != 0) group = "Группа ${n % 5}"
        } }
        for (privateMode in listOf(false, true)) {
            for (query in listOf("", "Группа 2", "Нет совпадений")) {
                val expected = pages.filter { it.incognito == privateMode && it.group.contains(query) }
                    .sortedBy { if (it.pinned) 0 else if (it.group.isNotEmpty()) 1 else 2 }
                    .groupBy { it.section() }
                assertEquals(expected.toList(), pages.sections(privateMode, query).toList())
            }
        }
    }
}
