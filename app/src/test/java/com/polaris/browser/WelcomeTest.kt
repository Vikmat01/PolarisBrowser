package com.polaris.browser

import org.junit.Assert.*
import org.junit.Test

class WelcomeTest {
    @Test fun cleanInstallShowsBenefits() {
        assertEquals(Welcome.FIRST, welcomeFor(0, false, true))
    }

    @Test fun upgradeFromLegacySessionShowsNews() {
        assertEquals(Welcome.NEWS, welcomeFor(0, true, true))
    }

    @Test fun nextEditionShowsNewsEvenAfterHistoryCleanup() {
        assertEquals(Welcome.NEWS, welcomeFor(WELCOME_EDITION - 1, false, true))
    }

    @Test fun repeatLaunchOrDowngradeSkipsPanel() {
        assertNull(welcomeFor(WELCOME_EDITION, true, true))
        assertNull(welcomeFor(WELCOME_EDITION + 1, false, true))
    }

    @Test fun linksAreNeverCovered() {
        assertNull(welcomeFor(0, true, false))
        assertNull(welcomeFor(0, false, false))
    }
}
