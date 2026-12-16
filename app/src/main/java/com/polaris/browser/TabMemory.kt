package com.polaris.browser

internal object TabMemory {
    const val IDLE_MS = 180_000L
    const val THUMB_BYTES = 6 * 1024 * 1024
    const val HISTORY_BYTES = 2 * 1024 * 1024

    fun previewBudget(lowRam: Boolean, background: Boolean) = when {
        background -> THUMB_BYTES / 3
        lowRam -> THUMB_BYTES / 2
        else -> THUMB_BYTES
    }

    fun eligible(idle: Long, active: Boolean, privateTab: Boolean, busy: Boolean, pressure: Boolean) =
        !active && !privateTab && !busy && idle >= (if (pressure) 30_000L else IDLE_MS)

    fun target(lowRam: Boolean, pressure: Boolean) = when {
        pressure -> 2
        lowRam -> 3
        else -> 6
    }

    fun restoreY(savedUrl: String?, current: String?, y: Int): Int =
        if (savedUrl != null && isWebUrl(savedUrl) && savedUrl == current) y.coerceAtLeast(0) else 0

    fun previewScale(w: Int, h: Int) = minOf(0.35f, 640f / maxOf(w, h, 1))
}
