package com.polaris.browser

import org.junit.Assert.*
import org.junit.Test

class VideoBoundsTest {
    @Test fun landscapeVideoOnPortraitScreen() {
        assertEquals(VideoBounds(0, 730, 960, 1270), videoBounds(960, 2000, 16f / 9))
    }

    @Test fun verticalVideoOnLandscapeScreen() {
        assertEquals(VideoBounds(730, 0, 1270, 960), videoBounds(2000, 960, 9f / 16))
    }

    @Test fun invalidLayoutOrAspectHasNoHint() {
        assertNull(videoBounds(0, 300, 1f))
        assertNull(videoBounds(300, 200, Float.NaN))
        assertNull(videoBounds(300, 200, 0f))
    }
}
