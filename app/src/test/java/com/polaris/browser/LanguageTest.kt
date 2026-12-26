package com.polaris.browser

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.*
import org.junit.Test

class LanguageTest {
    @Test fun followsSystemWithEnglishFallback() {
        for (code in listOf("en", "ru", "es")) {
            assertEquals(code, resolveLanguage("auto", code))
            assertEquals(code, resolveLanguage(code, "de"))
        }
        assertEquals("en", resolveLanguage("auto", "ja"))
    }

    private fun catalog(source: String, suffix: String): Map<String, List<String>> {
        val file = File("src/$source/res/values$suffix/strings.xml")
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(file).getElementsByTagName("string")
        val placeholders = Regex("%[0-9]+[$][sd]|%%")
        return (0 until nodes.length).associate {
            val node = nodes.item(it)
            val key = node.attributes.getNamedItem("name").nodeValue
            assertTrue(key, node.textContent.trim('"').isNotBlank())
            key to placeholders.findAll(node.textContent).map { it.value }.sorted().toList()
        }
    }

    @Test fun allLanguagesHaveMatchingKeysAndArguments() {
        for (source in listOf("main", "github")) {
            val english = catalog(source, "")
            for (suffix in listOf("-ru", "-es")) {
                val translated = catalog(source, suffix)
                assertEquals(suffix, english.keys, translated.keys)
                english.forEach { (key, args) -> assertEquals("$suffix $key", args, translated[key]) }
            }
        }
    }
}
