package com.polaris.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandLayoutTest {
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
}
