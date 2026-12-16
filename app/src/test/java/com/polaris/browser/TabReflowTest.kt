package com.polaris.browser

import org.junit.Assert.assertEquals
import org.junit.Test

class TabReflowTest {
    @Test fun halfSizeShadowKeepsItsCenterWhenChangingRows() {
        val drop = TabPosition(90f, 340f)
        val start = drop.centered(161, 210)
        assertEquals(TabPosition(-180.5f, 135f), start.offsetTo(TabPosition(190f, 100f)))
    }

    @Test fun swappingColumnsMovesNeighborsInOppositeDirections() {
        val left = TabPosition(10f, 120f)
        val right = TabPosition(182f, 120f)
        assertEquals(TabPosition(-172f, 0f), left.offsetTo(right))
        assertEquals(TabPosition(172f, 0f), right.offsetTo(left))
    }

    @Test fun disappearingGroupAndScrollOffsetUseActualScreenDelta() {
        val header = TabPosition(14f, 540f)
        assertEquals(TabPosition(0f, 224f), header.offsetTo(TabPosition(14f, 316f)))
        assertEquals(TabPosition(0f, 0f), header.offsetTo(header))
    }

    @Test fun closingFirstCardMovesNextRowIntoVacatedRightColumn() {
        val oldLeft = TabPosition(10f, 352f)
        val newRight = TabPosition(182f, 120f)
        assertEquals(TabPosition(-172f, 232f), oldLeft.offsetTo(newRight))
    }
}
