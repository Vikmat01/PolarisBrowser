package com.polaris.browser

import org.junit.Assert.*
import org.junit.Test

class PerformanceLogTest {
    @Test fun distinguishesMissedBudgetsFromLostCallbacks() {
        val log = PerformanceLog(4)
        log.add(0, PerfEvent.MENU, 12000, 1, 16667, 60, 2)
        log.add(1, PerfEvent.TABS, 12000, 1, 8333, 120)
        log.add(2, PerfEvent.BROWSER, 8333, 0, 8333, 120)
        log.add(3, PerfEvent.HEAP_KIB, 90000, 0)
        assertEquals(3, log.frames)
        assertEquals(1, log.late)
        assertEquals(2L, log.lost)
        assertEquals(12000, log.worstUs)
        assertEquals(4 * PerformanceLog.WIDTH, log.size)
    }

    @Test fun boundedStorageKeepsSummaryAndFirstSamples() {
        val log = PerformanceLog(1)
        log.add(2, PerfEvent.GRID, 240, 2)
        log.add(5, PerfEvent.MENU, 20000, 0, 16667, 60)
        assertArrayEquals(intArrayOf(2, PerfEvent.GRID.ordinal, 240, 2, 0, 0, 0, -1, -1, -1, -1, -1, -1, -1, -1), log.data)
        assertEquals(1, log.discarded)
        assertEquals(1, log.late)
    }

    @Test fun ignoresInvalidDurations() {
        val log = PerformanceLog(1)
        log.add(2, PerfEvent.BROWSER, -1, 1, 10000)
        assertEquals(0, log.size)
        assertEquals(0, log.frames)
    }

    @Test fun recordsFramePhasesWithoutCountingExtraFrames() {
        val log = PerformanceLog(1)
        log.add(2, PerfEvent.TABS, 12000, 1, 8333, 120, 0, 2300000, 850000, -1)
        assertEquals(1, log.frames)
        assertArrayEquals(intArrayOf(2300,850,-1), log.data.sliceArray(7..9))
    }

    @Test fun comparisonControlsAndSingleChanges() {
        val plan = Experiment.comparison(Quality.BALANCED)
        val base = Experiment(noHome = true, lock = Quality.BALANCED)
        assertEquals(listOf(base, base.copy(noBar = true), base.copy(noPanels = true),
            base.copy(noBar = true, noPanels = true), base.copy(noThumbs = true), base), plan.map { it.second })
        assertEquals(6, plan.map { it.first }.distinct().size)
    }

    @Test fun frameStageColumnsPreserveUnsupportedValues() {
        val log = PerformanceLog(1)
        log.add(1, PerfEvent.MENU, 30000, 0, 16000, inputNs = 9000, syncNs = 42000,
            commandNs = 300000, swapNs = 8765000, delayNs = -1)
        assertArrayEquals(intArrayOf(9,42,300,8765,-1), log.data.takeLast(5).toIntArray())
    }
}
