package com.polaris.browser

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.*
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.util.TypedValue
import android.view.*
import android.view.Choreographer
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import android.widget.*
import androidx.core.animation.doOnEnd
import androidx.core.content.edit
import androidx.core.graphics.drawable.toDrawable
import androidx.core.graphics.withClip
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.doOnPreDraw
import kotlin.math.abs

val Context.density get() = resources.displayMetrics.density
fun Context.dp(v: Number): Int = (v.toFloat() * density + 0.5f).toInt()
fun View.dp(v: Number): Int = context.dp(v)

val EASE_OUT = PathInterpolator(0.2f, 0f, 0f, 1f)
val SPRING = OvershootInterpolator(1.1f)

/** Accent presets: key, name, accent(light), accent(dark), aurora light, aurora dark. */
data class Accent(val key: String, private val nameId: Int, val light: Int, val dark: Int, val auroraL: IntArray, val auroraD: IntArray) {
    val name get() = tr(nameId)
}

val ACCENTS = listOf(
    Accent("ocean", R.string.ui_ocean, 0xFF2F6BFF.toInt(), 0xFF7FA6FF.toInt(),
        intArrayOf(0xFF8FB0FF.toInt(), 0xFFB79CFF.toInt(), 0xFF8EE6D8.toInt()), intArrayOf(0xFF2343D6.toInt(), 0xFF5B34D1.toInt(), 0xFF0D6E68.toInt())),
    Accent("violet", R.string.ui_violet, 0xFF7A3DFF.toInt(), 0xFFB79BFF.toInt(),
        intArrayOf(0xFFC2A8FF.toInt(), 0xFFF2A6F5.toInt(), 0xFFA9B7FF.toInt()), intArrayOf(0xFF4E1FB0.toInt(), 0xFF8E1A6B.toInt(), 0xFF2E2F9E.toInt())),
    Accent("rose", R.string.ui_rose, 0xFFE2336F.toInt(), 0xFFFF8DB2.toInt(),
        intArrayOf(0xFFFFB3CF.toInt(), 0xFFFFB0A0.toInt(), 0xFFE2C4FF.toInt()), intArrayOf(0xFF97164A.toInt(), 0xFFB3243B.toInt(), 0xFF5E1F94.toInt())),
    Accent("mint", R.string.ui_mint, 0xFF0B9E78.toInt(), 0xFF45E0B2.toInt(),
        intArrayOf(0xFF9CF0CF.toInt(), 0xFF96EDF2.toInt(), 0xFFB5DCFF.toInt()), intArrayOf(0xFF05624A.toInt(), 0xFF0B6F78.toInt(), 0xFF0B4F80.toInt())),
    Accent("sunset", R.string.ui_sunset, 0xFFEE6416.toInt(), 0xFFFFA25A.toInt(),
        intArrayOf(0xFFFFC796.toInt(), 0xFFFFADB0.toInt(), 0xFFFFE08A.toInt()), intArrayOf(0xFF9A3010.toInt(), 0xFF9C163A.toInt(), 0xFF7E4A0A.toInt())),
    Accent("ruby", R.string.ui_ruby, 0xFFDE2F35.toInt(), 0xFFFF7B7E.toInt(),
        intArrayOf(0xFFFFA9A9.toInt(), 0xFFFFB5D6.toInt(), 0xFFFFC9A0.toInt()), intArrayOf(0xFF8F1717.toInt(), 0xFF7E1648.toInt(), 0xFF6E2A0F.toInt())),
    Accent("lime", R.string.ui_lime, 0xFF4F9A08.toInt(), 0xFFA8EA3C.toInt(),
        intArrayOf(0xFFD3F78E.toInt(), 0xFFB0F2C2.toInt(), 0xFFFBEA84.toInt()), intArrayOf(0xFF3A5E10.toInt(), 0xFF14613A.toInt(), 0xFF6B4B10.toInt())),
    Accent("graphite", R.string.ui_graphite, 0xFF3F4856.toInt(), 0xFFD5DCE6.toInt(),
        intArrayOf(0xFFDCE0E7.toInt(), 0xFFC9CED8.toInt(), 0xFFE6E9EF.toInt()), intArrayOf(0xFF20252E.toInt(), 0xFF323A47.toInt(), 0xFF15181E.toInt())),
    Accent("ice", R.string.ui_ice, 0xFF87E3FF.toInt(), 0xFF87E3FF.toInt(),
        intArrayOf(0xFF16476A.toInt(), 0xFF173C8C.toInt(), 0xFF0C626A.toInt()), intArrayOf(0xFF16476A.toInt(), 0xFF173C8C.toInt(), 0xFF0C626A.toInt())),
    Accent("lavender", R.string.ui_lavender, 0xFFDBBCFF.toInt(), 0xFFDBBCFF.toInt(),
        intArrayOf(0xFF523790.toInt(), 0xFF584275.toInt(), 0xFF294370.toInt()), intArrayOf(0xFF523790.toInt(), 0xFF584275.toInt(), 0xFF294370.toInt())),
    Accent("amber", R.string.ui_amber, 0xFFFFD477.toInt(), 0xFFFFD477.toInt(),
        intArrayOf(0xFF86511E.toInt(), 0xFF924029.toInt(), 0xFF604A16.toInt()), intArrayOf(0xFF86511E.toInt(), 0xFF924029.toInt(), 0xFF604A16.toInt())),
    Accent("powder", R.string.ui_blush, 0xFFFFBCCE.toInt(), 0xFFFFBCCE.toInt(),
        intArrayOf(0xFF753A63.toInt(), 0xFF8B3749.toInt(), 0xFF51416E.toInt()), intArrayOf(0xFF753A63.toInt(), 0xFF8B3749.toInt(), 0xFF51416E.toInt())),
)

fun accentByKey(k: String) = ACCENTS.firstOrNull { it.key == k } ?: ACCENTS[0]

/** Colour set for the current light/dark mode + accent + glass density. */
data class Palette(
    val dark: Boolean,
    val bg: Int,
    val glass: Int,
    val glassStrong: Int,
    val text: Int,
    val dim: Int,
    val accent: Int,
    val field: Int,
    val incognito: Int,
    val aurora: IntArray,
    val key: String,
) {
    val ripple get() = (accent and 0x00FFFFFF) or 0x40000000
    val onAccent get() = if (luma(accent) > 160) 0xFF111111.toInt() else Color.WHITE

    companion object {
        fun build(dark: Boolean, accentKey: String, glassLevel: String): Palette {
            val a = accentByKey(accentKey)
            val acc = if (dark) a.dark else a.light
            val base = if (dark) 0x141826 else 0xFFFFFF
            // tint the glass very slightly with the accent so it never looks grey/milky
            val tinted = mix(base, acc and 0xFFFFFF, if (dark) 0.10f else 0.05f)
            val alpha = when (glassLevel) {
                "clear" -> if (dark) 0x66 else 0x5C
                "solid" -> if (dark) 0xE0 else 0xE6
                else -> if (dark) 0x99 else 0x8C
            }
            return Palette(
                dark = dark,
                bg = if (dark) 0xFF090B12.toInt() else 0xFFF3F5FA.toInt(),
                glass = (alpha shl 24) or tinted,
                glassStrong = ((alpha + 0x30).coerceAtMost(0xF2) shl 24) or tinted,
                text = if (dark) 0xFFF5F7FA.toInt() else 0xFF0E1320.toInt(),
                dim = if (dark) 0xFFA3ACBB.toInt() else 0xFF4D5666.toInt(),
                accent = acc,
                field = if (dark) 0x1FFFFFFF else 0x12000000,
                incognito = if (dark) 0xFFC5CCD8.toInt() else 0xFF3F4856.toInt(),
                aurora = if (dark) a.auroraD else a.auroraL,
                key = "$dark|$accentKey|$glassLevel",
            )
        }

        fun mix(a: Int, b: Int, t: Float): Int {
            val r = (Color.red(a) * (1 - t) + Color.red(b) * t).toInt()
            val g = (Color.green(a) * (1 - t) + Color.green(b) * t).toInt()
            val bl = (Color.blue(a) * (1 - t) + Color.blue(b) * t).toInt()
            return (r shl 16) or (g shl 8) or bl
        }

        fun luma(c: Int) = 0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)

        var accentKey = "ocean"
        var glassLevel = "frost"
        val DARK: Palette get() = build(true, accentKey, glassLevel)
        val LIGHT: Palette get() = build(false, accentKey, glassLevel)
        var cur: Palette = build(true, "ocean", "frost")

        fun forPrefs(ctx: Context, prefs: Prefs): Palette {
            accentKey = prefs.accent; glassLevel = prefs.glass
            return build(true, prefs.accent, prefs.glass)
        }
    }
}

