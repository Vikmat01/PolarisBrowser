package com.polaris.browser

import org.junit.Assert.assertEquals
import org.junit.Test

class PageInsetsTest {
    @Test fun gestureIndicatorNeverCreatesABottomStrip() {
        for (height in listOf(0, 48, 78, 96)) {
            for (handle in listOf(0, 90)) {
                assertEquals(0, PageInsets.resolve(0, 0, height, 0, handle, false, 0).bottom)
            }
        }
    }

    @Test fun gesturesRespectKeyboardAndReturnToEdgeAfterDismissal() {
        assertEquals(840, PageInsets.resolve(0, 0, 78, 840, 90, false, 0).bottom)
        assertEquals(0, PageInsets.resolve(0, 0, 78, 0, 90, false, 0).bottom)
    }

    @Test fun hiddenBarReservesBothSystemButtonsAndReturnHandle() {
        assertEquals(144, PageInsets.resolve(0, 0, 144, 0, 0, false, 144).bottom)
        assertEquals(234, PageInsets.resolve(0, 0, 144, 0, 90, false, 144).bottom)
    }

    @Test fun rotationMovesButtonsToEitherSide() {
        assertEquals(PageInsets(120, 0, 0), PageInsets.resolve(120, 0, 0, 0, 0, false, 0))
        assertEquals(PageInsets(0, 120, 90), PageInsets.resolve(0, 120, 0, 0, 90, false, 0))
    }

    @Test fun keyboardReplacesHandleAndDoesNotDoubleCountButtons() {
        assertEquals(840, PageInsets.resolve(0, 0, 144, 840, 90, false, 144).bottom)
    }

    @Test fun transientSystemBarsDoNotResizeFullscreenVideo() {
        assertEquals(PageInsets(0, 0, 0), PageInsets.resolve(0, 120, 144, 0, 90, true, 0))
    }
}
