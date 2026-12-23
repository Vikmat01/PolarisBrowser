package com.polaris.browser

import android.app.DownloadManager
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.text.Editable
import android.text.TextWatcher
import android.text.format.DateUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.core.net.toUri
import androidx.core.view.doOnLayout
import androidx.core.widget.doAfterTextChanged

// ───────────────────────── main menu ─────────────────────────

fun MainActivity.showMenu(testTab: Tab? = null): GlassSheet? {
    val started = Performance.mark()
    val t = testTab ?: cur ?: return null
    val s = GlassSheet(this).fromBar(glassBar)
    val p = Palette.cur

    // quick action row: round liquid-glass buttons, captions underneath
    val quick = hbox(this).apply { setPadding(0, dp(2), 0, dp(8)); gravity = Gravity.TOP }
    var qi = 0
    fun q(ic: String, txt: String, color: Int = p.text, on: () -> Unit) {
        val cell = vbox(this).apply { gravity = Gravity.CENTER_HORIZONTAL }
        val btn = LiquidFrame(this@showMenu).apply {
            background = s.lensFor(this, 29f) ?: GlassDrawable(dp(29).toFloat(), if (p.dark) 0x26FFFFFF else 0x14000000, p.dark, density)
            contentDescription = txt
            foreground = ripple(this@showMenu, null, 30f)
            setOnClickListener { s.dismiss(); on() }
            pressable(0.86f)
        }
        btn.addView(ImageView(this).apply { setImageDrawable(icon(this@showMenu, ic, color)) },
            FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
        cell.addView(btn, lp(dp(58), dp(58)))
        cell.addView(TextView(this).apply {
            text = txt; gravity = Gravity.CENTER; maxLines = 1; includeFontPadding = false
            setTextColor(p.dim)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setAutoSizeTextTypeUniformWithConfiguration(9, 12, 1, TypedValue.COMPLEX_UNIT_SP)
        }, lp(MATCH, dp(18)).apply { topMargin = dp(7) })
        quick.addView(cell, lp(0, WRAP, 1f))
        cell.animateIn(qi++, 14f)
    }
    val home = t.isHome
    if (!home) {
        val marked = !t.incognito && db.isBookmarked(t.url)
        if (t.web?.canGoForward() == true) q(Ic.FORWARD, tr(R.string.ui_forward)) { t.web?.goForward() }
        q(Ic.REFRESH, tr(R.string.ui_update_242)) { t.web?.reload() }
        if (!t.incognito) q(if (marked) Ic.STAR else Ic.STAR_O, tr(R.string.ui_bookmark), if (marked) 0xFFF5B400.toInt() else p.text) { toggleBookmark() }
        q(Ic.SHARE, tr(R.string.ui_share_402)) { share(t.url, t.title) }
        q(Ic.SEARCH, tr(R.string.ui_find)) { openFind() }
        s.content.addView(quick, lp(MATCH, WRAP))
    }

    val sc = object : ScrollView(this) {
        var landscape = false
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val available = MeasureSpec.getSize(heightMeasureSpec)
            val limit = (resources.displayMetrics.heightPixels * 0.68f).toInt()
            val height = if (landscape || limit <= 0) heightMeasureSpec
                else MeasureSpec.makeMeasureSpec(minOf(available, limit), MeasureSpec.AT_MOST)
            super.onMeasure(widthMeasureSpec, height)
        }
    }
    val list = vbox(this)
    sc.addView(list)
    // rows go into scrollable list
    val origContent = s.content
    fun row(ic: String, text: String, sub: String? = null, color: Int = p.text, on: () -> Unit) {
        val r = hbox(this).apply {
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = ripple(this@showMenu, null, 18f)
            setOnClickListener { s.dismiss(); on() }
            pressable(0.97f)
        }
        r.addView(ImageView(this).apply { setImageDrawable(icon(this@showMenu, ic, color)) }, lp(dp(22), dp(22)).apply { marginEnd = dp(14) })
        val col = vbox(this)
        col.addView(label(this, text, 15.5f, color))
        if (sub != null) col.addView(label(this, sub, 12.5f, p.dim).apply { maxLines = 1 })
        r.addView(col, lp(0, WRAP, 1f))
        list.addView(r, lp(MATCH, WRAP))
        r.animateIn(list.childCount + 4)
    }
    fun toggleRow(ic: String, text: String, on: Boolean, action: () -> Unit) {
        val r = hbox(this).apply {
            setPadding(dp(10), dp(6), dp(6), dp(6))
            background = ripple(this@showMenu, null, 16f)
        }
        r.addView(ImageView(this).apply { setImageDrawable(icon(this@showMenu, ic, p.text)) }, lp(dp(22), dp(22)).apply { marginEnd = dp(14) })
        r.addView(label(this, text, 15.5f, p.text), lp(0, WRAP, 1f))
        val sw = Switch(this).apply { isChecked = on; isClickable = false; tintSwitch(this) }
        r.addView(sw)
        r.setOnClickListener { sw.isChecked = !sw.isChecked; r.postDelayed({ s.dismiss(); action() }, 180) }
        list.addView(r, lp(MATCH, WRAP))
        r.animateIn(list.childCount + 4)
    }

    row(Ic.ADD, tr(R.string.ui_new_tab)) { newTab(null, false) }
    row(Ic.INCOGNITO, tr(R.string.ui_new_incognito_tab), color = p.incognito) { newTab(null, true) }
    run {
        val active = if (home) 0 else scripts.all().count { it.enabled && UserScripts.matches(it, t.url) }
        row(Ic.TUNE, tr(R.string.ui_extensions), if (active > 0) tr(R.string.ui_active_on_this_page_405, active) else tr(R.string.ui_userscripts_and_styles)) { showScripts() }
        if (t.cmds.isNotEmpty()) row(Ic.PLAY, tr(R.string.ui_script_commands), t.cmds.take(3).joinToString(", ")) { showScriptCommands() }
    }
    row(Ic.STAR_O, tr(R.string.ui_bookmarks)) { showLibrary(0) }
    row(Ic.HISTORY, tr(R.string.ui_history)) { showLibrary(1) }
    row(Ic.DOWNLOAD, tr(R.string.ui_downloads)) { showLibrary(2) }
    if (!home) {
        row(Ic.READER, tr(R.string.ui_reader_mode), if (t.readerable) tr(R.string.ui_article_found) else null) { openReader() }
        if (prefs.astra && !t.incognito && Astra.installed(this))
            row(Ic.ASTRA, tr(R.string.ui_ask_astra), tr(R.string.ui_summarize_explain_or_translate_this_page), color = p.accent) { askAstra() }
        row(Ic.PLAY, tr(R.string.ui_videos_on_page), tr(R.string.ui_open_in_polaris_player)) { findPageVideos() }
        toggleRow(Ic.DESKTOP, tr(R.string.ui_desktop_site), t.desktop) {
            t.desktop = !t.desktop
            t.web?.let { applySettings(it, t); it.reload() }
        }
    }
    toggleRow(Ic.MOON, tr(R.string.ui_dark_websites), prefs.forceDark) {
        prefs.forceDark = !prefs.forceDark
        tabs.forEach { tb -> tb.web?.let { applySettings(it, tb) } }
        toast(this, if (prefs.forceDark) tr(R.string.ui_dark_websites_enabled_takes_full_effect_in) else tr(R.string.ui_dark_websites_disabled))
        t.web?.reload()
    }
    row(Ic.TUNE, tr(R.string.ui_settings)) { startActivity(Intent(this, SettingsActivity::class.java)) }

    origContent.addView(sc, lp(MATCH, WRAP))
    s.adaptive(menu = true) { wide ->
        sc.landscape = wide
        sc.requestLayout()
    }
    Performance.panel(s, PerfEvent.MENU, started, testTab != null)
    return s
}

