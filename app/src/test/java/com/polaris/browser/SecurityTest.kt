package com.polaris.browser

import java.net.URL
import org.junit.Assert.*
import org.junit.Test

class SecurityTest {
    @Test fun privateProfileMustBeConfirmed() {
        assertTrue(SecurityPolicy.attachPrivate("private") { "private" })
        assertFalse(SecurityPolicy.attachPrivate("private") { "default" })
        assertFalse(SecurityPolicy.attachPrivate("private") { error("unsupported") })
    }

    @Test fun originIncludesSchemeHostAndPort() {
        val src = URL("https://example.org/a")
        assertTrue(SecurityPolicy.sameOrigin(src, URL("https://EXAMPLE.org:443/b")))
        for (next in listOf("http://example.org", "https://example.org:8443", "https://cdn.example.org"))
            assertFalse(SecurityPolicy.sameOrigin(src, URL(next)))
    }

    @Test fun sensitiveHeadersAreCaseInsensitive() {
        for (key in listOf("Cookie", "cookie2", "AUTHORIZATION", "Proxy-Authorization")) {
            assertFalse(SecurityPolicy.allowHeader(key, false))
            assertTrue(SecurityPolicy.allowHeader(key, true))
        }
        assertTrue(SecurityPolicy.allowHeader("Range", false))
    }

    private fun valid(pkg: String = "app", version: String? = "2.26", code: Long = 40,
                      signers: Set<String> = setOf("A")) =
        SecurityPolicy.validUpdate(pkg, "app", version, "2.26", code, 39, signers, setOf("A"))

    @Test fun onlyExpectedUpgradeIsAccepted() {
        assertTrue(valid())
        assertFalse(valid(pkg = "other"))
        assertFalse(valid(version = null))
        assertFalse(valid(version = "2.27"))
        assertFalse(valid(code = 39))
        assertFalse(valid(code = 38))
    }

    @Test fun requireExactSignerSet() {
        assertFalse(valid(signers = emptySet()))
        assertFalse(valid(signers = setOf("B")))
        assertFalse(valid(signers = setOf("A", "B")))
    }

    @Test fun grantsAreScopedAndRevocable() {
        val access = ScriptAccess()
        val token = access.replace(mapOf(7L to listOf("GM.getValue"))).getValue(7L)
        assertTrue(access.allows(token, "GM_getValue", 7))
        assertFalse(access.allows(token, "GM_getValue", 8))
        assertFalse(access.allows(token, "GM_setValue", 7))
        assertFalse(ScriptAccess().allows(token, "GM_getValue", 7))
        access.replace(emptyMap())
        assertFalse(access.allows(token, "GM_getValue", 7))
    }

    @Test fun noneDeniesNativeAccess() {
        val access = ScriptAccess()
        val token = access.replace(mapOf(1L to listOf("none", "GM_setClipboard"))).getValue(1L)
        assertFalse(access.allows(token, "GM_setClipboard"))
    }
}
