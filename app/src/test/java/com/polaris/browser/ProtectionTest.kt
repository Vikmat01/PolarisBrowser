package com.polaris.browser

import org.junit.Assert.*
import org.junit.Test

class ProtectionTest {
    @Test fun thirdPartyRulesNeverBecomeFirstPartyBlocks() {
        val rules = DomainRules()
        assertTrue(rules.add("||metrics.example.org^\$third-party"))
        assertTrue(rules.blocks("metrics.example.org", true))
        assertFalse(rules.blocks("metrics.example.org", false))
        assertFalse(rules.blocks("notmetrics.example.org", true))
    }

    @Test fun exceptionsPreserveScope() {
        val rules = DomainRules()
        rules.add("||ads.example.org^")
        assertFalse(rules.add("@@||ads.example.org/login"))
        assertFalse(rules.add("@@||ads.example.org^\$domain=example.org"))
        assertTrue(rules.blocks("ads.example.org", true))
        rules.add("@@||login.ads.example.org^")
        assertFalse(rules.blocks("login.ads.example.org", true))
        assertTrue(rules.blocks("other.ads.example.org", true))
    }

    @Test fun rejectsResourceSpecificAndDocumentFilters() {
        val rules = DomainRules()
        listOf("||example.org/path", "||example.org^\$script", "||example.org^\$document",
            "||*.example.org^", "||example.org^\$~third-party", "||example.org^\$badfilter").forEach {
            assertFalse(rules.add(it))
        }
        assertEquals(0, rules.size)
    }

    @Test fun localHostsAndDomainLists() {
        val rules = DomainRules()
        assertTrue(rules.add("0.0.0.0 ads.example.org # comment", true))
        assertTrue(rules.add("127.0.0.1 tracker.example.org", true))
        assertTrue(rules.add("TRACKER.example.org", true))
        assertFalse(rules.add("example.org##.banner", true))
        assertFalse(rules.add("example.org#@#.banner", true))
        assertFalse(rules.add("localhost", true))
        assertFalse(rules.add("! comment", true))
        assertEquals(2, rules.size)
        assertTrue(rules.blocks("a.ads.example.org", true))
    }

    @Test fun siteBoundaryHandlesSharedSuffixAndExceptions() {
        assertEquals(siteKey("www.example.co.uk"), siteKey("ads.example.co.uk"))
        assertNotEquals(siteKey("one.github.io"), siteKey("two.github.io"))
        assertNotEquals(siteKey("10.0.0.1"), siteKey("11.0.0.1"))
        assertEquals("example.org", matchingSite("WWW.Example.org.", setOf("example.org")))
        assertNull(matchingSite("badexample.org", setOf("example.org")))
    }

    @Test fun cleanKeepsQueryBytesOrderAndFragment() {
        assertEquals("https://example.org/a?x=a%2Bb&x=c+d#t=1",
            CleanLink.clean("https://example.org/a?UTM_Source=1&x=a%2Bb&fbclid=23&x=c+d#t=1"))
        assertEquals("https://example.org/#ok", CleanLink.clean("https://example.org/?%75tm_medium=a#ok"))
        assertEquals("https://example.org/?utm=ok", CleanLink.clean("https://example.org/?utm=ok"))
    }

    @Test fun leaveSensitiveLinksUntouched() {
        listOf("X-Amz-Signature", "sig", "token", "state", "code", "redirect_uri").forEach {
            val url = "https://example.org/?utm_source=x&$it=abc"
            assertEquals(url, CleanLink.clean(url))
        }
        val internal = "polaris://home?utm_source=x"
        assertEquals(internal, CleanLink.clean(internal))
    }

    @Test fun countsAreIndependentAndDrainOnce() {
        val counts = HitCounts()
        val workers = List(4) { kotlin.concurrent.thread { repeat(1000) { counts.record(Hit.TRACKER) } } }
        workers.forEach { it.join() }
        counts.record(Hit.CUSTOM)
        assertEquals(4001, counts.total)
        assertEquals(4000, counts.take(Hit.TRACKER))
        assertEquals(0, counts.take(Hit.TRACKER))
        assertEquals(1, counts.total)
    }
}