// ───────────────────────── tabs overview ─────────────────────────

fun MainActivity.showTabs(testTabs: MutableList<Tab>? = null, selected: Tab? = null): GlassSheet {
    val started = Performance.mark()
    if (testTabs == null) tabLifecycle.cancelPreview()
    val tabs = testTabs ?: this.tabs
    val s = GlassSheet(this, fullHeight = true).fromBar(glassBar)
    val p = Palette.cur
    var showInc = testTabs == null && cur?.incognito == true
    var animateCards = true

    val seg = hbox(this).apply {
        background = rounded(this@showTabs, p.field, 18f)
        setPadding(dp(3), dp(3), dp(3), dp(3))
    }
    val grid = vbox(this).apply { clipChildren = false }
    val scroll = TabScroll(this).apply { addView(grid); isVerticalScrollBarEnabled = false }

    lateinit var render: () -> Unit
    val collapsed = mutableSetOf<TabSection>()
    var unfoldAfterDrop: TabSection? = null
    fun View.dropTarget(target: Tab) {
        val normal = foreground
        setOnDragListener { v, event ->
            val source = event.localState as? Tab ?: return@setOnDragListener false
            when (event.action) {
                android.view.DragEvent.ACTION_DRAG_STARTED ->
                    return@setOnDragListener source !== target && source.incognito == target.incognito
                android.view.DragEvent.ACTION_DRAG_ENTERED ->
                    v.foreground = rounded(v.context, (p.accent and 0xffffff) or 0x44000000, 16f)
                android.view.DragEvent.ACTION_DRAG_EXITED, android.view.DragEvent.ACTION_DRAG_ENDED ->
                    v.foreground = normal
                android.view.DragEvent.ACTION_DROP -> {
                    if (!tabs.moveCard(source, target)) return@setOnDragListener false
                    animateCards = false
                    val card = grid.findViewWithTag<View>(source)
                    if (card != null && target.section() in collapsed && v.parent === grid) {
                        v.absorbCard(card, event.x, event.y) {
                            if (collapsed.remove(target.section())) unfoldAfterDrop = target.section()
                            render()
                        }
                    } else {
                        collapsed.remove(target.section())
                        // Capture coordinates before Android ends the drag and releases the shadow.
                        val motion = TabReflow(grid, source, v, event.x, event.y)
                        grid.post {
                            if (v.isAttachedToWindow) {
                                render()
                                motion.play(grid)
                            }
                        }
                    }
                }
            }
            true
        }
    }
    val tools = hbox(this)
    val search = EditText(this).apply {
        hint = tr(R.string.ui_search_tabs)
        setSingleLine()
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        setTextColor(p.text)
        setHintTextColor(p.dim)
        setPadding(dp(14), 0, dp(10), 0)
        background = rounded(this@showTabs, p.field, 20f)
        imeOptions = android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or
            android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
        isSaveEnabled = false
    }
    search.setOnEditorActionListener { view, action, _ ->
        if (action != android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) false else {
            view.clearFocus()
            getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                .hideSoftInputFromWindow(view.windowToken, 0)
            true
        }
    }
    tools.addView(search, lp(0, dp(40), 1f))
    val recent = iconButton(this, Ic.HISTORY, 40, 20) { closedTabs(s) }.apply {
        contentDescription = tr(R.string.ui_recently_closed)
    }
    tools.addView(recent)
    var switching = false
    fun segBtn(text: String, inc: Boolean) = TextView(this).apply {
        this.text = text; gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setOnClickListener {
            if (showInc != inc) {
                showInc = inc
                collapsed.clear()
                switching = true
                search.text.clear()
                switching = false
                scroll.scrollTo(0, 0)
                animateCards = true
                render()
            }
        }
    }
    val bNormal = segBtn(tr(R.string.ui_tabs), false)
    val bInc = segBtn(tr(R.string.ui_incognito), true)
    var wide = false

    // Keep only the preceding render, scoped to this dialog. A change to any
    // displayed value (including the selected outline) requires a fresh card.
    var cards = mutableMapOf<TabCardState, FrameLayout>()
    val privateAurora by lazy { Palette.build(true, "graphite", prefs.glass).aurora }
    fun makeCard(state: TabCardState): FrameLayout {
        val tab = state.tab
        val card = FrameLayout(this).apply {
            tag = tab
            val active = state.active
            background = glass(this@showTabs, 20f, p, strong = true)
            if (active) foreground = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(20).toFloat(); setStroke(dp(2.5f), if (tab.incognito) p.incognito else p.accent)
            }
            clipToOutline = true
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(v: View, o: android.graphics.Outline) { o.setRoundRect(0, 0, v.width, v.height, dp(20).toFloat()) }
            }
            elevation = dp(3).toFloat()
            setOnClickListener { s.dismiss(); selectTab(tab) }
            setOnLongClickListener {
                startDragAndDrop(android.content.ClipData.newPlainText("", ""),
                    TabShadow(this), tab, 0)
            }
            dropTarget(tab)
        }
        val col = vbox(this)
        val head = hbox(this).apply { setPadding(dp(10), dp(8), dp(4), dp(4)) }
        head.addView(ImageView(this).apply {
            val f = state.favicon
            if (f != null) setImageBitmap(f) else setImageDrawable(icon(this@showTabs, if (tab.incognito) Ic.INCOGNITO else Ic.GLOBE, p.dim))
        }, lp(dp(16), dp(16)).apply { marginEnd = dp(6) })
        head.addView(label(this, state.title, 12.5f, p.text, true).apply {
            maxLines = 1
        }, lp(0, WRAP, 1f))
        head.addView(iconButton(this, Ic.MORE, 32, 18, p.text) {
            tabActions(tab, s) {
                if (tabs.none { it.incognito == showInc }) showInc = false
                collapsed.clear()
                render()
            }
        }.apply { contentDescription = tr(R.string.ui_tab_actions) })
        head.addView(iconButton(this, Ic.CLOSE, 30, 16, p.dim) {
            val c = card
            if (!c.isEnabled) return@iconButton
            c.isEnabled = false
            it.isEnabled = false
            c.animate().setStartDelay(0).alpha(0f).scaleX(0.82f).scaleY(0.82f).translationY(-dp(10).toFloat())
                .setDuration(220).setInterpolator(android.view.animation.AccelerateDecelerateInterpolator()).withEndAction {
                    val last = tabs.count { it.incognito == showInc } == 1
                    if (last && !showInc) {
                        // closing the only tab: go straight to a fresh home page instead of re-drawing a new card
                        s.dismiss(); closeTab(tab)
                    } else {
                        val motion = TabReflow(grid)
                        closeTab(tab)
                        if (tabs.none { it.incognito == showInc }) showInc = false
                        animateCards = false; render()
                        motion.play(grid)
                    }
                }.start()
        }.apply { contentDescription = tr(R.string.ui_close_tab, state.title) })
        col.addView(head)
        val thumb = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            val th = state.thumb
            if (th != null) setImageBitmap(th)
            else {
                val au = if (tab.incognito) privateAurora else p.aurora
                background = android.graphics.drawable.GradientDrawable(
                    android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                    intArrayOf(au[0], Palette.mix(au[1] and 0xFFFFFF, (if (p.dark || tab.incognito) 0x090B12 else 0xF3F5FA), 0.35f) or 0xFF000000.toInt(), au[2])
                )
                setImageDrawable(icon(this@showTabs, if (tab.incognito) Ic.INCOGNITO else Ic.POLARIS, 0xE6FFFFFF.toInt()))
                scaleType = ImageView.ScaleType.CENTER
                setPadding(dp(40), dp(40), dp(40), dp(40))
            }
        }
        col.addView(thumb, lp(MATCH, 0, 1f))
        card.addView(col, FrameLayout.LayoutParams(MATCH, MATCH))
        return card
    }

    render = {
        val gridStart = Performance.mark()
        listOf(bNormal to false, bInc to true).forEach { (b, inc) ->
            val sel = inc == showInc
            b.isSelected = sel
            b.background = if (sel) glass(this, 16f, p, strong = true) else null
            b.setTextColor(if (sel) (if (inc) p.incognito else p.text) else p.dim)
            b.text = tr(if (inc) R.string.private_tab_count else R.string.tab_count, tabs.count { it.incognito == inc })
        }
        val previous = cards
        cards = mutableMapOf()
        grid.removeAllViews()
        Incog.secure(s.window, showInc || cur?.incognito == true)
        recent.visibility = if (showInc) View.GONE else View.VISIBLE
        val query = search.text.toString().trim()
        val sections = tabs.sections(showInc, query)
        if (sections.isEmpty()) {
            grid.addView(label(this, if (query.isNotEmpty()) tr(R.string.ui_no_results) else if (showInc) tr(R.string.ui_no_incognito_tabs_ntheir_history_is_not) else tr(R.string.ui_no_tabs), 15f, p.dim).apply {
                gravity = Gravity.CENTER; maxLines = 3; setPadding(0, dp(60), 0, 0)
            }, lp(MATCH, WRAP))
        }
        val columns = SheetLayout.columns(scroll.width, dp(12), dp(132))
        val cardW = ((scroll.width - dp(12) * (columns - 1)) / columns).coerceAtLeast(1)
        val cardH = if (wide) scroll.height.coerceAtLeast(dp(128)) else (cardW * 1.35f).toInt()
        val reveal = unfoldAfterDrop
        unfoldAfterDrop = null
        var cardIndex = 0
        for ((section, list) in sections) {
            val opening = query.isEmpty() && reveal == section
            val folded = opening || (query.isEmpty() && section in collapsed)
            val stack = TabStack(this, folded)
            var chevron: ImageView? = null
            if (section.pinned || section.group.isNotEmpty() || sections.size > 1) {
                val name = if (section.pinned) tr(R.string.ui_pinned) else section.group.ifEmpty { tr(R.string.ui_ungrouped) }
                val header = hbox(this).apply { setPadding(dp(14), 0, dp(14), 0) }
                if (section.pinned) {
                    header.addView(ImageView(this).apply { setImageDrawable(icon(this@showTabs, Ic.STAR, p.text)) },
                        lp(dp(16), dp(16)).apply { marginEnd = dp(8) })
                } else if (section.group.isNotEmpty()) {
                    header.addView(View(this).apply {
                        background = rounded(this@showTabs, groupColors[list.first().groupColor], 6f)
                    }, lp(dp(11), dp(11)).apply { marginEnd = dp(8) })
                }
                header.addView(label(this, "$name · ${list.size}", 14f, p.text, true), lp(0, WRAP, 1f))
                if (query.isEmpty()) {
                    chevron = ImageView(this).apply {
                        setImageDrawable(icon(this@showTabs, Ic.UP, p.dim))
                        rotation = if (folded) 180f else 0f
                    }
                    header.addView(chevron, lp(dp(18), dp(18)))
                    header.setOnClickListener {
                        if (!collapsed.add(section)) collapsed.remove(section)
                        stack.move(section in collapsed, chevron)
                    }
                }
                if (section.group.isNotEmpty()) header.setOnLongClickListener {
                    chooseGroup(list.first(), { collapsed.clear(); render() }, edit = true)
                    true
                }
                header.tag = section
                header.dropTarget(list.first())
                grid.addView(header, lp(MATCH, dp(40)).apply { bottomMargin = dp(6) })
            }
            grid.addView(stack, lp(MATCH, WRAP))
            list.chunked(columns).forEach { pair ->
                cardIndex++
                val row = hbox(this).apply { gravity = Gravity.TOP; clipChildren = false; isBaselineAligned = false }
                pair.forEachIndexed { i, tab ->
                    val state = TabCardState(tab, tab === (selected ?: cur))
                    val old = previous.remove(state)
                    val card = if (old != null && old.isEnabled) {
                        (old.parent as? ViewGroup)?.removeView(old)
                        old.animate().cancel()
                        old.animate().setStartDelay(0)
                        old.alpha = 1f
                        old.translationX = 0f
                        old.translationY = 0f
                        old.translationZ = 0f
                        old.scaleX = 1f
                        old.scaleY = 1f
                        old.rotation = 0f
                        old.resetPivot()
                        old
                    } else makeCard(state)
                    cards[state] = card
                    row.addView(card, lp(cardW, cardH).apply { if (columns == 2 && i == 0) marginEnd = dp(12) })
                    if (animateCards && !folded && cardIndex <= 6) card.animateIn((cardIndex - 1) * columns + i, 24f)
                }
                stack.addView(row, lp(MATCH, cardH).apply { bottomMargin = dp(if (pair.last() === list.last()) 6 else 12) })
            }
            if (opening) {
                stack.move(false, chevron)
                stack.doOnLayout {
                    // Moving the last card out of an earlier group shifts the destination.
                    val top = stack.top - dp(46)
                    if (top < scroll.scrollY || stack.top + dp(48) > scroll.scrollY + scroll.height) {
                        scroll.scrollTo(0, top.coerceAtLeast(0))
                    }
                }
            }
        }
        Performance.end(PerfEvent.GRID, gridStart)
    }

    search.doAfterTextChanged {
        if (switching) return@doAfterTextChanged
        animateCards = false
        scroll.scrollTo(0, 0)
        render()
    }
    val bottom = hbox(this).apply { setPadding(0, dp(10), 0, 0) }
    fun pill(text: String, primary: Boolean, on: () -> Unit) = TextView(this).apply {
        this.text = text; gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(if (primary) Color.BLACK else p.text)
        background = ripple(this@showTabs, rounded(this@showTabs, if (primary) p.accent else p.field, 22f), 22f)
        setOnClickListener { on() }
    }
    bottom.addView(pill(tr(R.string.ui_close_all), false) {
        val pinned = !showInc && tabs.any { it.pinned && !it.incognito }
        val close = { s.dismiss(); closeAll(showInc) }
        if (pinned || search.text.isNotBlank()) {
            confirm(tr(R.string.ui_close_tabs), tr(R.string.ui_all_unpinned_tabs_in_this_mode_will),
                tr(R.string.ui_close), tr(R.string.ui_cancel), onYes = close)
        } else close()
    }, lp(0, dp(46), 1f).apply { marginEnd = dp(10) })
    bottom.addView(pill(tr(R.string.ui_new), true) { s.dismiss(); newTab(null, showInc) }, lp(0, dp(46), 1.3f))
    val rail = vbox(this)
    scroll.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, oright, ob ->
        if (r-l != oright-ol || (wide && b-t != ob-ot)) {
            render()
            animateCards = false
        }
    }
    s.adaptive(menu = false) { landscape ->
        wide = landscape
        s.content.removeAllViews()
        (rail.parent as? ViewGroup)?.removeView(rail)
        rail.removeAllViews()
        seg.removeAllViews()
        val axis = if (wide) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        seg.orientation = axis
        bottom.orientation = axis
        for (button in listOf(bNormal, bInc)) {
            seg.addView(button, if (wide) lp(MATCH, dp(40)) else lp(0, dp(36), 1f))
        }
        for (i in 0..1) {
            bottom.getChildAt(i).layoutParams = if (wide) lp(MATCH, dp(44)).apply {
                topMargin = if (i == 1) dp(6) else 0
            } else lp(0, dp(46), if (i == 0) 1f else 1.3f).apply {
                marginEnd = if (i == 0) dp(10) else 0
            }
        }
        s.content.orientation = if (wide) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        if (wide) {
            rail.addView(seg, lp(MATCH, WRAP))
            rail.addView(tools, lp(MATCH, WRAP).apply { topMargin = dp(8) })
            rail.addView(Space(this), lp(MATCH, 0, 1f))
            rail.addView(bottom, lp(MATCH, WRAP))
            s.content.addView(ScrollView(this).apply { addView(rail); isFillViewport = true },
                lp(dp(156), MATCH).apply { marginEnd = dp(14) })
            s.content.addView(scroll, lp(0, MATCH, 1f))
        } else {
            s.content.addView(seg, lp(MATCH, WRAP).apply { bottomMargin = dp(12) })
            s.content.addView(tools, lp(MATCH, WRAP).apply { bottomMargin = dp(8) })
            s.content.addView(scroll, lp(MATCH, 0, 1f))
            s.content.addView(bottom, lp(MATCH, WRAP))
        }
    }
    Performance.panel(s, PerfEvent.TABS, started, testTabs != null)
    return s
}

