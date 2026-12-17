package com.polaris.browser

internal object SheetLayout {
    // Limit stagger to the first visible items even for very long lists.
    fun delay(index: Int) = 30L + index.coerceIn(0, 7) * 22L

    fun clipTop(height: Int, capsule: Int, fraction: Float) =
        ((height - capsule).coerceAtLeast(0) * (1f - fraction.coerceIn(0f, 1f))).toInt()

    fun columns(width: Int, gap: Int, minimum: Int) =
        if (width >= 2 * minimum + gap) 2 else 1

    fun shouldClose(released: Boolean, distance: Float, threshold: Int) =
        released && distance > threshold
}
