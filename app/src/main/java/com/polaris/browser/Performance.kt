package com.polaris.browser

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.JsonWriter
import android.view.View
import androidx.core.view.doOnPreDraw
import java.io.OutputStream
import kotlin.math.roundToInt

internal class Recording(val version: String, val mode: String, val automatic: Boolean,
                         val plan: List<Pair<String, Experiment>>) {
    val trials = mutableListOf(Trial(plan.first().first, plan.first().second, 0, 0))
    val config get() = trials.last().config
    val comparing get() = plan.size > 1

    // Keep the 600 ms transition between configurations out of phase summaries.
    fun beginTrial() {
        val current = trials.last()
        trials[trials.lastIndex] = current.copy(firstRow = log.size / PerformanceLog.WIDTH, startMs = elapsed())
    }

    fun advance(): Boolean {
        trials.last().endRow = log.size / PerformanceLog.WIDTH
        val (name, options) = plan.getOrNull(trials.size) ?: return false
        trials.add(Trial(name, options, log.size / PerformanceLog.WIDTH, elapsed()))
        return true
    }

    val suite = plan.first().first == "prepare"
    val manual get() = suite && trials.last().name == "manual"
    var monitor: SuiteMonitor? = null
    var duplicates = 0
    val log = PerformanceLog(if (suite) 100000 else 50000)
    val startNs = System.nanoTime()
    val start = SystemClock.uptimeMillis()
    var duration = 0L
    var result = "running"
    fun elapsed() = (SystemClock.uptimeMillis() - start).toInt()

    fun write(out: OutputStream) {
        JsonWriter(out.bufferedWriter()).use { j ->
            j.beginObject()
            j.name("schema").value(4L)
            j.name("version").value(version)
            j.name("model").value(Build.MODEL)
            j.name("androidSdk").value(Build.VERSION.SDK_INT.toLong())
            j.name("effects").value(mode)
            j.name("scenario").value(if (suite) "suite12-v1" else if (comparing) "compare12-v1" else if (automatic) "local12-v1" else "manual")
            monitor?.write(j)
            j.name("duplicateReports").value(duplicates.toLong())
            j.name("trials").beginArray()
            trials.forEach { trial ->
                val until = trial.endRow ?: (log.size / PerformanceLog.WIDTH)
                var frames = 0L
                var late = 0L
                val totals = LongArray(4)
                val misses = LongArray(4)
                val stalls = LongArray(3)
                for (row in trial.firstRow until until) {
                    val offset = row * PerformanceLog.WIDTH
                    val budget = log.data[offset + 4]
                    val event = log.data[offset + 1]
                    val us = log.data[offset + 2]
                    if (event == PerfEvent.MAIN_DELAY.ordinal) {
                        if (us >= 100000) stalls[0]++
                        if (us >= 250000) stalls[1]++
                        if (us >= 500000) stalls[2]++
                    }
                    if (budget <= 0) continue
                    if (event in totals.indices) {
                        totals[event]++
                        if (us > budget) misses[event]++
                    }
                    frames++
                    if (log.data[offset + 2] > budget) late++
                }
                j.beginObject()
                j.name("name").value(trial.name)
                j.name("firstRow").value(trial.firstRow.toLong())
                j.name("endRowExclusive").value(until.toLong())
                j.name("startMs").value(trial.startMs.toLong())
                j.name("frames").value(frames)
                j.name("overBudget").value(late)
                j.name("mainDelayAtLeastMs").beginObject()
                listOf("100","250","500").forEachIndexed { i, key -> j.name(key).value(stalls[i]) }
                j.endObject().name("components").beginObject()
                totals.indices.forEach { i ->
                    j.name(PerfEvent.entries[i].name).beginObject().name("frames").value(totals[i])
                        .name("overBudget").value(misses[i]).endObject()
                }
                j.endObject()
                val busiest = totals.indices.filter { totals[it] >= 30 && misses[it] > 0 }
                    .maxByOrNull { misses[it].toDouble() / totals[it] }
                if (busiest != null) j.name("highestLateRateMin30Frames").value(PerfEvent.entries[busiest].name)
                j.name("noBar").value(trial.config.noBar)
                j.name("noPanels").value(trial.config.noPanels)
                j.name("noThumbs").value(trial.config.noThumbs)
                j.name("noHome").value(trial.config.noHome)
                j.name("qualityLock").value(trial.config.lock?.key ?: "none")
                j.endObject()
            }
            j.endArray()
            j.name("result").value(result)
            j.name("durationMs").value(duration)
            j.name("frames").value(log.frames.toLong())
            j.name("overBudget").value(log.late.toLong())
            j.name("worstFrameUs").value(log.worstUs.toLong())
            j.name("lostFrameReports").value(log.lost)
            j.name("discardedRows").value(log.discarded.toLong())
            j.name("events").beginArray()
            PerfEvent.entries.forEach { j.value(it.name) }
            j.endArray().name("levels").beginArray()
            Quality.entries.forEach { j.value(it.key) }
            j.endArray().name("columns").beginArray()
            listOf("elapsedMs","eventIndex","durationUsOrHeapKiB","levelIndex","budgetUs","displayHz","lostReports","layoutUs","drawUs","gpuUs","inputUs","syncUs","commandUs","swapBuffersUs","unknownDelayUs").forEach { j.value(it) }
            j.endArray().name("samples").beginArray()
            for (i in 0 until log.size step PerformanceLog.WIDTH) {
                j.beginArray()
                for (n in i until i + PerformanceLog.WIDTH) j.value(log.data[n].toLong())
                j.endArray()
            }
            j.endArray().endObject()
        }
    }
}

