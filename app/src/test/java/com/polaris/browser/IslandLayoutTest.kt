package com.polaris.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandLayoutTest {
    @Test fun longDomainStaysInsideMovingCapsule() {
        for (label in listOf(739, 740, 1280)) {
            for (glass in 120..1280) {
                val inset = miniLabelInset(label, glass + 0.75f)
                assertTrue(label - 2 * inset <= glass)
                if (glass >= label) assertEquals(0, inset)
            }
        }
        assertEquals(0, miniLabelInset(740, Float.MAX_VALUE))
    }

    @Test fun centeredAddressLeavesSpaceForBothButtons() {
        for (dp in 300..1200) {
            val width = islandAddressWidth(dp * 3, 3f)
            assertTrue((dp * 3 - width) / 2 >= 96 * 3)
        }
    }

    @Test fun capsWidthOnTabletsAndKeepsPhoneFieldReadable() {
        assertEquals(180, islandAddressWidth(440, 1f))
        assertEquals(288, islandAddressWidth(800, 1f))
        assertEquals(800, islandAddressWidth(3000, 2f))
    }

    @Test fun motionReversesWithoutOvershoot() {
        for (i in 0..100) {
            val f = i / 100f
            assertEquals(smoothStep(f), 1f - smoothStep(1f - f), 0.00001f)
            assertTrue(smoothStep(f) >= smoothStep(f - 0.01f))
        }
        assertEquals(0f, smoothStep(-1f), 0f)
        assertEquals(1f, smoothStep(2f), 0f)
    }

    @Test fun slidingControlsStayOutsideAddress() {
        for (width in 400..1600) {
            val address = islandAddressWidth(width, 1f).toFloat()
            val travel = islandTravel(width, address, 84, 6)
            assertTrue(travel in 0f..width * 0.11f)
            assertTrue(travel + 90 <= (width - address) / 2)
        }
    }
}
