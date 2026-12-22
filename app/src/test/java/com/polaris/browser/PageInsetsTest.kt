package com.polaris.browser

import org.junit.Assert.assertEquals
import org.junit.Test

class PageInsetsTest {
    @Test fun hiddenBarReservesBothSystemButtonsAndReturnHandle() {
        assertEquals(144, PageInsets.resolve(0, 0, 144, 0, 0, false).bottom)
        assertEquals(234, PageInsets.resolve(0, 0, 144, 0, 90, false).bottom)
    }

    @Test fun rotationMovesButtonsToEitherSide() {
        assertEquals(PageInsets(120, 0, 0), PageInsets.resolve(120, 0, 0, 0, 0, false))
        assertEquals(PageInsets(0, 120, 90), PageInsets.resolve(0, 120, 0, 0, 90, false))
    }

    @Test fun keyboardReplacesHandleAndDoesNotDoubleCountButtons() {
        assertEquals(840, PageInsets.resolve(0, 0, 144, 840, 90, false).bottom)
    }

    @Test fun transientSystemBarsDoNotResizeFullscreenVideo() {
        assertEquals(PageInsets(0, 0, 0), PageInsets.resolve(0, 120, 144, 0, 90, true))
    }
}
