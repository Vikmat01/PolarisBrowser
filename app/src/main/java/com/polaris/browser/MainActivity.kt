package com.polaris.browser

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.PictureInPictureParams
import android.app.SearchManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.net.http.SslError
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.text.Editable
import android.text.TextWatcher
import android.util.Rational
import android.util.TypedValue
import android.view.*
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.*
import android.widget.*
import androidx.core.content.edit
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import androidx.core.graphics.toColorInt
import androidx.core.net.toUri
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.get
import androidx.core.view.size
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.concurrent.thread
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

internal const val GPC_JS = "try{Object.defineProperty(Navigator.prototype,'globalPrivacyControl',{get:function(){return true},configurable:true});Object.defineProperty(Navigator.prototype,'doNotTrack',{get:function(){return '1'},configurable:true})}catch(e){}"

/** Ask for the display's fastest mode (120 Hz on most phones); some vendors keep apps at 60 Hz otherwise. */
fun requestMaxRefresh(w: android.view.Window) {
    try {
        val d = if (android.os.Build.VERSION.SDK_INT >= 30) w.context.display ?: return
            else w.windowManager.defaultDisplay
        val cur = d.mode
        val best = d.supportedModes
            .filter { it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight }
            .maxByOrNull { it.refreshRate } ?: return
        w.attributes = w.attributes.apply { preferredDisplayModeId = best.modeId }
    } catch (_: Exception) {}
}

/** Decide at touch-down so reaching the page top mid-scroll cannot start a refresh. */
class VerticalSwipeRefresh(ctx: android.content.Context) : SwipeRefreshLayout(ctx) {
    private val pull = RefreshGesture(ViewConfiguration.get(ctx).scaledTouchSlop.toFloat(), ctx.dp(48).toFloat())

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> pull.start(e.x, e.y, !canChildScrollUp())
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP -> pull.cancel()
            MotionEvent.ACTION_MOVE -> if (!pull.accept(e.x, e.y, e.pointerCount)) return false
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> pull.cancel()
        }
        return super.onInterceptTouchEvent(e)
    }
}

class MainActivity : Activity() {

    internal lateinit var prefs: Prefs
    internal lateinit var db: Db
    internal val split = SplitTabs(this)
    internal val tabLifecycle = TabLifecycle(this)
    internal var autoRun: AutoRun? = null
    internal val tabs = mutableListOf<Tab>()
    internal var cur: Tab? = null
    internal val main = Handler(Looper.getMainLooper())
    internal var p: Palette = Palette.DARK

    // chrome
    internal lateinit var root: FrameLayout
    private lateinit var statusScrim: View
    private lateinit var swipe: SwipeRefreshLayout
    internal lateinit var holder: FrameLayout
    private lateinit var progress: View
    internal lateinit var barWrap: FrameLayout
    private lateinit var bar: LinearLayout
    private lateinit var addrIcon: ImageView
    private lateinit var addrText: TextView
    private lateinit var readerBtn: ImageView
    private lateinit var tabsCount: TextView
    private lateinit var backBtn: ImageView
    private var editPanel: FrameLayout? = null
    private var findBar: LinearLayout? = null

    internal var statusTop = 0
    private var navBottom = 0
    private var tappableBottom = 0
    private var navigationMode = "auto"
    private var navLeft = 0
    private var navRight = 0
    private val handleHeight get() = dp(30)
    private var imeBottom = 0
    private var barMode = 0 // 0 full, 1 mini capsule, 2 hidden by swipe
    private var barHandle: View? = null
    private var barIncognito: Boolean? = null
    internal lateinit var glassBar: GlassBar
    internal val scripts by lazy { ScriptStore(this) }
    private val scriptHandlers = java.util.WeakHashMap<WebView, androidx.webkit.ScriptHandler>()
    private lateinit var addrField: LinearLayout
    private lateinit var tabsBtn: FrameLayout
    private lateinit var moreBtn: ImageView

    // video
    internal var videoFrame: VideoFrame? = null
    private var videoCallback: WebChromeClient.CustomViewCallback? = null
    private var videoControls: VideoTools? = null
    private var videoSize = Rational(16, 9)
    private var speedIdx = 0
    private val speeds = floatArrayOf(1f, 1.25f, 1.5f, 1.75f, 2f, 0.5f, 0.75f)

    // pending
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    internal val prompts = PromptGate()
    private val blockedUnsaved = HitCounts()
    internal var desktopUa = ""
    internal var mobileUa = ""
    internal val readabilityJs by lazy { assets.open("Readability.js").bufferedReader().readText() }
    private val readerableJs by lazy { assets.open("Readability-readerable.js").bufferedReader().readText() }

    companion object {
        const val REQ_FILE = 11

        val VIDEO_EXT = Regex(".*\\.(mp4|webm|mkv|m3u8|mov|m4v|3gp)(\\?.*)?$", RegexOption.IGNORE_CASE)
    }

    // ───────────────────────── lifecycle ─────────────────────────

