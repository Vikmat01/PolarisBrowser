package com.polaris.browser

import org.junit.Assert.*
import org.junit.Test

class TabMemoryTest {
    @Test fun previewBudgetsRespectVisibilityAndDevice() {
        val mib = 1024 * 1024
        assertEquals(6 * mib, TabMemory.previewBudget(false, false))
        assertEquals(3 * mib, TabMemory.previewBudget(true, false))
        for (lowRam in listOf(true, false)) assertEquals(2 * mib, TabMemory.previewBudget(lowRam, true))
    }

    @Test fun accentKeysAreUniqueAndRestorable() {
        assertEquals(12, ACCENTS.map { it.key }.distinct().size)
        for (key in listOf("ice", "lavender", "amber", "powder")) {
            assertEquals(key, accentByKey(key).key)
            assertEquals(3, accentByKey(key).auroraD.size)
        }
    }

    @Test fun activeAndPrivateTabsAlwaysStayLoaded() {
        for (pressure in listOf(true, false)) {
            assertFalse(TabMemory.eligible(Long.MAX_VALUE, true, false, false, pressure))
            assertFalse(TabMemory.eligible(Long.MAX_VALUE, false, true, false, pressure))
        }
    }

    @Test fun busyTabsAreProtectedEvenUnderPressure() {
        assertFalse(TabMemory.eligible(999999, false, false, true, true))
    }

    @Test fun idleDelayHasAHardMinimum() {
        fun canSleep(ms: Long, pressure: Boolean) = TabMemory.eligible(ms, false, false, false, pressure)
        assertFalse(canSleep(179999, false))
        assertTrue(canSleep(180000, false))
        assertFalse(canSleep(29999, true))
        assertTrue(canSleep(30000, true))
    }

    @Test fun budgetAdaptsToDevice() {
        assertEquals(6, TabMemory.target(false, false))
        assertEquals(3, TabMemory.target(true, false))
        assertEquals(2, TabMemory.target(false, true))
    }

    @Test fun scrollOnlyRestoredToSameWebPage() {
        val page = "https://example.org/article"
        assertEquals(412, TabMemory.restoreY(page, page, 412))
        assertEquals(0, TabMemory.restoreY(page, page + "?new", 412))
        assertEquals(0, TabMemory.restoreY(page, page, -5))
        assertEquals(0, TabMemory.restoreY(null, null, 412))
        assertEquals(0, TabMemory.restoreY(Tab.HOME, Tab.HOME, 412))
    }

    @Test fun previewBoundWorksInBothOrientations() {
        assertEquals(0.35f, TabMemory.previewScale(800, 1280), 0.001f)
        assertEquals(640f, TabMemory.previewScale(1440, 3200) * 3200, 0.01f)
        assertEquals(640f, TabMemory.previewScale(3200, 1440) * 3200, 0.01f)
    }
}
