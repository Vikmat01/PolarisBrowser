package com.polaris.browser

import org.junit.Assert.*
import org.junit.Test

class BarToneTest {
    @Test fun onlyClearGlassEnablesAdaptiveDomain() {
        assertTrue(BarTone.adaptiveCapsule("clear"))
        assertFalse(BarTone.adaptiveCapsule("frost"))
        assertFalse(BarTone.adaptiveCapsule("solid"))
        assertFalse(BarTone.adaptiveCapsule("unknown"))
    }

    @Test fun domainUsesContrastingColor() {
        assertTrue(BarTone.dark(BarTone.brightness(0xffffffff.toInt()), false))
        assertFalse(BarTone.dark(BarTone.brightness(0xff000000.toInt()), true))
        assertTrue(BarTone.brightness(0x00ff00) > BarTone.brightness(0x0000ff))
    }

    @Test fun scrollingNearThresholdKeepsExistingColor() {
        for (l in 116..146) {
            assertTrue(BarTone.dark(l, true))
            assertFalse(BarTone.dark(l, false))
        }
        assertTrue(BarTone.dark(150, false))
        assertFalse(BarTone.dark(100, true))
    }

    @Test fun mixedBackgroundHasSeparateEntryAndExitThresholds() {
        assertTrue(BarTone.mixed(15, 225, false))
        assertTrue(BarTone.mixed(70, 170, true))
        assertFalse(BarTone.mixed(70, 170, false))
        assertFalse(BarTone.mixed(190, 210, true))
    }
}
