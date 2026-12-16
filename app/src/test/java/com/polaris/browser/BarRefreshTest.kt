package com.polaris.browser

import org.junit.Assert.*
import org.junit.Test

class BarRefreshTest {
    @Test fun overlappingSheetsBlockUntilLastDismissal() {
        val gate = BarRefresh()
        gate.resumed = true
        assertTrue(gate.enabled)
        gate.sheetVisibility(true)
        gate.sheetVisibility(true)
        gate.sheetVisibility(false)
        assertFalse(gate.enabled)
        gate.sheetVisibility(false)
        assertTrue(gate.enabled)
    }

    @Test fun dismissalInBackgroundCannotRestartCapture() {
        val gate = BarRefresh()
        gate.resumed = true
        gate.sheetVisibility(true)
        gate.resumed = false
        gate.sheetVisibility(false)
        assertFalse(gate.enabled)
        gate.resumed = true
        assertTrue(gate.enabled)
    }
}
