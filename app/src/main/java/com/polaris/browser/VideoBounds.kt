package com.polaris.browser

import kotlin.math.roundToInt

internal data class VideoBounds(val left: Int, val top: Int, val right: Int, val bottom: Int)

// Exclude letterboxing from the source area of the Android PiP transition.
internal fun videoBounds(width: Int, height: Int, aspect: Float): VideoBounds? {
    if (width <= 0 || height <= 0 || !aspect.isFinite() || aspect <= 0f) return null
    val w = (height * aspect).roundToInt().coerceIn(1, width)
    val h = (width / aspect).roundToInt().coerceIn(1, height)
    val left = (width - w) / 2
    val top = (height - h) / 2
    return VideoBounds(left, top, left + w, top + h)
}
