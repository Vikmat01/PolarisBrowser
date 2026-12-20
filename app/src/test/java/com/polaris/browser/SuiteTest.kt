package com.polaris.browser

import org.junit.Assert.*
import org.junit.Test

class SuiteTest {
    @Test fun comparisonRemainsIsolated() {
        for (quality in Quality.entries) {
            val plan = Suite.plan(quality)
            assertEquals(listOf("prepare", "warmup", "auto"), plan.take(3).map { it.first })
            assertEquals(Experiment.comparison(quality), plan.subList(3, 9))
            assertEquals(listOf("restore" to Experiment(), "manual" to Experiment()), plan.takeLast(2))
            assertEquals(4, Suite.steps("warmup"))
            assertTrue(plan.subList(2, 9).all { Suite.steps(it.first) == 6 })
        }
    }

    @Test fun repeatedMetricsRequireSameWindowVsyncAndDuration() {
        val window = FrameIdentity()
        assertFalse(window.repeated(0, 100))
        assertFalse(window.repeated(0, 100))
        assertFalse(window.repeated(123, 100))
        assertTrue(window.repeated(123, 100))
        assertFalse(FrameIdentity().repeated(123, 100))
        assertFalse(window.repeated(124, 100))
        assertFalse(window.repeated(124, 101))
    }
}