/**
 * Liquid-glass surface: tinted translucent fill, a specular sheen on the
 * upper edge, and a light-catching rim (bright top-left → faint middle →
 * soft bottom-right), plus a hairline for definition. Drawn by hand so
 * edges stay crisp at any density.
 */
class GlassDrawable(
    private val radius: Float,
    private val fill: Int,
    private val dark: Boolean,
    private val density: Float,
    private val glowTint: Int = Color.WHITE,
) : Drawable(), GlassSurface {
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fill }
    private val sheen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f * density }
    private val inner = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 4f * density }
    private val hair = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 1f * density
        color = if (dark) 0x55000000 else 0x220B1530
    }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF(); private val ri = RectF(); private val rin = RectF()
    private val m = Matrix()
    private var rimShader: SweepGradient? = null
    private var innerShader: SweepGradient? = null
    private var sheenShader: RadialGradient? = null
    private var glowShader: RadialGradient? = null

    // Highlights rest at the top-left; while a finger is on the glass they swing
    // toward it and the sheen slides under it, then flow back on release.
    private val restAngle = Math.toRadians(-118.0).toFloat()
    private val restSx = 0.32f; private val restSy = 0.0f
    private var angle = restAngle; private var tAngle = restAngle
    private var sx = restSx; private var sy = restSy; private var tSx = restSx; private var tSy = restSy
    private var tx = 0f; private var ty = 0f; private var glowA = 0f; private var tGlow = 0f
    private var ticking = false
    private val ticker = android.animation.TimeAnimator().apply {
        setTimeListener { anim, _, dt ->
            val k = (dt / 16f * 0.16f).coerceIn(0.05f, 0.5f)
            var d = tAngle - angle
            while (d > Math.PI) d -= (2 * Math.PI).toFloat()
            while (d < -Math.PI) d += (2 * Math.PI).toFloat()
            angle += d * k
            sx += (tSx - sx) * k; sy += (tSy - sy) * k
            glowA += (tGlow - glowA) * (if (tGlow > glowA) 0.35f else 0.1f)
            invalidateSelf()
            if (abs(d) < 0.003f && abs(tSx - sx) < 0.002f && abs(tSy - sy) < 0.002f && abs(tGlow - glowA) < 0.004f) {
                glowA = tGlow; anim.end(); ticking = false
            }
        }
    }

    override fun onBoundsChange(b: Rect) {
        r.set(b)
        val i = rim.strokeWidth / 2
        ri.set(b.left + i, b.top + i, b.right - i, b.bottom - i)
        val j = inner.strokeWidth / 2 + rim.strokeWidth
        rin.set(b.left + j, b.top + j, b.right - j, b.bottom - j)
        val cx = b.exactCenterX(); val cy = b.exactCenterY()
        // Two highlights on opposite sides (light + its reflection), like real glass.
        val hi = if (dark) 0xCCFFFFFF.toInt() else 0xFFFFFFFF.toInt()
        val mid = if (dark) 0x14FFFFFF else 0x33FFFFFF
        val ref = if (dark) 0x66FFFFFF else 0xB3FFFFFF.toInt()
        rimShader = SweepGradient(cx, cy, intArrayOf(hi, mid, mid, ref, mid, mid, hi),
            floatArrayOf(0f, 0.14f, 0.36f, 0.5f, 0.64f, 0.86f, 1f))
        innerShader = SweepGradient(cx, cy, intArrayOf(if (dark) 0x30FFFFFF else 0x66FFFFFF, 0x00FFFFFF, 0x00FFFFFF,
            if (dark) 0x14FFFFFF else 0x2EFFFFFF, 0x00FFFFFF, 0x00FFFFFF, if (dark) 0x30FFFFFF else 0x66FFFFFF),
            floatArrayOf(0f, 0.12f, 0.38f, 0.5f, 0.62f, 0.88f, 1f))
        sheenShader = RadialGradient(0f, 0f, 1f, intArrayOf(if (dark) 0x2EFFFFFF else 0x73FFFFFF, 0x00FFFFFF),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP)
        val gt = glowTint and 0x00FFFFFF
        glowShader = RadialGradient(0f, 0f, 1f, intArrayOf(gt or (if (dark) 0x2E000000 else 0x40000000), gt or 0x0C000000, gt), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        rim.shader = rimShader; inner.shader = innerShader; sheen.shader = sheenShader; glow.shader = glowShader
    }

    override fun draw(c: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val rr = minOf(radius, r.height() / 2)
        val cx = b.exactCenterX(); val cy = b.exactCenterY()
        val w = b.width().toFloat(); val h = b.height().toFloat()
        val deg = Math.toDegrees(angle.toDouble()).toFloat()

        c.drawRoundRect(r, rr, rr, fillPaint)

        // finger glow (subtle)
        if (glowA > 0.01f) {
            m.reset()
            val gr = density * 64f
            m.setScale(gr, gr); m.postTranslate(tx, ty)
            glowShader?.setLocalMatrix(m)
            glow.alpha = (glowA * 160).toInt()
            c.drawRoundRect(r, rr, rr, glow)
        }

        // one even hairline, a touch brighter on top — no streaks, no bevel
        if (edgeShaderH != h) {
            edgeShaderH = h
            edge.shader = LinearGradient(0f, b.top.toFloat(), 0f, b.bottom.toFloat(),
                if (dark) 0x2EFFFFFF else 0x1F000000, if (dark) 0x14FFFFFF else 0x14000000, Shader.TileMode.CLAMP)
        }
        c.drawRoundRect(ri, rr, rr, edge)
    }

    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = maxOf(1f, density * 0.75f) }
    private var edgeShaderH = -1f

    /** Feed touches from the host view: highlights and sheen follow the finger. */
    override fun touch(e: MotionEvent) {
        val b = bounds
        if (b.isEmpty) return
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                tx = e.x; ty = e.y
                tAngle = kotlin.math.atan2(e.y - b.exactCenterY(), e.x - b.exactCenterX())
                tSx = ((e.x - b.left) / b.width()).coerceIn(-0.1f, 1.1f)
                tSy = ((e.y - b.top) / b.height()).coerceIn(-0.2f, 1.2f)
                // big panels (sheets) only get a whisper of glow
                tGlow = if (b.height() > density * 120) 0.35f else 1f
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                tAngle = restAngle; tSx = restSx; tSy = restSy; tGlow = 0f
            }
        }
        if (!ticking) { ticking = true; ticker.start() }
    }

    override fun getOutline(o: Outline) { o.setRoundRect(bounds, minOf(radius, bounds.height() / 2f)) }
    override fun setAlpha(a: Int) { fillPaint.alpha = a }
    override fun setColorFilter(cf: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Containers that forward touches to their glass background (finger glow) and optionally wobble like jelly. */
class LiquidFrame(ctx: Context, private val jelly: Boolean = false) : FrameLayout(ctx) {
    /**
     * Optional glass drawn in a bottom-centred [shapeW]×[shapeH] capsule instead of as the
     * background. Changing the capsule size only redraws (render-thread friendly, in step
     * with the display's refresh rate) — no layout or window resize per frame.
     */
    var shape: Drawable? = null
        set(v) { field?.callback = null; field = v; v?.callback = this; setWillNotDraw(v == null && background == null); invalidate() }
    var islands = false
    var showShape = true
    var capsuleAlpha = 1f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (islands && childCount == 3) {
            val width = MeasureSpec.getSize(widthMeasureSpec)
            getChildAt(1).layoutParams.width = islandAddressWidth(width, context.density)
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    var shapeW = Float.MAX_VALUE
    var shapeH = Float.MAX_VALUE
    /** Horizontal offset of the capsule's centre from the frame's centre. */
    var shapeX = 0f
    private val shapeRect = Rect()
    private val shapeF = RectF()
    private val clip = Path()

    override fun verifyDrawable(who: Drawable): Boolean = who === shape || super.verifyDrawable(who)

    fun shapeBounds(): Rect {
        val w = minOf(shapeW, width.toFloat()); val h = minOf(shapeH, height.toFloat())
        val l = ((width - w) / 2f) + shapeX
        shapeRect.set(l.toInt(), (height - h).toInt(), (l + w).toInt(), height)
        return shapeRect
    }

    override fun draw(c: Canvas) {
        if (showShape) shape?.let {
            val r = shapeBounds()
            it.bounds = r
            val fade = islands && capsuleAlpha < 1f
            if (fade) c.saveLayerAlpha(r.left.toFloat(), r.top.toFloat(), r.right.toFloat(),
                r.bottom.toFloat(), (255 * capsuleAlpha).toInt())
            it.draw(c)
            if (fade) c.restore()
        }
        super.draw(c)
    }

    override fun dispatchDraw(c: Canvas) {
        val sh = shape
        if (islands || sh == null || (shapeW >= width && shapeH >= height && shapeX == 0f)) { super.dispatchDraw(c); return }
        val r = shapeBounds(); shapeF.set(r)
        val rad = r.height() / 2f
        clip.reset(); clip.addRoundRect(shapeF, rad, rad, Path.Direction.CW)
        c.withClip(clip) { super.dispatchDraw(c) }
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        (shape as? GlassSurface)?.touch(e)
        (background as? GlassSurface)?.touch(e)
        if (jelly) jellyTouch(this, e)
        return super.dispatchTouchEvent(e)
    }
}

class LiquidLinear(ctx: Context, vertical: Boolean) : LinearLayout(ctx) {
    init { orientation = if (vertical) VERTICAL else HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        (background as? GlassSurface)?.touch(e)
        return super.dispatchTouchEvent(e)
    }
}

private fun jellyTouch(v: View, e: MotionEvent) {
    when (e.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
            v.pivotX = e.x; v.pivotY = e.y
            v.animate().scaleX(1.012f).scaleY(0.988f).setDuration(110).setInterpolator(DecelerateInterpolator()).start()
        }
        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
            v.animate().scaleX(1f).scaleY(1f).setDuration(520).setInterpolator(OvershootInterpolator(4f)).start()
    }
}

fun glass(ctx: Context, radiusDp: Float, p: Palette = Palette.cur, strong: Boolean = false, tint: Int? = null): GlassDrawable =
    GlassDrawable(ctx.dp(radiusDp).toFloat(), tint ?: if (strong) p.glassStrong else p.glass, p.dark, ctx.density,
        Palette.mix(0xFFFFFF, p.accent and 0xFFFFFF, 0.35f))

fun rounded(ctx: Context, color: Int, radiusDp: Float) = GradientDrawable().apply {
    cornerRadius = ctx.dp(radiusDp).toFloat(); setColor(color)
}

fun ripple(ctx: Context, content: Drawable?, radiusDp: Float = 14f, color: Int = Palette.cur.ripple): Drawable {
    val mask = rounded(ctx, Color.WHITE, radiusDp)
    return RippleDrawable(ColorStateList.valueOf(color), content, mask)
}

/** Springy press feedback: shrink on touch, bounce back on release. */
@SuppressLint("ClickableViewAccessibility")
fun View.pressable(scale: Float = 0.9f): View {
    setOnTouchListener { v, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> v.animate().scaleX(scale).scaleY(scale).setDuration(90).setInterpolator(DecelerateInterpolator()).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                v.animate().scaleX(1f).scaleY(1f).setDuration(380).setInterpolator(OvershootInterpolator(3.2f)).start()
        }
        false
    }
    return this
}

