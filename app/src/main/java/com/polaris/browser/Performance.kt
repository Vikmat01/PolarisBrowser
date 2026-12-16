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
import kotlin.concurrent.thread
import kotlin.math.roundToInt

internal class Recording(val version: String, val mode: String, val automatic: Boolean) {
    val log = PerformanceLog()
    val startNs = System.nanoTime()
    val start = SystemClock.uptimeMillis()
    var duration = 0L
    var result = "running"
    fun elapsed() = (SystemClock.uptimeMillis() - start).toInt()

    fun write(out: OutputStream) {
        JsonWriter(out.bufferedWriter()).use { j ->
            j.beginObject()
            j.name("schema").value(2L)
            j.name("version").value(version)
            j.name("model").value(Build.MODEL)
            j.name("androidSdk").value(Build.VERSION.SDK_INT.toLong())
            j.name("effects").value(mode)
            j.name("scenario").value(if (automatic) "local12-v1" else "manual")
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
            listOf("elapsedMs","eventIndex","durationUsOrHeapKiB","levelIndex","budgetUs","displayHz","lostReports","layoutUs","drawUs","gpuUs").forEach { j.value(it) }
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
    private val tick = object : Runnable {
        override fun run() {
            val r = running ?: return
            val now = SystemClock.uptimeMillis()
            val level = Effects.level.ordinal
            r.log.add(r.elapsed(), PerfEvent.MAIN_DELAY, ((now-next).coerceIn(0, 1000000)*1000).toInt(), level)
            val vm = Runtime.getRuntime()
            r.log.add(r.elapsed(), PerfEvent.HEAP_KIB, ((vm.totalMemory()-vm.freeMemory())/1024).toInt(), level)
            if (r.elapsed() >= 300000) { stop("timeout"); return }
            next = now + 250
            handler.postAtTime(this, next)
        }
    }

    fun available(a: Activity) = UpdateVersion.parse(Updater.current(a))?.preview != null
    fun start(a: Activity, auto: Boolean) {
        if (running != null || !available(a)) return
        val mode = Prefs(a).effects
        finished = null
        running = Recording(Updater.current(a), Quality.choices.firstOrNull { it.first == mode }?.first ?: "auto", auto)
        next = SystemClock.uptimeMillis()
        tick.run()
    }

    fun stop(reason: String = "stopped") {
        val r = running ?: return
        handler.removeCallbacks(tick)
        r.duration = r.elapsed().toLong()
        r.result = reason
        running = null
        finished = r
    }

    fun mark() = if (running == null) 0L else System.nanoTime()
    fun end(event: PerfEvent, mark: Long) {
        val r = running ?: return
        if (mark == 0L || mark < r.startNs) return
        r.log.add(r.elapsed(), event, ((System.nanoTime() - mark).coerceAtLeast(0) / 1000).toInt(), Effects.level.ordinal)
    }

    fun frame(event: PerfEvent, total: Long, budget: Long, hz: Float, lost: Int,
              layoutNs: Long, drawNs: Long, gpuNs: Long) {
        val r = running ?: return
        if (total <= 0 || budget <= 0) return
        r.log.add(r.elapsed(), event, (total/1000).toInt(), Effects.level.ordinal,
            (budget/1000).toInt(), hz.roundToInt(), lost, layoutNs, drawNs, gpuNs)
    }

    fun panel(sheet: GlassSheet, event: PerfEvent, started: Long, test: Boolean) {
        sheet.metricEvent = event
        if (test) {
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

    fun menu(a: SettingsActivity) {
        if (!available(a)) return
        val sheet = GlassSheet(a).title("Диагностика производительности")
        val r = running
        val saved = finished
        sheet.content.addView(label(a, "Только локально · до 5 минут. Без адресов и содержимого страниц. Новая запись заменит предыдущую. Экспортируйте до выхода из приложения.", 14f, Palette.cur.dim).apply { maxLines = 6 })
        if (r != null) {
            sheet.row(Ic.CLOSE, "Остановить", "Записано кадров · ${r.log.frames}") {
                stop()
                sheet.dismiss()
                menu(a)
            }
        } else {
            if (saved != null) {
                val log = saved.log
                sheet.row(Ic.DOWNLOAD, "Экспортировать отчёт", "Кадров ${log.frames} · сверх бюджета ${log.late}") {
                    val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("application/json").putExtra(Intent.EXTRA_TITLE, "Polaris-${if (saved.automatic) "auto" else "manual"}-${System.currentTimeMillis()}.json")
                    try { a.startActivityForResult(intent, EXPORT) } catch (_: Exception) { toast(a,"Не удалось открыть выбор файла") }
                }
            }
            sheet.row(Ic.PLAY, "Начать запись", "Для остановки вернитесь сюда") {
                start(a,false); sheet.dismiss(); a.finish()
            }
            sheet.row(Ic.HISTORY, "Автоматический тест", "12 локальных вкладок · около 15 секунд") {
                start(a,true); sheet.dismiss(); a.finish()
            }
        }
        sheet.showScrollable()
    }

    fun export(a: Activity, uri: android.net.Uri) {
        val r = finished ?: return
        if (uri.scheme != "content") return
        val app = a.applicationContext
        thread {
            val ok = runCatching { requireNotNull(app.contentResolver.openOutputStream(uri,"wt")).use { r.write(it) } }.isSuccess
            handler.post { toast(app, if (ok) "Отчёт сохранён" else "Не удалось записать файл") }
        }
    }
}
