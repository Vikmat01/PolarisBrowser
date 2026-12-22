package com.polaris.browser

internal data class PageInsets(val left: Int, val right: Int, val bottom: Int) {
    companion object {
        // Some ROMs include the gesture handle in tappableElement. Only trust
        // that signal for a button-sized bar, with a device-local override.
        fun buttonArea(mode: String, bottom: Int, tappable: Int, minButtonHeight: Int) =
            when (mode) {
                "gestures" -> 0
                "buttons" -> bottom
                else -> if (bottom >= minButtonHeight && tappable > 0) bottom else 0
            }

        // The gesture indicator needs clearance for controls but can overlay the page.
        // The keyboard and navigation bar occupy overlapping screen space.
        fun resolve(left: Int, right: Int, bottom: Int, keyboard: Int,
                    handle: Int, fullscreen: Boolean, tappableBottom: Int): PageInsets {
            if (fullscreen) return PageInsets(0, 0, 0)
            val buttons = if (tappableBottom > 0) bottom else 0
            val reserveHandle = keyboard == 0 && (buttons > 0 || left > 0 || right > 0)
            return PageInsets(left, right, maxOf(buttons, keyboard) + if (reserveHandle) handle else 0)
        }
    }
}
