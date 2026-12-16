package com.polaris.browser

import org.junit.Assert.*
import org.junit.Test

class BackupFormatTest {
    private val password = "Созвездие-2026".toCharArray()
    private val sample = BrowserCopy(
        listOf(SavedLink("https://example.org", "Звезда")),
        listOf(SavedLink("https://example.org/news", "Лента", "Новости", 3, true, true, 321),
            SavedLink("", "Новая вкладка")),
        mapOf("glass" to "clear"), listOf("css" to "/* пример */".repeat(9000), "js" to "void 0")
    )

    @Test fun encryptedRoundTripWithLargeStyleAndFreshNonces() {
        val key = BackupFormat.material(password)
        val a = BackupFormat.seal(sample, key)
        val b = BackupFormat.seal(sample, key)
        assertFalse(a.contentEquals(b))
        assertFalse(a.toString(Charsets.UTF_8).contains("example.org"))
        assertEquals(sample, BackupFormat.open(a, password))
        assertEquals(sample, BackupFormat.open(b, password))
    }

    @Test fun rejectsWrongPasswordAndTampering() {
        val bytes = BackupFormat.seal(sample, BackupFormat.material(password))
        assertThrows(java.security.GeneralSecurityException::class.java) {
            BackupFormat.open(bytes, "another password".toCharArray())
        }
        bytes[60] = (bytes[60].toInt() xor 1).toByte()
        assertThrows(java.security.GeneralSecurityException::class.java) { BackupFormat.open(bytes, password) }
        bytes[0] = 0
        assertThrows(IllegalArgumentException::class.java) { BackupFormat.open(bytes, password) }
    }

    @Test fun rejectsOversizeAndTruncation() {
        assertThrows(IllegalArgumentException::class.java) {
            BackupFormat.read(ByteArray(8 * 1024 * 1024 + 1).inputStream())
        }
        assertThrows(IllegalArgumentException::class.java) { BackupFormat.open(ByteArray(51), password) }
    }

    @Test fun excludesLocalSchemesAndEmbeddedCredentials() {
        for (u in listOf("javascript:alert(1)", "file:///data/", "content://local/file",
            "https://user:secret@example.com", "https:///empty", "https://example.org/#access_token=x",
            "https://example.org/?action=login&%74oken=secret", "https://example.org\\@host"))
            assertFalse(BackupFormat.safeAddress(u))
        assertTrue(BackupFormat.safeAddress("https://пример.рф/новости"))
    }
}