// ───────────────────────── library: bookmarks / history / downloads ─────────────────────────

fun MainActivity.showLibrary(startTab: Int) {
    val s = GlassSheet(this, fullHeight = true)
    val p = Palette.cur
    var tab = startTab
    val seg = hbox(this).apply {
        background = rounded(this@showLibrary, p.field, 18f)
        setPadding(dp(3), dp(3), dp(3), dp(3))
    }
    val search = EditText(this).apply {
        hint = tr(R.string.ui_search_history); setSingleLine()
        setTextColor(p.text); setHintTextColor(p.dim)
        background = rounded(this@showLibrary, p.field, 16f)
        setPadding(dp(14), dp(10), dp(14), dp(10))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
    }
    val list = vbox(this)
    val scroll = ScrollView(this).apply { addView(list) }
    val footer = hbox(this)
    lateinit var render: () -> Unit
    val names = listOf(tr(R.string.ui_bookmarks), tr(R.string.ui_history), tr(R.string.ui_downloads))
    val btns = names.mapIndexed { i, n ->
        TextView(this).apply {
            text = n; gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setOnClickListener { tab = i; render() }
        }.also { seg.addView(it, lp(0, dp(36), 1f)) }
    }

    fun entryRow(ic: String, title: String, sub: String, onClick: () -> Unit, onLong: (() -> Unit)?, onDelete: (() -> Unit)?) {
        val r = hbox(this).apply {
            setPadding(dp(10), dp(9), dp(2), dp(9))
            background = ripple(this@showLibrary, null, 16f)
            setOnClickListener { onClick() }
            if (onLong != null) setOnLongClickListener { onLong(); true }
        }
        r.addView(ImageView(this).apply { setImageDrawable(icon(this@showLibrary, ic, p.dim)) }, lp(dp(20), dp(20)).apply { marginEnd = dp(14) })
        val c = vbox(this)
        c.addView(label(this, title, 15f, p.text).apply { maxLines = 1 })
        c.addView(label(this, sub, 12f, p.dim).apply { maxLines = 1 })
        r.addView(c, lp(0, WRAP, 1f))
        if (onDelete != null) r.addView(iconButton(this, Ic.CLOSE, 38, 16, p.dim) { onDelete() })
        list.addView(r, lp(MATCH, WRAP))
    }
    fun header(text: String) {
        list.addView(label(this, text, 12.5f, p.accent, true).apply { setPadding(dp(10), dp(12), dp(10), dp(4)) })
    }
    fun open(url: String) { s.dismiss(); cur?.let { load(it, url) } }

    render = {
        btns.forEachIndexed { i, b ->
            b.background = if (i == tab) glass(this, 16f, p, strong = true) else null
            b.setTextColor(if (i == tab) p.text else p.dim)
        }
        search.visibility = if (tab == 1) View.VISIBLE else View.GONE
        list.removeAllViews()
        footer.removeAllViews()
        when (tab) {
            0 -> {
                val bm = db.bookmarks()
                if (bm.isEmpty()) list.addView(label(this, tr(R.string.ui_no_bookmarks_yet), 15f, p.dim).apply { setPadding(dp(10), dp(30), 0, 0) })
                bm.forEach { e ->
                    entryRow(Ic.STAR, e.title.ifBlank { e.url }, e.url.removePrefix("https://").removePrefix("www."),
                        { open(e.url) },
                        { renameDialog(e) { render() } },
                        { db.removeBookmark(e.url); render() })
                }
                list.addView(label(this, tr(R.string.ui_the_first_12_bookmarks_appear_on_the), 12f, p.dim).apply {
                    maxLines = 3; setPadding(dp(10), dp(14), dp(10), 0)
                })
            }
            1 -> {
                val items = db.history(search.text.toString())
                if (items.isEmpty()) list.addView(label(this, tr(R.string.ui_history_is_empty), 15f, p.dim).apply { setPadding(dp(10), dp(30), 0, 0) })
                var lastDay = ""
                items.forEach { e ->
                    val day = when {
                        DateUtils.isToday(e.ts) -> tr(R.string.ui_today)
                        DateUtils.isToday(e.ts + DateUtils.DAY_IN_MILLIS) -> tr(R.string.ui_yesterday)
                        else -> DateUtils.formatDateTime(this, e.ts, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY)
                    }
                    if (day != lastDay) { header(day); lastDay = day }
                    val time = DateUtils.formatDateTime(this, e.ts, DateUtils.FORMAT_SHOW_TIME)
                    entryRow(Ic.HISTORY, e.title.ifBlank { e.url }, "$time · ${e.url.toUri().host?.removePrefix("www.") ?: ""}",
                        { open(e.url) }, null, { db.deleteHistory(e.id); render() })
                }
                footer.addView(TextView(this).apply {
                    text = tr(R.string.ui_clear_history); gravity = Gravity.CENTER
                    setTextColor(0xFFE5484D.toInt()); setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                    background = ripple(this@showLibrary, rounded(this@showLibrary, p.field, 20f), 20f)
                    setOnClickListener {
                        confirm(tr(R.string.ui_clear_history_435), tr(R.string.ui_all_browsing_history_will_be_deleted), tr(R.string.ui_clear_437), tr(R.string.ui_cancel), danger = true,
                            onYes = { db.clearHistory(); render() })
                    }
                }, lp(MATCH, dp(44), 1f))
            }
            2 -> {
                val dm = getSystemService(DownloadManager::class.java)
                val dls = db.downloads()
                if (dls.isEmpty()) list.addView(label(this, tr(R.string.ui_no_downloads_yet), 15f, p.dim).apply { setPadding(dp(10), dp(30), 0, 0) })
                var live = false
                dls.forEach { d ->
                    var status = tr(R.string.ui_unknown)
                    var local: Uri? = null
                    var mime = d.mime
                    var retry: (() -> Unit)? = null
                    val job = Downloader.jobs[d.id]
                    if (d.sysId == 0L) {
                        // our own downloader
                        val checking = Downloader.checking(d.id)
                        if (checking) {
                            status = tr(R.string.ui_checking_file)
                            live = true
                        } else if (job != null) {
                            status = Downloader.status(this, job)
                            if (job.state == Downloader.DONE) local = job.uri
                            if (job.state != Downloader.DONE && job.state != Downloader.FAILED) live = true
                            mime = job.mime
                        } else when (d.state) {
                            Downloader.DONE -> { status = tr(R.string.ui_done_441, Downloader.fmt(this, d.total)); local = d.uri.toUri() }
                            else -> status = tr(R.string.ui_interrupted_tap_to_retry)
                        }
                        if (!checking && local == null && (job == null || job.state == Downloader.FAILED)) retry = {
                            db.deleteDownload(d.id); Downloader.jobs.remove(d.id)
                            Downloader.start(this, db, d.url, d.name, d.mime, mapOf("User-Agent" to mobileUa))
                            render()
                        }
                    } else try {
                        dm.query(DownloadManager.Query().setFilterById(d.sysId)).use { c ->
                            if (c.moveToFirst()) {
                                val st = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                                val done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                                val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                                val fmt = { b: Long -> Downloader.fmt(this, b) }
                                status = when (st) {
                                    DownloadManager.STATUS_SUCCESSFUL -> { local = dm.getUriForDownloadedFile(d.sysId); tr(R.string.ui_done_443, fmt(total)) }
                                    DownloadManager.STATUS_RUNNING -> { live = true; if (total > 0) tr(R.string.ui_downloading_of, done * 100 / total, fmt(done), fmt(total)) else tr(R.string.ui_downloading, fmt(done)) }
                                    DownloadManager.STATUS_PENDING, DownloadManager.STATUS_PAUSED, DownloadManager.STATUS_FAILED -> {
                                        // stuck in the system queue: offer to fetch it with our own downloader
                                        retry = {
                                            try { dm.remove(d.sysId) } catch (_: Exception) {}
                                            db.deleteDownload(d.id)
                                            Downloader.start(this, db, d.url, d.name, d.mime, mapOf("User-Agent" to mobileUa))
                                            render()
                                        }
                                        tr(R.string.ui_system_download_stalled_tap_to_download_again)
                                    }
                                    else -> status
                                }
                                if (mime.isEmpty()) mime = dm.getMimeTypeForDownloadedFile(d.sysId) ?: ""
                            } else status = tr(R.string.ui_file_deleted)
                        }
                    } catch (_: Exception) {}
                    val isVideo = mime.startsWith("video/") || MainActivity.VIDEO_EXT.matches(d.name)
                    entryRow(if (isVideo) Ic.PLAY else Ic.DOWNLOAD, d.name, status, {
                        val u = local
                        val r = retry
                        if (u == null) { if (r != null) r() else toast(this, status) }
                        else if (isVideo) PlayerActivity.openLocal(this, u, d.name)
                        else try {
                            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, mime.ifEmpty { "*/*" })
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                        } catch (_: Exception) { toast(this, tr(R.string.ui_no_app_can_open_this_file)) }
                    }, null, {
                        if (d.sysId == 0L) {
                            if (job != null && job.state != Downloader.DONE) Downloader.cancel(d.id) else Downloader.jobs.remove(d.id)
                        } else try { dm.remove(d.sysId) } catch (_: Exception) {}
                        db.deleteDownload(d.id); render()
                    })
                }
                // live progress while anything is downloading
                if (live) list.postDelayed({ if (s.isShowing && tab == 2) render() }, 700)
                footer.addView(TextView(this).apply {
                    text = tr(R.string.ui_open_downloads_folder); gravity = Gravity.CENTER
                    setTextColor(p.text); setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                    background = ripple(this@showLibrary, rounded(this@showLibrary, p.field, 20f), 20f)
                    setOnClickListener {
                        try { startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)) } catch (_: Exception) {}
                    }
                }, lp(MATCH, dp(44), 1f))
            }
        }
    }
    search.addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun afterTextChanged(e: Editable?) { if (tab == 1) render() }
    })
    s.content.addView(seg, lp(MATCH, WRAP).apply { bottomMargin = dp(10) })
    s.content.addView(search, lp(MATCH, WRAP).apply { bottomMargin = dp(6) })
    s.content.addView(scroll, lp(MATCH, 0, 1f))
    s.content.addView(footer, lp(MATCH, WRAP).apply { topMargin = dp(8) })
    render()
    s.show()
}

