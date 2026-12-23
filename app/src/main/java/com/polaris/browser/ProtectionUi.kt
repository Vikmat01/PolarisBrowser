package com.polaris.browser

import android.content.Intent
import android.widget.*
import androidx.core.view.isNotEmpty

internal fun GlassSheet.showScrollable() {
    val body = vbox(act)
    while (content.isNotEmpty()) {
        val child = content.getChildAt(0)
        content.removeViewAt(0)
        body.addView(child)
    }
    content.addView(ScrollView(act).apply { addView(body) }, lp(MATCH, WRAP))
    show()
}

internal fun MainActivity.showProtection(tab: Tab) {
    val host = tab.host.lowercase().trimEnd('.')
    val secure = tab.url.startsWith("https://", true)
    val sheet = GlassSheet(this).fromBar(glassBar).title(host.ifEmpty { tr(R.string.ui_page_info) })
    if (tab.incognito) Incog.secure(sheet.window, true)
    val allowed = siteAllowed(tab, host)
    val enabled = prefs.adblock && !allowed
    val accent = if (enabled) 0xff70dfad.toInt() else p.dim
    val panel = vbox(this).apply {
        background = rounded(this@showProtection, p.field, 20f)
        setPadding(dp(14), dp(12), dp(14), dp(12))
    }
    val status = when {
        !prefs.adblock -> tr(R.string.ui_blocking_off)
        allowed -> tr(R.string.ui_site_excluded)
        else -> tr(R.string.ui_protection, protectionModes.first { it.first == prefs.mode }.second)
    }
    panel.addView(label(this, status, 15f, accent, true))
    val counts = tab.hits
    val row = hbox(this).apply { setPadding(0, dp(12), 0, dp(6)) }
    val colors = listOf(0xff91baff.toInt(), 0xffc7a2ff.toInt(), 0xffffb664.toInt())
    val names = listOf(tr(R.string.ui_ads), tr(R.string.ui_trackers), tr(R.string.ui_custom_list))
    val bar = hbox(this).apply { background = rounded(this@showProtection, p.field, 3f) }
    for (hit in Hit.entries) {
        val n = counts[hit]
        val col = vbox(this)
        col.addView(label(this, n.toString(), 22f, colors[hit.ordinal], true))
        col.addView(label(this, names[hit.ordinal], 12f, p.dim))
        row.addView(col, lp(0, WRAP, 1f))
        if (n > 0) bar.addView(android.view.View(this).apply {
            background = rounded(this@showProtection, colors[hit.ordinal], 3f)
        }, lp(0, MATCH, n.toFloat()).apply { marginEnd = dp(2) })
    }
    panel.addView(row)
    panel.addView(bar, lp(MATCH, dp(4)))
    panel.addView(label(this, if (tab.incognito) tr(R.string.ui_this_page_only_not_saved) else tr(R.string.ui_blocked_on_this_page), 12f, p.dim)
        .apply { setPadding(0, dp(9), 0, 0) })
    sheet.content.addView(panel, lp(MATCH, WRAP))
    if (host.isNotEmpty() && prefs.adblock) {
        val matched = matchingSite(host, if (tab.incognito) tab.privateExceptions else prefs.exceptions())
        sheet.row(Ic.SHIELD, if (allowed) tr(R.string.ui_enable_protection) else tr(R.string.ui_disable_for_this_site),
            if (tab.incognito) tr(R.string.ui_this_tab_only) else matched ?: host, accent) {
            sheet.dismiss()
            if (cur !== tab || !tab.host.trimEnd('.').equals(host, true)) return@row
            if (tab.incognito) {
                if (matched == null) tab.privateExceptions.add(host) else tab.privateExceptions.remove(matched)
            } else prefs.toggleException(host)
            tab.web?.reload()
        }
    }
    sheet.row(if (secure) Ic.LOCK else Ic.GLOBE, if (secure) tr(R.string.ui_connection_secure) else tr(R.string.ui_connection_not_secure),
        if (secure) tr(R.string.ui_data_is_encrypted_https) else tr(R.string.ui_do_not_enter_passwords_or_card_numbers)) {}
    sheet.row(Ic.TUNE, tr(R.string.ui_protection_settings), tr(R.string.ui_all_sites)) {
        sheet.dismiss()
        startActivity(Intent(this, SettingsActivity::class.java).putExtra("protection", true))
    }
    sheet.showScrollable()
}

internal fun SettingsActivity.showTotals(prefs: Prefs) {
    val sheet = GlassSheet(this).title(tr(R.string.ui_blocked_requests))
    val total = prefs.blockedTotal
    val counts = Hit.entries.map { prefs.sp.getLong("hits_" + it.name, 0L) }
    val rows = listOf(tr(R.string.ui_ads), tr(R.string.ui_trackers), tr(R.string.ui_custom_list), tr(R.string.ui_before_version_2_34))
    val values = counts + (total - counts.sum()).coerceAtLeast(0)
    sheet.content.addView(label(this, tr(R.string.ui_total, total), 21f, Palette.cur.accent, true))
    rows.forEachIndexed { index, name ->
        val line = hbox(this)
        line.addView(label(this, name), lp(0, WRAP, 1f))
        line.addView(label(this, values[index].toString(), 16f, Palette.cur.text, true))
        sheet.content.addView(line, lp(MATCH, dp(40)))
    }
    sheet.content.addView(label(this, tr(R.string.ui_since_version_2_34_incognito_requests_are), 13f, Palette.cur.dim).apply { maxLines = 4 })
    sheet.row(Ic.CHECK, tr(R.string.ui_done)) { sheet.dismiss() }
    sheet.showScrollable()
}