fun View.pop() {
    animate().cancel()
    scaleX = 0.7f; scaleY = 0.7f
    animate().scaleX(1f).scaleY(1f).setDuration(420).setInterpolator(OvershootInterpolator(3f)).start()
}

fun View.animateIn(index: Int, dy: Float = 18f) {
    if (Effects.level == Quality.ECO) return
    alpha = 0f; translationY = dp(dy).toFloat()
    animate().alpha(1f).translationY(0f).setStartDelay(SheetLayout.delay(index)).setDuration(320).setInterpolator(EASE_OUT).start()
}

fun icon(ctx: Context, path: String, color: Int = Palette.cur.text) = IconDrawable(path, color)

fun iconButton(ctx: Context, path: String, sizeDp: Int = 44, iconDp: Int = 22, color: Int = Palette.cur.text, onClick: (View) -> Unit): ImageView =
    ImageView(ctx).apply {
        setImageDrawable(icon(ctx, path, color))
        val pad = ctx.dp((sizeDp - iconDp) / 2f)
        setPadding(pad, pad, pad, pad)
        layoutParams = LinearLayout.LayoutParams(ctx.dp(sizeDp), ctx.dp(sizeDp))
        background = ripple(ctx, null, sizeDp / 2f)
        isClickable = true; isFocusable = true
        setOnClickListener(onClick)
        pressable(0.84f)
    }

fun label(ctx: Context, text: CharSequence, sp: Float = 15f, color: Int = Palette.cur.text, bold: Boolean = false): TextView =
    TextView(ctx).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        setTextColor(color)
        typeface = Typeface.create(if (bold) "sans-serif-medium" else "sans-serif", Typeface.NORMAL)
        includeFontPadding = false
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
    }

fun vbox(ctx: Context) = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
fun hbox(ctx: Context) = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }

fun lp(w: Int, h: Int, weight: Float = 0f) = LinearLayout.LayoutParams(w, h, weight)
const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun blurAvailable(act: Activity) = Build.VERSION.SDK_INT >= 31 && act.windowManager.isCrossWindowBlurEnabled

/**
 * Bottom sheet in its own window: the system blurs everything behind it,
 * the card itself is liquid glass. Springs in, slides out, can be dragged
 * down by its handle.
 */
class GlassSheet(val act: Activity, val fullHeight: Boolean = false) : Dialog(act, android.R.style.Theme_Translucent_NoTitleBar) {
    val content: LinearLayout = vbox(act)
    private val p = Palette.cur
    private val root = FrameLayout(act)
    private val card: LiquidLinear
    private var closing = false
    private var rows = 0
    private var bar: GlassBar? = null
    private var barRect: Rect? = null
    private var baseTy = 0f
    private var morph: ValueAnimator? = null

