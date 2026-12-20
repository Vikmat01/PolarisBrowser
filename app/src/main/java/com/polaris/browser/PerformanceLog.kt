package com.polaris.browser

internal enum class PerfEvent {
    BROWSER, MENU, TABS, SHEET, MENU_FIRST_DRAW, TABS_FIRST_DRAW, THUMBNAIL,
    BAR_COPY, SHEET_COPY, MAIN_DELAY, HEAP_KIB, SWITCH, GRID, COPY_FAILED, PAGE_START, TAB_SELECT, TAB_NEW, OPEN_MENU, OPEN_TABS
}

// One bounded allocation per recording. No page data or per-frame objects.
internal class PerformanceLog(capacity: Int = 50000) {
    companion object { const val WIDTH = 15 }
    val data = IntArray(capacity * WIDTH)
    var size = 0
        private set
    var discarded = 0
        private set
    var frames = 0
        private set
    var late = 0
        private set
    var lost = 0L
        private set
    var worstUs = 0
        private set

    fun add(ms: Int, event: PerfEvent, value: Int, quality: Int, budgetUs: Int = 0,
            hz: Int = 0, dropped: Int = 0, layoutNs: Long = -1, drawNs: Long = -1, gpuNs: Long = -1,
            inputNs: Long = -1, syncNs: Long = -1, commandNs: Long = -1,
            swapNs: Long = -1, delayNs: Long = -1) {
        if (ms < 0 || value < 0) return
        if (budgetUs > 0) {
            frames++
            if (value > budgetUs) late++
            worstUs = maxOf(worstUs, value)
            lost += dropped
        }
        if (size == data.size) { discarded++; return }
        data[size++] = ms
        data[size++] = event.ordinal
        data[size++] = value
        data[size++] = quality
        data[size++] = budgetUs
        data[size++] = hz
        data[size++] = dropped
        data[size++] = micros(layoutNs)
        data[size++] = micros(drawNs)
        data[size++] = micros(gpuNs)
        data[size++] = micros(inputNs)
        data[size++] = micros(syncNs)
        data[size++] = micros(commandNs)
        data[size++] = micros(swapNs)
        data[size++] = micros(delayNs)
    }

    private fun micros(ns: Long): Int {
        return if (ns < 0) -1 else (ns / 1000).toInt()
    }
}
