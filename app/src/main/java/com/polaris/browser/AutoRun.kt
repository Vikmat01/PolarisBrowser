package com.polaris.browser

import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.ViewFlipper
import androidx.core.view.doOnPreDraw

// A synthetic workspace, never registered with TabManager, history or session saving.
internal class AutoRun private constructor(private val activity: MainActivity) {
    companion object {
        fun resume(a: MainActivity) {
            if (Performance.running?.automatic != true || a.autoRun != null) return
            val run = AutoRun(a)
            a.autoRun = run
            run.begin()
        }
    }

    fun cancel() = finish("cancelled")

    private val handler = Handler(Looper.getMainLooper())
    private val pages = ViewFlipper(activity)
    private val tabs = MutableList(12) { n ->
        Tab(-100L - n, false).apply { title = "Тест ${n + 1}"; url = "https://example.invalid/$n" }
    }
    private var dialog: GlassSheet? = null

    private fun begin() {
        pages.setBackgroundColor(Palette.cur.bg)
        tabs.forEachIndexed { index, tab ->
            pages.addView(TextView(activity).apply {
                gravity = Gravity.CENTER
                setTextColor(Palette.cur.text)
                textSize = 18f
                text = activity.getString(R.string.perf_page, index + 1, tab.title)
            })
        }
        activity.root.addView(pages, FrameLayout.LayoutParams(MATCH, MATCH))
        handler.postDelayed({ cycle(0) }, 600)
    }

    private fun cycle(step: Int) {
        if (Performance.running?.automatic != true || activity.isFinishing || activity.isDestroyed) {
            finish("interrupted"); return
        }
        val recording = Performance.running ?: return
        if (step == 6) {
            if (!recording.advance()) { finish("completed"); return }
            tabs.forEach { it.thumb = null }
            handler.postDelayed({ cycle(0) }, 600)
            return
        }
        if (recording.comparing) {
            if (step == 0) recording.beginTrial()
            activity.glassBar.kick(500)
            val index = recording.trials.size
            for (n in step * 2..step * 2 + 1) {
                (pages.getChildAt(n) as TextView).text = activity.getString(
                    R.string.perf_trial, index, recording.plan.size, n + 1)
            }
        }
        val index = step * 2
        fun switchTo(n: Int) {
            val start = Performance.mark()
            pages.displayedChild = n
            pages.doOnPreDraw { Performance.end(PerfEvent.SWITCH, start) }
            handler.postDelayed({ capturePreview(tabs[n], pages.getChildAt(n)) }, 180)
        }
        switchTo(index)
        handler.postDelayed({ switchTo(index + 1) }, 250)
        handler.postDelayed({
            dialog = if (step % 2 == 0) activity.showMenu(Tab(-1, false))
                else activity.showTabs(tabs, tabs[index + 1])
            handler.postDelayed({
                dialog?.dismiss()
                handler.postDelayed({ cycle(step + 1) }, 750)
            }, 1100)
        }, 500)
    }

    private fun finish(result: String) {
        if (activity.autoRun !== this) return
        activity.autoRun = null
        handler.removeCallbacksAndMessages(null)
        dialog?.dismiss()
        activity.root.removeView(pages)
        Performance.stop(result)
        if (!activity.isFinishing && !activity.isDestroyed)
            toast(activity, "Запись остановлена. Экспорт в настройках диагностики")
    }
}
