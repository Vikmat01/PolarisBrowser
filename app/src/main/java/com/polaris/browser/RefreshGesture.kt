package com.polaris.browser

import kotlin.math.abs

/** Once a gesture belongs to the page, keep it there until the next touch. */
internal class RefreshGesture(private val slop: Float, private val edge: Float) {
    private var startX = 0f
    private var startY = 0f
    private var eligible = false

    fun start(x: Float, y: Float, atTop: Boolean) {
        startX = x
        startY = y
        eligible = atTop && y in 0f..edge
    }

    fun cancel() { eligible = false }

    fun accept(x: Float, y: Float, pointers: Int): Boolean {
        if (pointers != 1) cancel()
        if (!eligible) return false
        val dx = abs(x - startX)
        val dy = y - startY
        if (maxOf(dx, abs(dy)) <= slop) return false
        if (dy < dx * 1.5f) cancel()
        return eligible && dy >= 2 * slop
    }
}
