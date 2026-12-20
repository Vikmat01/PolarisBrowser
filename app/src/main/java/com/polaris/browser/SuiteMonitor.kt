package com.polaris.browser

import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.JsonWriter
import java.util.concurrent.CopyOnWriteArrayList

// Sample only stalled UI threads. Never collect arguments, URLs or exception messages.
internal class SuiteMonitor(private val power: PowerManager, private val start: Long) {
    private val main = Looper.getMainLooper().thread
    @Volatile var heartbeat = start
    @Volatile private var active = true
    private val stacks = CopyOnWriteArrayList<Pair<Long,List<String>>>()
    private val thermal = CopyOnWriteArrayList<Pair<Long,Int>>()
    private val worker = kotlin.concurrent.thread(isDaemon = true, name = "PolarisMonitor") {
        var sampled = -1L
        var checkAt = 0L
        while (active) {
            val now = SystemClock.uptimeMillis()
            val beat = heartbeat
            if (now - beat >= 160 && beat != sampled && stacks.size < 48) {
                sampled = beat
                val trace = runCatching { main.stackTrace.take(20).map { it.className + "." + it.methodName + ":" + it.lineNumber } }.getOrNull()
                if (active && heartbeat == beat && trace != null) stacks.add(now - start to trace)
            }
            if (now >= checkAt) {
                val status = runCatching { power.currentThermalStatus }.getOrDefault(-1)
                if (active) thermal.add(now - start to status)
                checkAt = now + 2000
            }
            try { Thread.sleep(50) } catch (_: InterruptedException) { break }
        }
    }
    fun close() { active = false; worker.interrupt() }

    fun write(j: JsonWriter) {
        j.name("thermalMsAndStatus").beginArray()
        thermal.forEach { (ms, status) -> j.beginArray().value(ms).value(status.toLong()).endArray() }
        j.endArray().name("mainThreadStalls").beginArray()
        stacks.forEach { (ms, trace) ->
            j.beginObject().name("elapsedMs").value(ms).name("stack").beginArray()
            trace.forEach { j.value(it) }
            j.endArray().endObject()
        }
        j.endArray()
    }
}
