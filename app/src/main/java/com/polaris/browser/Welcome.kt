package com.polaris.browser

import android.content.Context
import android.content.Intent
import android.graphics.*
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.core.graphics.PathParser
import androidx.core.graphics.withTranslation

// Advance only for releases with new highlights. Patch releases keep this value.
internal const val WELCOME_EDITION = 47
internal enum class Welcome { FIRST, NEWS }

internal fun welcomeFor(seen: Int, existing: Boolean, launcher: Boolean): Welcome? = when {
    !launcher || seen >= WELCOME_EDITION -> null
    existing || seen > 0 -> Welcome.NEWS
    else -> Welcome.FIRST
}

internal fun MainActivity.showWelcome(kind: Welcome): GlassSheet {
    val first = kind == Welcome.FIRST
    val p = Palette.cur
    val sheet = GlassSheet(this)
    sheet.welcomeBackdrop(WelcomeSky(this))
    val body = vbox(this)
    sheet.content.addView(ScrollView(this).apply { addView(body) }, lp(MATCH, WRAP))
    body.addView(label(this, if (first) tr(R.string.ui_welcome_to_polaris) else tr(R.string.ui_what_s_new_in_polaris, Updater.current(this)), 21f, p.text, true).apply {
        setPadding(dp(10), dp(6), dp(8), dp(14))
    })
    val items = if (first) listOf(
        Ic.SHIELD to tr(R.string.ui_ad_blocking), Ic.PIP to tr(R.string.ui_floating_video), Ic.TUNE to tr(R.string.ui_scripts_and_styles)
    ) else listOf(
        Ic.FOLDER to tr(R.string.ui_group_pin_and_search_tabs),
        Ic.PIP to tr(R.string.ui_rotate_to_view_two_pages_side_by),
        Ic.HISTORY to tr(R.string.ui_reopen_recently_closed_tabs)
    )
    items.forEachIndexed { index, (path, text) ->
        val row = hbox(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        row.addView(ImageView(this).apply { setImageDrawable(icon(this@showWelcome, path)) },
            lp(dp(22), dp(22)).apply { marginEnd = dp(16) })
        row.addView(label(this, text, 15f).apply { maxLines = 5 }, lp(0, WRAP, 1f))
        body.addView(row, lp(MATCH, WRAP))
        row.animateIn(index, 10f)
    }
    val actions = hbox(this)
    var selected = false
    fun button(text: String, primary: Boolean, action: () -> Unit) {
        val b = label(this, text, 15f, if (primary) Color.BLACK else p.text, primary)
        b.gravity = Gravity.CENTER
        b.background = ripple(this, rounded(this, if (primary) p.accent else p.field, 23f), 23f)
        b.setOnClickListener {
            if (!selected) {
                selected = true
                sheet.dismiss()
                action()
            }
        }
        actions.addView(b, lp(0, dp(46), 1f).apply { if (!primary) marginEnd = dp(10) })
    }
    if (first) {
        button(tr(R.string.ui_get_started), false) {}
        button(tr(R.string.ui_customize), true) { startActivity(Intent(this, SettingsActivity::class.java)) }
    } else {
        button(tr(R.string.ui_all_changes), false) { newTab("https://github.com/Vikmat01/PolarisBrowser/releases/tag/v${Updater.current(this)}", false) }
        button(tr(R.string.ui_continue), true) {}
    }
    body.addView(actions, lp(MATCH, WRAP).apply { topMargin = dp(24) })
    sheet.adaptive(menu = true) {}
    sheet.show()
    return sheet
}

internal class WelcomeSky(ctx: Context) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val star = PathParser.createPathFromPathData(
        "M12 2 C13.1 9.4 14.6 10.9 22 12 C14.6 13.1 13.1 14.6 12 22 C10.9 14.6 9.4 13.1 2 12 C9.4 10.9 10.9 9.4 12 2Z")
    var panelTop = 0
    var panelLeft = 0

    private val sky = Paint()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (h == 0) return
        sky.shader = LinearGradient(0f, h * .55f, h * .18f, h * .1f,
            intArrayOf(0xff080b11.toInt(), 0xff1a2230.toInt(), 0xff485161.toInt(),
                0xff252d3b.toInt(), 0xff111722.toInt(), 0xff090c11.toInt()),
            floatArrayOf(0f, .29f, .39f, .42f, .6f, 1f), Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawPaint(sky)
        val side = panelLeft > dp(100)
        val room = if (side) panelLeft else panelTop
        if (room < dp(76)) return
        canvas.withTranslation(if (side) room / 2f else width / 2f, if (side) height / 2f else room / 2f) {
            val scale = dp(74) / 24f
            canvas.scale(scale, scale)
            canvas.translate(-12f, -12f)
            paint.color = 0xffedf1fa.toInt()
            canvas.drawPath(star, paint)
        }
    }
}
