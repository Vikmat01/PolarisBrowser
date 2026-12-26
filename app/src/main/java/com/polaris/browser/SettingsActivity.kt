package com.polaris.browser

import android.app.Activity
import android.app.role.RoleManager
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateUtils
import android.util.TypedValue
import android.view.Gravity
import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import android.widget.*
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isEmpty

class SettingsActivity : Activity() {
    private lateinit var prefs: Prefs
    private val backup by lazy { BackupUi(this) { render() } }
    private lateinit var list: LinearLayout
    private val p get() = Palette.cur

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        Effects.configure(this, prefs.effects)
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        val root = FrameLayout(this)
        val scroll = ScrollView(this)
        list = vbox(this).apply { setPadding(dp(14), dp(8), dp(14), dp(40)) }
        scroll.addView(list)
        root.addView(scroll)
        root.setOnApplyWindowInsetsListener { view, ins ->
            val compat = WindowInsetsCompat.toWindowInsetsCompat(ins, view)
            val st = compat.getInsets(WindowInsetsCompat.Type.statusBars()).top
            val nb = compat.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            list.setPadding(dp(14), st + dp(8), dp(14), nb + dp(40))
            ins
        }
        setContentView(root)
        render()
    }


    private fun render() {
        Palette.cur = Palette.forPrefs(this, prefs)
        window.decorView.setBackgroundColor(p.bg)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = !p.dark; isAppearanceLightNavigationBars = !p.dark
        }
        list.removeAllViews()
        val head = hbox(this)
        head.addView(iconButton(this, Ic.BACK) { finish() })
        head.addView(label(this, tr(R.string.ui_settings), 24f, p.text, true).apply { setPadding(dp(6), 0, 0, 0) })
        list.addView(head, lp(MATCH, WRAP).apply { bottomMargin = dp(10) })

        val engineName = Prefs.ENGINES.first { it.first == prefs.engine }.second
        section(tr(R.string.ui_search)) {
            item(tr(R.string.ui_search_engine), engineName) {
                choose(tr(R.string.ui_search_engine), Prefs.ENGINES, prefs.engine) { prefs.engine = it; render() }
            }
        }

        section(tr(R.string.ui_tabs)) {
            val periods = listOf("0" to tr(R.string.ui_never), "1" to tr(R.string.ui_after_a_day), "7" to tr(R.string.ui_after_a_week), "30" to tr(R.string.ui_after_30_days))
            val current = prefs.closeDays.toString()
            item(tr(R.string.ui_close_inactive_tabs_at_startup), periods.firstOrNull { it.first == current }?.second ?: tr(R.string.ui_never)) {
                choose(tr(R.string.ui_except_active_and_pinned_tabs), periods, current) {
                    prefs.closeDays = it.toInt()
                    render()
                }
            }
        }

        section(tr(R.string.ui_appearance)) {
            val app = application as PolarisApp
            val languages = listOf("auto" to tr(R.string.system_language), "ru" to "Русский",
                "en" to "English", "es" to "Español")
            item(tr(R.string.language), languages.firstOrNull { it.first == app.choice }?.second) {
                choose(tr(R.string.language), languages, app.choice) { app.choice = it; render() }
            }
            colorPicker(this)
            val quality = Quality.choices.firstOrNull { it.first == prefs.effects } ?: Quality.choices.first()
            val current = if (quality.first == "auto") tr(R.string.ui_auto) + Effects.level.label.lowercase() else quality.second
            item(tr(R.string.ui_effects_quality), current) {
                choose(tr(R.string.ui_effects_quality), Quality.choices, quality.first) {
                    prefs.effects = it
                    Effects.configure(this@SettingsActivity, it)
                    render()
                }
            }
            val glassLevels = listOf("clear" to tr(R.string.ui_clear), "frost" to tr(R.string.ui_frosted), "solid" to tr(R.string.ui_dense))
            item(tr(R.string.ui_glass), glassLevels.first { it.first == prefs.glass }.second) {
                choose(tr(R.string.ui_glass), glassLevels, prefs.glass) { prefs.glass = it; render() }
            }
            val modes = listOf("auto" to tr(R.string.ui_auto_299), "gestures" to tr(R.string.ui_gestures_edge_to_edge),
                "buttons" to tr(R.string.ui_buttons_with_margin))
            val mode = modes.firstOrNull { it.first == prefs.navigationMode } ?: modes.first()
            item(tr(R.string.ui_system_navigation), mode.second) {
                choose(tr(R.string.ui_system_navigation), modes, mode.first, hint = tr(R.string.navigation_hint)) {
                    prefs.navigationMode = it
                    render()
                }
            }
            val bgName = if (prefs.homeBgVer > 0) tr(R.string.ui_custom_photo) else tr(R.string.ui_aurora)
            item(tr(R.string.ui_home_background), bgName) {
                val opts = mutableListOf("aurora" to tr(R.string.ui_northern_lights), "pick" to tr(R.string.ui_choose_image))
                choose(tr(R.string.ui_home_background), opts, if (prefs.homeBgVer > 0) "pick" else "aurora") {
                    if (it == "pick") pickImage()
                    else { prefs.homeBgVer = 0; java.io.File(filesDir, "home_bg.jpg").delete(); render() }
                }
            }
            toggle(tr(R.string.ui_home_animation), tr(R.string.ui_moving_aurora_twinkling_stars_and_slow_photo), prefs.homeAnim) { prefs.homeAnim = it }
            toggle(tr(R.string.ui_dark_websites), tr(R.string.ui_darken_sites_without_a_dark_theme), prefs.forceDark) { prefs.forceDark = it }
            toggle(tr(R.string.ui_shrink_toolbar_on_scroll), null, prefs.autoHideBar) { prefs.autoHideBar = it }
            toggle(tr(R.string.ui_pull_to_refresh), tr(R.string.ui_pull_down_from_the_top_of_the), prefs.pullToRefresh) { prefs.pullToRefresh = it }
            val zooms = listOf(80, 90, 100, 110, 120, 135, 150).map { it.toString() to "$it%" }
            item(tr(R.string.ui_text_size), "${prefs.textZoom}%") {
                choose(tr(R.string.ui_text_size), zooms, prefs.textZoom.toString()) { prefs.textZoom = it.toInt(); render() }
            }
        }

        val updated = if (prefs.listsUpdated == 0L) tr(R.string.ui_not_downloaded_yet) else
            DateUtils.getRelativeTimeSpanString(prefs.listsUpdated, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
        val protectionIndex = list.childCount
        section(tr(R.string.ui_site_protection)) {
            toggle(tr(R.string.ui_block_ads_and_trackers), null, prefs.adblock) { prefs.adblock = it }
            item(tr(R.string.ui_protection_level), protectionModes.first { it.first == prefs.mode }.second) { chooseProtection() }
            if (prefs.mode == "custom") {
                toggle("EasyPrivacy", tr(R.string.ui_known_tracking_domains), prefs.usePrivacy) {
                    prefs.sp.edit { putBoolean("easyPrivacy", it) }
                    render()
                }
                if (prefs.usePrivacy) toggle(tr(R.string.ui_first_party_trackers), tr(R.string.ui_may_break_some_pages), prefs.firstPartyPrivacy) {
                    prefs.sp.edit { putBoolean("ownTrackers", it) }
                }
                toggle(tr(R.string.ui_clean_links), tr(R.string.ui_remove_utm_fbclid_and_other_tags), prefs.sp.getBoolean("cleanLinks", true)) {
                    prefs.sp.edit { putBoolean("cleanLinks", it) }
                }
                toggle(tr(R.string.ui_use_custom_lists), null, prefs.useCustom) { prefs.sp.edit { putBoolean("useCustom", it) } }
            }
            item(tr(R.string.ui_custom_filter_lists), tr(R.string.ui_local_rules, AdBlocker.customCount)) { manageFilters() }
            toggle(tr(R.string.ui_hide_ad_spaces), tr(R.string.ui_remove_gaps_left_by_blocked_ads), prefs.cosmetic) { prefs.cosmetic = it }
            toggle(tr(R.string.ui_block_pop_ups), null, prefs.blockPopups) { prefs.blockPopups = it }
            item(tr(R.string.ui_statistics), tr(R.string.ui_total_blocked, prefs.blockedTotal)) { showTotals(prefs) }
            item(tr(R.string.ui_update_filters), tr(R.string.ui_ads_easyprivacy, AdBlocker.ruleCount, AdBlocker.privacyCount, updated)) {
                if (AdBlocker.updating) { toast(this@SettingsActivity, tr(R.string.ui_update_in_progress)); return@item }
                toast(this@SettingsActivity, tr(R.string.ui_updating_filters))
                AdBlocker.update(applicationContext, prefs) { ok ->
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        toast(this@SettingsActivity, if (ok) tr(R.string.ui_filters_updated) else tr(R.string.ui_some_lists_could_not_be_updated))
                        render()
                    }
                }
            }
            val allowed = prefs.exceptions()
            if (allowed.isNotEmpty()) item(tr(R.string.ui_site_exceptions), tr(R.string.ui_sites_340, allowed.size)) {
                val sheet = GlassSheet(this@SettingsActivity).title(tr(R.string.ui_enable_protection_for_site))
                allowed.sorted().forEach { host ->
                    sheet.row(Ic.SHIELD, host) {
                        prefs.sp.edit { putStringSet("allowSites", prefs.exceptions() - host) }
                        sheet.dismiss()
                        render()
                    }
                }
                sheet.showScrollable()
            }
        }
        if (intent.getBooleanExtra("protection", false)) {
            intent.removeExtra("protection")
            list.post { (list.parent as? ScrollView)?.scrollTo(0, list.getChildAt(protectionIndex).top) }
        }

        section(tr(R.string.ui_privacy)) {
            toggle(tr(R.string.ui_block_third_party_cookies), tr(R.string.ui_limits_cross_site_ad_tracking_may_affect), prefs.block3p) { prefs.block3p = it }
            toggle(tr(R.string.ui_secure_connections_only), tr(R.string.ui_use_https_block_insecure_images_and_videos), prefs.httpsOnly) { prefs.httpsOnly = it }
            toggle(tr(R.string.ui_ask_sites_not_to_sell_my_data), tr(R.string.ui_global_privacy_control_and_do_not_track), prefs.gpc) { prefs.gpc = it }
            toggle(tr(R.string.ui_search_suggestions), tr(R.string.ui_send_queries_to_the_search_engine_as), prefs.suggestions) { prefs.suggestions = it }
            toggle(tr(R.string.ui_save_history), null, prefs.saveHistory) { prefs.saveHistory = it }
            toggle("JavaScript", tr(R.string.ui_many_sites_need_it_to_work), prefs.javascript) { prefs.javascript = it }
            item(tr(R.string.ui_clear_cache), null) {
                WebView(this@SettingsActivity).apply { clearCache(true); destroy() }
                toast(this@SettingsActivity, tr(R.string.ui_cache_cleared))
            }
            item(tr(R.string.ui_delete_cookies_and_site_data), tr(R.string.ui_you_will_be_signed_out_of_sites)) {
                CookieManager.getInstance().removeAllCookies(null)
                WebStorage.getInstance().deleteAllData()
                toast(this@SettingsActivity, tr(R.string.ui_site_data_deleted))
            }
            item(tr(R.string.ui_clear_history), null) { Db(this@SettingsActivity).clearHistory(); toast(this@SettingsActivity, tr(R.string.ui_history_cleared)) }
        }

        if (Updater.githubBuild) section("Astra AI") {
            val has = Astra.installed(this@SettingsActivity)
            toggle(tr(R.string.ui_astra_features), if (has) tr(R.string.ui_ask_astra_in_the_menu_or_when)
                else tr(R.string.ui_install_astra_ai_to_ask_about_pages), prefs.astra) { prefs.astra = it }
        }

        section(tr(R.string.ui_browser)) {
            item(tr(R.string.ui_set_as_default_browser), tr(R.string.ui_links_from_other_apps_will_open_in)) {
                val rm = getSystemService(RoleManager::class.java)
                if (rm.isRoleAvailable(RoleManager.ROLE_BROWSER) && !rm.isRoleHeld(RoleManager.ROLE_BROWSER))
                    startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_BROWSER), 1)
                else if (rm.isRoleHeld(RoleManager.ROLE_BROWSER)) toast(this@SettingsActivity, tr(R.string.ui_polaris_is_already_your_default_browser))
                else startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
            }
        }

        section(tr(R.string.ui_backups)) {
            backup.settings { title, sub, click -> item(title, sub, click) }
        }

        if (Updater.githubBuild) section(tr(R.string.ui_updates)) {
            item("Polaris Browser ${AppInfo.current(this@SettingsActivity)}", tr(R.string.ui_check_github_for_updates)) { Updater.manualCheck(this@SettingsActivity) }
            toggle(tr(R.string.ui_check_for_updates_automatically), tr(R.string.ui_at_startup_once_every_12_hours), prefs.sp.getBoolean("autoUpdate", true)) {
                prefs.sp.edit { putBoolean("autoUpdate", it) }
            }
            toggle(tr(R.string.ui_stable_updates_only), tr(R.string.ui_turn_off_to_get_test_versions),
                Updater.stableOnly(this@SettingsActivity)) { stable ->
                if (stable) setStableOnly(true) else confirmPreviewChannel()
            }
            item(tr(R.string.ui_release_notes), tr(R.string.ui_all_releases_on_github)) {
                startActivity(Intent(this@SettingsActivity, MainActivity::class.java).setAction(Intent.ACTION_VIEW)
                    .setData(AppInfo.RELEASES_PAGE.toUri()))
            }
        }
        section(tr(R.string.ui_about)) {
            if (!Updater.githubBuild) item("Polaris Browser ${AppInfo.current(this@SettingsActivity)}", "F-Droid") {
                startActivity(Intent(this@SettingsActivity, MainActivity::class.java).setAction(Intent.ACTION_VIEW)
                    .setData("https://f-droid.org/packages/$packageName/".toUri()))
            }
            if (Performance.available(this@SettingsActivity)) {
                item(tr(R.string.ui_performance_diagnostics), if (Performance.running != null) tr(R.string.ui_recording) else tr(R.string.ui_recording_automatic_tests_and_json_export)) {
                    Performance.menu(this@SettingsActivity)
                }
            }
            item(tr(R.string.ui_open_source_licenses), tr(R.string.ui_libraries_filters_and_credits_offline)) { showLicenses() }
            item(tr(R.string.ui_project_page), "github.com/${AppInfo.REPO}") {
                startActivity(Intent(this@SettingsActivity, MainActivity::class.java).setAction(Intent.ACTION_VIEW)
                    .setData("https://github.com/${AppInfo.REPO}".toUri()))
            }
            item(tr(R.string.ui_engine), "${WebView.getCurrentWebViewPackage()?.let { "${it.packageName.substringAfterLast('.')} ${it.versionName}" } ?: "WebView"}") {}
        }
    }

    private fun chooseProtection() {
        val sheet = GlassSheet(this).title(tr(R.string.ui_protection_level))
        val info = listOf(tr(R.string.ui_ads_and_third_party_trackers), tr(R.string.ui_also_first_party_trackers_and_link_cleaning), tr(R.string.ui_choose_filters_and_link_cleaning))
        protectionModes.forEachIndexed { index, (id, name) ->
            sheet.row(if (id == prefs.mode) Ic.CHECK else Ic.SHIELD, name, info[index]) {
                prefs.mode = id
                sheet.dismiss()
                render()
            }
        }
        sheet.showScrollable()
    }

    private fun manageFilters() {
        val sheet = GlassSheet(this).title(tr(R.string.ui_custom_filter_lists))
        sheet.content.addView(label(this, tr(R.string.ui_supports_domains_hosts_and_rules_like_example),
            14f, p.dim).apply { maxLines = 6 })
        sheet.row(Ic.FOLDER, tr(R.string.ui_import_file)) {
            sheet.dismiss()
            try {
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                }, 2350)
            } catch (_: Exception) { toast(this, tr(R.string.ui_could_not_open_file_picker)) }
        }
        AdBlocker.localLists.forEach { (name, count) ->
            sheet.row(Ic.CLOSE, name, tr(R.string.ui_delete_list, count)) {
                sheet.dismiss()
                val confirm = GlassSheet(this).title(tr(R.string.ui_delete_list_388))
                confirm.row(Ic.CLOSE, tr(R.string.ui_delete), name) {
                    confirm.dismiss()
                    kotlin.concurrent.thread {
                        val ok = runCatching { AdBlocker.removeCustom(applicationContext, name) }.isSuccess
                        runOnUiThread {
                            if (!ok) toast(this, tr(R.string.ui_could_not_delete_list))
                            if (!isDestroyed) render()
                        }
                    }
                }
                confirm.row(null, tr(R.string.ui_cancel)) { confirm.dismiss() }
                confirm.showScrollable()
            }
        }
        sheet.showScrollable()
    }

    private fun setStableOnly(stable: Boolean) {
        prefs.sp.edit {
            putBoolean("stableOnly", stable)
            remove("updateChecked")
        }
        render()
        toast(this, if (stable) tr(R.string.ui_stable_versions_only) else tr(R.string.ui_test_updates_enabled))
    }

    private fun confirmPreviewChannel() {
        val sheet = GlassSheet(this).title(tr(R.string.ui_test_updates))
        sheet.content.addView(label(this,
            tr(R.string.ui_get_features_earlier_bugs_and_data_loss),
            15f, p.dim).apply {
            maxLines = 12
            setPadding(dp(8), dp(4), dp(8), dp(12))
        })
        var accepted = false
        sheet.row(Ic.CHECK, tr(R.string.ui_enable), color = p.accent) { accepted = true; sheet.dismiss() }
        sheet.row(Ic.CLOSE, tr(R.string.ui_cancel)) { sheet.dismiss() }
        sheet.setOnDismissListener {
            if (!isFinishing && !isDestroyed) {
                if (accepted) setStableOnly(false) else render()
            }
        }
        sheet.showScrollable()
    }

    private inner class Section(val box: LinearLayout) {
        private fun divider() {
            if (box.isEmpty()) return
            box.addView(android.view.View(this@SettingsActivity).apply {
                setBackgroundColor(if (p.dark) 0x14FFFFFF else 0x14000000)
            }, lp(MATCH, maxOf(1, dp(0.6f))).apply { marginStart = dp(16) })
        }

        fun item(title: String, sub: String?, on: () -> Unit) {
            divider()
            val inline = sub != null && sub.length <= 22
            val r = hbox(this@SettingsActivity).apply {
                minimumHeight = dp(54)
                setPadding(dp(16), dp(12), dp(12), dp(12))
                background = ripple(this@SettingsActivity, null, 0f)
                setOnClickListener { on() }
            }
            val col = vbox(this@SettingsActivity)
            col.addView(label(this@SettingsActivity, title, 16f, p.text).apply { maxLines = 2 })
            if (sub != null && !inline) col.addView(label(this@SettingsActivity, sub, 13f, p.dim).apply { maxLines = 2; setPadding(0, dp(3), 0, 0) })
            r.addView(col, lp(0, WRAP, 1f))
            if (inline) r.addView(label(this@SettingsActivity, sub!!, 15f, p.dim).apply { maxLines = 1; setPadding(dp(8), 0, dp(2), 0) })
            r.addView(ImageView(this@SettingsActivity).apply {
                setImageDrawable(icon(this@SettingsActivity, CHEVRON, (p.dim and 0x00FFFFFF) or 0x99000000.toInt()))
            }, lp(dp(18), dp(18)))
            box.addView(r, lp(MATCH, WRAP))
        }

        fun toggle(title: String, sub: String?, value: Boolean, on: (Boolean) -> Unit) {
            divider()
            val r = hbox(this@SettingsActivity).apply {
                minimumHeight = dp(54)
                setPadding(dp(16), dp(10), dp(12), dp(10))
                background = ripple(this@SettingsActivity, null, 0f)
            }
            val c = vbox(this@SettingsActivity)
            c.addView(label(this@SettingsActivity, title, 16f, p.text).apply { maxLines = 2 })
            if (sub != null) c.addView(label(this@SettingsActivity, sub, 13f, p.dim).apply { maxLines = 2; setPadding(0, dp(3), 0, 0) })
            r.addView(c, lp(0, WRAP, 1f).apply { marginEnd = dp(10) })
            val sw = Switch(this@SettingsActivity).apply { isChecked = value; tintSwitch(this) }
            sw.setOnCheckedChangeListener { _, v -> on(v) }
            r.addView(sw)
            r.setOnClickListener { sw.toggle() }
            box.addView(r, lp(MATCH, WRAP))
        }
    }

    private val CHEVRON = "M8.59,16.59L13.17,12 8.59,7.41 10,6l6,6 -6,6 -1.41,-1.41z"

    private fun colorPicker(sec: Section) {
        val head = hbox(this).apply { setPadding(dp(16), dp(14), dp(16), dp(6)) }
        head.addView(label(this, tr(R.string.ui_color), 16f, p.text), lp(0, WRAP, 1f))
        head.addView(label(this, accentByKey(prefs.accent).name, 15f, p.dim))
        sec.box.addView(head, lp(MATCH, WRAP))
        ACCENTS.chunked(6).forEachIndexed { index, accents ->
            val row = hbox(this).apply { setPadding(dp(10), 0, dp(10), if (index == 0) 0 else dp(10)) }
            accents.forEach { a ->
                val sel = a.key == prefs.accent
                val c = if (p.dark) a.dark else a.light
                val cell = FrameLayout(this).apply {
                    contentDescription = a.name
                    isSelected = sel
                    setOnClickListener { prefs.accent = a.key; render() }
                    pressable(0.85f)
                }
                if (sel) cell.addView(android.view.View(this).apply {
                    background = android.graphics.drawable.GradientDrawable().apply {
                        shape = android.graphics.drawable.GradientDrawable.OVAL
                        setStroke(dp(2), c)
                    }
                }, FrameLayout.LayoutParams(dp(36), dp(36), Gravity.CENTER))
                cell.addView(android.view.View(this).apply {
                    background = android.graphics.drawable.GradientDrawable().apply {
                        shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(c)
                    }
                }, FrameLayout.LayoutParams(dp(if (sel) 26 else 28), dp(if (sel) 26 else 28), Gravity.CENTER))
                row.addView(cell, lp(0, dp(48), 1f))
            }
            sec.box.addView(row, lp(MATCH, WRAP))
        }
    }

    private fun pickImage() {
        val i = if (android.os.Build.VERSION.SDK_INT >= 33) Intent(android.provider.MediaStore.ACTION_PICK_IMAGES)
        else Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE)
        try { startActivityForResult(i, 7) } catch (_: Exception) { toast(this, tr(R.string.ui_could_not_open_gallery)) }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == Performance.EXPORT) {
            if (resultCode == RESULT_OK) data?.data?.let { Performance.export(this, it) }
            return
        }
        if (requestCode == 2350) {
            val file = data?.data ?: return
            if (resultCode != RESULT_OK || file.scheme != "content") return
            kotlin.concurrent.thread {
                val count = runCatching {
                    val column = android.provider.OpenableColumns.DISPLAY_NAME
                    val name = contentResolver.query(file, arrayOf(column), null, null, null)?.use {
                        if (it.moveToFirst()) it.getString(0) else null
                    } ?: tr(R.string.ui_filters)
                    requireNotNull(contentResolver.openInputStream(file)).use { AdBlocker.importCustom(applicationContext, it, name) }
                }.getOrNull()
                if (count != null) prefs.sp.edit {
                    if (prefs.mode != "custom") {
                        putBoolean("cleanLinks", prefs.mode == "strict")
                        putBoolean("ownTrackers", prefs.mode == "strict")
                        putBoolean("easyPrivacy", true)
                    }
                    putString("protectionMode", "custom")
                    putBoolean("useCustom", true)
                }
                runOnUiThread {
                    if (isDestroyed || isFinishing) return@runOnUiThread
                    toast(this, if (count == null) tr(R.string.ui_could_not_import_rules) else tr(R.string.ui_rules_loaded, count))
                    render()
                }
            }
            return
        }
        if (backup.result(requestCode, resultCode, data?.data)) return
        if (requestCode != 7 || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        val dm = resources.displayMetrics
        val maxSide = maxOf(dm.widthPixels, dm.heightPixels).coerceAtMost(2400)
        kotlin.concurrent.thread {
            val ok = try {
                val src = android.graphics.ImageDecoder.createSource(contentResolver, uri)
                val bmp = android.graphics.ImageDecoder.decodeBitmap(src) { dec, info, _ ->
                    val w = info.size.width; val h = info.size.height
                    val k = minOf(1f, maxSide.toFloat() / maxOf(w, h))
                    dec.setTargetSize(maxOf(1, (w * k).toInt()), maxOf(1, (h * k).toInt()))
                    dec.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                }
                java.io.File(filesDir, "home_bg.jpg").outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
                true
            } catch (_: Exception) { false }
            runOnUiThread {
                if (ok) { prefs.homeBgVer = System.currentTimeMillis(); toast(this, tr(R.string.ui_home_background_updated)) }
                else toast(this, tr(R.string.ui_could_not_open_image))
                render()
            }
        }
    }

    private fun section(title: String, build: Section.() -> Unit) {
        list.addView(label(this, title.uppercase(), 12.5f, p.dim, true).apply { letterSpacing = 0.06f; setPadding(dp(16), dp(22), 0, dp(8)) })
        val box = vbox(this).apply {
            background = GlassDrawable(dp(22).toFloat(), if (p.dark) 0xFF161A25.toInt() else 0xFFFFFFFF.toInt(), p.dark, density)
            clipToOutline = true
            outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
        }
        Section(box).build()
        list.addView(box, lp(MATCH, WRAP))
    }

    private fun choose(title: String, options: List<Pair<String, String>>, cur: String,
                       hint: String? = null, on: (String) -> Unit) {
        val s = GlassSheet(this).title(title)
        if (hint != null) {
            s.content.addView(label(this, hint, 14f, p.dim).apply {
                maxLines = Int.MAX_VALUE
                setLineSpacing(dp(2).toFloat(), 1f)
                setPadding(dp(12), dp(4), dp(12), dp(12))
            })
        }
        options.forEach { (k, n) ->
            s.row(if (k == cur) Ic.STAR else null, n, color = if (k == cur) p.accent else p.text) { s.dismiss(); on(k) }
        }
        s.showScrollable()
    }
}
