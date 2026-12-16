package com.polaris.browser

import org.junit.Assert.*
import org.junit.Test

class TabStackTest {
    @Test fun cardsMeetSymmetricallyWithoutOvershoot() {
        for (i in 0..100) {
            val left = stackPose(i / 100f, false)
            val right = stackPose(i / 100f, true)
            assertEquals(left.scale, right.scale, .0001f)
            assertEquals(left.shift, -right.shift, .0001f)
            assertEquals(left.tilt, -right.tilt, .0001f)
            assertTrue(left.shift in 0f..0.4f)
            assertTrue(left.tilt in -5f..0f)
        }
    }

    @Test fun endpointsMatchPreview() {
        val open = stackPose(0f, false)
        assertEquals(1f, open.scale, 0f)
        assertEquals(0f, open.shift, 0f)
        assertEquals(0f, open.tilt, 0f)
        val closed = stackPose(1f, false)
        assertEquals(.43f, closed.scale, .0001f)
        assertEquals(.4f, closed.shift, 0f)
        assertEquals(-5f, closed.tilt, 0f)
    }
}
