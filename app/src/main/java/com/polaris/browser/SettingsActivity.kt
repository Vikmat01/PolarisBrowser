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
        head.addView(label(this, "Настройки", 24f, p.text, true).apply { setPadding(dp(6), 0, 0, 0) })
        list.addView(head, lp(MATCH, WRAP).apply { bottomMargin = dp(10) })

        val engineName = Prefs.ENGINES.first { it.first == prefs.engine }.second
        section("Поиск") {
            item("Поисковая система", engineName) {
                choose("Поисковая система", Prefs.ENGINES, prefs.engine) { prefs.engine = it; render() }
            }
        }

        section("Вкладки") {
            val periods = listOf("0" to "Никогда", "1" to "Через сутки", "7" to "Через неделю", "30" to "Через 30 дней")
            val current = prefs.closeDays.toString()
            item("Закрывать неактивные при запуске", periods.firstOrNull { it.first == current }?.second ?: "Никогда") {
                choose("Кроме активной и закреплённых", periods, current) {
                    prefs.closeDays = it.toInt()
                    render()
                }
            }
        }

        section("Оформление") {
            colorPicker(this)
            val quality = Quality.choices.firstOrNull { it.first == prefs.effects } ?: Quality.choices.first()
            val current = if (quality.first == "auto") "Авто · " + Effects.level.label.lowercase() else quality.second
            item("Качество эффектов", current) {
                choose("Качество эффектов", Quality.choices, quality.first) {
                    prefs.effects = it
                    Effects.configure(this@SettingsActivity, it)
                    render()
                }
            }
            val glassLevels = listOf("clear" to "Прозрачное", "frost" to "Матовое", "solid" to "Плотное")
            item("Стекло", glassLevels.first { it.first == prefs.glass }.second) {
                choose("Стекло", glassLevels, prefs.glass) { prefs.glass = it; render() }
            }
            val modes = listOf("auto" to "Авто", "gestures" to "Жесты · до края экрана",
                "buttons" to "Кнопки · с отступом")
            val mode = modes.firstOrNull { it.first == prefs.navigationMode } ?: modes.first()
            item("Системная навигация", mode.second) {
                choose("Системная навигация", modes, mode.first, hint = getString(R.string.navigation_hint)) {
                    prefs.navigationMode = it
                    render()
                }
            }
            val bgName = if (prefs.homeBgVer > 0) "Своё фото" else "Сияние"
            item("Фон главной", bgName) {
                val opts = mutableListOf("aurora" to "Северное сияние", "pick" to "Выбрать изображение…")
                choose("Фон главной", opts, if (prefs.homeBgVer > 0) "pick" else "aurora") {
                    if (it == "pick") pickImage()
                    else { prefs.homeBgVer = 0; java.io.File(filesDir, "home_bg.jpg").delete(); render() }
                }
            }
            toggle("Анимация главной", "Плывущее сияние, мерцание звёзд, медленный наплыв фото", prefs.homeAnim) { prefs.homeAnim = it }
            toggle("Тёмные сайты", "Затемнять сайты без своей тёмной темы", prefs.forceDark) { prefs.forceDark = it }
            toggle("Сжимать панель при прокрутке", null, prefs.autoHideBar) { prefs.autoHideBar = it }
            toggle("Обновление свайпом", "Потяните вниз от верхнего края страницы", prefs.pullToRefresh) { prefs.pullToRefresh = it }
            val zooms = listOf(80, 90, 100, 110, 120, 135, 150).map { it.toString() to "$it%" }
            item("Масштаб текста", "${prefs.textZoom}%") {
                choose("Масштаб текста", zooms, prefs.textZoom.toString()) { prefs.textZoom = it.toInt(); render() }
            }
        }

        val updated = if (prefs.listsUpdated == 0L) "ещё не загружены" else
            DateUtils.getRelativeTimeSpanString(prefs.listsUpdated, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
        val protectionIndex = list.childCount
        section("Защита сайтов") {
            toggle("Блокировать рекламу и трекеры", null, prefs.adblock) { prefs.adblock = it }
            item("Уровень защиты", protectionModes.first { it.first == prefs.mode }.second) { chooseProtection() }
            if (prefs.mode == "custom") {
                toggle("EasyPrivacy", "Известные домены трекеров", prefs.usePrivacy) {
                    prefs.sp.edit { putBoolean("easyPrivacy", it) }
                    render()
                }
                if (prefs.usePrivacy) toggle("Трекеры самого сайта", "Может нарушить работу некоторых страниц", prefs.firstPartyPrivacy) {
                    prefs.sp.edit { putBoolean("ownTrackers", it) }
                }
                toggle("Очищать ссылки", "Удалять utm_*, fbclid и другие метки", prefs.sp.getBoolean("cleanLinks", true)) {
                    prefs.sp.edit { putBoolean("cleanLinks", it) }
                }
                toggle("Применять свои списки", null, prefs.useCustom) { prefs.sp.edit { putBoolean("useCustom", it) } }
            }
            item("Свои списки фильтров", "Локальных правил · ${AdBlocker.customCount}") { manageFilters() }
            toggle("Скрывать рекламные блоки", "Убирает пустые места от рекламы", prefs.cosmetic) { prefs.cosmetic = it }
            toggle("Блокировать всплывающие окна", null, prefs.blockPopups) { prefs.blockPopups = it }
            item("Статистика", "Всего блокировок · ${prefs.blockedTotal}") { showTotals(prefs) }
            item("Обновить фильтры", "Реклама · ${AdBlocker.ruleCount} · EasyPrivacy · ${AdBlocker.privacyCount} · $updated") {
                if (AdBlocker.updating) { toast(this@SettingsActivity, "Обновление уже идёт"); return@item }
                toast(this@SettingsActivity, "Обновляю фильтры…")
                AdBlocker.update(applicationContext, prefs) { ok ->
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        toast(this@SettingsActivity, if (ok) "Фильтры обновлены" else "Не все списки обновлены")
                        render()
                    }
                }
            }
            val allowed = prefs.exceptions()
            if (allowed.isNotEmpty()) item("Сайты-исключения", "Сайтов · ${allowed.size}") {
                val sheet = GlassSheet(this@SettingsActivity).title("Включить защиту для сайта")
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

        section("Конфиденциальность") {
            toggle("Блокировать сторонние cookies", "Мешает рекламным сетям следить за вами между сайтами. Изредка ломает вход через чужие окна", prefs.block3p) { prefs.block3p = it }
            toggle("Только защищённые соединения", "Открывать сайты по HTTPS, не грузить незащищённые картинки и видео, не пускать на сайты с поддельным сертификатом", prefs.httpsOnly) { prefs.httpsOnly = it }
            toggle("Просить сайты не продавать данные", "Сигнал Global Privacy Control и Do Not Track", prefs.gpc) { prefs.gpc = it }
            toggle("Подсказки поиска", "Пока вы печатаете, запрос отправляется поисковику", prefs.suggestions) { prefs.suggestions = it }
            toggle("Сохранять историю", null, prefs.saveHistory) { prefs.saveHistory = it }
            toggle("JavaScript", "Без него многие сайты не работают", prefs.javascript) { prefs.javascript = it }
            item("Очистить кэш", null) {
                WebView(this@SettingsActivity).apply { clearCache(true); destroy() }
                toast(this@SettingsActivity, "Кэш очищен")
            }
            item("Удалить cookies и данные сайтов", "Вы выйдете из аккаунтов на сайтах") {
                CookieManager.getInstance().removeAllCookies(null)
                WebStorage.getInstance().deleteAllData()
                toast(this@SettingsActivity, "Данные сайтов удалены")
            }
            item("Очистить историю", null) { Db(this@SettingsActivity).clearHistory(); toast(this@SettingsActivity, "История очищена") }
        }

        section("Astra AI") {
            val has = Astra.installed(this@SettingsActivity)
            toggle("Функции Astra", if (has) "«Спросить Astra» в меню и при выделении текста. В инкогнито не работает"
                else "Установи Astra AI, чтобы спрашивать её о страницах", prefs.astra) { prefs.astra = it }
        }

        section("Браузер") {
            item("Сделать браузером по умолчанию", "Ссылки из других приложений будут открываться в Polaris") {
                val rm = getSystemService(RoleManager::class.java)
                if (rm.isRoleAvailable(RoleManager.ROLE_BROWSER) && !rm.isRoleHeld(RoleManager.ROLE_BROWSER))
                    startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_BROWSER), 1)
                else if (rm.isRoleHeld(RoleManager.ROLE_BROWSER)) toast(this@SettingsActivity, "Polaris уже браузер по умолчанию")
                else startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
            }
        }

        section("Резервные копии") {
            backup.settings { title, sub, click -> item(title, sub, click) }
        }

        section("Обновления") {
            item("Polaris Browser ${Updater.current(this@SettingsActivity)}", "Проверить обновления на GitHub") { Updater.manualCheck(this@SettingsActivity) }
            toggle("Проверять обновления автоматически", "Раз в 12 часов при запуске", prefs.sp.getBoolean("autoUpdate", true)) {
                prefs.sp.edit { putBoolean("autoUpdate", it) }
            }
            toggle("Только стабильные обновления", "Выключите, чтобы получать тестовые версии",
                Updater.stableOnly(this@SettingsActivity)) { stable ->
                if (stable) setStableOnly(true) else confirmPreviewChannel()
            }
            item("История изменений", "Все выпуски на GitHub") {
                startActivity(Intent(this@SettingsActivity, MainActivity::class.java).setAction(Intent.ACTION_VIEW)
                    .setData(Updater.RELEASES_PAGE.toUri()))
            }
        }
        section("О приложении") {
            if (Performance.available(this@SettingsActivity)) {
                item("Диагностика производительности", if (Performance.running != null) "Идёт запись" else "Запись, автотест и экспорт JSON") {
                    Performance.menu(this@SettingsActivity)
                }
            }
            item("Лицензии открытого ПО", "Библиотеки, фильтры и авторы · офлайн") { showLicenses() }
            item("Страница проекта", "github.com/${Updater.REPO}") {
                startActivity(Intent(this@SettingsActivity, MainActivity::class.java).setAction(Intent.ACTION_VIEW)
                    .setData("https://github.com/${Updater.REPO}".toUri()))
            }
            item("Движок", "${WebView.getCurrentWebViewPackage()?.let { "${it.packageName.substringAfterLast('.')} ${it.versionName}" } ?: "WebView"}") {}
        }
    }

    private fun chooseProtection() {
        val sheet = GlassSheet(this).title("Уровень защиты")
        val info = listOf("Реклама и сторонние трекеры", "Также трекеры сайта и очистка ссылок", "Выберите фильтры и очистку ссылок")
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
        val sheet = GlassSheet(this).title("Свои списки фильтров")
        sheet.content.addView(label(this, "Поддерживаются домены, hosts и правила вида ||example.org^. До 10 файлов и 50 000 правил. Импорт заменяет одноимённый список и включает индивидуальный режим.",
            14f, p.dim).apply { maxLines = 6 })
        sheet.row(Ic.FOLDER, "Импортировать файл") {
            sheet.dismiss()
            try {
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                }, 2350)
            } catch (_: Exception) { toast(this, "Не удалось открыть выбор файла") }
        }
        AdBlocker.localLists.forEach { (name, count) ->
            sheet.row(Ic.CLOSE, name, "$count · Удалить список") {
                sheet.dismiss()
                val confirm = GlassSheet(this).title("Удалить список?")
                confirm.row(Ic.CLOSE, "Удалить", name) {
                    confirm.dismiss()
                    kotlin.concurrent.thread {
                        val ok = runCatching { AdBlocker.removeCustom(applicationContext, name) }.isSuccess
                        runOnUiThread {
                            if (!ok) toast(this, "Не удалось удалить список")
                            if (!isDestroyed) render()
                        }
                    }
                }
                confirm.row(null, "Отмена") { confirm.dismiss() }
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
        toast(this, if (stable) "Только стабильные версии" else "Тестовые обновления подключены")
    }

    private fun confirmPreviewChannel() {
        val sheet = GlassSheet(this).title("Тестовые обновления")
        sheet.content.addView(label(this,
            "Новые функции появятся раньше, но возможны ошибки и потеря данных. При возврате на стабильный канал придётся дождаться более новой версии.",
            15f, p.dim).apply {
            maxLines = 12
            setPadding(dp(8), dp(4), dp(8), dp(12))
        })
        var accepted = false
        sheet.row(Ic.CHECK, "Подключить", color = p.accent) { accepted = true; sheet.dismiss() }
        sheet.row(Ic.CLOSE, "Отмена") { sheet.dismiss() }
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
        head.addView(label(this, "Цвет", 16f, p.text), lp(0, WRAP, 1f))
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
        try { startActivityForResult(i, 7) } catch (_: Exception) { toast(this, "Не удалось открыть галерею") }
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
                    } ?: "Фильтры"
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
                    toast(this, if (count == null) "Не удалось импортировать правила" else "Загружено правил: $count")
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
                if (ok) { prefs.homeBgVer = System.currentTimeMillis(); toast(this, "Фон главной обновлён") }
                else toast(this, "Не удалось открыть изображение")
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
