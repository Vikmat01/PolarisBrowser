package com.polaris.browser

import android.animation.ValueAnimator
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.LinearLayout
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class StackPose(val scale: Float, val shift: Float, val tilt: Float)

internal fun stackPose(fold: Float, right: Boolean): StackPose {
    val f = fold.coerceIn(0f, 1f)
    val direction = if (right) -1f else 1f
    return StackPose(1f - .57f * f, direction * .4f * f, -direction * 5f * f)
}

// Keep rows at their natural size. Only the visible height of the group changes.
internal class TabStack(context: Context, closed: Boolean) : LinearLayout(context) {
    private var fold = if (closed) 1f else 0f
    private var motion: ValueAnimator? = null

    init {
        orientation = VERTICAL
        clipChildren = closed
        if (closed) visibility = GONE
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        if (fold > 0f) setMeasuredDimension(measuredWidth, (measuredHeight * (1f - fold)).roundToInt())
    }

    fun move(closed: Boolean, arrow: View?) {
        motion?.cancel()
        val end = if (closed) 1f else 0f
        visibility = VISIBLE
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        motion = ValueAnimator.ofFloat(fold, end).apply {
            duration = (390 * abs(end - fold)).toLong()
            interpolator = PathInterpolator(.25f, .78f, .23f, 1f)
            addUpdateListener {
                fold = it.animatedValue as Float
                clipChildren = fold > 0f
                arrow?.rotation = fold * 180f
                val left = stackPose(fold, false)
                val right = stackPose(fold, true)
                for (i in 0 until childCount) {
                    val row = getChildAt(i) as ViewGroup
                    row.alpha = 1f - fold
                    row.translationY = -fold * (row.top + .18f * row.height)
                    for (j in 0 until row.childCount) {
                        val card = row.getChildAt(j)
                        val pose = if (card.left + card.width / 2 > width / 2) right else left
                        card.pivotY = 0f
                        card.scaleX = pose.scale
                        card.scaleY = pose.scale
                        card.translationX = card.width * pose.shift
                        card.rotation = pose.tilt
                    }
                }
                if (fold == 1f && closed) visibility = GONE
                if (fold == 0f && !closed) importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_AUTO
                requestLayout()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        motion?.cancel()
        super.onDetachedFromWindow()
    }
}