private fun MainActivity.renameDialog(e: Entry, done: () -> Unit) {
    val p = Palette.cur
    val s = GlassSheet(this).title(tr(R.string.ui_rename))
    val f = EditText(this).apply {
        setText(e.title); setSingleLine(); setTextColor(p.text)
        background = rounded(this@renameDialog, p.field, 14f)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        selectAll()
    }
    s.content.addView(f, lp(MATCH, WRAP).apply { bottomMargin = dp(10) })
    s.row(Ic.STAR, tr(R.string.ui_save), color = p.accent) { db.renameBookmark(e.id, f.text.toString()); s.dismiss(); done() }
    s.showScrollable()
}

// ───────────────────────── page videos ─────────────────────────

fun MainActivity.findPageVideos() {
    val t = cur ?: return
    val w = t.web ?: return
    val js = "(function(){var out=[];function add(u,n){if(u&&/^https?:/.test(u)&&out.indexOf(u)<0)out.push(u)}" +
            "function scan(d){d.querySelectorAll('video').forEach(function(v){add(v.currentSrc||v.src);v.querySelectorAll('source').forEach(function(s){add(s.src)})});" +
            "d.querySelectorAll('a[href]').forEach(function(a){if(/\\.(mp4|webm|mkv|m3u8|mov)(\\?|$)/i.test(a.href))add(a.href)});" +
            "d.querySelectorAll('iframe').forEach(function(f){try{scan(f.contentDocument)}catch(e){}})}scan(document);return JSON.stringify(out)})()"
    w.evaluateJavascript(js) { r ->
        val str = (try { org.json.JSONTokener(r).nextValue() } catch (_: Exception) { null }) as? String ?: "[]"
        val arr = org.json.JSONArray(str)
        val urls = List(arr.length()) { arr.getString(it) }
        val cookie = { u: String -> Incog.cookie(t.incognito, u) }
        when (urls.size) {
            0 -> toast(this, tr(R.string.ui_no_direct_video_links_found_for_streaming))
            1 -> PlayerActivity.open(this, urls[0], t.url, t.title, cookie(urls[0]), w.settings.userAgentString, t.incognito)
            else -> {
                val s = GlassSheet(this).title(tr(R.string.ui_videos_on_page))
                urls.take(12).forEachIndexed { i, u ->
                    s.row(Ic.PLAY, tr(R.string.ui_video, i + 1), u) { s.dismiss(); PlayerActivity.open(this, u, t.url, t.title, cookie(u), w.settings.userAgentString, t.incognito) }
                }
                s.showScrollable()
            }
        }
    }
}


fun tintSwitch(sw: Switch) {
    val p = Palette.cur
    val st = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
    sw.thumbTintList = android.content.res.ColorStateList(st, intArrayOf(Color.WHITE, if (p.dark) 0xFFD0D5DE.toInt() else Color.WHITE))
    sw.trackTintList = android.content.res.ColorStateList(st, intArrayOf(p.accent, if (p.dark) 0x55FFFFFF else 0x33000000))
    sw.trackTintMode = android.graphics.PorterDuff.Mode.SRC
}
