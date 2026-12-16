package com.polaris.browser

import android.content.Context
import android.graphics.Canvas
import android.graphics.Point
import android.view.DragEvent
import android.view.View
import android.widget.ScrollView

internal class TabShadow(private val card: View) : View.DragShadowBuilder(card) {
    override fun onProvideShadowMetrics(size: Point, touch: Point) {
        size.set(card.width / 2, card.height / 2)
        touch.set(size.x / 2, size.y / 2)
    }

    override fun onDrawShadow(canvas: Canvas) {
        canvas.scale(.5f, .5f)
        card.draw(canvas)
    }
}

internal class TabScroll(context: Context) : ScrollView(context) {
    private var direction = 0
    private val advance = object : Runnable {
        override fun run() {
            if (direction == 0 || !isAttachedToWindow || !canScrollVertically(direction)) return
            scrollBy(0, direction * dp(5))
            postOnAnimation(this)
        }
    }

    override fun dispatchDragEvent(event: DragEvent): Boolean {
        if (event.localState !is Tab) return super.dispatchDragEvent(event)
        when (event.action) {
            DragEvent.ACTION_DRAG_LOCATION -> {
                val edge = minOf(dp(32), height / 5)
                val next = when {
                    event.y < edge -> -1
                    event.y > height - edge -> 1
                    else -> 0
                }
                if (direction != next) {
                    direction = next
                    removeCallbacks(advance)
                    if (next != 0) postOnAnimation(advance)
                }
            }
            DragEvent.ACTION_DRAG_EXITED, DragEvent.ACTION_DROP, DragEvent.ACTION_DRAG_ENDED -> {
                direction = 0
                removeCallbacks(advance)
            }
        }
        return super.dispatchDragEvent(event)
    }
}
