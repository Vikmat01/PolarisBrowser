package com.polaris.browser

import android.animation.ValueAnimator
import android.graphics.Color
import android.view.View
import androidx.core.graphics.get

internal object BarTone {
    fun adaptiveCapsule(glass: String) = glass == "clear"

    fun brightness(rgb: Int): Int =
        (54 * (rgb shr 16 and 255) + 183 * (rgb shr 8 and 255) + 19 * (rgb and 255)) shr 8

    // Keep the previous choice around the crossover while text scrolls past.
    fun dark(light: Int, previous: Boolean?) = light >= when (previous) {
        true -> 115
        false -> 147
        null -> 131
    }

    fun mixed(low: Int, high: Int, previous: Boolean) =
        high - low > (if (previous) 80 else 124)
}

internal class BarContrast(private val background: Backdrop) {
    private val zones = mutableListOf<Zone>()
    private val xy = IntArray(2)

    fun clear() {
        zones.forEach { it.animation?.cancel() }
        zones.clear()
    }

    fun bind(view: View, tint: Float, width: () -> Int = { view.width },
             reinforce: (Boolean, Boolean) -> Unit = { _, _ -> }, paint: (Int) -> Unit) {
        zones.add(Zone(view, tint, width, reinforce, paint))
    }

    fun resetPage() {
        for (zone in zones) {
            zone.animation?.cancel()
            zone.animation = null
            zone.dark = null
            zone.mixed = false
            zone.reinforce(false, false)
            zone.color = Color.WHITE
            zone.paint(Color.WHITE)
        }
    }

    fun restore() = zones.forEach { if (it.dark != null) it.paint(it.color) }

    fun sample() {
        if (zones.isEmpty() || background.disabled) return
        val image = background.smoothed ?: return
        val rect = background.rect
        if (rect.isEmpty) return
        for (zone in zones) {
            val view = zone.view
            if (!view.isShown || view.alpha == 0f || view.width == 0 || view.height == 0) continue
            view.getLocationOnScreen(xy)
            val cx = xy[0] + view.width / 2 - rect.left
            val cy = xy[1] + view.height / 2 - rect.top
            if (cx !in 0 until rect.width() || cy !in 0 until rect.height()) continue
            val span = zone.width().coerceIn(0, view.width)
            var low = 255
            var high = 0
            var total = 0
            for (j in -1..1) {
                val y = ((cy + j * view.height / 6) * image.height / rect.height()).coerceIn(0, image.height - 1)
                for (i in -2..2) {
                    val x = ((cx + i * span / 6) * image.width / rect.width()).coerceIn(0, image.width - 1)
                    val l = BarTone.brightness(image[x, y])
                    low = minOf(low, l)
                    high = maxOf(high, l)
                    total += l
                }
            }
            zone.update((total / 15f * (1f - zone.tint) + 28 * zone.tint).toInt(), low, high)
        }
    }

    private class Zone(val view: View, val tint: Float, val width: () -> Int,
                       val reinforce: (Boolean, Boolean) -> Unit, val paint: (Int) -> Unit) {
        var dark: Boolean? = null
        var mixed = false
        var color = Color.WHITE
        var animation: ValueAnimator? = null

        fun update(light: Int, low: Int, high: Int) {
            val next = BarTone.dark(light, dark)
            val busy = BarTone.mixed(low, high, mixed)
            if (next != dark || busy != mixed) reinforce(next, busy)
            mixed = busy
            if (next == dark) return
            val first = dark == null
            dark = next
            val target = if (next) 0xff191c24.toInt() else Color.WHITE
            animation?.cancel()
            if (first) {
                color = target
                paint(color)
                return
            }
            animation = ValueAnimator.ofArgb(color, target).apply {
                duration = 110
                addUpdateListener {
                    color = it.animatedValue as Int
                    paint(color)
                }
                start()
            }
        }
    }
}
