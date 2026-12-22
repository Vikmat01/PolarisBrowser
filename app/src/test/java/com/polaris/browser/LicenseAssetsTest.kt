package com.polaris.browser

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LicenseAssetsTest {
    private val legal = File("build/generated/polarisLegal/legal")

    @Test fun offlineReaderHasCompleteCopies() {
        for (path in listOf("LICENSE", "ASSETS.md", "THIRD_PARTY_NOTICES.md",
                "licenses/Apache-2.0.txt", "licenses/dependencies.txt")) {
            val source = File("..", path)
            assertTrue(path, source.length() > 0)
            assertEquals(path, source.readText(), File(legal, source.name).readText())
        }
    }

    @Test fun licenseTextsContainTermsAndEndSections() {
        val gpl = File(legal, "LICENSE").readText()
        val apache = File(legal, "Apache-2.0.txt").readText()
        assertTrue(gpl.contains("Version 3, 29 June 2007"))
        assertTrue(gpl.contains("END OF TERMS AND CONDITIONS"))
        assertTrue(apache.contains("Version 2.0, January 2004"))
        assertTrue(apache.contains("END OF TERMS AND CONDITIONS"))
    }
}