    /** Grow the sheet out of the address-bar capsule instead of sliding up from the screen edge. */
    fun fromBar(b: GlassBar): GlassSheet {
        coveredBar = b
        // Overlap PixelCopy with menu/grid construction. Never share page pixels across dialogs.
        val decor = act.window.decorView
        if (snap != null && decor.width > 0 && decor.height > 0) {
            primed = true
            snap.capture(Rect(0, 0, decor.width, decor.height)) { ok -> if (!ok) primed = false }
        }
        val r = b.capsuleRect() ?: return this
        bar = b; barRect = r
        val sw = act.resources.displayMetrics.widthPixels
        (card.layoutParams as FrameLayout.LayoutParams).apply { leftMargin = r.left; rightMargin = sw - r.right }
        return this
    }

    // A dialog has its own window. Use its actual bounds, including split screen.
    fun adaptive(menu: Boolean, layout: (Boolean) -> Unit) {
        var wide = act.resources.configuration.run { screenWidthDp >= 480 && screenWidthDp > screenHeightDp }
        fun arrange(width: Int, rotated: Boolean) {
            if (menu || (rotated && barRect != null)) {
                val params = card.layoutParams as FrameLayout.LayoutParams
                if (wide || rotated) {
                    morph?.cancel()
                    bar?.fadeContent(true)
                    barRect = null
                    bar = null
                    baseTy = 0f
                    card.translationY = 0f
                    card.alpha = 1f
                    for (i in 0 until card.childCount) card.getChildAt(i).apply {
                        alpha = 1f
                        translationY = 0f
                    }
                    card.background?.setBounds(0, 0, card.width, card.height)
                    params.leftMargin = act.dp(8)
                    params.rightMargin = act.dp(8)
                    card.clipBounds = null
                    params.gravity = Gravity.BOTTOM or Gravity.END
                    params.width = if (menu && wide) minOf(act.dp(400), width - act.dp(16)) else MATCH
                    card.layoutParams = params
                }
            }
            layout(wide)
            if (rotated) content.rotateIn(wide)
        }
        arrange(act.resources.displayMetrics.widthPixels, false)
        root.addOnLayoutChangeListener { _, _, _, right, bottom, _, _, _, _ ->
            val next = right >= act.dp(480) && right > bottom
            if (next != wide && !closing) {
                wide = next
                root.post {
                    if (isShowing && !closing) {
                        val decor = act.window.decorView
                        snap?.capture(Rect(0, 0, decor.width, decor.height))
                        arrange(root.width - root.paddingLeft - root.paddingRight, true)
                    }
                }
            }
        }
    }

    internal fun welcomeBackdrop(sky: WelcomeSky) {
        root.addView(sky, 0, FrameLayout.LayoutParams(MATCH, MATCH))
        root.setBackgroundColor(0xff090c11.toInt())
        card.background = glass(act, 32f, p, strong = true)
        card.addOnLayoutChangeListener { _, l, t, _, _, _, _, _, _ ->
            sky.panelTop = t - root.paddingTop
            sky.panelLeft = l - root.paddingLeft
            sky.invalidate()
        }
    }

    private val morphClip = Rect()
    private fun morphStep(f: Float) {
        val w = card.width; val h = card.height
        val bh = barRect?.height() ?: h
        val top = SheetLayout.clipTop(h, bh, f)
        card.background?.setBounds(0, top, w, h)
        // Keep tab thumbnails inside the growing surface even without outline clipping.
        if (fullHeight) {
            morphClip.set(0, top, w, h)
            card.clipBounds = if (f >= 1f) null else morphClip
        }
        card.invalidateOutline(); card.invalidate()
        // cross-fade with the capsule at the small end so the hand-off is seamless
        card.alpha = (f / 0.3f).coerceIn(0f, 1f)
        val a = ((f - 0.4f) / 0.5f).coerceIn(0f, 1f)
        for (i in 0 until card.childCount) card.getChildAt(i).apply { alpha = a; translationY = (1f - a) * act.dp(18) }
    }

    private val snap: Backdrop? = if (Lens.supported) Backdrop(act, sheet = true) else null

    /** Clear droplet lens for small controls placed on this sheet (null when unsupported). */
    fun lensFor(host: View, radiusDp: Float): Drawable? {
        val b = snap ?: return null
        if (Build.VERSION.SDK_INT < 33) return null
        return LensDrawable(host, b, radiusDp, 6f, if (p.dark) 0xFF1A1F2E.toInt() else Color.WHITE,
            if (p.dark) 0.5f else 0.55f, p.dark, soft = true).apply { strengthDp = 10f; edgeDp = 26f; chroma = 0f; saturation = 1.3f; rimScale = 0.85f }
    }

    init {
        val blur = Effects.level != Quality.ECO && blurAvailable(act)
        card = LiquidLinear(act, vertical = true).apply {
            gravity = Gravity.NO_GRAVITY
            background = if (snap != null && Build.VERSION.SDK_INT >= 33)
                LensDrawable(this, snap, 32f, 12f,
                    if (p.dark) 0xFF12151F.toInt() else 0xFFF6F7FA.toInt(),
                    if (p.dark) 0.66f else 0.7f, p.dark, soft = true).apply { strengthDp = 14f; edgeDp = 30f; chroma = 0f; saturation = 1.4f }
            else glass(act, 32f, p, strong = !blur)
            setPadding(act.dp(14), act.dp(8), act.dp(14), act.dp(14))
            clipToOutline = true
            outlineProvider = ViewOutlineProvider.BACKGROUND
            isClickable = true
        }
        val handle = FrameLayout(act)
        handle.addView(View(act).apply { background = rounded(act, if (p.dark) 0x66FFFFFF else 0x33000000, 3f) },
            FrameLayout.LayoutParams(act.dp(38), act.dp(5), Gravity.CENTER))
        card.addView(handle, lp(MATCH, act.dp(22)))
        attachDrag(handle)
        card.addView(content, lp(MATCH, if (fullHeight) 0 else WRAP, if (fullHeight) 1f else 0f))
        root.addView(card, FrameLayout.LayoutParams(MATCH, if (fullHeight) MATCH else WRAP, Gravity.BOTTOM).apply {
            setMargins(act.dp(8), act.dp(if (fullHeight) 40 else 8), act.dp(8), act.dp(8))
        })
        root.setOnClickListener { dismiss() }
        setContentView(root)
        window?.apply {
            setBackgroundDrawable(Color.TRANSPARENT.toDrawable())
            setLayout(MATCH, MATCH)
            androidx.core.view.WindowCompat.setDecorFitsSystemWindows(this, false)
            statusBarColor = Color.TRANSPARENT
            navigationBarColor = Color.TRANSPARENT
            isNavigationBarContrastEnforced = false
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(if (p.dark) 0.32f else 0.14f)
            if (blur && snap == null) {
                addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                attributes = attributes.apply { blurBehindRadius = act.dp(22) }
            }
            setWindowAnimations(0)
            if (Incog.isSecure(act.window)) Incog.secure(this, true)
            decorView.setOnApplyWindowInsetsListener { view, ins ->
                val compat = WindowInsetsCompat.toWindowInsetsCompat(ins, view)
                val nb = compat.getInsets(WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.ime())
                val safe = compat.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
                root.setPadding(safe.left, safe.top, safe.right, maxOf(safe.bottom, nb.bottom))
                ins
            }
            androidx.core.view.WindowInsetsControllerCompat(this, decorView).apply {
                isAppearanceLightNavigationBars = !p.dark
            }
        }
    }

