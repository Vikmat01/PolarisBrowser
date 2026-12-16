package com.polaris.browser

internal class BarRefresh {
    var resumed = false
    private var sheets = 0
    val enabled get() = resumed && sheets == 0

    fun sheetVisibility(visible: Boolean) {
        sheets = if (visible) sheets + 1 else (sheets - 1).coerceAtLeast(0)
    }
}
