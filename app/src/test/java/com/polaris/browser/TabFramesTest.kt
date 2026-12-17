package com.polaris.browser

import org.junit.Assert.*
import org.junit.Test

class TabFramesTest {
    @Test fun delayedCopyCannotRestoreThePreviousTab() {
        val frames = TabFrames()
        val previous = frames.generation
        assertTrue(frames.accepts(previous))
        val current = frames.switch()
        assertFalse(frames.accepts(previous))
        assertFalse(frames.accepts(current))
        assertTrue(frames.drawn(current))
        assertFalse(frames.accepts(previous))
        assertTrue(frames.accepts(current))
    }

    @Test fun rapidSwitchIgnoresOutOfOrderFramesAndDuplicateCallbacks() {
        val frames = TabFrames()
        val first = frames.switch()
        val second = frames.switch()
        val last = frames.switch()
        assertFalse(frames.drawn(second))
        assertFalse(frames.ready)
        assertTrue(frames.drawn(last))
        assertFalse(frames.drawn(first))
        assertFalse(frames.drawn(last))
        assertTrue(frames.accepts(last))
        assertFalse(frames.accepts(second))
    }
}
