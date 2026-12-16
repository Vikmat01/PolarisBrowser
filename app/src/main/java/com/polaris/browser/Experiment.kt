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