internal object Performance {
    const val EXPORT = 2381
    private val handler by lazy { Handler(Looper.getMainLooper()) }
    var running: Recording? = null
        private set
    var finished: Recording? = null
        private set
    private var next = 0L
    private val heartbeat = object : Runnable {
        override fun run() {
            val r = running ?: return
            val monitor = r.monitor ?: return
            val now = SystemClock.uptimeMillis()
            val delay = (now - monitor.heartbeat - 50).coerceIn(0, 1000000)
            monitor.heartbeat = now
            r.log.add(r.elapsed(), PerfEvent.MAIN_DELAY, (delay * 1000).toInt(), Effects.level.ordinal)
            handler.postDelayed(this, 50)
        }
    }
    private val tick = object : Runnable {
        override fun run() {
            val r = running ?: return
            val now = SystemClock.uptimeMillis()
            val level = Effects.level.ordinal
            if (!r.suite) r.log.add(r.elapsed(), PerfEvent.MAIN_DELAY, ((now-next).coerceIn(0, 1000000)*1000).toInt(), level)
            val vm = Runtime.getRuntime()
            r.log.add(r.elapsed(), PerfEvent.HEAP_KIB, ((vm.totalMemory()-vm.freeMemory())/1024).toInt(), level)
            if (r.elapsed() >= 300000) { stop("timeout"); return }
            next = now + 250
            handler.postAtTime(this, next)
        }
    }

    private val storage by lazy { java.util.concurrent.Executors.newSingleThreadExecutor() }
    private fun partial(a: Activity) = java.io.File(a.noBackupFilesDir, "interrupted-performance.json")

    fun savePartial(a: Activity) {
        val report = finished ?: return
        val file = partial(a)
        storage.execute {
            val temp = java.io.File(file.parentFile, file.name + ".tmp")
            runCatching {
                temp.outputStream().use { report.write(it) }
                check(temp.renameTo(file))
            }.onFailure { temp.delete() }
        }
    }

    fun available(a: Activity) = UpdateVersion.parse(Updater.current(a))?.preview != null
    val config get() = running?.config
    fun start(a: Activity, auto: Boolean, options: Experiment, compare: Boolean = false, suite: Boolean = false) {
        if (running != null || !available(a)) return
        val mode = Prefs(a).effects
        val plan = if (suite) Suite.plan(Effects.level) else if (compare) Experiment.comparison(Effects.level) else listOf("single" to options)
        val file = partial(a)
        storage.execute { file.delete() }
        finished = null
        running = Recording(Updater.current(a), Quality.choices.firstOrNull { it.first == mode }?.first ?: "auto", auto, plan)
        if (suite) {
            val r = requireNotNull(running)
            r.monitor = SuiteMonitor(a.getSystemService(android.os.PowerManager::class.java), r.start)
            heartbeat.run()
        }
        next = SystemClock.uptimeMillis()
        tick.run()
    }

    fun stop(reason: String = "stopped") {
        val r = running ?: return
        handler.removeCallbacks(tick)
        handler.removeCallbacks(heartbeat)
        manualEnd?.let { handler.removeCallbacks(it) }
        manualEnd = null
        r.monitor?.close()
        r.duration = r.elapsed().toLong()
        r.result = reason
        running = null
        finished = r
        Effects.onChange?.invoke()
    }

    private var manualEnd: Runnable? = null

    fun action(event: PerfEvent) {
        val r = running ?: return
        r.log.add(r.elapsed(), event, 0, Effects.level.ordinal)
    }

