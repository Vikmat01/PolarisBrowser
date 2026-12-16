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

// Continue the system drag shadow into the header without copying the thumbnail.
internal fun View.absorbCard(card: View, x: Float, y: Float, done: () -> Unit) {
    val host = rootView as android.view.ViewGroup
    val origin = IntArray(2)
    val root = IntArray(2)
    getLocationInWindow(origin)
    host.getLocationInWindow(root)
    val ghost = object : View(context) {
        override fun onDraw(canvas: Canvas) = card.draw(canvas)
    }
    ghost.layout(0, 0, card.width, card.height)
    ghost.x = origin[0] - root[0] + x - card.width / 2f
    ghost.y = origin[1] - root[1] + y - card.height / 2f
    ghost.scaleX = .5f
    ghost.scaleY = .5f
    host.overlay.add(ghost)
    ghost.animate().scaleX(.1f).scaleY(.1f).alpha(0f).setDuration(185)
        .setInterpolator(EASE_OUT).withEndAction {
            host.overlay.remove(ghost)
            if (isAttachedToWindow) done()
        }.start()
}
