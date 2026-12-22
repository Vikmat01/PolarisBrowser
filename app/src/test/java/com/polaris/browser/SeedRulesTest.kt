package com.polaris.browser

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class SeedRulesTest {
    private fun rules(name: String): DomainRules {
        val rules = DomainRules()
        val entries = File("src/main/assets/${name}_seed.txt").readLines().filterNot { it.startsWith("!") }
        entries.forEach { assertTrue(it, rules.add(it)) }
        assertEquals(entries.size, rules.size)
        return rules
    }

    @Test fun adsTargetSpecificHosts() {
        val ads = rules("adblock")
        assertTrue(ads.blocks("pagead2.googlesyndication.com", true))
        assertTrue(ads.blocks("ad.doubleclick.net", true))
        assertFalse(ads.blocks("doubleclick.net", true))
        assertFalse(ads.blocks("www.google.com", true))
        assertFalse(ads.blocks("mc.yandex.ru", true))
    }

    @Test fun privacyRetainsThirdPartyRestrictions() {
        val trackers = rules("privacy")
        assertTrue(trackers.blocks("mc.yandex.ru", true))
        assertTrue(trackers.blocks("analytics.google.com", true))
        assertFalse(trackers.blocks("analytics.google.com", false))
        assertFalse(trackers.blocks("yandex.ru", true))
    }
}
