package com.polaris.browser

import org.junit.Assert.*
import org.junit.Test

class EffectPolicyTest {
    private val policy = EffectPolicy(Quality.HIGH, Quality.HIGH)
    private fun frames(n: Int, time: Long) = repeat(n) { policy.frame(time, 16) }

    @Test fun oneStallDoesNotDowngrade() {
        frames(1, 200)
        frames(47, 15)
        assertEquals(Quality.HIGH, policy.level)
    }
    @Test fun dropsInStepsAndRequiresSustainedRecovery() {
        frames(48, 25)
        assertEquals(Quality.BALANCED, policy.level)
        frames(48, 25)
        assertEquals(Quality.ECO, policy.level)
        frames(287, 12)
        assertEquals(Quality.ECO, policy.level)
        frames(1, 12)
        assertEquals(Quality.BALANCED, policy.level)
    }
    @Test fun manualOverridesAndAutomaticResumes() {
        policy.select("balanced")
        frames(500, 60)
        assertEquals(Quality.BALANCED, policy.level)
        policy.select("auto")
        assertEquals(Quality.HIGH, policy.level)
    }
    @Test fun cappedHardwareAndInvalidFrames() {
        val limited = EffectPolicy(Quality.ECO, Quality.BALANCED)
        repeat(999) { limited.frame(1, 0) }
        assertEquals(Quality.ECO, limited.level)
        repeat(999) { limited.frame(1, 8) }
        assertEquals(Quality.BALANCED, limited.level)
    }
    @Test fun homeRequiresExactAssetPath() {
        assertTrue(isLocalHome(Tab.HOME + "#d=1"))
        assertFalse(isLocalHome(Tab.HOME + ".other"))
        assertFalse(isLocalHome("https://example.org/#" + Tab.HOME))
        assertFalse(isLocalHome(null))
    }

    @Test fun burstLimitsOnlyAdaptiveCopiesUntilRecovery() {
        frames(1, 25)
        assertEquals(120, policy.copyFps)
        frames(1, 25)
        assertEquals(15, policy.copyFps)
        assertEquals(Quality.HIGH, policy.level)
        frames(18, 12)
        assertEquals(120, policy.copyFps)
        policy.select("balanced")
        frames(50, 25)
        assertEquals(60, policy.copyFps)
    }
}
