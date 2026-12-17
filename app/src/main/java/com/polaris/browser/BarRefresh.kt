package com.polaris.browser

internal class BarRefresh {
    var resumed = false
    private var sheets = 0
    val enabled get() = resumed && sheets == 0

    fun sheetVisibility(visible: Boolean) {
        sheets = if (visible) sheets + 1 else (sheets - 1).coerceAtLeast(0)
    }
}

// Limit texture sampling independently from capsule gestures and shader animation.
internal class TexturePacing {
    private var slow = 0
    private var last = -1L
    private var dirty = true

    fun changed() { dirty = true }
    fun ready(nowNs: Long, limit: Int): Boolean {
        val fps = minOf(limit, if (slow >= 4) 30 else 60)
        if (!dirty || (last >= 0 && nowNs - last < 980_000_000L / fps)) return false
        last = nowNs
        dirty = false
        return true
    }

    fun copied(durationMs: Long, success: Boolean) {
        if (!success) dirty = true
        slow = (slow + if (durationMs >= 16) 2 else -1).coerceIn(0, 10)
    }
}

// Main-thread gate for the browser window. A late PixelCopy or frame callback
// must never restore the page underneath a previous tab.
internal class TabFrames {
    var generation = 0L
        private set
    var ready = true
        private set

    fun switch(): Long {
        ready = false
        return ++generation
    }

    fun drawn(token: Long): Boolean {
        if (token != generation || ready) return false
        ready = true
        return true
    }

    fun accepts(token: Long) = ready && generation == token
}
