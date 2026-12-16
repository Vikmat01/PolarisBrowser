package com.polaris.browser

internal enum class Quality(val key: String, val label: String, val fps: Int) {
    ECO("eco", "Экономичное", 30),
    BALANCED("balanced", "Сбалансированное", 60),
    HIGH("high", "Максимальное", 120);

    companion object {
        val choices = listOf("auto" to "Автоматически") + entries.reversed().map { it.key to it.label }
    }
}

internal class EffectPolicy(initial: Quality, private val ceiling: Quality) {
    private var automatic = minOf(initial, ceiling)
    private var manual: Quality? = null
    val level get() = manual ?: automatic
    val adaptive get() = manual == null
    private var total = 0
    private var late = 0
    private var smooth = 0
    private var pressure = 0
    // Back off texture copies immediately during bursts without changing UI animation speed.
    val copyFps get() = if (adaptive && pressure >= 6) minOf(level.fps, 15) else level.fps

    fun select(key: String) {
        pressure = 0
        manual = Quality.entries.find { it.key == key }
        total = 0
        late = 0
        smooth = 0
    }

    // Only rendered frames count. Ignore invalid samples and one-off startup stalls.
    fun frame(duration: Long, budget: Long) {
        if (!adaptive || duration <= 0 || budget <= 0) return
        if (duration > budget + budget / 5) {
            late++
            pressure = minOf(18, pressure + 3)
        } else pressure = maxOf(0, pressure - 1)
        if (++total < 48) return
        smooth = if (late <= 1) smooth + 1 else 0
        if (late >= 10) automatic = Quality.entries[maxOf(0, automatic.ordinal - 1)]
        if (smooth >= 6) {
            automatic = Quality.entries[minOf(ceiling.ordinal, automatic.ordinal + 1)]
            smooth = 0
        }
        total = 0
        late = 0
    }
}

internal fun isLocalHome(url: String?) = url?.substringBefore('#') == Tab.HOME
