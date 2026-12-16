package com.polaris.browser

import org.junit.Assert.*
import org.junit.Test

class WebOptionsTest {
    @Test fun allWebSettingsParticipateInComparison() {
        val original = WebOptions(true, true, true, 100, false, false)
        assertEquals(original, original.copy())
        listOf(original.copy(httpsOnly = false), original.copy(block3p = false),
            original.copy(javascript = false), original.copy(textZoom = 125),
            original.copy(forceDark = true), original.copy(desktop = true))
            .forEach { assertNotEquals(original, it) }
    }
}