    fun pauseManual(a: Activity) {
        if (running?.manual == true) {
            stop("activity_paused")
            savePartial(a)
        }
    }

    fun manualStage(a: MainActivity) {
        val r = running ?: return
        if (!r.manual) return
        a.root.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        android.widget.Toast.makeText(a, tr(R.string.ui_browse_as_usual_for_one_minute_stay), android.widget.Toast.LENGTH_LONG).show()
        val end = Runnable {
            if (running !== r) return@Runnable
            stop("completed")
            savePartial(a)
            if (!a.isFinishing && !a.isDestroyed) {
                val sheet = GlassSheet(a).title(tr(R.string.ui_diagnostics_complete))
                sheet.row(Ic.SHARE, tr(R.string.ui_share_report), tr(R.string.ui_one_json_file_no_page_urls)) {
                    sheet.dismiss()
                    share(a, r)
                }
                sheet.row(Ic.CLOSE, tr(R.string.ui_close), tr(R.string.ui_report_available_in_diagnostics_settings)) { sheet.dismiss() }
                sheet.showScrollable()
            }
        }
        manualEnd = end
        handler.postDelayed(end, Suite.MANUAL)
    }

    private fun share(a: Activity, r: Recording) {
        toast(a, tr(R.string.ui_preparing_report))
        storage.execute {
            val intent = runCatching {
                val dir = java.io.File(a.cacheDir, "performance-reports")
                dir.mkdirs()
                dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86400000L }?.forEach { it.delete() }
                val file = java.io.File(dir, "Polaris-suite-${System.currentTimeMillis()}.json")
                file.outputStream().use { r.write(it) }
                val uri = androidx.core.content.FileProvider.getUriForFile(a, a.packageName + ".diagnostics", file)
                Intent(Intent.ACTION_SEND).setType("application/json").putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }.getOrNull()
            handler.post {
                if (!a.isDestroyed && !a.isFinishing) runCatching {
                    a.startActivity(Intent.createChooser(requireNotNull(intent), tr(R.string.ui_share_report)))
                }.onFailure { toast(a, tr(R.string.ui_could_not_share_save_the_json_in)) }
            }
        }
    }

    fun mark() = if (running == null) 0L else System.nanoTime()
    fun end(event: PerfEvent, mark: Long) {
        val r = running ?: return
        if (mark == 0L || mark < r.startNs) return
        r.log.add(r.elapsed(), event, ((System.nanoTime() - mark).coerceAtLeast(0) / 1000).toInt(), Effects.level.ordinal)
    }

    fun frame(event: PerfEvent, total: Long, budget: Long, hz: Float, lost: Int,
              layoutNs: Long, drawNs: Long, gpuNs: Long, inputNs: Long, syncNs: Long,
              commandNs: Long, swapNs: Long, delayNs: Long) {
        val r = running ?: return
        if (total <= 0 || budget <= 0) return
        r.log.add(r.elapsed(), event, (total/1000).toInt(), Effects.level.ordinal,
            (budget/1000).toInt(), hz.roundToInt(), lost, layoutNs, drawNs, gpuNs, inputNs, syncNs, commandNs, swapNs, delayNs)
    }

    fun panel(sheet: GlassSheet, event: PerfEvent, started: Long, test: Boolean) {
        action(if (event == PerfEvent.TABS) PerfEvent.OPEN_TABS else PerfEvent.OPEN_MENU)
        sheet.metricEvent = event
        if (test) {
            sheet.content.keepScreenOn = true
            sheet.content.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            sheet.content.descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
            sheet.blockTestInput = true
            sheet.setOnCancelListener { (sheet.act as? MainActivity)?.autoRun?.cancel() }
        }
        sheet.show()
        if (started != 0L) sheet.content.doOnPreDraw {
            end(if (event == PerfEvent.TABS) PerfEvent.TABS_FIRST_DRAW else PerfEvent.MENU_FIRST_DRAW, started)
        }
    }

    fun menu(a: SettingsActivity, advanced: Boolean = false) {
        if (!available(a)) return
        val sheet = GlassSheet(a).title(tr(R.string.ui_performance_diagnostics))
        val r = running
        val saved = finished
        sheet.content.addView(label(a, tr(R.string.ui_local_only_up_to_5_minutes_no), 14f, Palette.cur.dim).apply { maxLines = 6 })
        if (r != null) {
            sheet.row(Ic.CLOSE, tr(R.string.ui_stop), tr(R.string.ui_frames_recorded, r.log.frames)) {
                stop()
                sheet.dismiss()
                menu(a)
            }
        } else {
            if (saved != null || partial(a).isFile) {
                val kind = when {
                    saved == null -> "interrupted"
                    saved.suite -> "suite"
                    saved.comparing -> "compare"
                    saved.automatic -> "auto"
                    else -> "manual"
                }
                val status = when (saved?.result) {
                    null -> tr(R.string.ui_saved_report)
                    "activity_paused" -> tr(R.string.ui_app_paused)
                    "screen_off" -> tr(R.string.ui_screen_off)
                    "user_cancelled", "back" -> tr(R.string.ui_stopped_by_user)
                    "timeout" -> tr(R.string.ui_recording_timed_out)
                    "interrupted" -> tr(R.string.ui_test_interrupted)
                    else -> tr(R.string.ui_frames_late, saved.log.frames, saved.log.late)
                }
                sheet.row(Ic.DOWNLOAD, tr(R.string.ui_export_report), status) {
                    val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("application/json").putExtra(Intent.EXTRA_TITLE, "Polaris-$kind-${System.currentTimeMillis()}.json")
                    try { a.startActivityForResult(intent, EXPORT) } catch (_: Exception) { toast(a,tr(R.string.ui_could_not_open_file_picker)) }
                }
            }
            if (saved?.suite == true) {
                sheet.row(Ic.SHARE, tr(R.string.ui_share_report)) { share(a, saved) }
            }
            if (!advanced) {
                sheet.row(Ic.PLAY, tr(R.string.ui_start_full_test), tr(R.string.ui_3_min_10_s_one_json_file)) {
                    start(a, true, Experiment(), suite = true)
                    sheet.dismiss()
                    a.finish()
                }
                sheet.content.addView(label(a, tr(R.string.ui_wait_for_the_signal_then_browse_for), 14f, Palette.cur.dim).apply { maxLines = 10 })
                sheet.row(Ic.TUNE, tr(R.string.ui_advanced_diagnostics), tr(R.string.ui_run_individual_test)) {
                    sheet.dismiss()
                    menu(a, advanced = true)
                }
                sheet.showScrollable()
                return
            }
            sheet.row(Ic.TUNE, tr(R.string.ui_comparison_test), tr(R.string.ui_6_runs_90_s_fixed_quality)) {
                start(a, true, Experiment(), compare = true)
                sheet.dismiss()
                a.finish()
            }
            var options = Experiment()
            sheet.row(Ic.PLAY, tr(R.string.ui_start_recording), tr(R.string.ui_return_here_to_stop)) {
                start(a, false, options); sheet.dismiss(); a.finish()
            }
            sheet.row(Ic.HISTORY, tr(R.string.ui_automatic_test_183), tr(R.string.ui_12_local_tabs_about_15_seconds)) {
                start(a, true, options); sheet.dismiss(); a.finish()
            }
            sheet.content.addView(label(a, tr(R.string.ui_manual_recording_and_single_automatic_test_only), 14f, Palette.cur.dim).apply { maxLines = 3 })
            fun toggle(title: String, change: (Boolean) -> Unit) {
                val sw = android.widget.Switch(a).apply {
                    tintSwitch(this)
                    setOnCheckedChangeListener { _, checked -> change(checked) }
                    isClickable = false
                    isFocusable = false
                }
                val row = sheet.row(null, title) { sw.toggle() }
                row.addView(sw)
            }
            toggle(tr(R.string.ui_no_address_bar_background)) { options = options.copy(noBar = it) }
            toggle(tr(R.string.ui_no_panel_backgrounds)) { options = options.copy(noPanels = it) }
            toggle(tr(R.string.ui_skip_thumbnails)) { options = options.copy(noThumbs = it) }
            toggle(tr(R.string.ui_no_home_animation)) { options = options.copy(noHome = it) }
            toggle(tr(R.string.ui_lock_quality)) { options = options.copy(lock = if (it) Effects.level else null) }
        }
        sheet.showScrollable()
    }

    fun export(a: Activity, uri: android.net.Uri) {
        val r = finished
        val file = partial(a)
        if (uri.scheme != "content" || !available(a) || (r == null && !file.isFile)) return
        val app = a.applicationContext
        storage.execute {
            val ok = runCatching {
                requireNotNull(app.contentResolver.openOutputStream(uri,"wt")).use { out ->
                    if (r != null) r.write(out) else file.inputStream().use { it.copyTo(out) }
                }
            }.isSuccess
            handler.post { toast(app, if (ok) tr(R.string.ui_report_saved) else tr(R.string.ui_could_not_write_file)) }
        }
    }
}
