package com.polaris.browser

import kotlin.math.abs

/** Reserve only a deliberate downward pull, away from system edges and side gestures. */
internal class VideoToolsGesture(private val slop: Float, private val distance: Float) {
    private var active = false
    private var x0 = 0f
    private var y0 = 0f

    fun start(x: Float, y: Float, width: Int, height: Int) {
        x0 = x
        y0 = y
        active = width > 0 && height > 0 &&
            x in width * 0.3f..width * 0.7f && y in height * 0.1f..height / 3f
    }

    fun cancel() { active = false }

    fun move(x: Float, y: Float): Boolean {
        if (!active) return false
        val dx = abs(x - x0)
        val dy = y - y0
        if (maxOf(dx, abs(dy)) <= slop) return false
        if (dy < 1.6f * dx) cancel()
        if (!active || dy < distance) return false
        cancel()
        return true
    }
}
