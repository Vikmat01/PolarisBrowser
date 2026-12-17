package com.polaris.browser

import org.junit.Assert.*
import org.junit.Test

class SheetLayoutTest {
    @Test fun morphStaysInsideResizedPanel() {
        assertEquals(750, SheetLayout.clipTop(800, 50, 0f))
        assertEquals(375, SheetLayout.clipTop(800, 50, 0.5f))
        assertEquals(0, SheetLayout.clipTop(800, 50, 1f))
        assertEquals(0, SheetLayout.clipTop(32, 50, 0f))
    }
    @Test fun longListsKeepTheSameEntranceWindow() {
        assertEquals(30L, SheetLayout.delay(0))
        assertEquals(52L, SheetLayout.delay(1))
        assertEquals(184L, SheetLayout.delay(7))
        assertEquals(184L, SheetLayout.delay(999))
    }
    @Test fun bothColumnsMustFitWithGap() {
        assertEquals(1, SheetLayout.columns(275, 12, 132))
        assertEquals(2, SheetLayout.columns(276, 12, 132))
        assertEquals(2, SheetLayout.columns(1080, 36, 396))
    }
    @Test fun interruptedDragNeverClosesSheet() {
        assertFalse(SheetLayout.shouldClose(false, 220f, 110))
        assertFalse(SheetLayout.shouldClose(true, 110f, 110))
        assertTrue(SheetLayout.shouldClose(true, 111f, 110))
    }
}
