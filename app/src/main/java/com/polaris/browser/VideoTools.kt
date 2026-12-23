package com.polaris.browser

import android.app.Activity
import android.graphics.*
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import androidx.core.view.WindowInsetsCompat

/** Translucent overlay over SurfaceView and WebView, including protected playback.
 * Draw the rim directly without copying or retaining video frames. */
private class VideoGlass(private val density: Float, private val radius: Float) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private lateinit var fill: Shader
    private lateinit var edge: Shader

    override fun onBoundsChange(bounds: Rect) {
        rect.set(bounds)
        rect.inset(density / 2, density / 2)
        fill = LinearGradient(0f, rect.top, 0f, rect.bottom, 0x80334461.toInt(), 0x9910182C.toInt(), Shader.TileMode.CLAMP)
        edge = LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(0xBBAEDFFF.toInt(), 0x44FFFFFF, 0x20FFFFFF, 0x99EBC9FF.toInt()),
            null, Shader.TileMode.CLAMP)
    }
    override fun draw(canvas: Canvas) {
        if (bounds.isEmpty) return
        paint.style = Paint.Style.FILL
        paint.shader = fill
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density
        paint.shader = edge
        canvas.drawRoundRect(rect, radius, radius, paint)
    }
    override fun setAlpha(alpha: Int) { paint.alpha = alpha; invalidateSelf() }
    override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter; invalidateSelf() }
    @Deprecated("Deprecated in Android")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

internal class VideoTools(
    private val act: Activity, initialSpeed: String,
    close: () -> Unit, speed: () -> Unit, rotate: () -> Unit, pip: () -> Unit,
    resize: (() -> Unit)? = null
) : LinearLayout(act) {
    companion object {
        const val TIMEOUT = 2500
        private const val EXIT = "M5,5L19,19M19,5L5,19"
        private const val SCREEN = "M4,4H20Q22,4 22,6V18Q22,20 20,20H4Q2,20 2,18V6Q2,4 4,4Z"
        private const val PIP = SCREEN + "M12,12H19V17H12Z"
        private const val RESIZE = "M3,9V5H8M16,5H21V9M21,15V19H16M8,19H3V15"
        private const val ROTATE = "M11,2L20,6L13,22L4,18Z M3,6Q1,8 2,12L4,10 M21,18Q23,16 22,12L20,14"
    }
    val speedLabel = label(act, initialSpeed, 14f, Color.WHITE, true)
    private val timeout = Runnable { conceal() }

    init {
        gravity = Gravity.CENTER_VERTICAL
        val margin = act.dp(12)
        setPadding(margin, margin, margin, 0)
        setOnApplyWindowInsetsListener { view, ins ->
            val cut = WindowInsetsCompat.toWindowInsetsCompat(ins, view)
                .getInsets(WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.systemBars())
            setPadding(margin + cut.left, margin + cut.top, margin + cut.right, 0)
            ins
        }
        fun button(path: String, description: String, action: () -> Unit) =
            android.widget.ImageView(act).apply {
                layoutParams = lp(act.dp(44), act.dp(44))
                setImageDrawable(IconDrawable(path, Color.WHITE, 1.65f))
                val pad = act.dp(11)
                setPadding(pad, pad, pad, pad)
                background = ripple(act, null, 22f)
                isFocusable = true
                setOnClickListener { action() }
                contentDescription = description
                pressable(0.96f)
            }
        addView(button(EXIT, tr(R.string.ui_close_video), close).apply {
            background = VideoGlass(act.density, act.dp(15).toFloat())
        })
        addView(View(act), lp(0, 1, 1f))
        val tools = hbox(act).apply {
            background = VideoGlass(act.density, act.dp(22).toFloat())
            setPadding(act.dp(4), 0, act.dp(4), 0)
        }
        tools.addView(speedLabel.apply {
            gravity = Gravity.CENTER
            setPadding(act.dp(10), 0, act.dp(10), 0)
            minimumWidth = act.dp(48)
            background = ripple(act, null, 20f)
            setOnClickListener { speed() }
        }, lp(WRAP, act.dp(44)))
        tools.addView(View(act).apply { setBackgroundColor(0x55FFFFFF) }, lp(act.dp(1), act.dp(17)))
        resize?.let { tools.addView(button(RESIZE, tr(R.string.ui_video_size), it)) }
        tools.addView(button(ROTATE, tr(R.string.ui_rotate_screen), rotate))
        tools.addView(button(PIP, tr(R.string.ui_picture_in_picture), pip))
        addView(tools)
    }

    var webOverlay = false

    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        val handled = super.dispatchTouchEvent(event)
        if (webOverlay && event.actionMasked == android.view.MotionEvent.ACTION_DOWN) {
            if (handled) reveal() else conceal(true)
        }
        return handled
    }

    fun reveal() {
        if (act.isInPictureInPictureMode) return
        removeCallbacks(timeout)
        animate().cancel()
        visibility = VISIBLE
        animate().alpha(1f).setDuration(150).start()
        postDelayed(timeout, TIMEOUT.toLong())
    }

    fun conceal(immediate: Boolean = false) {
        removeCallbacks(timeout)
        animate().cancel()
        if (immediate) {
            alpha = 0f
            visibility = INVISIBLE
        } else animate().alpha(0f).setDuration(250).withEndAction { visibility = INVISIBLE }.start()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(timeout)
        animate().cancel()
        super.onDetachedFromWindow()
    }
}
