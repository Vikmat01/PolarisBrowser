package com.polaris.browser

import org.junit.Assert.*
import org.junit.Test

class RefreshGestureTest {
    private val pull = RefreshGesture(8f, 48f)

    @Test fun deliberatePullFromTop() {
        pull.start(100f, 48f, true)
        assertFalse(pull.accept(102f, 54f, 1))
        assertTrue(pull.accept(103f, 88f, 1))
    }

    @Test fun keepNestedScrollAndMidPagePullsInWebView() {
        pull.start(100f, 49f, true)
        assertFalse(pull.accept(100f, 500f, 1))
        pull.start(100f, 10f, false)
        assertFalse(pull.accept(100f, 500f, 1))
    }

    @Test fun neverStealReversedOrDiagonalSwipes() {
        for ((x, y) in listOf(100f to 5f, 150f to 20f, 130f to 50f)) {
            pull.start(100f, 20f, true)
            assertFalse(pull.accept(x, y, 1))
            assertFalse(pull.accept(100f, 500f, 1))
        }
    }

    @Test fun pinchAndCancelRequireNewTouch() {
        pull.start(100f, 20f, true)
        assertFalse(pull.accept(100f, 90f, 2))
        assertFalse(pull.accept(100f, 100f, 1))
        pull.start(100f, 20f, true)
        pull.cancel()
        assertFalse(pull.accept(100f, 120f, 1))
    }
}
