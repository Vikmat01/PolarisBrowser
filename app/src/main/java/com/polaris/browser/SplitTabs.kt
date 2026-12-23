package com.polaris.browser

import android.content.res.Configuration
import android.view.*
import android.widget.*

internal fun MainActivity.canSplit() = resources.configuration.run {
    orientation == Configuration.ORIENTATION_LANDSCAPE && screenWidthDp >= 480
}

internal class SplitTabs(private val a: MainActivity) {
    var other: Tab? = null
        private set

    private val titles = mutableMapOf<Tab, TextView>()

    fun refresh(tab: Tab) {
        titles[tab]?.text = tab.displayTitle
    }

    fun start(right: Tab) {
        val left = a.cur ?: return
        if (!a.canSplit() || !left.canPairWith(right) ||
            left !in a.tabs || right !in a.tabs || a.videoFrame != null) return
        a.selectTab(right)
        if (a.cur !== right) return
        a.holder.removeAllViews()
        other = left
        val row = hbox(a)
        for (tab in listOf(left, right)) {
            val web = tab.web ?: return exit()
            val pane = object : LinearLayout(a) {
                override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
                    if (ev.actionMasked == MotionEvent.ACTION_DOWN && a.cur !== tab) {
                        a.cur?.let { a.prompts.cancel(it) }
                        other = a.cur
                        a.cur = tab
                        tab.lastActive = System.currentTimeMillis()
                        a.updateChrome()
                        highlight(row)
                    }
                    return super.dispatchTouchEvent(ev)
                }
            }
            pane.orientation = LinearLayout.VERTICAL
            val header = hbox(a)
            header.addView(label(a, tab.displayTitle, 12f).apply {
                titles[tab] = this
                gravity = Gravity.CENTER_VERTICAL
                maxLines = 1
                setPadding(dp(10), 0, 0, 0)
                setOnClickListener { a.selectTab(tab) }
            }, lp(0, MATCH, 1f))
            header.addView(iconButton(a, Ic.CLOSE, 34, 16) {
                a.selectTab(if (tab === left) right else left)
            }.apply { contentDescription = tr(R.string.ui_remove_from_split_screen) })
            pane.addView(header, lp(MATCH, a.dp(34)))
            pane.addView(web, lp(MATCH, 0, 1f))
            row.addView(pane, lp(0, MATCH, 1f).apply { if (tab === left) marginEnd = a.dp(3) })
            web.onResume()
        }
        a.holder.addView(row, FrameLayout.LayoutParams(MATCH, MATCH))
        highlight(row)
        a.updateChrome()
    }

    private fun highlight(row: LinearLayout) {
        for (i in 0 until row.childCount) {
            val pane = row.getChildAt(i) as LinearLayout
            pane.getChildAt(0).setBackgroundColor(if (pane.getChildAt(1) === a.cur?.web) a.p.field else a.p.bg)
        }
    }

    fun exit() {
        val second = other ?: return
        other = null
        titles.clear()
        second.web?.onPause()
        second.backgroundSince = android.os.SystemClock.elapsedRealtime()
        val current = a.cur?.web
        for (w in listOfNotNull(second.web, current)) (w.parent as? ViewGroup)?.removeView(w)
        a.holder.removeAllViews()
        if (current != null) a.holder.addView(current, FrameLayout.LayoutParams(MATCH, MATCH))
        a.updateChrome()
    }
}
