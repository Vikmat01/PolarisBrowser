package com.polaris.browser

import android.graphics.Typeface

private data class Document(val title: String, val caption: String, val file: String)

private val documents = listOf(
    Document("GNU GPL v3", "Polaris Browser", "LICENSE"),
    Document("Apache License 2.0", "Библиотеки, режим чтения и значки", "Apache-2.0.txt"),
    Document("Библиотеки", "Названия, версии и лицензии", "dependencies.txt"),
    Document("Авторы и источники", "Компоненты и фильтры сайтов", "THIRD_PARTY_NOTICES.md"),
    Document("Материалы Polaris", "Графика и встроенный фильтр", "ASSETS.md")
)

internal fun SettingsActivity.showLicenses() {
    val index = GlassSheet(this).title("Лицензии открытого ПО")
    documents.forEach { doc ->
        index.row(null, doc.title, doc.caption) {
            val text = try {
                assets.open("legal/${doc.file}").bufferedReader().use { it.readText() }
            } catch (_: java.io.IOException) {
                toast(this, "Не удалось открыть документ")
                return@row
            }
            val sheet = GlassSheet(this).title(doc.title)
            fun paragraph(body: String, heading: Boolean = false) {
                sheet.content.addView(label(this, body, if (heading) 17f else 14f).apply {
                    if (heading) typeface = Typeface.DEFAULT_BOLD
                    maxLines = Int.MAX_VALUE
                    ellipsize = null
                    setTextIsSelectable(true)
                    setLineSpacing(dp(3).toFloat(), 1f)
                    setPadding(dp(12), dp(6), dp(12), dp(10))
                })
            }
            if (doc.file.endsWith(".md")) {
                text.trim().split("\n\n").forEach {
                    paragraph(it.removePrefix("## ").removePrefix("# "), it.startsWith("#"))
                }
            } else paragraph(text.trimEnd())
            sheet.showScrollable()
        }
    }
    index.showScrollable()
}
