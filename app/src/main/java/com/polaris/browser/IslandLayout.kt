package com.polaris.browser

/** Leave symmetrical space for the larger (two-button) island and a 12dp gap. */
internal fun islandAddressWidth(width: Int, density: Float): Int =
    (width * 0.36f).coerceIn(180 * density, 400 * density)
        .coerceAtMost(width - 192 * density).toInt().coerceAtLeast(0)

internal fun smoothStep(fraction: Float): Float {
    val x = fraction.coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

// Narrow screens need less travel to keep the controls clear of the address.
internal fun islandTravel(width: Int, address: Float, controls: Int, gap: Int): Float =
    minOf(width * 0.11f, ((width - address) / 2f - controls - gap).coerceAtLeast(0f))

// Round inward on both sides while the glass shrinks into the docked circle.
internal fun miniLabelInset(labelWidth: Int, glassWidth: Float): Int =
    ((labelWidth - glassWidth.toInt() + 1) / 2).coerceAtLeast(0)
