package com.polaris.browser

import org.junit.Assert.*
import org.junit.Test

class TexturePacingTest {
    @Test fun staticFramesKeepTextureAndMotionCapsAtSixty() {
        val pacing = TexturePacing()
        assertTrue(pacing.ready(0, 120))
        assertFalse(pacing.ready(20_000_000, 120))
        pacing.changed()
        assertTrue(pacing.ready(21_000_000, 120))
        pacing.changed()
        assertFalse(pacing.ready(30_000_000, 120))
        assertTrue(pacing.ready(38_000_000, 120))
    }

    @Test fun slowCopiesThrottleAndFastCopiesRecover() {
        val pacing = TexturePacing()
        assertTrue(pacing.ready(0, 120))
        repeat(2) { pacing.copied(20, true) }
        pacing.changed()
        assertFalse(pacing.ready(17_000_000, 120))
        assertTrue(pacing.ready(34_000_000, 120))
        pacing.copied(5, true)
        pacing.changed()
        assertTrue(pacing.ready(51_000_000, 120))
    }

    @Test fun failedCopyRetriesWithinAdaptiveLimit() {
        val pacing = TexturePacing()
        assertTrue(pacing.ready(0, 15))
        pacing.copied(1, false)
        assertFalse(pacing.ready(34_000_000, 15))
        assertTrue(pacing.ready(67_000_000, 15))
    }

    @Test fun estimateIncludesPausesAndDecreasesAcrossPasses() {
        val times = (1..6).flatMap { trial ->
            (0 until TrialClock.STEPS).map { TrialClock.remainingSeconds(6, trial, it) }
        }
        assertEquals(88L, times.first())
        assertEquals(3L, times.last())
        assertTrue(times.zipWithNext().all { (a,b) -> a > b })
        assertEquals(15L, TrialClock.remainingSeconds(1, 1, 0))
    }
}
