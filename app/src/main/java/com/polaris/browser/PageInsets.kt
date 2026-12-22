package com.polaris.browser

internal data class PageInsets(val left: Int, val right: Int, val bottom: Int) {
    companion object {
        // Use the visible navigation area even on devices reporting transparent buttons.
        // The keyboard and navigation bar occupy overlapping screen space.
        fun resolve(left: Int, right: Int, bottom: Int, keyboard: Int,
                    handle: Int, fullscreen: Boolean): PageInsets {
            if (fullscreen) return PageInsets(0, 0, 0)
            return PageInsets(left, right, maxOf(bottom, keyboard) + if (keyboard == 0) handle else 0)
        }
    }
}
