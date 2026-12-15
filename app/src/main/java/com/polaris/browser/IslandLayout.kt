package com.polaris.browser

/** Leave symmetrical space for the larger (two-button) island and a 12dp gap. */
internal fun islandAddressWidth(width: Int, density: Float): Int =
    (width * 0.36f).coerceIn(180 * density, 400 * density)
        .coerceAtMost(width - 192 * density).toInt().coerceAtLeast(0)
