package com.polaris.browser

import org.junit.Assert.*
import org.junit.Test

class VideoToolsGestureTest {
    private val pull = VideoToolsGesture(8f, 40f)
    private fun start(x: Float = 400f, y: Float = 80f) = pull.start(x, y, 800, 400)

    @Test fun tapsAndSmallMovementsStayWithSite() {
        repeat(2) {
            start()
            assertFalse(pull.move(400f, 80f))
            assertFalse(pull.move(402f, 88f))
            assertFalse(pull.move(400f, 119f))
        }
    }

    @Test fun intentionalPullFiresOnce() {
        start()
        assertTrue(pull.move(402f, 120f))
        assertFalse(pull.move(402f, 150f))
    }

    @Test fun ignoreCornersEdgesAndLowerControls() {
        for ((x,y) in listOf(20f to 80f, 780f to 80f, 400f to 5f, 400f to 200f, 400f to 350f)) {
            start(x, y)
            assertFalse(pull.move(x, y + 50f))
        }
    }

    @Test fun rejectPinchHorizontalAndReversedGestures() {
        start()
        pull.cancel()
        assertFalse(pull.move(400f, 140f))
        for ((x,y) in listOf(420f to 81f, 400f to 60f, 440f to 120f)) {
            start()
            assertFalse(pull.move(x, y))
            assertFalse(pull.move(400f, 140f))
        }
    }
}
