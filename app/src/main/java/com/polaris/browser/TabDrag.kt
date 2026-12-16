package com.polaris.browser

import android.content.Context
import android.graphics.Canvas
import android.graphics.Point
import android.view.DragEvent
import android.view.View
import android.widget.ScrollView
import android.view.ViewGroup
import androidx.core.view.descendants
import androidx.core.view.doOnPreDraw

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
        val source = event.localState as? Tab ?: return super.dispatchDragEvent(event)
        if (event.action == DragEvent.ACTION_DRAG_STARTED) {
            // With no eligible drop targets the framework need not send DRAG_ENDED.
            if (!super.dispatchDragEvent(event)) return false
            findViewWithTag<View>(source)?.let { card ->
                card.animate().cancel()
                card.translationX = 0f
                card.translationY = 0f
                card.translationZ = 0f
                card.animate().setStartDelay(0).alpha(.22f).scaleX(.94f).scaleY(.94f)
                    .setDuration(140).setInterpolator(EASE_OUT).start()
            }
            return true
        }
        if (event.action == DragEvent.ACTION_DRAG_ENDED && !event.result) {
            // Android returns the drag shadow itself on cancellation.
            findViewWithTag<View>(source)?.let { card ->
                card.animate().alpha(1f).scaleX(1f).scaleY(1f)
                    .setDuration(230).setInterpolator(EASE_OUT).start()
            }
        }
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

// Window coordinates survive changes of row, section and scroll offset.
internal data class TabPosition(val x: Float, val y: Float) {
    fun offsetTo(destination: TabPosition) = TabPosition(x - destination.x, y - destination.y)
    fun centered(width: Int, height: Int) = TabPosition(x - width / 2f, y - height / 2f)
}

private fun View.windowPosition(): TabPosition {
    val xy = IntArray(2)
    getLocationInWindow(xy)
    return TabPosition(xy[0].toFloat(), xy[1].toFloat())
}

private fun ViewGroup.tabItems() = descendants.filter {
    (it.tag is Tab || it.tag is TabSection) && it.isShown
}

private val CLOSE_REFLOW = android.view.animation.PathInterpolator(.32f, 0f, .22f, 1f)

internal class TabReflow(grid: ViewGroup, private val source: Tab? = null, target: View = grid, x: Float = 0f, y: Float = 0f) {
    private val before = grid.tabItems().associate { it.tag to it.windowPosition() }
    private val drop = if (source == null) null else target.windowPosition().let { TabPosition(it.x + x, it.y + y) }

    fun play(grid: ViewGroup) {
        grid.doOnPreDraw {
            for (item in grid.tabItems()) {
                val dragged = source != null && item.tag === source
                val start = if (dragged && drop != null) drop.centered(item.width, item.height)
                    else before[item.tag] ?: continue
                val offset = start.offsetTo(item.windowPosition())
                if (!dragged && offset.x == 0f && offset.y == 0f) continue
                item.translationX = offset.x
                item.translationY = offset.y
                if (dragged) {
                    item.scaleX = .5f
                    item.scaleY = .5f
                    item.translationZ = item.dp(8).toFloat()
                }
                item.animate().translationX(0f).translationY(0f).translationZ(0f)
                    .scaleX(1f).scaleY(1f).setDuration(if (dragged) 330 else 290)
                    .setInterpolator(if (source == null) CLOSE_REFLOW else EASE_OUT).start()
            }
        }
    }
}
