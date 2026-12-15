package com.polaris.browser

import org.junit.Assert.*
import org.junit.Test

class SessionStateTest {
    @Test fun rapidReopenIsIndependentOfDelayedDeletion() {
        val s = PrivateSession()
        val first = s.profile()
        assertEquals(first, s.profile())
        assertEquals(first, s.retire())
        assertNull(s.retire())
        assertNotEquals(first, s.profile())
    }

    @Test fun closedTabCannotReceiveLateGrant() {
        val gate = PromptGate()
        val results = mutableListOf<Boolean>()
        val p = SitePrompt(Any(), Any()) { results.add(it) }
        assertTrue(gate.begin(p))
        gate.cancel(p.owner)
        val next = SitePrompt(Any(), Any()) { results.add(it) }
        assertTrue(gate.begin(next))
        gate.finish(p, true)
        assertSame(next, gate.current)
        assertEquals(listOf(false), results)
    }

    @Test fun cancellationMatchesWebViewAndRequest() {
        val gate = PromptGate()
        val p = SitePrompt(Any(), Any()) { fail("WebView already cancelled") }
        gate.begin(p)
        gate.cancel(Any(), p.request)
        gate.cancel(p.owner, Any())
        assertSame(p, gate.current)
        gate.cancel(p.owner, p.request, notify = false)
        gate.finish(p, true)
        assertNull(gate.current)
    }

    @Test fun overlappingPromptsCannotReplaceOwner() {
        val gate = PromptGate()
        val p = SitePrompt(Any(), Any()) {}
        gate.begin(p)
        assertFalse(gate.begin(SitePrompt(Any(), Any()) {}))
        assertSame(p, gate.current)
    }

    @Test fun activeTransferSurvivesActivityRecreation() {
        assertEquals(Recovery.KEEP, recovery(true, true))
    }

    @Test fun publishedFileSurvivesDeathBeforeHistoryUpdate() {
        assertEquals(Recovery.FINISHED, recovery(false, false))
    }

    @Test fun interruptedFilesAreNeverShownAsComplete() {
        assertEquals(Recovery.DISCARD, recovery(false, true))
        assertEquals(Recovery.INTERRUPTED, recovery(false, null))
    }
}
