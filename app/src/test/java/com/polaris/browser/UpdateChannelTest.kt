package com.polaris.browser

import org.junit.Assert.*
import org.junit.Test

class UpdateChannelTest {
    @Test fun stable239UpgradesBothChannelsWithoutDowngrades() {
        for (stableOnly in listOf(true, false)) {
            for (old in listOf("2.32", "2.39-debug.1", "2.39-debug.2", "2.39-debug.3")) {
                assertTrue(UpdateVersion.newer("2.39", old, stableOnly))
                assertFalse(UpdateVersion.newer(old, "2.39", stableOnly))
            }
            assertFalse(UpdateVersion.newer("2.39", "2.39", stableOnly))
        }
    }

    @Test fun updateSheetFixReachesBothAffectedPreviews() {
        val fix = "2.34-debug.2"
        for (installed in listOf("2.33-debug.2", "2.34-debug.1")) {
            assertTrue(UpdateVersion.newer(fix, installed, false))
            assertFalse(UpdateVersion.newer(fix, installed, true))
        }
    }

    @Test fun stableOnlyExcludesEveryPreview() {
        assertFalse(UpdateVersion.newer("2.32-debug.1", "2.31", true))
        assertTrue(UpdateVersion.newer("2.32-debug.1", "2.31", false))
    }

    @Test fun finalReplacesAnyPreview() {
        for (stable in listOf(false, true)) {
            assertTrue(UpdateVersion.newer("2.32", "2.32-debug.99", stable))
            assertFalse(UpdateVersion.newer("2.32-debug.100", "2.32", stable))
        }
    }

    @Test fun previewsSortNumerically() {
        assertTrue(UpdateVersion.newer("2.32-debug.10", "2.32-debug.9", false))
        assertFalse(UpdateVersion.newer("2.32-debug.1", "2.32-debug.1", false))
        assertTrue(UpdateVersion.newer("2.32.1", "2.32", true))
        assertTrue(UpdateVersion.newer("2.10", "2.9", true))
    }

    @Test fun noDowngradeOnOptOut() {
        assertFalse(UpdateVersion.newer("2.31", "2.32-debug.1", true))
        assertFalse(UpdateVersion.newer("2.32-debug.2", "2.32-debug.1", true))
    }

    @Test fun inconsistentMetadataAndDraftsAreIgnored() {
        assertNull(UpdateVersion.candidate("v2.32-debug.1", false, false, false))
        assertNull(UpdateVersion.candidate("v2.32", false, true, false))
        assertNull(UpdateVersion.candidate("v2.32", true, false, true))
        assertNull(UpdateVersion.candidate("v2.32-debug.1", false, true, true))
        assertNotNull(UpdateVersion.candidate("v2.32-debug.1", false, true, false))
        assertNotNull(UpdateVersion.candidate("v2.32", false, false, true))
    }

    @Test fun malformedTagsFailClosed() {
        for (s in listOf("debug", "v2.32-debug", "v2.32-debug.0", "v2.32-debug.01", "v2.33-beta.1",
            "v2.32-debug.99999999999", "v2.32/other", "2.32.1.1", "")) {
            assertNull(UpdateVersion.parse(s))
        }
    }

    @Test fun picksHighestEligibleRegardlessOfOrder() {
        val entries = listOf("v2.33-debug.1" to true, "v2.32" to false, "v2.32-debug.3" to true)
        fun best(stable: Boolean) = entries.mapNotNull { (tag, pre) ->
            UpdateVersion.candidate(tag, false, pre, stable)
        }.maxOrNull()
        assertEquals(UpdateVersion.parse("2.32"), best(true))
        assertEquals(UpdateVersion.parse("2.33-debug.1"), best(false))
    }
}