    internal var metricEvent = PerfEvent.SHEET
    internal var blockTestInput = false
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (!blockTestInput) return super.dispatchTouchEvent(ev)
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) (act as? MainActivity)?.autoRun?.cancel()
        return true
    }
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (!blockTestInput) return super.dispatchKeyEvent(event)
        (act as? MainActivity)?.autoRun?.cancel()
        return true
    }

    private var primed = false
    private var coveredBar: GlassBar? = null
    private var stopMetrics: (() -> Unit)? = null

    override fun onStop() {
        stopMetrics?.invoke()
        stopMetrics = null
        coveredBar?.sheetVisibility(false)
        super.onStop()
    }

    override fun onStart() {
        super.onStart()
        stopMetrics = window?.let { Effects.observe(it, metricEvent) }
        coveredBar?.sheetVisibility(true)
        if (!primed) snap?.let { b ->
            val dv = act.window.decorView
            b.capture(Rect(0, 0, dv.width, dv.height))
        }
        primed = false
        card.alpha = 0f
        if (barRect != null) card.post {
            if (barRect == null || closing) return@post
            val loc = IntArray(2); card.getLocationOnScreen(loc)
            baseTy = (barRect!!.bottom - (loc[1] + card.height)).toFloat()
            card.translationY = baseTy
            morphStep(0f)
            bar?.fadeContent(false)
            morph = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 520
                interpolator = PathInterpolator(0.2f, 0f, 0f, 1f)
                addUpdateListener { morphStep(it.animatedValue as Float) }
                start()
            }
        } else card.post {
            if (closing) return@post
            card.translationY = minOf(card.height * 0.25f, act.dp(72).toFloat())
            card.scaleX = 0.96f; card.scaleY = 0.96f
            card.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f).setDuration(340)
                .setInterpolator(EASE_OUT).start()
        }
    }

    override fun dismiss() {
        if (closing) return
        closing = true
        if (barRect != null) {
            morph?.cancel()
            val from = card.background?.bounds?.let { if (card.height > 0) 1f - (it.top.toFloat() / (card.height - barRect!!.height()).coerceAtLeast(1)) else 1f } ?: 1f
            card.animate().translationY(baseTy).setDuration(200).start()
            var barBack = false
            morph = ValueAnimator.ofFloat(from.coerceIn(0f, 1.1f), 0f).apply {
                duration = 340
                interpolator = PathInterpolator(0.3f, 0f, 0.2f, 1f)
                addUpdateListener {
                    val v = it.animatedValue as Float
                    if (!barBack && v < 0.4f) { barBack = true; bar?.fadeContent(true) }
                    morphStep(v)
                }
                doOnEnd { try { super.dismiss() } catch (_: Exception) {} }
                start()
            }
            window?.let { w ->
                ValueAnimator.ofFloat(w.attributes.dimAmount, 0f).apply {
                    duration = 300
                    addUpdateListener { w.setDimAmount(it.animatedValue as Float) }
                    start()
                }
            }
            return
        }
        card.animate().translationY(card.translationY + minOf(card.height * 0.25f, act.dp(72).toFloat()))
            .alpha(0f).scaleX(0.96f).scaleY(0.96f).setDuration(240)
            .setInterpolator(PathInterpolator(0.4f, 0f, 1f, 1f))
            .withEndAction { try { super.dismiss() } catch (_: Exception) {} }.start()
        window?.let { w ->
            ValueAnimator.ofFloat(w.attributes.dimAmount, 0f).apply {
                duration = 240
                addUpdateListener { w.setDimAmount(it.animatedValue as Float) }
                start()
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDrag(v: View) {
        var startY = 0f
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (closing || morph?.isRunning == true) return@setOnTouchListener false
                    card.animate().cancel()
                    card.alpha = 1f
                    card.scaleX = 1f
                    card.scaleY = 1f
                    startY = e.rawY - (card.translationY - baseTy)
                    true
                }
                MotionEvent.ACTION_MOVE -> { card.translationY = baseTy + (e.rawY - startY).coerceAtLeast(0f); true }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (SheetLayout.shouldClose(e.actionMasked == MotionEvent.ACTION_UP, card.translationY - baseTy, act.dp(110))) dismiss()
                    else card.animate().translationY(baseTy).setDuration(240).setInterpolator(EASE_OUT).start()
                    true
                }
                else -> false
            }
        }
    }

    fun title(text: String): GlassSheet {
        content.addView(label(act, text, 19f, p.text, true).apply {
            setPadding(act.dp(8), act.dp(2), act.dp(8), act.dp(12))
        })
        return this
    }

    fun row(iconPath: String?, text: String, sub: String? = null, color: Int = p.text, onClick: () -> Unit): LinearLayout {
        val r = hbox(act).apply {
            setPadding(act.dp(12), act.dp(12), act.dp(12), act.dp(12))
            background = ripple(act, null, 18f)
            setOnClickListener { onClick() }
            pressable(0.97f)
        }
        if (iconPath != null) r.addView(ImageView(act).apply {
            setImageDrawable(icon(act, iconPath, color))
        }, lp(act.dp(22), act.dp(22)).apply { marginEnd = act.dp(16) })
        val col = vbox(act)
        col.addView(label(act, text, 16f, color))
        if (sub != null) col.addView(label(act, sub, 13f, p.dim).apply { maxLines = 1; setPadding(0, act.dp(3), 0, 0) })
        r.addView(col, lp(0, WRAP, 1f))
        content.addView(r, lp(MATCH, WRAP))
        r.animateIn(rows++)
        return r
    }
}

/**
 * The bottom address bar lives in its own small window. On Android 13+ it
 * refracts a live copy of the page under it through the lens shader (real
 * liquid glass); older versions fall back to system blur.
 */
