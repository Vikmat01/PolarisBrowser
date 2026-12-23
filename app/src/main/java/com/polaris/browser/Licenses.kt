package com.polaris.browser

import android.graphics.Typeface

private data class Document(val title: String, val caption: String, val file: String)

private val documents get() = listOf(
    Document("GNU GPL v3", "Polaris Browser", "LICENSE"),
    Document("Apache License 2.0", tr(R.string.ui_libraries_reader_mode_and_icons), "Apache-2.0.txt"),
    Document(tr(R.string.ui_libraries), tr(R.string.ui_names_versions_and_licenses), "dependencies.txt"),
    Document(tr(R.string.ui_credits_and_sources), tr(R.string.ui_components_and_site_filters), "THIRD_PARTY_NOTICES.md"),
    Document(tr(R.string.ui_polaris_assets), tr(R.string.ui_artwork_and_built_in_filter), "ASSETS.md")
)

internal fun SettingsActivity.showLicenses() {
    val index = GlassSheet(this).title(tr(R.string.ui_open_source_licenses))
    documents.forEach { doc ->
        index.row(null, doc.title, doc.caption) {
            val text = try {
                assets.open("legal/${doc.file}").bufferedReader().use { it.readText() }
            } catch (_: java.io.IOException) {
                toast(this, tr(R.string.ui_could_not_open_document))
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
