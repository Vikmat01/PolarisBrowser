package com.polaris.browser

internal data class Experiment(
    val noBar: Boolean = false,
    val noPanels: Boolean = false,
    val noThumbs: Boolean = false,
    val noHome: Boolean = false,
    val lock: Quality? = null
) {
    companion object {
        // Use the same synthetic workspace and quality for every pass. Repeat
        // the control at the end so warm-up and thermal drift are visible.
        fun comparison(level: Quality): List<Pair<String, Experiment>> {
            val base = Experiment(noHome = true, lock = level)
            return listOf(
                "baseline" to base,
                "noBar" to base.copy(noBar = true),
                "noPanels" to base.copy(noPanels = true),
                "noGlassCopies" to base.copy(noBar = true, noPanels = true),
                "noThumbnails" to base.copy(noThumbs = true),
                "baselineRepeat" to base
            )
        }
    }
}

internal data class Trial(val name: String, val config: Experiment, val firstRow: Int, val startMs: Int, var endRow: Int? = null)

internal object TrialClock {
    const val SETTLE = 600L
    const val SWITCH = 500L
    const val OPEN = 1100L
    const val CLOSE = 750L
    const val STEPS = 6
    private const val STEP = SWITCH + OPEN + CLOSE
    fun remainingSeconds(total: Int, trial: Int, step: Int) =
        ((total - trial) * (SETTLE + STEPS * STEP) + (STEPS - step) * STEP + 999) / 1000
}

internal object Suite {
    const val PREP = 5000L
    const val REST = 10000L
    const val MANUAL = 60000L
    fun plan(level: Quality) = listOf("prepare" to Experiment(), "warmup" to Experiment(),
        "auto" to Experiment()) + Experiment.comparison(level) +
        listOf("restore" to Experiment(), "manual" to Experiment())
    fun steps(name: String) = if (name == "warmup") 4 else TrialClock.STEPS
}

// One instance per window. Equal durations alone do not identify a duplicate.
internal class FrameIdentity {
    private var last = 0L
    private var duration = 0L
    fun repeated(vsync: Long, total: Long): Boolean {
        if (vsync <= 0) return false
        if (last == vsync && duration == total) return true
        last = vsync
        duration = total
        return false
    }
}