class GlassBar(val act: Activity) : Dialog(act, android.R.style.Theme_Translucent_NoTitleBar) {
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (act is MainActivity && act.autoRun != null) {
            (act as? MainActivity)?.autoRun?.cancel()
            return true
        }
        return super.dispatchTouchEvent(ev)
    }
    private val pad = act.dp(10)
    var onSwipeDown: (() -> Unit)? = null
    var onMiniTap: (() -> Unit)? = null
    private val slop = ViewConfiguration.get(act).scaledTouchSlop
    private var downX = 0f; private var downY = 0f; private var dragging = false
    private var sliding = false; private var slideX0 = 0f; private var capsuleTouch = false
    private var forwarding = false
    private val frame = object : FrameLayout(act) {
        override fun dispatchTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                forwarding = false
                if (mini || (miniAnim?.isRunning == true && miniF > 0.3f)) {
                    val r = content.shapeBounds()
                    val x = e.x - content.left - content.translationX
                    val y = e.y - content.top - content.translationY
                    val slack = act.dp(6)
                    if (x < r.left - slack || x > r.right + slack || y < r.top - slack) forwarding = true
                } else if (content.islands) {
                    val x = e.x - content.left
                    val y = e.y - content.top
                    forwarding = (0 until content.childCount).none {
                        val v = content.getChildAt(it)
                        x >= v.left && x < v.right && y >= v.top && y < v.bottom
                    }
                }
            }
            if (forwarding) {
                // not on the capsule: this touch belongs to the page underneath
                val ev = MotionEvent.obtain(e)
                ev.setLocation(e.rawX, e.rawY)
                try { act.window.decorView.dispatchTouchEvent(ev) } finally { ev.recycle() }
                if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) forwarding = false
                return true
            }
            return super.dispatchTouchEvent(e)
        }
        override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; dragging = false; sliding = false; slideX0 = content.shapeX
                    // the mini capsule / circle handles all its own gestures: tap, slide, swipe down
                    capsuleTouch = mini
                    if (capsuleTouch) return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = e.rawY - downY; val dx = e.rawX - downX
                    if (onSwipeDown != null && dy > slop * 1.5f && dy > abs(dx) * 1.2f) { dragging = true; return true }
                }
            }
            return false
        }
        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (capsuleTouch && !sliding && !dragging) {
                val dx = e.rawX - downX; val dy = e.rawY - downY
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> return true
                    MotionEvent.ACTION_MOVE -> {
                        if (dy > slop && dy > abs(dx) * 1.2f && onSwipeDown != null) dragging = true
                        else if (abs(dx) > slop && abs(dx) >= abs(dy)) { sliding = true; miniAnim?.cancel() }
                        else return true
                    }
                    MotionEvent.ACTION_UP -> {
                        capsuleTouch = false
                        if (abs(dx) < slop && abs(dy) < slop) onMiniTap?.invoke()
                        return true
                    }
                    MotionEvent.ACTION_CANCEL -> { capsuleTouch = false; return true }
                }
            }
            if (sliding) {
                val dx = e.rawX - downX
                val lim = edgeX()
                when (e.actionMasked) {
                    MotionEvent.ACTION_MOVE -> {
                        content.shapeX = (slideX0 + dx).coerceIn(-lim - act.dp(12), lim + act.dp(12))
                        content.invalidate(); placeLabel(); kick(300)
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        sliding = false; capsuleTouch = false
                        val x = content.shapeX
                        // Three stops: left corner, centre (pill), right corner. Where it's dropped
                        // decides; a short flick that stays in the same zone moves one stop over.
                        var side = when {
                            x > lim * 0.45f -> 1
                            x < -lim * 0.45f -> -1
                            else -> 0
                        }
                        if (side == dock && abs(dx) > act.dp(36)) side = (dock + (if (dx > 0) 1 else -1)).coerceIn(-1, 1)
                        setDock(side)
                    }
                }
                return true
            }
            if (!dragging) return e.actionMasked == MotionEvent.ACTION_DOWN
            val dy = (e.rawY - downY).coerceAtLeast(0f)
            when (e.actionMasked) {
                MotionEvent.ACTION_MOVE -> { content.translationY = dy * 0.35f; placeLabel() }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    dragging = false; capsuleTouch = false
                    val go = e.actionMasked == MotionEvent.ACTION_UP && dy > act.dp(26)
                    if (go) onSwipeDown?.invoke()
                    postDelayed({
                        content.animate().translationY(0f).setDuration(240).setUpdateListener { placeLabel() }.start()
                    }, if (go) 300L else 0L)
                }
            }
            return true
        }
    }
    private val miniLabel = TextView(act).apply {
        gravity = Gravity.CENTER; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.START
        textDirection = View.TEXT_DIRECTION_LTR
        textSize = 14f; typeface = android.graphics.Typeface.DEFAULT_BOLD
        setPadding(act.dp(14), 0, act.dp(14), 0)
        alpha = 0f; visibility = View.GONE
        setOnClickListener { onMiniTap?.invoke() }
    }
    private var mini = false
    private var miniF = 0f
    private var miniAnim: ValueAnimator? = null
    private var fullW = 0
    private var fullH = 0
    /** -1 docked left, 1 docked right (shown as a small circle), 0 centred pill. Remembered. */
    private var dock = act.getSharedPreferences("bar", 0).getInt("dock", 0)
    private var dockF = if (dock != 0) 1f else 0f
    private val ring = View(act).apply {
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setStroke(act.dp(2), Color.WHITE) }
        alpha = 0f
    }
    val content = LiquidFrame(act, jelly = Lens.supported)
    val backdrop = Backdrop(act)
    private val contrast = BarContrast(backdrop)
    private var lens: Drawable? = null
    private var shownY = 0
    private var hidden = false
    private var anim: ValueAnimator? = null
    var radiusDp = 30f
    private var fill = GradientDrawable()

    init {
        setCancelable(false)
        frame.setPadding(pad, pad, pad, pad)
        frame.clipChildren = false; frame.clipToPadding = false
        frame.addView(content, FrameLayout.LayoutParams(MATCH, WRAP))
        frame.addView(miniLabel, FrameLayout.LayoutParams(MATCH, MATCH, Gravity.CENTER))
        frame.addView(ring, FrameLayout.LayoutParams(act.dp(15), act.dp(15), Gravity.CENTER).apply { topMargin = 0 })
        content.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> if (miniLabel.isVisible) placeLabel() }
        miniLabel.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> placeLabel() }
        setContentView(frame)
        window?.let { requestMaxRefresh(it) }
        window?.apply {
            fill = GradientDrawable().apply { cornerRadius = act.dp(radiusDp).toFloat() }
            setBackgroundDrawable(if (Lens.supported) Color.TRANSPARENT.toDrawable() else fill)
            androidx.core.view.WindowCompat.setDecorFitsSystemWindows(this, false)
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
            setElevation(0f)
            attributes = attributes.apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                height = WindowManager.LayoutParams.WRAP_CONTENT
                windowAnimations = 0
                if (android.os.Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
            }
        }
        setStyle(Palette.cur, false)
    }

    fun layoutIslands(split: Boolean) {
        if (content.islands != split) {
            miniAnim?.cancel()
            mini = false
            miniF = 0f
            content.shapeW = Float.MAX_VALUE
            content.shapeH = Float.MAX_VALUE
            content.shapeX = 0f
            content.layoutParams.height = WRAP
            miniLabel.visibility = View.GONE
            ring.alpha = 0f
        }
        content.islands = split
        content.showShape = !split || mini
    }

    fun setStyle(p: Palette, incognito: Boolean) {
        contrast.clear()
        Incog.secure(window, incognito)
        if (Lens.supported && Build.VERSION.SDK_INT >= 33) {
            val ld = (lens as? LensDrawable) ?: LensDrawable(content, backdrop, radiusDp, 2.5f, Color.WHITE, 0.22f, p.dark)
                .apply { strengthDp = 11f; edgeDp = 24f; chroma = 0.08f; saturation = 1.4f }.also { lens = it }
            val dk = p.dark || incognito
            ld.glassTint = if (incognito) 0xFF22262E.toInt() else if (p.dark) 0xFF141826.toInt() else Color.WHITE
            // Glass level from Settings → Стекло
            val (amt, blurDp) = when (Palette.glassLevel) {
                "clear" -> 0.06f to 0f
                "solid" -> 0.55f to 4f
                else -> 0.22f to 2.5f
            }
            ld.tintAmount = if (incognito) maxOf(amt, 0.4f) else amt + (if (dk) 0.06f else 0f)
            ld.blurDp = blurDp
            ld.soft = Palette.glassLevel == "solid"
            ld.dark = dk
            val fixedColor = if (incognito) Color.WHITE else p.text
            miniLabel.setTextColor(fixedColor)
            miniLabel.setShadowLayer(0f, 0f, 0f, Color.TRANSPARENT)
            (ring.background as? GradientDrawable)?.setStroke(act.dp(2), fixedColor)
            if (BarTone.adaptiveCapsule(Palette.glassLevel)) {
                contrast.bind(miniLabel, ld.tintAmount, width = { content.shapeW.toInt() }, reinforce = { dark, mixed ->
                    val shadow = if (dark) Color.WHITE else Color.BLACK
                    miniLabel.setShadowLayer(if (mixed) act.dp(3).toFloat() else 0f, 0f, 0f, shadow)
                }) {
                    miniLabel.setTextColor(it)
                }
            }
            content.background = null
            content.shape = ld
            ld.invalidateSelf()
            return
        }
        val blur = Effects.level != Quality.ECO && !content.islands && blurAvailable(act)
        fill.setColor(if (incognito) (if (blur) 0xB01E2229.toInt() else 0xF01E2229.toInt()) else if (blur) p.glass else p.glassStrong)
        if (content.islands) fill.setColor(Color.TRANSPARENT)
        window?.let { w -> if (Build.VERSION.SDK_INT >= 31) w.setBackgroundBlurRadius(if (blur) act.dp(26) else 0) }
        content.background = null
        content.shape = GlassDrawable(act.dp(radiusDp).toFloat(), if (content.islands) p.glassStrong else Color.TRANSPARENT, p.dark || incognito, act.density,
            Palette.mix(0xFFFFFF, p.accent and 0xFFFFFF, 0.35f))
    }

    /** Place the pill [bottomPx] above the screen's bottom edge, [sidePx] from the sides. */
    fun place(bottomPx: Int, sidePx: Int) {
        shownY = bottomPx - pad
        val w = window ?: return
        val a = w.attributes
        fullW = act.resources.displayMetrics.widthPixels - sidePx * 2 + pad * 2
        a.width = if (mini || miniAnim?.isRunning == true) a.width else fullW
        if (!hidden && anim?.isRunning != true) a.y = shownY
        w.attributes = a
        kick(300)
    }

    fun setHidden(hide: Boolean) {
        if (hide == hidden) return
        hidden = hide
        idle.removeCallbacks(idleTick)
        if (!hide && idleOn) idle.postDelayed(idleTick, 1300)
        val w = window ?: return
        val from = w.attributes.y
        val to = if (hide) -(frame.height + act.dp(24)) else shownY
        anim?.cancel()
        kick(600)
        anim = ValueAnimator.ofInt(from, to).apply {
            duration = if (hide) 220 else 340
            interpolator = if (hide) PathInterpolator(0.4f, 0f, 1f, 1f) else OvershootInterpolator(0.9f)
            addUpdateListener {
                val a = w.attributes; a.y = it.animatedValue as Int
                try { w.attributes = a } catch (_: Exception) {}
            }
            start()
        }
    }

    val isHiddenNow get() = hidden
    val isMini get() = mini

    fun setMiniText(text: String, color: Int) {
        miniLabel.text = text; miniLabel.setTextColor(color)
        (ring.background as? GradientDrawable)?.setStroke(act.dp(2), color)
        contrast.restore()
    }


    /** Shrink the capsule to a small pill showing just the site — or a circle at its corner — and back. */
    fun setMini(m: Boolean) {
        if (m == mini) return
        mini = m
        val w = window ?: return
        if (fullW == 0) fullW = w.attributes.width
        if (m && content.height > 0) fullH = content.height
        if (fullH == 0) { mini = false; return }
        miniLabel.visibility = View.VISIBLE
        miniLabel.isClickable = m
        // The window keeps its full size the whole time: resizing a window is asynchronous and
        // lagged behind the animation. Touches beside the small capsule go to the page instead.
        if ((content.layoutParams as FrameLayout.LayoutParams).height != fullH) {
            (content.layoutParams as FrameLayout.LayoutParams).height = fullH
            content.requestLayout()
        }
        morph(if (m) 1f else 0f, dock, if (m) 380 else 440,
            if (content.islands) android.animation.TimeInterpolator { smoothStep(it) }
            else if (m) PathInterpolator(0.3f, 0f, 0.2f, 1f) else OvershootInterpolator(1.1f))
    }

    private fun miniH() = act.dp(40).toFloat()
    private fun pillW(): Float {
        val tw = miniLabel.paint.measureText(miniLabel.text.toString()) + act.dp(28)
        return tw.coerceAtLeast(act.dp(120).toFloat()).coerceAtMost((fullW - pad * 2) * 0.62f)
    }
    private fun edgeX() = ((fullW - pad * 2) - miniH()) / 2f

    /** Animate the capsule from wherever it is to the [toMini] / [toDock] state. */
    private fun morph(toMini: Float, toDock: Int, dur: Long, interp: android.animation.TimeInterpolator) {
        miniAnim?.cancel()
        kick(900)
        val fw = (fullW - pad * 2).toFloat()
        val expanded = if (content.islands) content.getChildAt(1).width.toFloat() else fw
        val sw = minOf(content.shapeW, expanded); val sh = minOf(content.shapeH, fullH.toFloat()); val sx = content.shapeX
        val tw = if (toMini == 0f) expanded else if (toDock != 0) miniH() else minOf(pillW(), expanded)
        // Measure once against the final glass width, not the full overlay window.
        if (toMini > 0f && toDock == 0) {
            miniLabel.layoutParams = FrameLayout.LayoutParams(tw.toInt(), MATCH, Gravity.CENTER)
        }
        val th = if (toMini == 0f) fullH.toFloat() else miniH()
        val tx = if (toMini == 0f) 0f else toDock * edgeX()
        val f0 = miniF; val d0 = dockF; val d1 = if (toDock != 0) 1f else 0f
        miniAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = dur
            interpolator = interp
            addUpdateListener {
                val p = it.animatedValue as Float
                content.shapeW = sw + (tw - sw) * p
                content.shapeH = (sh + (th - sh) * p).coerceAtLeast(1f)
                content.shapeX = sx + (tx - sx) * p
                miniF = f0 + (toMini - f0) * p.coerceIn(0f, 1f)
                dockF = d0 + (d1 - d0) * p.coerceIn(0f, 1f)
                content.invalidate()
                styleStep()
            }
            doOnEnd {
                if (!mini) {
                    content.shapeW = Float.MAX_VALUE; content.shapeH = Float.MAX_VALUE; content.shapeX = 0f
                    (content.layoutParams as FrameLayout.LayoutParams).height = WRAP
                    content.requestLayout()
                    miniLabel.visibility = View.GONE
                    content.invalidate()
                }
                contrast.sample()
            }
            start()
        }
    }

    private fun styleStep() {
        if (content.islands) {
            val side = smoothStep(miniF / 0.86f)
            val address = content.getChildAt(1)
            val travel = islandTravel(content.width, address.width.toFloat(),
                content.getChildAt(2).width, act.dp(6)) * side
            for (i in 0..2 step 2) {
                val button = content.getChildAt(i)
                button.translationX = if (button.left < content.width / 2) travel else -travel
                button.scaleX = 1f - 0.42f * side
                button.scaleY = button.scaleX
                button.alpha = 1f - smoothStep(side)
            }
            // Hand the glass surface over early, before the two text layers can overlap.
            content.capsuleAlpha = smoothStep(miniF / 0.32f)
            address.alpha = 1f - content.capsuleAlpha
            content.showShape = miniF > 0f
        } else {
            content.showShape = true
            val rowAlpha = ((0.5f - miniF) / 0.4f).coerceIn(0f, 1f)
            for (i in 0 until content.childCount) content.getChildAt(i).alpha = rowAlpha
        }
        val m = if (content.islands) smoothStep((miniF - 0.28f) / 0.42f)
            else ((miniF - 0.45f) / 0.55f).coerceIn(0f, 1f)
        val labelWasVisible = miniLabel.alpha > 0f
        miniLabel.alpha = m * (1f - dockF).let { (it - 0.3f).coerceAtLeast(0f) / 0.7f }
        ring.alpha = m * ((dockF - 0.5f) / 0.5f).coerceIn(0f, 1f) * 0.85f
        placeLabel()
        // The page can stay static while the capsule changes position.
        if (miniLabel.alpha > 0f && !labelWasVisible) {
            contrast.sample()
        }
    }

    private fun setDock(d: Int) {
        dock = d
        act.getSharedPreferences("bar", 0).edit { putInt("dock", d) }
        morph(1f, d, 460, OvershootInterpolator(1.2f))
    }

    private val labelClip = Rect()

    /** Keep the site label / ring centred on the capsule. */
    private fun placeLabel() {
        // Docking can temporarily shrink the glass below the measured label width.
        val width = miniLabel.width
        val inset = miniLabelInset(width, content.shapeW)
        labelClip.set(inset, 0, width - inset, miniLabel.height)
        miniLabel.clipBounds = if (inset > 0) labelClip else null
        val h = content.height.toFloat()
        val sh = minOf(content.shapeH, h)
        val ty = (h - sh / 2f) - h / 2f
        miniLabel.translationY = ty + content.translationY
        miniLabel.translationX = content.shapeX
        ring.translationY = ty + content.translationY
        ring.translationX = content.shapeX
    }

    /** Height from the screen's bottom edge to the top of the full (not mini) bar. */
    fun fullCoverPx(): Int = shownY + pad + (if (fullH > 0) fullH else content.height)

    /** Screen y of the visible capsule's top edge (full bar or mini pill), null when hidden. */
    fun coverTop(): Int? {
        if (hidden || !isShowing || content.height == 0) return null
        // from the resting position, not the on-screen one (the window may still be sliding in)
        val sh = minOf(content.shapeH, content.height.toFloat())
        val screenH = act.window.decorView.height
        return (screenH - shownY - pad - sh).toInt()
    }

    /** Screen rect of the capsule, or null while the bar is hidden / not laid out. */
    fun capsuleRect(): Rect? {
        if (content.islands || hidden || mini || !isShowing || content.width == 0) return null
        val l = IntArray(2); content.getLocationOnScreen(l)
        return Rect(l[0], l[1], l[0] + content.width, l[1] + content.height)
    }

    /** Fade the capsule out while a sheet grows from it, and back in when it shrinks back. */
    fun fadeContent(show: Boolean) {
        content.animate().cancel()
        content.animate().alpha(if (show) 1f else 0f).setDuration(if (show) 220 else 120).start()
    }

    /** Matte "frosted" lens for the address field inside the capsule (variant A). */
    fun fieldLens(host: View, p: Palette, incognito: Boolean, radiusDp: Float = 25f): Drawable? {
        if (!Lens.supported || Build.VERSION.SDK_INT < 33) return null
        val dk = p.dark || incognito
        val fieldTint = if (incognito) 0.5f else if (dk) 0.42f else 0.38f
        return LensDrawable(host, backdrop, radiusDp, 2f,
            if (incognito) 0xFF22262E.toInt() else if (dk) 0xFF1A1C2B.toInt() else Color.WHITE,
            fieldTint, dk, soft = true)
            .apply { strengthDp = 4f; edgeDp = 10f; chroma = 0f; saturation = 1.2f; rimScale = 0.55f }
    }

    // ── live page copy under the bar ──
    private var liveUntil = 0L
    private var looping = false
    private val pacing = TexturePacing()
    private val pageDraw = ViewTreeObserver.OnDrawListener { pacing.changed() }
    private var observedTree: ViewTreeObserver? = null
    private val frameCb = Choreographer.FrameCallback { tick(it) }
    private var stopMetrics: (() -> Unit)? = null

    override fun onStart() {
        super.onStart()
        stopMetrics = window?.let(Effects::observe)
    }

    override fun onStop() {
        stopMetrics?.invoke()
        stopMetrics = null
        super.onStop()
    }
    private val idle = Handler(Looper.getMainLooper())
    private var idleOn = false
    private val refresh = BarRefresh()

    internal fun switchPage() {
        if (!Lens.supported) return
        val token = backdrop.switchPage()
        contrast.resetPage()
        content.invalidate()
        val decor = act.window.decorView
        decor.doOnPreDraw {
            // Wait for the replacement WebView to submit a frame. A sheet can
            // still be closing, so prime once even if continuous sampling is paused.
            val committed = Runnable {
                if (backdrop.frames.drawn(token) && refresh.resumed) {
                    if (idleOn) kick(900) else captureBand()
                }
            }
            if (decor.isHardwareAccelerated) {
                decor.viewTreeObserver.registerFrameCommitCallback(committed)
            } else decor.postOnAnimation(committed)
        }
        decor.invalidate()
    }

    internal fun sheetVisibility(visible: Boolean) {
        refresh.sheetVisibility(visible)
        updateRefresh()
    }
    private val idleTick = object : Runnable {
        override fun run() {
            if (!idleOn || hidden) return
            if (!looping) captureBand()
            idle.postDelayed(this, 1300)
        }
    }

    /** Sample new page draws during motion, reusing the last texture on static frames. */
    fun kick(ms: Long = 700) {
        if (backdrop.disabled || !Lens.supported || !idleOn || (hidden && anim?.isRunning != true)) return
        pacing.changed()
        liveUntil = maxOf(liveUntil, SystemClock.uptimeMillis() + ms)
        if (!looping) { looping = true; Choreographer.getInstance().postFrameCallback(frameCb) }
    }

    fun setIdleRefresh(on: Boolean) {
        refresh.resumed = on
        updateRefresh()
    }

    private fun updateRefresh() {
        if (!Lens.supported || idleOn == refresh.enabled) return
        idleOn = refresh.enabled
        idle.removeCallbacks(idleTick)
        observedTree?.takeIf { it.isAlive }?.removeOnDrawListener(pageDraw)
        observedTree = null
        if (idleOn) {
            observedTree = act.window.decorView.viewTreeObserver.also { it.addOnDrawListener(pageDraw) }
            idle.post(idleTick)
        } else {
            Choreographer.getInstance().removeFrameCallback(frameCb)
            looping = false
            liveUntil = 0
        }
    }

    private fun tick(frameTime: Long) {
        if (hidden && anim?.isRunning != true) {
            looping = false
            return
        }
        val more = SystemClock.uptimeMillis() < liveUntil
        if (!more || pacing.ready(frameTime, Effects.copyFps)) captureBand()
        if (more) Choreographer.getInstance().postFrameCallback(frameCb) else looping = false
    }

    private fun captureBand() {
        if (!isShowing || frame.visibility != View.VISIBLE || window?.decorView?.visibility != View.VISIBLE) return
        val dv = act.window.decorView
        val h = dv.height; val w = dv.width
        if (h <= 0 || w <= 0) return
        val wh = maxOf(frame.height, act.dp(80))
        val top = (h - maxOf(shownY, 0) - wh - act.dp(36)).coerceAtLeast(0)
        if (backdrop.disabled) return
        val start = SystemClock.uptimeMillis()
        backdrop.capture(Rect(0, top, w, h)) { ok ->
            if (ok) contrast.sample()
            pacing.copied(SystemClock.uptimeMillis() - start, ok)
        }
    }

    override fun dismiss() { setIdleRefresh(false); liveUntil = 0; super.dismiss() }

    override fun onBackPressed() { act.onBackPressed() }
}

fun toast(ctx: Context, s: String) = Toast.makeText(ctx, s, Toast.LENGTH_SHORT).show()

/** Small helper to fade-swap a label's text. */
fun TextView.swapText(t: CharSequence) {
    if (text.toString() == t.toString()) return
    animate().cancel()
    animate().alpha(0f).setDuration(80).withEndAction {
        text = t
        animate().alpha(1f).setDuration(140).start()
    }.start()
}

@Suppress("unused")
private fun absf(x: Float) = abs(x)

internal fun View.rotateIn(wide: Boolean) {
    animate().cancel()
    alpha = 0.35f
    translationX = if (wide) dp(24).toFloat() else 0f
    translationY = if (wide) 0f else dp(20).toFloat()
    animate().alpha(1f).translationX(0f).translationY(0f).setDuration(580)
        .setInterpolator(PathInterpolator(0.2f, 0f, 0.2f, 1f)).start()
}
