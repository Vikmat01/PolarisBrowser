package com.polaris.browser

import android.app.Activity
import android.app.ActivityManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.FrameMetrics
import android.view.Window

// Main-thread only. No URLs, device identifiers or frame history leave the process.
internal object Effects {
    private var policy: EffectPolicy? = null
    val level get() = Performance.config?.lock ?: policy?.level ?: Quality.BALANCED
    val copyFps get() = Performance.config?.lock?.fps ?: policy?.copyFps ?: level.fps
    private var selection = ""
    var onChange: (() -> Unit)? = null

    fun configure(activity: Activity, key: String) {
        if (policy == null) {
            val manager = activity.getSystemService(ActivityManager::class.java)
            val memory = ActivityManager.MemoryInfo().also { manager.getMemoryInfo(it) }
            val low = manager.isLowRamDevice || memory.totalMem < 4_000_000_000L
            val fast = Build.VERSION.SDK_INT >= 31 && Build.VERSION.MEDIA_PERFORMANCE_CLASS >= 33
            val initial = when {
                low -> Quality.ECO
                fast && Lens.supported -> Quality.HIGH
                else -> Quality.BALANCED
            }
            policy = EffectPolicy(initial, if (low || !Lens.supported) Quality.BALANCED else Quality.HIGH)
        }
        if (selection != key) {
            selection = key
            policy?.select(key)
        }
    }

    fun observe(window: Window, event: PerfEvent = PerfEvent.BROWSER): () -> Unit {
        val handler = Handler(Looper.getMainLooper())
        var active = true
        val identity = FrameIdentity()
        val listener = Window.OnFrameMetricsAvailableListener { w, metrics, lost ->
            val p = policy ?: return@OnFrameMetricsAvailableListener
            if (!active || (!p.adaptive && Performance.running == null)) return@OnFrameMetricsAvailableListener
            if (identity.repeated(metrics.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP), metrics.getMetric(FrameMetrics.TOTAL_DURATION))) {
                Performance.running?.let { it.duplicates++ }
                return@OnFrameMetricsAvailableListener
            }
            val deadline = if (Build.VERSION.SDK_INT >= 31) metrics.getMetric(FrameMetrics.DEADLINE) else 0L
            val budget = if (deadline > 0) deadline else
                (1e9 / (w.decorView.display?.refreshRate ?: 60f).coerceIn(30f, 240f)).toLong()
            if (Performance.running != null) {
                Performance.frame(event, metrics.getMetric(FrameMetrics.TOTAL_DURATION), budget,
                    w.decorView.display?.refreshRate ?: 60f, lost,
                    metrics.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION),
                    metrics.getMetric(FrameMetrics.DRAW_DURATION),
                    if (Build.VERSION.SDK_INT >= 31) metrics.getMetric(FrameMetrics.GPU_DURATION) else -1L,
                    metrics.getMetric(FrameMetrics.INPUT_HANDLING_DURATION),
                    metrics.getMetric(FrameMetrics.SYNC_DURATION),
                    metrics.getMetric(FrameMetrics.COMMAND_ISSUE_DURATION),
                    metrics.getMetric(FrameMetrics.SWAP_BUFFERS_DURATION),
                    metrics.getMetric(FrameMetrics.UNKNOWN_DELAY_DURATION))
            }
            if (Performance.config?.lock != null || !p.adaptive || metrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1L) return@OnFrameMetricsAvailableListener
            val old = p.level
            p.frame(metrics.getMetric(FrameMetrics.TOTAL_DURATION), budget)
            if (old != p.level) onChange?.invoke()
        }
        // Dialog.onStart can precede attachment. A vendor without frame metrics
        // should keep the device default and still allow manual selection.
        var registered = false
        val decor = window.decorView
        val register = Runnable {
            if (active && decor.isAttachedToWindow) {
                registered = runCatching {
                    window.addOnFrameMetricsAvailableListener(listener, handler)
                }.isSuccess
            }
        }
        decor.post(register)
        return {
            active = false
            decor.removeCallbacks(register)
            if (registered) runCatching { window.removeOnFrameMetricsAvailableListener(listener) }
            Unit
        }
    }
}
