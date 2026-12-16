package com.polaris.browser

import org.junit.Assert.*
import org.junit.Test

class BackupMergeTest {
    private val a = SavedLink("https://example.org", "Новости", "Чтение", y = 10)
    private val b = a.copy(y = 140)

    @Test fun preservesMultiplicityAndOrderOnEmptyDevice() {
        val links = listOf(a, b, a)
        assertEquals(links, missingTabs(emptyList(), links))
        assertTrue(missingTabs(links, links).isEmpty())
    }

    @Test fun sameReadingPositionMatchesFirst() {
        assertEquals(listOf(a), missingTabs(listOf(b), listOf(a, b)))
        assertTrue(missingTabs(listOf(a.copy(y = 500)), listOf(a)).isEmpty())
    }

    @Test fun tabModesAndGroupsRemainDistinct() {
        val rest = listOf(a.copy(pinned = true), a.copy(desktop = true), a.copy(group = "Другое"))
        assertEquals(rest, missingTabs(listOf(a), listOf(a) + rest))
    }

    @Test fun repeatedHomePagesDoNotMultiply() {
        val home = SavedLink("", "")
        assertEquals(listOf(home), missingTabs(listOf(home), listOf(home, home)))
    }

    @Test fun verifiesCompleteStreamAndRejectsChanges() {
        val bytes = ByteArray(40000) { it.toByte() }
        assertTrue(BackupFormat.matches(bytes.inputStream(), bytes))
        assertFalse(BackupFormat.matches(bytes.copyOf(39999).inputStream(), bytes))
        assertFalse(BackupFormat.matches(bytes.copyOf(40001).inputStream(), bytes))
        assertFalse(BackupFormat.matches(bytes.clone().apply { this[20000] = 4 }.inputStream(), bytes))
    }
}
