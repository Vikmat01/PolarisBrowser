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

    fun cancel(reason: String = "user_cancelled") = finish(reason)

    private val progress = android.widget.ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
        isIndeterminate = false
        progressTintList = android.content.res.ColorStateList.valueOf(Palette.cur.accent)
    }

    private val handler = Handler(Looper.getMainLooper())
    private val pages = ViewFlipper(activity)
    private val tabs = MutableList(12) { n ->
        Tab(-100L - n, false).apply { title = "Тест ${n + 1}"; url = "https://example.invalid/$n" }
    }
    private var dialog: GlassSheet? = null

    private fun begin() {
        // The view owns the wake request. Removing it preserves any existing video flag.
        pages.keepScreenOn = true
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
        activity.root.addView(progress, FrameLayout.LayoutParams(MATCH, activity.dp(8), Gravity.CENTER).apply {
            leftMargin = activity.dp(48)
            rightMargin = activity.dp(48)
            topMargin = activity.dp(64)
        })
        if (Performance.running?.suite == true) {
            (pages.currentView as TextView).text = "Подготовка · 5 с\nЗатем прогрев и автоматические замеры\n\nПосле сигнала пользуйтесь браузером 60 с\nНажмите для остановки"
            handler.postDelayed({ nextStage() }, Suite.PREP)
        } else handler.postDelayed({ cycle(0) }, TrialClock.SETTLE)
    }

    private fun nextStage() {
        val r = Performance.running ?: return finish("interrupted")
        if (!r.advance()) return finish("completed")
        tabs.forEach { it.thumb = null }
        if (r.trials.last().name == "baseline") Effects.onChange?.invoke()
        if (r.trials.last().name == "restore") {
            activity.root.removeView(progress)
            pages.removeAllViews()
            pages.addView(TextView(activity).apply {
                gravity = Gravity.CENTER
                setTextColor(Palette.cur.text)
                text = "Восстановление · 10 с\nПосле сигнала пользуйтесь браузером одну минуту"
            })
            Effects.onChange?.invoke()
            handler.postDelayed({ nextStage() }, Suite.REST)
        } else if (r.manual) {
            detach()
            Performance.manualStage(activity)
        } else handler.postDelayed({ cycle(0) }, TrialClock.SETTLE)
    }

    private fun cycle(step: Int) {
        if (Performance.running?.automatic != true || activity.isFinishing || activity.isDestroyed) {
            finish("interrupted"); return
        }
        val recording = Performance.running ?: return
        val name = recording.trials.last().name
        if (step == Suite.steps(name)) return nextStage()
        if (recording.comparing) {
            if (step == 0) recording.beginTrial()
            activity.glassBar.kick(500)
        }
        val trial = recording.trials.size - if (recording.suite) 1 else 0
        val total = recording.plan.size - if (recording.suite) 3 else 0
        val stage = when (recording.trials.last().name) {
            "warmup" -> "Прогрев"
            "baseline" -> "Исходный режим"
            "baselineRepeat" -> "Повтор исходного режима"
            "noBar" -> "Без захвата фона строки"
            "noPanels" -> "Без захвата фона панелей"
            "noGlassCopies" -> "Без обоих захватов"
            "noThumbnails" -> "Без миниатюр"
            else -> "Автотест"
        }
        progress.max = total * TrialClock.STEPS
        progress.progress = (trial - 1) * TrialClock.STEPS + step + 1
        val seconds = TrialClock.remainingSeconds(total, trial, step) +
            if (recording.suite) 70 - (if (name == "warmup") 5 else 0) else 0
        for (n in step * 2..step * 2 + 1) {
            (pages.getChildAt(n) as TextView).text = activity.getString(
                R.string.perf_trial, trial, total, stage, seconds, n + 1)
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
                handler.postDelayed({ cycle(step + 1) }, TrialClock.CLOSE)
            }, TrialClock.OPEN)
        }, TrialClock.SWITCH)
    }

    private fun detach() {
        activity.autoRun = null
        handler.removeCallbacksAndMessages(null)
        dialog?.dismiss()
        pages.keepScreenOn = false
        activity.root.removeView(progress)
        activity.root.removeView(pages)
    }

    private fun finish(result: String) {
        if (activity.autoRun !== this) return
        detach()
        Performance.stop(result)
        if (result != "completed") Performance.savePartial(activity)
        if (!activity.isFinishing && !activity.isDestroyed)
            toast(activity, "Запись остановлена. Экспорт в настройках диагностики")
    }
}