    private var welcomeSheet: GlassSheet? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        (application as PolarisApp).choice = intent.getStringExtra("lang") ?: "en"
        requestMaxRefresh(window)
        prefs = Prefs(this)
        prefs.homeAnim = false
        Effects.configure(this, prefs.effects)
        if (!prefs.sp.contains("welcomeExisting")) {
            prefs.sp.edit { putBoolean("welcomeExisting", prefs.sp.contains("session")) }
        }
        db = Db(this)
        p = Palette.forPrefs(this, prefs)
        Palette.cur = p
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        AdBlocker.init(this, prefs)
        Incog.cleanStartup()
        Downloader.reconcile(this, db)
        buildUi()
        android.os.Trace.beginSection("Polaris.restoreSession")
        try { restoreSession() } finally { android.os.Trace.endSection() }
        handleIntent(intent, fresh = true)
        if (tabs.isEmpty()) newTab(null, false)
        main.postDelayed({
            val key = intent.getStringExtra("screen")
            fun l(en:String, ru:String, es:String) = when(interfaceLanguage) { "ru" -> ru; "es" -> es; else -> en }
            val names = listOf(l("The Alps","Альпы","Los Alpes"),l("Lake Como","Озеро Комо","Lago de Como"),l("Verona","Верона","Verona"),l("Milan","Милан","Milán"))
            fun page(t:Tab,i:Int) {
                val url="https://atlas.test/$i"
                val color=listOf("#45749e","#168682","#b86146","#854d91")[i]
                val html="""<meta name="viewport" content="width=device-width"><title>${names[i]}</title><style>body{background:linear-gradient(155deg,$color,#091322);color:white;margin:0;padding:7vw;font:15px sans-serif;height:110vh}h1{font-size:10vw;margin:14vw 0 2vw}b{letter-spacing:5px}svg{width:100%;margin-top:5vw}</style><b>ATLAS　 /　 0${i+1}</b><h1>${names[i]}</h1>${l("Northern Italy","Север Италии","Norte de Italia")}<svg viewBox="0 0 400 240"><circle cx="280" cy="90" r="52" fill="#ffdeb4"/><path fill="#bedadb" d="M0 180L110 40L210 156L260 100L400 190V240H0"/><path fill="#467484" d="M0 155L80 110L200 200L340 80L400 140V240H0"/><path fill="#132f4a" d="M0 160L160 214L400 140V240H0"/></svg>"""
                t.web?.loadDataWithBaseURL(url,html,"text/html","UTF-8",url)
            }
            when(key) {
                "appearance","backups" -> startActivity(Intent(this,SettingsActivity::class.java).putExtra("screen",key))
                "welcome" -> showWelcome(Welcome.FIRST)
                "video" -> PlayerActivity.open(this,"asset:///orbit.mp4",null,"Orbit",null,null)
                "tabs" -> {
                    val demo=names.mapIndexed { i,name -> Tab(100L+i,false,"https://atlas.test/$i").apply {
                        title=name
                        group=if(i<2) l("Nature","Природа","Naturaleza") else l("Cities","Города","Ciudades")
                        groupColor=if(i<2) 2 else 4
                        thumb=android.graphics.Bitmap.createBitmap(360,580,android.graphics.Bitmap.Config.ARGB_8888).also { b ->
                            val c=android.graphics.Canvas(b)
                            c.drawColor(android.graphics.Color.parseColor(listOf("#45749e","#168682","#b86146","#854d91")[i]))
                            val p=android.graphics.Paint(1).apply {color=0xffffdeb4.toInt()}
                            c.drawCircle(240f,170f,50f,p)
                            for(k in 0..2) {
                                p.color=listOf(0xffbedadb.toInt(),0xff467484.toInt(),0xff132f4a.toInt())[k]
                                c.drawPath(android.graphics.Path().apply { moveTo(0f,260f+50*k);lineTo(100f+95*k,130f+65*k);lineTo(360f,320f+30*k);lineTo(360f,580f);lineTo(0f,580f);close() },p)
                            }
                        }
                    }}.toMutableList()
                    showTabs(demo,demo.first())
                }
                "shield" -> {
                    val t=cur!!
                    page(t,0)
                    main.postDelayed({
                        val demo=Tab(88,false,"https://atlas.test")
                        listOf(8,3,1).forEachIndexed { i,n -> repeat(n) { demo.hits.record(Hit.entries[i]) } }
                        showProtection(demo)
                    },1700)
                }
                "scripts" -> {
                    listOf(l("Reading mode","Для чтения","Modo de lectura"),l("Night palette","Ночная палитра","Paleta nocturna"),l("Larger headings","Крупные заголовки","Títulos grandes")).forEachIndexed { i,name ->
                        val tag=if(i==0) "UserScript" else "UserStyle"
                        UserScripts.parse("// ==$tag==\n// @name $name\n// @match https://atlas.test/*\n// @version 1.0\n// ==/$tag==\n")?.let { scripts.save(it) }
                    }
                    showScripts()
                }
                "split" -> {
                    val left=cur!!
                    val right=newTab(null,false,background=true)
                    split.start(right)
                    main.postDelayed({page(left,0);page(right,1)},600)
                }
            }
        }, 2900)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action != Intent.ACTION_MAIN) welcomeSheet?.dismiss()
        handleIntent(intent, fresh = false)
        if (intent.action == Intent.ACTION_MAIN) root.post { maybeWelcome() }
    }

    private fun maybeWelcome() {
        if(intent.hasExtra("screen")) return
        if (isFinishing || isDestroyed || welcomeSheet != null) return
        val sp = prefs.sp
        val kind = welcomeFor(sp.getInt("welcomeEdition", 0), sp.getBoolean("welcomeExisting", false),
            intent?.action == Intent.ACTION_MAIN) ?: return
        welcomeSheet = showWelcome(kind).apply { setOnDismissListener { welcomeSheet = null } }
        sp.edit { putInt("welcomeEdition", WELCOME_EDITION) }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) tabLifecycle.cancelPreview()
        else cur?.let { tabLifecycle.queuePreview(it) }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> tabLifecycle.cancelPreview()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> cur?.let { tabLifecycle.queuePreview(it) }
        }
        autoRun?.let { it.cancel(); return true }
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) cur?.restoreUrl = null
        if (::glassBar.isInitialized) glassBar.kick(if (ev.actionMasked == MotionEvent.ACTION_UP) 900 else 400)
        return super.dispatchTouchEvent(ev)
    }

    private var stopMetrics: (() -> Unit)? = null
    private fun updateEffects() {
        glassBar.kick(300)
        tabs.filter { it.isHome && it.web != null }.forEach { feedHome(it) }
    }

    override fun onResume() {
        super.onResume()
        navigationMode = prefs.navigationMode
        layoutPage()
        Effects.configure(this, prefs.effects)
        Effects.onChange = ::updateEffects
        stopMetrics = Effects.observe(window)
        samplingActive = true
        scheduleSample(320)
        acceptRestoredTabs()
        updateChrome()
        if (::glassBar.isInitialized) { glassBar.setIdleRefresh(true); glassBar.kick(800) }
        split.other?.web?.onResume()
        cur?.web?.onResume()
        checkTheme()
        // settings may have changed
        swipe.isEnabled = prefs.pullToRefresh
        tabs.forEach { t -> t.web?.let { applySettings(it, t) } }
        updateEffects()
        AutoRun.resume(this)
    }

    override fun onPause() {
        Performance.pauseManual(this)
        tabLifecycle.cancelPreview()
        autoRun?.let {
            val interactive = getSystemService(android.os.PowerManager::class.java).isInteractive
            it.cancel(if (interactive) "activity_paused" else "screen_off")
        }
        super.onPause()
        Effects.onChange = null
        stopMetrics?.invoke()
        stopMetrics = null
        samplingActive = false
        main.removeCallbacks(sampleRunnable)
        sampleAt = 0L
        if (::glassBar.isInitialized) glassBar.setIdleRefresh(false)
        if (!isInPictureInPictureMode) cur?.web?.onPause()
        split.other?.web?.onPause()
        saveSession()
        flushBlocked()
        CookieManager.getInstance().flush()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        when {
            level == android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> tabLifecycle.onUiHidden()
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> tabLifecycle.trim(true)
        }
    }

    override fun onDestroy() {
        split.exit()
        tabLifecycle.dispose()
        welcomeSheet?.dismiss()
        if (::glassBar.isInitialized) try { glassBar.dismiss() } catch (_: Exception) {}
        prompts.current?.let { prompts.finish(it, false) }
        holder.removeAllViews()
        tabs.forEach { it.access.replace(emptyMap()); it.web?.destroy(); it.web = null }
        Incog.wipe()
        super.onDestroy()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (videoFrame != null) enterPip()
    }

    override fun onPictureInPictureModeChanged(inPip: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(inPip, newConfig)
        videoControls?.conceal(true)
        if (!inPip && lifecycleStopped) cur?.web?.evaluateJavascript("document.querySelectorAll('video').forEach(v=>v.pause())", null)
    }

    private var lifecycleStopped = false
    override fun onStop() { super.onStop(); lifecycleStopped = true }
    override fun onStart() { super.onStart(); lifecycleStopped = false }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        autoRun?.let { it.cancel("back"); return }
        when {
            videoFrame != null -> videoCallback?.onCustomViewHidden() ?: hideVideo()
            editPanel != null -> closeEdit()
            findBar != null -> closeFind()
            split.other != null -> split.exit()
            cur?.web?.canGoBack() == true -> cur!!.web!!.goBack()
            cur != null && cur!!.parentId != -1L && tabs.any { it.id == cur!!.parentId } -> closeTab(cur!!)
            else -> moveTaskToBack(true)
        }
    }

    // ───────────────────────── intents ─────────────────────────

    private fun handleIntent(i: Intent?, fresh: Boolean) {
        i ?: return
        val target: String = when (i.action) {
            // other apps may only hand us web pages: never javascript:, file: or data:
            Intent.ACTION_VIEW -> i.dataString?.takeIf { isWebUrl(it) }
            Intent.ACTION_WEB_SEARCH -> i.getStringExtra(SearchManager.QUERY)?.let { resolveFromApp(it) }
            Intent.ACTION_SEND -> i.getStringExtra(Intent.EXTRA_TEXT)?.let { txt ->
                Regex("https?://\\S+").find(txt)?.value ?: resolveFromApp(txt)
            }
            else -> null
        } ?: return
        val c = cur
        if (i.action == Intent.ACTION_VIEW && i.getBooleanExtra("openPrivate", false)) {
            newTab(target, true)
            return
        }
        if (c != null && c.isHome && !c.incognito && (c.web?.canGoBack() != true)) load(c, target)
        else newTab(target, false, parent = -2)
    }

    private fun resolveFromApp(text: String): String =
        resolve(text).let { if (it.isEmpty() || isWebUrl(it)) it else prefs.searchUrl(text) }

    // ───────────────────────── theme ─────────────────────────

    internal fun checkTheme() {
        val np = Palette.forPrefs(this, prefs)
        if (np.key != p.key) {
            p = np
            Palette.cur = p
            rebuildChrome()
            tabs.filter { it.isHome }.forEach { feedHome(it) }
        }
        applySystemBars()
    }

    private fun applySystemBars() {
        val t = cur
        val c = WindowInsetsControllerCompat(window, window.decorView)
        val home = t?.isHome == true
        val tc = t?.themeColor
        val scrimColor = when {
            home -> Color.TRANSPARENT
            tc != null -> tc
            t?.incognito == true -> 0xFF14171D.toInt()
            else -> p.bg
        }
        val darkTop = when {
            home -> p.dark || t?.incognito == true
            tc != null -> isDarkColor(tc)
            t?.incognito == true -> true
            else -> p.dark
        }
        c.isAppearanceLightStatusBars = !darkTop
        c.isAppearanceLightNavigationBars = !(p.dark || t?.incognito == true)
        root.setBackgroundColor(p.bg)
        statusScrim.setBackgroundColor(scrimColor)
    }

    private fun isDarkColor(c: Int): Boolean = Palette.luma(c) < 140

    // ── status bar follows the page: sample the colour right under it ──
    private var samplingActive = false
    private var sampleAt = 0L
    private val sampleRunnable = object : Runnable {
        override fun run() {
            if (android.os.SystemClock.uptimeMillis() < sampleAt) {
                main.postAtTime(this, sampleAt)
                return
            }
            sampleAt = 0L
            sampleTop()
        }
    }

    internal fun scheduleSample(delay: Long) {
        val next = android.os.SystemClock.uptimeMillis() + delay
        // Scrolling extends the deadline without removing and reposting on every frame.
        if (sampleAt == 0L || next < sampleAt) {
            if (sampleAt != 0L) main.removeCallbacks(sampleRunnable)
            main.postAtTime(sampleRunnable, next)
        }
        sampleAt = next
    }

    private fun sampleTop() {
        if (!samplingActive) return
        val t = cur ?: return
        if (t.isHome || videoFrame != null || editPanel != null || statusTop <= 0 || isInPictureInPictureMode) return
        val w = root.width
        if (w <= 0) return
        val y = statusTop + dp(4)
        val bmp = createBitmap(48, 2, Bitmap.Config.ARGB_8888)
        try {
            android.view.PixelCopy.request(window, android.graphics.Rect(0, y, w, y + dp(3)), bmp, { res ->
                if (res != android.view.PixelCopy.SUCCESS || cur !== t) return@request
                // most common colour wins (ignores logos/text in the header row)
                val counts = HashMap<Int, Int>()
                val sums = HashMap<Int, IntArray>()
                for (yy in 0 until bmp.height) for (x in 0 until bmp.width) {
                    val c = bmp[x, yy]
                    val key = ((Color.red(c) shr 4) shl 8) or ((Color.green(c) shr 4) shl 4) or (Color.blue(c) shr 4)
                    counts[key] = (counts[key] ?: 0) + 1
                    val a = sums.getOrPut(key) { IntArray(3) }
                    a[0] += Color.red(c); a[1] += Color.green(c); a[2] += Color.blue(c)
                }
                val best = counts.maxByOrNull { it.value } ?: return@request
                val a = sums[best.key]!!
                val n = best.value
                val col = Color.rgb(a[0] / n, a[1] / n, a[2] / n)
                if (t.themeColor != col) { t.themeColor = col; applySystemBars() }
            }, main)
        } catch (_: Exception) {}
    }

    // ───────────────────────── UI ─────────────────────────

    private fun buildUi() {
        root = FrameLayout(this)
        root.setBackgroundColor(p.bg)

        swipe = VerticalSwipeRefresh(this)
        holder = FrameLayout(this)
        swipe.addView(holder, ViewGroup.LayoutParams(MATCH, MATCH))
        swipe.setOnChildScrollUpCallback { _, _ ->
            val t = cur
            split.other != null || t == null || t.isHome || t.web?.canScrollVertically(-1) != false
        }
        swipe.setOnRefreshListener { cur?.web?.reload(); main.postDelayed({ swipe.isRefreshing = false }, 700) }
        swipe.setProgressBackgroundColorSchemeColor(if (p.dark) 0xFF1C2133.toInt() else Color.WHITE)
        swipe.setColorSchemeColors(p.accent)
        root.addView(swipe, FrameLayout.LayoutParams(MATCH, MATCH))

        statusScrim = View(this)
        root.addView(statusScrim, FrameLayout.LayoutParams(MATCH, 0, Gravity.TOP))

        progress = View(this).apply { pivotX = 0f; scaleX = 0f; alpha = 0f }
        paintProgress()
        root.addView(progress, FrameLayout.LayoutParams(MATCH, dp(3), Gravity.TOP))

        // Activity-side host for the find bar (needs keyboard focus).
        barWrap = FrameLayout(this)
        root.addView(barWrap, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))

        glassBar = GlassBar(this)
        glassBar.onSwipeDown = { setBarMode(2) }
        glassBar.onMiniTap = { setBarMode(0) }
        buildBar()

        root.setOnApplyWindowInsetsListener { _, ins ->
            val wi = WindowInsetsCompat.toWindowInsetsCompat(ins, root)
            val sides = wi.getInsets(WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.navigationBars())
            sideInset = maxOf(sides.left, sides.right)
            statusTop = wi.getInsets(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout()).top
            val nav = wi.getInsets(WindowInsetsCompat.Type.navigationBars())
            navLeft = nav.left
            navRight = nav.right
            navBottom = nav.bottom
            tappableBottom = wi.getInsets(WindowInsetsCompat.Type.tappableElement()).bottom
            imeBottom = if (wi.isVisible(WindowInsetsCompat.Type.ime()))
                wi.getInsets(WindowInsetsCompat.Type.ime()).bottom else 0
            layoutInsets()
            if (::glassBar.isInitialized) { glassBar.setHidden(barMode == 2 || imeBottom > 0); updateHandle() }
            ins
        }
        setContentView(root)
        root.post {
            if (isFinishing || isDestroyed) return@post
            try { glassBar.show() } catch (_: Exception) {}
            placeBar()
            maybeWelcome()
        }
        applySystemBars()
    }

    private fun paintProgress() {
        val a = p.accent
        progress.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf((a and 0x00FFFFFF) or 0x66000000, a, Color.WHITE and 0xCCFFFFFF.toInt())).apply { cornerRadius = dp(2).toFloat() }
    }

    private var splitBar = false
    private var sideInset = 0

    private fun placeBar() {
        if (::glassBar.isInitialized) glassBar.place(navBottom + dp(10), dp(12) + if (splitBar) sideInset else 0)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!canSplit()) split.exit()
        if (splitBar != useIslands() && ::glassBar.isInitialized) {
            if (barMode == 1) setBarMode(0)
            buildBar()
            with(glassBar.content) {
                for (i in 0 until childCount) getChildAt(i).rotateIn(splitBar)
            }
        }
        main.post { placeBar() }
    }

    private var edgeHome = false

    private fun layoutPage() {
        val full = videoFrame != null
        val buttons = PageInsets.buttonArea(navigationMode, navBottom, tappableBottom, dp(36))
        val safe = PageInsets.resolve(navLeft, navRight, navBottom, imeBottom,
            if (barMode == 2) handleHeight else 0, full, buttons)
        val top = if (full || edgeHome) 0 else statusTop
        val lp = swipe.layoutParams as FrameLayout.LayoutParams
        if (lp.topMargin == top && lp.bottomMargin == safe.bottom &&
            lp.leftMargin == safe.left && lp.rightMargin == safe.right) return
        lp.setMargins(safe.left, top, safe.right, safe.bottom)
        swipe.requestLayout()
    }

    private fun layoutInsets() {
        val full = videoFrame != null
        edgeHome = split.other == null && cur?.isHome == true
        (statusScrim.layoutParams as FrameLayout.LayoutParams).height = if (full) 0 else statusTop
        statusScrim.requestLayout()
        layoutPage()
        (progress.layoutParams as FrameLayout.LayoutParams).topMargin = statusTop
        progress.requestLayout()
        val lpw = barWrap.layoutParams as FrameLayout.LayoutParams
        lpw.bottomMargin = maxOf(navBottom, imeBottom)
        barWrap.layoutParams = lpw
        editPanel?.setPadding(0, statusTop, 0, maxOf(navBottom, imeBottom))
        placeBar()
    }

    private fun useIslands() = resources.configuration.run {
        orientation == Configuration.ORIENTATION_LANDSCAPE && screenWidthDp >= 480
    }

    private fun buildBar() {
        splitBar = useIslands()
        glassBar.layoutIslands(splitBar)
        val size = if (splitBar) 42 else 50
        val glyph = if (splitBar) 18 else 22
        glassBar.content.removeAllViews()
        barIncognito = null
        lastCount = -1
        bar = hbox(this).apply { setPadding(dp(7), dp(7), dp(7), dp(7)) }
        backBtn = iconButton(this, Ic.BACK, size, glyph) { onBackPressed() }
        backBtn.setOnLongClickListener { showHistoryStack(); true }
        if (!splitBar) bar.addView(backBtn)

        val addr = hbox(this).apply {
            background = ripple(this@MainActivity, rounded(this@MainActivity, p.field, 22f), 22f)
            setPadding(dp(13), 0, dp(4), 0)
            setOnClickListener { openEdit() }
            setOnLongClickListener { copyUrl(); true }
            pressable(0.97f)
        }
        addrField = addr
        addrIcon = ImageView(this).apply {
            setOnClickListener { showSiteInfo() }
            setPadding(dp(1), dp(1), dp(1), dp(1))
        }
        addr.addView(addrIcon, lp(dp(20), dp(20)).apply { marginEnd = dp(10) })
        addrText = label(this, "", if (splitBar) 14f else 15.5f, p.text, true).apply { maxLines = 1; gravity = Gravity.CENTER_VERTICAL }
        addr.addView(addrText, lp(0, MATCH, 1f))
        readerBtn = iconButton(this, Ic.READER, 36, 20, p.accent) { openReader() }.apply { visibility = View.GONE }
        addr.addView(readerBtn)
        if (!splitBar) bar.addView(addr, lp(0, dp(50), 1f).apply { marginStart = dp(6); marginEnd = dp(6) })

        tabsCount = TextView(this).apply {
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
            includeFontPadding = false
            setTextColor(p.text)
            background = GradientDrawable().apply { cornerRadius = dp(7).toFloat(); setStroke(dp(2), p.text) }
        }
        val tc = FrameLayout(this).apply {
            background = ripple(this@MainActivity, null, 22f)
            setOnClickListener { showTabs() }
            setOnLongClickListener { newTab(null, cur?.incognito == true); true }
            pressable(0.84f)
        }
        tabsBtn = tc
        tc.addView(tabsCount, FrameLayout.LayoutParams(dp(23), dp(23), Gravity.CENTER))
        if (splitBar) bar.setPadding(0, 0, 0, 0)
        bar.addView(tc, lp(dp(size), dp(size)).apply { if (!splitBar) marginEnd = dp(6) })
        moreBtn = iconButton(this, Ic.MORE, size, glyph) { showMenu() }
        bar.addView(moreBtn)

        if (splitBar) {
            val h = dp(size)
            glassBar.content.addView(backBtn, FrameLayout.LayoutParams(h, h, Gravity.START))
            glassBar.content.addView(addr, FrameLayout.LayoutParams(WRAP, h, Gravity.CENTER))
            glassBar.content.addView(bar, FrameLayout.LayoutParams(WRAP, h, Gravity.END))
        } else glassBar.content.addView(bar, FrameLayout.LayoutParams(MATCH, WRAP))
        glassBar.setStyle(p, false)
        updateChrome()
    }

    internal fun rebuildChrome() {
        root.setBackgroundColor(p.bg)
        swipe.setProgressBackgroundColorSchemeColor(if (p.dark) 0xFF1C2133.toInt() else Color.WHITE)
        swipe.setColorSchemeColors(p.accent)
        paintProgress()
        buildBar()
        findBar?.let { closeFind() }
        applySystemBars()
    }

    private var lastCount = -1

    internal fun updateChrome() {
        val t = cur ?: return
        if (barMode == 1) { if (t.isHome) setBarMode(0) else refreshMiniText() }
        if (Incog.isSecure(window) != t.incognito) Incog.secure(window, t.incognito)
        val n = tabs.count { it.incognito == t.incognito }
        tabsCount.text = if (n > 99) ":)" else n.toString()
        if (lastCount != -1 && lastCount != n) tabsCount.pop()
        lastCount = n
        val fg = if (t.incognito) Color.WHITE else p.text
        if (barIncognito != t.incognito) {
            barIncognito = t.incognito
            glassBar.setStyle(p, t.incognito)
            (tabsCount.background as GradientDrawable).setStroke(dp(2), fg)
            tabsCount.setTextColor(fg)
            addrField.background = ripple(this, glassBar.fieldLens(addrField, p, t.incognito)
                ?: rounded(this, if (splitBar) p.glassStrong else if (t.incognito) 0x26FFFFFF else p.field, 25f), 25f)
            // round matte backings under the bar icons
            if (splitBar) {
                bar.background = glassBar.fieldLens(bar, p, t.incognito, 21f)
                    ?: glass(this, 21f, p, strong = true)
                tabsBtn.background = ripple(this, null, 21f)
                moreBtn.background = ripple(this, null, 21f)
            }
            for (v in if (splitBar) listOf(backBtn) else listOf<View>(backBtn, tabsBtn, moreBtn)) {
                v.background = ripple(this, glassBar.fieldLens(v, p, t.incognito, 25f)
                    ?: rounded(this, if (splitBar) p.glassStrong else if (t.incognito) 0x26FFFFFF else p.field, 25f), 25f)
            }
            for (i in 0 until bar.childCount) {
                ((bar.getChildAt(i) as? ImageView)?.drawable as? IconDrawable)?.tint(fg)
            }
        }
        (backBtn.drawable as? IconDrawable)?.tint(if (t.web?.canGoBack() == true || t.parentId != -1L) fg else (fg and 0x55FFFFFF))
        if (t.isHome) {
            addrIcon.contentDescription = tr(R.string.ui_search)
            addrText.swapText(tr(R.string.ui_search))
            addrText.setTextColor(if (t.incognito) 0xB3FFFFFF.toInt() else p.dim)
            addrIcon.setImageDrawable(icon(this, if (t.incognito) Ic.INCOGNITO else Ic.SEARCH, if (t.incognito) Color.WHITE else p.accent))
        } else {
            addrText.swapText(t.host.ifEmpty { t.url })
            addrText.setTextColor(fg)
            val secure = t.url.startsWith("https://")
            addrIcon.contentDescription = tr(R.string.ui_site_protection_and_connection_details)
            val shieldOn = prefs.adblock && !siteAllowed(t, t.host)
            addrIcon.setImageDrawable(
                when {
                    t.blocked > 0 && shieldOn -> icon(this, Ic.SHIELD, 0xFF2FBF71.toInt())
                    t.incognito -> icon(this, Ic.INCOGNITO, Color.WHITE)
                    secure -> icon(this, Ic.LOCK, p.dim)
                    else -> icon(this, Ic.GLOBE, 0xFFE0A030.toInt())
                }
            )
        }
        val rv = if (t.readerable && !t.isHome) View.VISIBLE else View.GONE
        if (readerBtn.visibility != rv) { readerBtn.visibility = rv; if (rv == View.VISIBLE) readerBtn.pop() }
        setLoadProgress(t.progress)
        if (edgeHome != (split.other == null && t.isHome)) layoutInsets()
        applySystemBars()
    }

    private fun setLoadProgress(v: Int) {
        if (v >= 100 && progress.alpha == 0f) return
        if (v >= 100) {
            progress.animate().scaleX(1f).setDuration(150).withEndAction {
                progress.animate().alpha(0f).setDuration(250).start()
            }.start()
        } else {
            progress.alpha = 1f
            progress.animate().scaleX(maxOf(0.08f, v / 100f)).setDuration(200).setInterpolator(EASE_OUT).start()
        }
    }

    internal fun showBar(show: Boolean, force: Boolean = false) {
        if (show) {
            if (barMode == 2 && !force) return
            setBarMode(0)
        } else {
            if (!prefs.autoHideBar) return
            if (barMode == 0 && cur?.isHome != true) setBarMode(1)
        }
    }

    internal fun setBarMode(m: Int) {
        if (m == barMode) return
        barMode = m
        when (m) {
            0 -> { glassBar.setMini(false); glassBar.setHidden(imeBottom > 0) }
            1 -> { refreshMiniText(); glassBar.setHidden(imeBottom > 0); glassBar.setMini(true) }
            2 -> glassBar.setHidden(true)
        }
        updateHandle()
    }

    private fun refreshMiniText() {
        val t = cur ?: return
        val h = t.host.removePrefix("www.").ifEmpty { tr(R.string.ui_search) }
        glassBar.setMiniText((if (t.incognito) "◐ " else "") + h, if (t.incognito) Color.WHITE else p.text)
    }

    /** Small pill at the bottom edge while the bar is swiped away: swipe up or tap to bring it back. */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private fun updateHandle() {
        layoutPage()
        val want = barMode == 2 && imeBottom == 0 && videoFrame == null
        if (want && barHandle == null) {
            val h = FrameLayout(this)
            h.addView(View(this).apply {
                background = GradientDrawable().apply {
                    cornerRadius = dp(3).toFloat(); setColor(0x8C6E6E78.toInt()); setStroke(1, 0x66FFFFFF)
                }
            }, FrameLayout.LayoutParams(dp(72), dp(6), Gravity.CENTER))
            var y0 = 0f
            h.setOnTouchListener { _, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { y0 = e.rawY; true }
                    MotionEvent.ACTION_UP -> {
                        if (y0 - e.rawY > dp(12) || kotlin.math.abs(y0 - e.rawY) < dp(8)) setBarMode(0)
                        true
                    }
                    else -> true
                }
            }
            h.alpha = 0f
            root.addView(h, FrameLayout.LayoutParams(dp(150), handleHeight, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = navBottom })
            h.animate().alpha(1f).setStartDelay(180).setDuration(220).start()
            barHandle = h
        } else if (!want && barHandle != null) {
            val h = barHandle!!; barHandle = null
            h.animate().alpha(0f).setStartDelay(0).setDuration(150).withEndAction { root.removeView(h) }.start()
        } else barHandle?.let { (it.layoutParams as FrameLayout.LayoutParams).bottomMargin = navBottom; it.requestLayout() }
    }

    internal val httpOk = HashSet<String>()
    private fun flushBlocked() {
        val changes = Hit.entries.associateWith { blockedUnsaved.take(it).toLong() }
        val sum = changes.values.sum()
        if (sum == 0L) return
        prefs.sp.edit {
            putLong("blockedTotal", prefs.blockedTotal + sum)
            changes.forEach { (hit, n) ->
                val key = "hits_" + hit.name
                putLong(key, prefs.sp.getLong(key, 0) + n)
            }
        }
    }

    internal fun siteAllowed(t: Tab, host: String?): Boolean {
        if (host.isNullOrEmpty()) return false
        return matchingSite(host, if (t.incognito) t.privateExceptions else prefs.exceptions()) != null
    }

    // ───────────────────────── WebView ─────────────────────────

    internal fun createWeb(t: Tab): WebView? {
        val w = configuredWeb(t) ?: return null
        installScripts(w, t)

        w.setOnScrollChangeListener { _, _, y, _, oy ->
            if (cur?.web !== w) return@setOnScrollChangeListener
            tabLifecycle.queuePreview(t)
            scheduleSample(140)
            glassBar.kick(450)
            if (t.restoreUrl != null) return@setOnScrollChangeListener
            if (videoFrame != null || editPanel != null || findBar != null) return@setOnScrollChangeListener
            val dy = y - oy
            if (y < dp(20)) showBar(true)
            else if (dy > dp(6)) showBar(false)
            else if (dy < -dp(6)) showBar(true)
        }
        w.setOnLongClickListener { onLongPress(w) }
        w.setDownloadListener { url, ua, cd, mime, len -> onDownload(t, url, ua, cd, mime, len) }
        w.webViewClient = Client(t)
        w.webChromeClient = Chrome(t)
        return w
    }

    internal fun detachScripts(w: WebView, t: Tab) {
        t.access.replace(emptyMap())
        scriptHandlers.remove(w)?.let { handler ->
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                runCatching { handler.remove() }
            }
        }
        w.removeJavascriptInterface("PolarisGM")
    }

    private fun installScripts(w: WebView, t: Tab) {
        detachScripts(w, t)
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        val enabled = scripts.all().filter { it.enabled }
        if (enabled.isEmpty()) return
        val tokens = t.access.replace(enabled.associate { it.id to it.grants })
        val bundle = UserScripts.bundle(enabled, tokens, t.scriptCallbackKey)
        try {
            scriptHandlers[w] = WebViewCompat.addDocumentStartJavaScript(w, bundle, setOf("*"))
            w.addJavascriptInterface(GMBridge(this, w, t), "PolarisGM")
        } catch (_: Exception) {
            t.access.replace(emptyMap())
        }
    }

    /** Re-inject after install/remove/toggle; the current page is reloaded so the change is visible right away. */
    internal fun reloadScripts() {
        tabs.forEach { t -> t.web?.let { installScripts(it, t) } }
        cur?.let { if (!it.isHome) it.web?.reload() }
    }

    private fun injectCss(t: Tab, w: WebView, host: String?) {
        if (!prefs.adblock || !prefs.cosmetic || siteAllowed(t, host)) return
        if (AdBlocker.genericCss.isNotEmpty()) w.evaluateJavascript(AdBlocker.injectJs(AdBlocker.genericCss, "__pzg"), null)
        val site = AdBlocker.cssFor(host)
        if (site.isNotEmpty()) w.evaluateJavascript(AdBlocker.injectJs(site, "__pzs"), null)
    }

    inner class Client(private val t: Tab) : WebViewClient() {
        @Volatile var pageHost: String? = null

        override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
            val url = req.url.toString()
            val scheme = req.url.scheme?.lowercase() ?: return false
            if (scheme == "polaris") {
                // internal links of our own home page; websites and their frames must not reach them
                if (!req.isForMainFrame || !req.hasGesture() || !isLocalHome(view.url) ||
                    t.web !== view || cur !== t) return true
                if (url == "polaris://edit") main.post {
                    if (cur === t && t.web === view && isLocalHome(view.url)) openEdit()
                }
                return true
            }
            if (req.isForMainFrame && req.hasGesture() && !req.isRedirect && req.method == "GET" &&
                (scheme == "http" || scheme == "https") && !UserScripts.isScriptUrl(req.url.path) &&
                !VIDEO_EXT.matches(req.url.path.orEmpty()) && !siteAllowed(t, pageHost)) {
                val clean = cleanNavigation(t, url)
                if (clean != url) {
                    view.loadUrl(upgrade(t, clean), privacyHeaders())
                    return true
                }
            }
            if (scheme == "http" && req.isForMainFrame && prefs.httpsOnly) {
                val host = req.url.host?.lowercase()
                if (req.isRedirect && host != null && host == t.upgrading) {
                    // the https version sends us back to http: site has no working https
                    main.post { offerHttp(t, view, "https://" + url.substringAfter("://")) }
                    return true
                }
                val up = upgrade(t, url)
                if (up != url) { view.loadUrl(up, privacyHeaders()); return true }
            }
            if (scheme == "http" || scheme == "https") {
                if (req.isForMainFrame && UserScripts.isScriptUrl(req.url.path)) {
                    main.post { offerInstall(url) }
                    return true
                }
                if (req.isForMainFrame && VIDEO_EXT.matches(req.url.path ?: "")) {
                    PlayerActivity.open(this@MainActivity, url, t.url, t.title, Incog.cookie(t.incognito, url), view.settings.userAgentString, t.incognito)
                    return true
                }
                return false
            }
            if (scheme == "about" || scheme == "data" || scheme == "blob" || scheme == "javascript" || scheme == "file") return false
            // background tabs and frames nobody tapped can't launch apps or redirect the page
            if (t !== cur || (!req.isForMainFrame && !req.hasGesture())) return true
            openExternal(t, url, req.hasGesture())
            return true
        }

        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
            Performance.action(PerfEvent.PAGE_START)
            if (view !== t.web) return
            t.epoch++
            t.thumb = null
            if (cur === t) tabLifecycle.cancelPreview()
            if (t.restoreUrl != url) t.restoreUrl = null
            prompts.cancel(t)
            t.url = url
            pageHost = try { url.toUri().host?.lowercase() } catch (_: Exception) { null }
            t.hits = HitCounts()
            t.readerable = false
            t.cmds.clear()
            t.favicon = favicon
            t.progress = if (url.startsWith(Tab.HOME)) 100 else 5
            if (url.startsWith(Tab.HOME) && (p.dark || t.incognito)) view.setBackgroundColor(0xFF0A0D15.toInt())
            if (cur === t) updateChrome()
        }

        override fun onPageCommitVisible(view: WebView, url: String) {
            // Sites without their own background assume a white canvas (browser default).
            // Keep the dark canvas only for our home page / forced-dark mode, otherwise
            // dark text ends up on our dark background.
            view.setBackgroundColor(
                if (url.startsWith(Tab.HOME) || prefs.forceDark || (t.incognito && url.startsWith(Tab.HOME))) 0xFF0A0D15.toInt()
                else Color.WHITE
            )
            injectCss(t, view, pageHost)
            if (cur === t) { scheduleSample(120); main.postDelayed({ if (cur === t) sampleTop() }, 700) }
        }

        override fun onPageFinished(view: WebView, url: String) {
            if (view !== t.web) return
            if (t.restoreUrl != null) t.restorePosition(this@MainActivity, view, url)
            t.progress = 100
            tabLifecycle.queuePreview(t)
            if (t.upgrading != null && url.toUri().host?.lowercase() == t.upgrading && url.startsWith("https")) t.upgrading = null
            if (cur === t) { scheduleSample(80); glassBar.kick(1200); main.postDelayed({ if (cur === t) sampleTop() }, 900) }
            if (url.startsWith(Tab.HOME)) {
                t.title = ""
                feedHome(t)
            } else {
                injectCss(t, view, pageHost)
                if (prefs.javascript) {
                    view.evaluateJavascript(
                        "(function(){var m=document.querySelector('meta[name=theme-color]');return m?m.content:''})()"
                    ) { r ->
                        val c = (JSONTokener(r).nextValue() as? String)?.trim().orEmpty()
                        if (t.themeColor == null) t.themeColor = try { if (c.startsWith("#") && (c.length == 7 || c.length == 4)) expandHex(c).toColorInt() else null } catch (_: Exception) { null }
                        if (cur === t) applySystemBars()
                    }
                    view.evaluateJavascript("(function(){$readerableJs;try{return isProbablyReaderable(document)}catch(e){return false}})()") { r ->
                        t.readerable = r == "true"
                        if (cur === t) updateChrome()
                    }
                }
            }
            if (cur === t) updateChrome()
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
            t.url = url
            if (!isReload && !t.incognito && prefs.saveHistory && !url.startsWith(Tab.HOME) &&
                (url.startsWith("http://") || url.startsWith("https://"))
            ) db.addHistory(url, view.title ?: "")
            if (cur === t) updateChrome()
        }

        override fun shouldInterceptRequest(view: WebView, req: WebResourceRequest): WebResourceResponse? {
            if (req.url.host == "polaris.local") {
                if (!isLocalHome(t.url) || t.incognito || req.isForMainFrame ||
                    req.url.scheme != "https" || req.url.path != "/home-bg" || req.method != "GET") return AdBlocker.empty() // the wallpaper is for the home page only
                val f = java.io.File(filesDir, "home_bg.jpg")
                return if (f.exists()) WebResourceResponse("image/jpeg", null, java.io.FileInputStream(f)).apply {
                    responseHeaders = mapOf("Cache-Control" to "no-store")
                } else AdBlocker.empty()
            }
            if (!prefs.adblock || req.isForMainFrame) return null
            val ph = pageHost
            if (siteAllowed(t, ph)) return null
            val counts = t.hits
            val hit = AdBlocker.classify(req.url, ph, prefs)
            if (hit != null) {
                counts.record(hit)
                if (!t.incognito) blockedUnsaved.record(hit)
                val total = counts.total
                if (total == 1 || total % 10 == 0) main.post { if (cur === t && t.hits === counts) updateChrome() }
                return AdBlocker.empty()
            }
            return null
        }

        override fun onReceivedError(view: WebView, req: WebResourceRequest, err: WebResourceError) {
            if (err.errorCode in setOf(ERROR_CONNECT, ERROR_HOST_LOOKUP, ERROR_TIMEOUT) && req.isForMainFrame && t.upgrading != null && req.url.scheme == "https" && req.url.host?.lowercase() == t.upgrading)
                offerHttp(t, view, req.url.toString())
        }

        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
            handler.cancel()
            t.upgrading = null
            if (cur === t) toast(this@MainActivity, tr(R.string.ui_site_certificate_verification_failed))
        }

        override fun onReceivedHttpAuthRequest(view: WebView, handler: HttpAuthHandler, host: String, realm: String) {
            authDialog(host, handler)
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            val url = t.url
            if (split.other === t || cur === t) split.exit()
            holder.removeView(view)
            t.access.replace(emptyMap())
            prompts.cancel(t)
            view.destroy()
            t.web = null
            t.pendingUrl = url
            if (cur === t) { cur = null; selectTab(t) }
            return true
        }
    }

    private fun expandHex(c: String) = if (c.length == 4) "#" + c.drop(1).map { "$it$it" }.joinToString("") else c

    inner class Chrome(private val t: Tab) : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
            // the home page and its internal polaris:// taps are not real loads
            if (t.isHome || view.url?.startsWith(Tab.HOME) == true) { t.progress = 100; return }
            t.progress = newProgress
            if (cur === t) { setLoadProgress(newProgress); glassBar.kick(500) }
        }

        override fun onReceivedTitle(view: WebView, title: String?) {
            t.title = title ?: ""
            split.refresh(t)
            if (!t.incognito && prefs.saveHistory && !t.isHome && !title.isNullOrBlank()) db.updateHistoryTitle(view.url ?: t.url, title)
        }

        override fun onReceivedIcon(view: WebView, icon: Bitmap?) { t.favicon = icon }

        override fun onShowCustomView(view: View, callback: CustomViewCallback) {
            if (split.other != null && cur !== t && split.other !== t) {
                callback.onCustomViewHidden()
                return
            }
            if (split.other != null) selectTab(t)
            showVideo(view, callback)
        }

        override fun onHideCustomView() { hideVideo() }

        override fun getDefaultVideoPoster(): Bitmap = createBitmap(1, 1, Bitmap.Config.ARGB_8888)

        override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
            if (!isUserGesture && prefs.blockPopups) {
                toast(this@MainActivity, tr(R.string.ui_pop_up_blocked))
                return false
            }
            t.protectedPage = true
            val nt = newTab(null, t.incognito, parent = t.id, blank = true)
            nt.protectedPage = true
            val nw = nt.web ?: return false
            (resultMsg.obj as WebView.WebViewTransport).webView = nw
            resultMsg.sendToTarget()
            return true
        }

        override fun onCloseWindow(window: WebView) {
            tabs.firstOrNull { it.web === window }?.let { closeTab(it) }
        }

        override fun onShowFileChooser(w: WebView, cb: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
            t.protectedPage = true
            fileCallback?.onReceiveValue(null)
            fileCallback = cb
            return try {
                val i = params.createIntent().apply {
                    if (params.mode == FileChooserParams.MODE_OPEN_MULTIPLE) putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                }
                startActivityForResult(Intent.createChooser(i, tr(R.string.ui_select_file)), REQ_FILE)
                true
            } catch (_: Exception) { fileCallback = null; false }
        }

        override fun onPermissionRequest(request: PermissionRequest) {
            t.protectedPage = true
            handleWebPermission(t, request)
        }

        override fun onPermissionRequestCanceled(request: PermissionRequest) {
            prompts.cancel(t, request, notify = false)
        }

        override fun onGeolocationPermissionsHidePrompt() {
            if (prompts.current?.request is GeolocationPermissions.Callback) prompts.cancel(t, notify = false)
        }

        override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) {
            t.protectedPage = true
            requestGeo(t, origin, callback)
        }
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res)
        completePermission(code, res)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_FILE) {
            val cb = fileCallback ?: return
            fileCallback = null
            if (resultCode != RESULT_OK || data == null) { cb.onReceiveValue(null); return }
            val clip = data.clipData
            val uris = if (clip != null) Array(clip.itemCount) { clip.getItemAt(it).uri }
            else data.data?.let { arrayOf(it) }
            cb.onReceiveValue(uris)
        }
    }

    // ───────────────────────── external links ─────────────────────────

    private fun openExternal(t: Tab, url: String, gesture: Boolean) {
        val intent = try {
            if (url.startsWith("intent:")) Intent.parseUri(url, Intent.URI_INTENT_SCHEME).apply {
                addCategory(Intent.CATEGORY_BROWSABLE); component = null; selector = null
            } else Intent(Intent.ACTION_VIEW, url.toUri())
        } catch (_: Exception) { null } ?: return
        val fallback = intent.getStringExtra("browser_fallback_url")?.takeIf { isWebUrl(it) }
        // Android 11+ hides most installed apps from us (package visibility), so a bank app
        // registered for its own scheme (bank100000000008://, sbp, alfabank://…) won't resolve.
        // Just try to start it and fall back only if the system really has no handler.
        val handler = packageManager.resolveActivity(intent, 0)
        val missing = {
            if (fallback != null) load(t, fallback)
            else if (intent.`package` != null) {
                try { startActivity(Intent(Intent.ACTION_VIEW, "market://details?id=${intent.`package`}".toUri())) } catch (_: Exception) {}
            } else toast(this, tr(R.string.ui_no_app_can_open_this_link))
        }
        val go = {
            try { startActivity(intent) }
            catch (_: android.content.ActivityNotFoundException) { missing() }
            catch (_: Exception) { toast(this, tr(R.string.ui_could_not_open)) }
        }
        val name = handler?.loadLabel(packageManager)?.toString()
        if (gesture) go()
        else confirm(tr(R.string.ui_open_app), if (name != null) tr(R.string.ui_this_site_wants_to_open, name) else tr(R.string.ui_this_site_wants_to_open_an_external),
            tr(R.string.ui_open), tr(R.string.ui_cancel), onYes = go)
    }

    // ───────────────────────── long press ─────────────────────────

    private fun onLongPress(w: WebView): Boolean {
        val r = w.hitTestResult
        val extra = r.extra ?: return false
        when (r.type) {
            WebView.HitTestResult.SRC_ANCHOR_TYPE -> linkMenu(extra, null)
            WebView.HitTestResult.IMAGE_TYPE -> linkMenu(null, extra)
            WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                val msg = Handler(Looper.getMainLooper()) { m ->
                    linkMenu(m.data.getString("url"), m.data.getString("src") ?: extra); true
                }.obtainMessage()
                w.requestFocusNodeHref(msg)
            }
            else -> return false
        }
        return true
    }

    private fun linkMenu(link: String?, image: String?) {
        val t = cur ?: return
        val s = GlassSheet(this)
        s.content.addView(label(this, link ?: image ?: "", 13f, p.dim).apply {
            maxLines = 2; setPadding(dp(10), 0, dp(10), dp(8))
        })
        if (link != null) {
            s.row(Ic.ADD, tr(R.string.ui_open_in_new_tab)) { newTab(link, t.incognito, background = true, parent = t.id); s.dismiss() }
            if (!t.incognito) s.row(Ic.INCOGNITO, tr(R.string.ui_open_in_incognito)) { newTab(link, true); s.dismiss() }
            if (VIDEO_EXT.matches(link.toUri().path ?: "")) s.row(Ic.PLAY, tr(R.string.ui_open_in_polaris_player)) {
                PlayerActivity.open(this, link, t.url, "", Incog.cookie(t.incognito, link), t.web?.settings?.userAgentString, t.incognito); s.dismiss()
            }
            s.row(Ic.COPY, tr(R.string.ui_copy_link)) { copy(link); s.dismiss() }
            s.row(Ic.SHARE, tr(R.string.ui_share_link)) { share(link, null); s.dismiss() }
            s.row(Ic.DOWNLOAD, tr(R.string.ui_download_link)) { startDownload(t, link, null, null, null); s.dismiss() }
        }
        if (image != null && !image.startsWith("data:")) {
            s.row(Ic.GLOBE, tr(R.string.ui_open_image)) { newTab(image, t.incognito, parent = t.id); s.dismiss() }
            s.row(Ic.DOWNLOAD, tr(R.string.ui_save_image)) { startDownload(t, image, null, null, null); s.dismiss() }
            s.row(Ic.COPY, tr(R.string.ui_copy_image_address)) { copy(image); s.dismiss() }
        }
        s.show()
    }

    // ───────────────────────── downloads ─────────────────────────

    private fun onDownload(t: Tab, url: String, ua: String?, cd: String?, mime: String?, len: Long) {
        if (UserScripts.isScriptUrl(url.toUri().path) || UserScripts.isScriptUrl(URLUtil.guessFileName(url, cd, mime))) {
            offerInstall(url); return
        }
        if (url.startsWith("blob:") || url.startsWith("data:")) {
            toast(this, tr(R.string.ui_this_file_is_generated_by_the_page))
            return
        }
        val name = URLUtil.guessFileName(url, cd, mime)
        val size = if (len > 0) android.text.format.Formatter.formatShortFileSize(this, len) else tr(R.string.ui_unknown_size)
        val s = GlassSheet(this).title(tr(R.string.ui_download_file))
        s.content.addView(label(this, "$name\n$size · ${url.toUri().host}", 14f, p.dim).apply {
            maxLines = 4; setPadding(dp(10), 0, dp(10), dp(10))
        })
        val isVideo = mime?.startsWith("video/") == true || VIDEO_EXT.matches(url.toUri().path ?: "")
        if (isVideo) s.row(Ic.PLAY, tr(R.string.ui_watch_in_polaris_player)) {
            PlayerActivity.open(this, url, t.url, name, Incog.cookie(t.incognito, url), ua, t.incognito); s.dismiss()
        }
        s.row(Ic.DOWNLOAD, tr(R.string.ui_download), color = p.accent) { startDownload(t, url, ua, cd, mime); s.dismiss() }
        s.show()
    }

    internal fun startDownload(t: Tab, url: String, ua: String?, cd: String?, mime: String?) {
        try {
            val name = URLUtil.guessFileName(url, cd, mime)
            val h = HashMap<String, String>()
            Incog.cookie(t.incognito, url)?.let { h["Cookie"] = it }
            h["User-Agent"] = ua ?: t.web?.settings?.userAgentString ?: mobileUa
            if (t.url.startsWith("http")) h["Referer"] = t.url
            if (android.os.Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 41)
            Downloader.start(this, if (t.incognito) null else db, url, name, mime ?: "", h)
            toast(this, tr(R.string.ui_downloading_129, name))
        } catch (e: Exception) {
            toast(this, tr(R.string.ui_could_not_start_download))
        }
    }

    // ───────────────────────── reader ─────────────────────────

    internal fun openReader() {
        val t = cur ?: return
        val w = t.web ?: return
        if (t.isHome) return
        val js = "(function(){$readabilityJs;try{var d=document.cloneNode(true);var r=new Readability(d).parse();" +
                "return r?JSON.stringify({t:r.title,b:r.byline,c:r.content,s:r.siteName,l:r.length}):''}catch(e){return ''}})()"
        w.evaluateJavascript(js) { res ->
            val s = (try { JSONTokener(res).nextValue() } catch (_: Exception) { null }) as? String
            if (s.isNullOrEmpty()) { toast(this, tr(R.string.ui_could_not_extract_article_text)); return@evaluateJavascript }
            ReaderActivity.pending = s
            ReaderActivity.pendingUrl = t.url
            ReaderActivity.pendingIncognito = t.incognito
            startActivity(Intent(this, ReaderActivity::class.java))
        }
    }

    // ───────────────────────── Astra AI ─────────────────────────

    /** Sends the page (title, address, article text) to Astra; Astra opens its panel over the browser. */
    internal fun askAstra() {
        val t = cur ?: return
        val w = t.web ?: return
        if (t.isHome || t.incognito) return
        val js = "(function(){var txt='';try{$readabilityJs;var r=new Readability(document.cloneNode(true)).parse();if(r&&r.textContent)txt=r.textContent}catch(e){}" +
                "if(!txt||txt.length<200)txt=(document.body&&document.body.innerText)||'';" +
                "return JSON.stringify({t:document.title||'',x:txt.replace(/\\s+/g,' ').trim().slice(0,24000)})})()"
        w.evaluateJavascript(js) { res ->
            val s = (try { JSONTokener(res).nextValue() } catch (_: Exception) { null }) as? String
            val o = try { org.json.JSONObject(s ?: "") } catch (_: Exception) { null }
            Astra.ask(this, o?.optString("t").orEmpty().ifBlank { t.title }, t.url, o?.optString("x").orEmpty())
        }
    }

    /** Hide Astra's tr(R.string.ui_ask_astra) in the selection menu when Astra features are off or the tab is incognito. */
    override fun onActionModeStarted(mode: android.view.ActionMode) {
        super.onActionModeStarted(mode)
        if (prefs.astra && cur?.incognito != true) return
        val m = mode.menu
        for (i in m.size - 1 downTo 0) {
            val it = m[i]
            if (it.intent?.component?.packageName == Astra.PKG || it.intent?.`package` == Astra.PKG) m.removeItem(it.itemId)
        }
    }

    // ───────────────────────── fullscreen video ─────────────────────────

    private fun showVideo(view: View, cb: WebChromeClient.CustomViewCallback) {
        if (videoFrame != null) { cb.onCustomViewHidden(); return }
        val f = VideoFrame(this)
        f.addView(view, FrameLayout.LayoutParams(MATCH, MATCH))
        videoFrame = f
        videoSize = Rational(16, 9)
        f.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (videoFrame === f && !isInPictureInPictureMode) updatePipParams(true)
        }
        videoCallback = cb
        root.addView(f, FrameLayout.LayoutParams(MATCH, MATCH))
        glassBar.hide()
        f.alpha = 0f; f.animate().alpha(1f).setDuration(200).start()
        buildVideoControls(f)
        f.bringIndicatorToFront()
        val c = WindowInsetsControllerCompat(window, window.decorView)
        c.hide(WindowInsetsCompat.Type.systemBars())
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        speedIdx = 0
        // orient by video aspect
        main.postDelayed({
            if (videoFrame !== f) return@postDelayed
            cur?.web?.evaluateJavascript(
                "(function(){var e=document.fullscreenElement||document.webkitFullscreenElement;var v=e&&(e.tagName=='VIDEO'?e:e.querySelector('video'));" +
                        "if(!v){var a=document.querySelectorAll('video');for(var i=0;i<a.length;i++){if(!a[i].paused){v=a[i];break}}if(!v)v=a[0]}" +
                        "return v?(v.videoWidth+'x'+v.videoHeight):''})()"
            ) { r ->
                if (videoFrame !== f) return@evaluateJavascript
                val s = (JSONTokener(r).nextValue() as? String).orEmpty()
                val parts = s.split('x').mapNotNull { it.toIntOrNull() }
                if (parts.size == 2 && parts[0] > 0 && parts[1] > 0) {
                    videoSize = Rational(parts[0], parts[1])
                    requestedOrientation = if (parts[0] >= parts[1]) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                } else requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                updatePipParams(true)
            }
        }, 250)
        layoutInsets()
    }

    private fun buildVideoControls(f: VideoFrame) {
        val controls = VideoTools(this, "1×",
            close = { videoCallback?.onCustomViewHidden() ?: hideVideo() },
            speed = {
                speedIdx = (speedIdx + 1) % speeds.size
                val sp = speeds[speedIdx]
                videoControls?.speedLabel?.text = fmtSpeed(sp)
                setVideoSpeed(sp)
                f.show(VideoFrame.SPEED, fmtSpeed(sp))
                main.postDelayed({ f.indicator.visibility = View.GONE }, 700)
            },
            rotate = {
                requestedOrientation = if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)
                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            },
            pip = { enterPip() })
        videoControls = controls
        f.addView(controls, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP))
        controls.conceal(true)
        controls.webOverlay = true
        f.webTools = controls
        if (!prefs.sp.getBoolean("videoPullHint", false) && cur?.incognito == false) {
            toast(this, tr(R.string.ui_swipe_down_at_the_center_of_the))
            prefs.sp.edit { putBoolean("videoPullHint", true) }
        }
    }

    private fun fmtSpeed(s: Float) = (if (s == s.toInt().toFloat()) s.toInt().toString() else s.toString().trimEnd('0')) + "×"

    private fun setVideoSpeed(s: Float) {
        cur?.web?.evaluateJavascript(
            "(function(r){function a(d){d.querySelectorAll('video,audio').forEach(function(v){v.playbackRate=r});" +
                    "d.querySelectorAll('iframe').forEach(function(f){try{a(f.contentDocument)}catch(e){}})}a(document)})($s)", null
        )
    }

    internal fun hideVideo() {
        val f = videoFrame ?: return
        videoControls?.conceal(true)
        f.resetBrightness()
        root.removeView(f)
        f.removeAllViews()
        videoFrame = null
        try { glassBar.show() } catch (_: Exception) {}
        videoControls = null
        videoCallback = null
        val c = WindowInsetsControllerCompat(window, window.decorView)
        c.show(WindowInsetsCompat.Type.systemBars())
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        updatePipParams(false)
        layoutInsets()
    }

    private fun pipParams(auto: Boolean): PictureInPictureParams {
        val r = videoSize.toFloat()
        val ratio = when {
            r > 2.39f -> Rational(239, 100)
            r < 1 / 2.39f -> Rational(100, 239)
            else -> videoSize
        }
        val b = PictureInPictureParams.Builder().setAspectRatio(ratio)
        videoFrame?.pipSource(r)?.let { b.setSourceRectHint(it) }
        if (android.os.Build.VERSION.SDK_INT >= 31) b.setAutoEnterEnabled(auto).setSeamlessResizeEnabled(true)
        return b.build()
    }

    private fun updatePipParams(auto: Boolean) {
        try { setPictureInPictureParams(pipParams(auto)) } catch (_: Exception) {}
    }

    private fun enterPip() {
        if (videoFrame == null) return
        try { enterPictureInPictureMode(pipParams(true)) } catch (_: Exception) { toast(this, tr(R.string.ui_picture_in_picture_unavailable)) }
    }

    // ───────────────────────── address editing ─────────────────────────

    internal fun openEdit(prefill: String? = null) {
        if (editPanel != null) return
        val t = cur ?: return
        val inc = t.incognito
        val pp = if (inc) Palette.DARK else p
        val panel = FrameLayout(this).apply {
            val canBlur = android.os.Build.VERSION.SDK_INT >= 31
            setBackgroundColor(if (inc) (if (canBlur) 0xB3101318.toInt() else 0xF2101318.toInt())
                else (pp.bg and 0x00FFFFFF) or (if (canBlur) 0x8C000000.toInt() else 0xF0000000.toInt()))
            isClickable = true
            setPadding(0, statusTop, 0, maxOf(navBottom, imeBottom))
        }
        val col = vbox(this)
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val list = vbox(this).apply { gravity = Gravity.BOTTOM; setPadding(dp(10), dp(10), dp(10), dp(6)) }
        scroll.addView(list, ViewGroup.LayoutParams(MATCH, WRAP))
        col.addView(scroll, lp(MATCH, 0, 1f))

        // quick actions for current page
        if (!t.isHome) {
            val quick = hbox(this).apply { setPadding(dp(12), 0, dp(12), dp(6)) }
            fun chip(ic: String, txt: String, on: () -> Unit) = hbox(this).apply {
                background = ripple(this@MainActivity, GlassDrawable(dp(18).toFloat(), if (pp.dark) 0x26FFFFFF else 0x14000000, pp.dark, density), 18f)
                setPadding(dp(14), dp(9), dp(16), dp(9))
                addView(ImageView(this@MainActivity).apply { setImageDrawable(icon(this@MainActivity, ic, pp.text)) }, lp(dp(18), dp(18)).apply { marginEnd = dp(8) })
                addView(label(this@MainActivity, txt, 13.5f, pp.text))
                setOnClickListener { on() }
            }
            quick.addView(chip(Ic.COPY, tr(R.string.ui_copy)) { copyUrl(); closeEdit() }, lp(WRAP, WRAP).apply { marginEnd = dp(8) })
            quick.addView(chip(Ic.SHARE, tr(R.string.ui_share)) { share(t.url, t.title); closeEdit() }, lp(WRAP, WRAP).apply { marginEnd = dp(8) })
            if (!t.incognito) quick.addView(chip(if (db.isBookmarked(t.url)) Ic.STAR else Ic.STAR_O, tr(R.string.ui_bookmark)) { toggleBookmark(); closeEdit() })
            col.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(quick) })
        }

        val pill = hbox(this).apply {
            background = glass(this@MainActivity, 28f, pp, strong = true)
            setPadding(dp(16), dp(3), dp(4), dp(3))
        }
        pill.addView(ImageView(this).apply { setImageDrawable(icon(this@MainActivity, Ic.SEARCH, pp.accent)) }, lp(dp(21), dp(21)))
        val input = EditText(this).apply {
            setText(prefill ?: if (t.isHome) "" else t.url)
            setTextColor(pp.text); setHintTextColor(pp.dim)
            hint = tr(R.string.ui_search)
            background = null
            setSingleLine()
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_EXTRACT_UI or
                    (if (inc) EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING else 0)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
            selectAll()
            setSelectAllOnFocus(true)
        }
        pill.addView(input, lp(0, dp(48), 1f).apply { marginStart = dp(8) })
        pill.addView(iconButton(this, Ic.CLOSE, 40, 18, pp.dim) {
            if (input.text.isEmpty()) closeEdit() else input.setText("")
        })
        col.addView(pill, lp(MATCH, WRAP).apply { setMargins(dp(10), dp(4), dp(10), dp(10)) })
        panel.addView(col, FrameLayout.LayoutParams(MATCH, MATCH))

        fun go(text: String) {
            val u = resolve(text)
            closeEdit()
            if (u.isNotEmpty()) load(t, u)
        }
        input.setOnEditorActionListener { _, _, _ -> go(input.text.toString()); true }

        var reqSeq = 0
        fun refresh(q: String) {
            list.removeAllViews()
            if (q.isBlank()) {
                val cm = getSystemService(ClipboardManager::class.java)
                val clip = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()?.trim()
                if (!clip.isNullOrEmpty() && clip.length < 2000) suggestionRow(list, pp, Ic.COPY, tr(R.string.ui_paste_and_go), clip.take(80)) { go(clip) }
                return
            }
            db.suggest(q).forEach { e ->
                suggestionRow(list, pp, if (e.ts == -1L) Ic.STAR else Ic.HISTORY, e.title.ifBlank { e.url }, e.url) { go(e.url) }
            }
            suggestionRow(list, pp, Ic.SEARCH, q, tr(R.string.ui_search_with, Prefs.ENGINES.first { it.first == prefs.engine }.second)) { go(prefs.searchUrl(q)) }
            if (!inc) {
                reqSeq += 1
                val my = reqSeq
                thread {
                    val sugg = fetchSuggestions(q)
                    main.post {
                        if (my != reqSeq || editPanel == null) return@post
                        sugg.take(5).reversed().forEach { s ->
                            suggestionRow(list, pp, Ic.SEARCH, s, null, top = true) { go(prefs.searchUrl(s)) }
                        }
                    }
                }
            }
        }
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { refresh(s.toString()) }
        })
        refresh(if (t.isHome) "" else "")

        root.addView(panel, FrameLayout.LayoutParams(MATCH, MATCH))
        editPanel = panel
        glassBar.hide()
        panel.alpha = 0f
        panel.animate().alpha(1f).setDuration(200).start()
        pill.translationY = dp(60).toFloat(); pill.scaleX = 0.92f
        pill.animate().translationY(0f).scaleX(1f).setDuration(420).setInterpolator(android.view.animation.OvershootInterpolator(1.1f)).start()
        blurPage(true)
        input.requestFocus()
        main.postDelayed({
            getSystemService(InputMethodManager::class.java).showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
        }, 80)
    }

    private fun suggestionRow(list: LinearLayout, pp: Palette, ic: String, title: String, sub: String?, top: Boolean = false, on: () -> Unit) {
        val r = hbox(this).apply {
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = ripple(this@MainActivity, null, 18f, pp.ripple)
            setOnClickListener { on() }
            pressable(0.97f)
        }
        r.addView(ImageView(this).apply { setImageDrawable(icon(this@MainActivity, ic, if (ic == Ic.SEARCH) pp.accent else pp.dim)) }, lp(dp(20), dp(20)).apply { marginEnd = dp(16) })
        val c = vbox(this)
        c.addView(label(this, title, 15.5f, pp.text).apply { maxLines = 1 })
        if (sub != null) c.addView(label(this, sub, 12.5f, pp.dim).apply { maxLines = 1 })
        r.addView(c, lp(0, WRAP, 1f))
        if (top) list.addView(r, 0, lp(MATCH, WRAP)) else list.addView(r, lp(MATCH, WRAP))
        r.animateIn(if (top) 0 else list.childCount, 10f)
    }

    /** Frosts the page behind the address editor (Android 12+). */
    private fun blurPage(on: Boolean) {
        if (android.os.Build.VERSION.SDK_INT < 31) return
        val target = holder
        if (!on) { target.setRenderEffect(null); return }
        android.animation.ValueAnimator.ofFloat(1f, 28f).apply {
            duration = 260
            addUpdateListener {
                val r = (it.animatedValue as Float) * density
                if (editPanel != null) target.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(r, r, android.graphics.Shader.TileMode.CLAMP))
            }
            start()
        }
    }

    private fun fetchSuggestions(q: String): List<String> = if (!prefs.suggestions) emptyList() else try {
        val e = URLEncoder.encode(q, "UTF-8")
        val u = when (prefs.engine) {
            "ddg", "brave", "startpage" -> "https://duckduckgo.com/ac/?type=list&q=$e"
            "bing" -> "https://api.bing.com/osjson.aspx?query=$e"
            else -> "https://suggestqueries.google.com/complete/search?client=firefox&hl=${interfaceLanguage}&q=$e"
        }
        val c = URL(u).openConnection() as HttpURLConnection
        c.connectTimeout = 3000; c.readTimeout = 3000
        c.setRequestProperty("User-Agent", mobileUa)
        val body = c.inputStream.readBytes().toString(Charsets.UTF_8)
        val arr = JSONArray(body).getJSONArray(1)
        List(arr.length()) { arr.getString(it) }.filter { it != q }
    } catch (_: Exception) { emptyList() }

    internal fun closeEdit() {
        val panel = editPanel ?: return
        editPanel = null
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(panel.windowToken, 0)
        blurPage(false)
        panel.animate().alpha(0f).setDuration(160).withEndAction { root.removeView(panel) }.start()
        try { glassBar.show() } catch (_: Exception) {}
        barMode = 0
        glassBar.setMini(false)
        glassBar.setHidden(false)
        updateHandle()
    }

    // ───────────────────────── find in page ─────────────────────────

    internal fun openFind() {
        val w = cur?.web ?: return
        if (findBar != null) return
        glassBar.hide()
        val fb = hbox(this).apply {
            background = glass(this@MainActivity, 28f, p, strong = true)
            elevation = dp(8).toFloat()
            setPadding(dp(14), dp(4), dp(4), dp(4))
        }
        val input = EditText(this).apply {
            hint = tr(R.string.ui_find_in_page); background = null; setSingleLine()
            setTextColor(p.text); setHintTextColor(p.dim)
            imeOptions = EditorInfo.IME_ACTION_SEARCH
        }
        val count = label(this, "", 13f, p.dim).apply { setPadding(dp(6), 0, dp(6), 0) }
        fb.addView(input, lp(0, dp(44), 1f))
        fb.addView(count)
        fb.addView(iconButton(this, Ic.UP, 40, 22) { w.findNext(false) })
        fb.addView(iconButton(this, Ic.DOWN, 40, 22) { w.findNext(true) })
        fb.addView(iconButton(this, Ic.CLOSE, 40, 20) { closeFind() })
        w.setFindListener { active, num, done -> if (done) count.text = if (num == 0) "0/0" else "${active + 1}/$num" }
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { w.findAllAsync(s.toString()); if (s.isNullOrEmpty()) count.text = "" }
        })
        input.setOnEditorActionListener { _, _, _ -> w.findNext(true); true }
        barWrap.addView(fb, FrameLayout.LayoutParams(MATCH, WRAP).apply { setMargins(dp(10), dp(6), dp(10), dp(8)) })
        findBar = fb
        showBar(true, force = true)
        input.requestFocus()
        main.postDelayed({ getSystemService(InputMethodManager::class.java).showSoftInput(input, 0) }, 80)
    }

    internal fun closeFind() {
        val fb = findBar ?: return
        findBar = null
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(fb.windowToken, 0)
        cur?.web?.clearMatches()
        barWrap.removeView(fb)
        try { glassBar.show() } catch (_: Exception) {}
    }

    // ───────────────────────── helpers ─────────────────────────

    internal fun copy(s: String) {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("url", s))
    }

    internal fun copyUrl() {
        val t = cur ?: return
        if (t.isHome) return
        copy(t.url); toast(this, tr(R.string.ui_link_copied))
    }

    internal fun share(url: String, title: String?) {
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"; putExtra(Intent.EXTRA_TEXT, url); title?.let { putExtra(Intent.EXTRA_SUBJECT, it) }
        }, tr(R.string.ui_share)))
    }

    internal fun toggleBookmark() {
        val t = cur ?: return
        if (t.isHome) return
        if (db.isBookmarked(t.url)) { db.removeBookmark(t.url); toast(this, tr(R.string.ui_bookmark_removed)) }
        else { db.addBookmark(t.url, t.displayTitle); toast(this, tr(R.string.ui_bookmark_added)) }
    }

    internal fun confirm(
        title: String, msg: String, yes: String, no: String, danger: Boolean = false,
        onYes: () -> Unit, onNo: () -> Unit = {}
    ): GlassSheet {
        val s = GlassSheet(this).title(title)
        var answered = false
        s.content.addView(label(this, msg, 14.5f, p.dim).apply { maxLines = 8; setPadding(dp(8), 0, dp(8), dp(14)) })
        val row = hbox(this)
        fun btn(text: String, primary: Boolean, on: () -> Unit) = TextView(this).apply {
            this.text = text; gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            setTextColor(if (primary) Color.WHITE else p.text)
            background = ripple(this@MainActivity, rounded(this@MainActivity,
                if (primary) (if (danger) 0xFFE5484D.toInt() else p.accent) else p.field, 18f), 18f)
            setOnClickListener { answered = true; s.dismiss(); on() }
        }
        row.addView(btn(no, false, onNo), lp(0, dp(48), 1f).apply { marginEnd = dp(8) })
        row.addView(btn(yes, true, onYes), lp(0, dp(48), 1f))
        s.content.addView(row, lp(MATCH, WRAP))
        s.setOnDismissListener { if (!answered) onNo() }
        s.show()
        return s
    }

    private fun authDialog(host: String, h: HttpAuthHandler) {
        val s = GlassSheet(this).title(tr(R.string.ui_sign_in_to, host))
        fun field(hint: String, pass: Boolean) = EditText(this).apply {
            this.hint = hint; setSingleLine(); setTextColor(p.text); setHintTextColor(p.dim)
            background = rounded(this@MainActivity, p.field, 14f)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            if (pass) inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val u = field(tr(R.string.ui_username), false); val pw = field(tr(R.string.ui_password), true)
        s.content.addView(u, lp(MATCH, WRAP).apply { bottomMargin = dp(8) })
        s.content.addView(pw, lp(MATCH, WRAP).apply { bottomMargin = dp(10) })
        var done = false
        s.row(Ic.LOCK, tr(R.string.ui_sign_in), color = p.accent) { done = true; h.proceed(u.text.toString(), pw.text.toString()); s.dismiss() }
        s.setOnDismissListener { if (!done) h.cancel() }
        s.show()
    }

    private fun showHistoryStack() {
        val w = cur?.web ?: return
        val list = w.copyBackForwardList()
        if (list.size <= 1) return
        val s = GlassSheet(this).title(tr(R.string.ui_tab_history))
        for (i in list.currentIndex - 1 downTo maxOf(0, list.currentIndex - 12)) {
            val item = list.getItemAtIndex(i)
            val steps = i - list.currentIndex
            if (item.url.startsWith(Tab.HOME)) s.row(Ic.HOME, tr(R.string.ui_new_tab)) { w.goBackOrForward(steps); s.dismiss() }
            else s.row(Ic.HISTORY, item.title.ifBlank { item.url }, item.url) { w.goBackOrForward(steps); s.dismiss() }
        }
        s.show()
    }

    internal fun showSiteInfo() {
        val t = cur ?: return
        if (t.isHome) { openEdit(); return }
        showProtection(t)
    }
}
