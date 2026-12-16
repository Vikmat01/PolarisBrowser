package com.polaris.browser

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.text.InputFilter
import android.text.InputType
import android.view.View
import android.view.WindowManager
import android.widget.CheckBox
import android.widget.EditText
import androidx.core.view.isNotEmpty
import java.text.DateFormat
import java.util.Date
import kotlin.concurrent.thread

internal class BackupUi(private val a: Activity, private val refresh: () -> Unit) {
    private val ctx = a.applicationContext
    private var export: ByteArray? = null
    private val create = 233
    private val load = 234
    private val verify = 235
    private var busy = false

    fun settings(add: (String, String, () -> Unit) -> Unit) {
        add("Создать копию", "Закладки, вкладки, настройки и расширения") { make(false) }
        fun pick(code: Int) = launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }, code)
        add("Проверить копию", "Проверка пароля и файла без восстановления") { pick(verify) }
        add("Восстановить из файла", "Выберите данные после ввода пароля") { pick(load) }
        val on = DailyBackup.enabled(ctx)
        add("Ежедневная копия", if (on) "Включена · Отключить" else "Выключена · Хранится на устройстве") {
            if (!on) make(true) else work("Не удалось отключить расписание", { DailyBackup.disable(ctx) }) { refresh() }
        }
        val last = DailyBackup.last(ctx)
        if (last > 0) {
            val date = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(last))
            add("Последняя локальная копия", if (DailyBackup.failed(ctx)) "Сбой обновления · $date" else date) {
                val sheet = GlassSheet(a).title("Копия от $date")
                sheet.row(Ic.FOLDER, "Сохранить в файл") {
                    sheet.dismiss()
                    work("Не удалось прочитать копию", { DailyBackup.read(ctx) }, ::save)
                }
                sheet.row(Ic.LOCK, "Проверить копию") { sheet.dismiss(); unlock(null, true) }
                sheet.row(Ic.CHECK, "Восстановить") { sheet.dismiss(); unlock(null) }
                sheet.show()
            }
        }
    }

    private fun <T> work(error: String, action: () -> T, done: (T) -> Unit) {
        if (busy) { toast(a, "Дождитесь завершения операции"); return }
        busy = true
        val dialog = AlertDialog.Builder(a, android.R.style.Theme_Material_Dialog_Alert)
            .setMessage("Обработка копии…").setCancelable(false).show()
        thread {
            val result = runCatching(action)
            a.runOnUiThread {
                busy = false
                if (!a.isDestroyed && !a.isFinishing) {
                    dialog.dismiss()
                    result.onSuccess(done).onFailure { toast(a, error) }
                }
            }
        }
    }

    // Keep the action reachable with a landscape keyboard or enlarged system text.
    private fun showForm(sheet: GlassSheet) {
        val content = sheet.content
        val form = vbox(a)
        while (content.isNotEmpty()) {
            val child = content.getChildAt(0)
            content.removeViewAt(0)
            form.addView(child)
        }
        content.addView(android.widget.ScrollView(a).apply { addView(form) }, lp(MATCH, WRAP))
        sheet.show()
    }

    private fun password(title: String, repeat: Boolean, ok: (CharArray) -> Unit) {
        val sheet = GlassSheet(a).title(title)
        sheet.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (repeat) sheet.content.addView(label(a,
            "Сохраните пароль отдельно. Без него восстановление невозможно. Локальная копия удалится вместе с приложением.",
            14f, Palette.cur.dim).apply { maxLines = 6 })
        fun field(caption: String) = EditText(a).apply {
            hint = caption
            isSingleLine = true
            isSaveEnabled = false
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            filters = arrayOf(InputFilter.LengthFilter(256))
            setTextColor(Palette.cur.text)
            setHintTextColor(Palette.cur.dim)
            background = rounded(a, Palette.cur.field, 16f)
            setPadding(a.dp(14), 0, a.dp(14), 0)
            sheet.content.addView(this, lp(MATCH, a.dp(48)).apply { topMargin = a.dp(10) })
        }
        val first = field("Пароль от 10 символов")
        val second = if (repeat) field("Повторите пароль") else null
        sheet.row(Ic.CHECK, "Продолжить") {
            if (first.length() < 10 || first.text.isBlank()) { first.error = "Минимум 10 символов"; return@row }
            if (second != null && !android.text.TextUtils.equals(first.text, second.text)) {
                second.error = "Пароли не совпадают"
                return@row
            }
            val chars = CharArray(first.length())
            first.text.getChars(0, chars.size, chars, 0)
            first.text.clear()
            second?.text?.clear()
            sheet.dismiss()
            ok(chars)
        }
        showForm(sheet)
    }

    private fun make(daily: Boolean) {
        password(if (daily) "Ежедневная копия" else "Создать копию", true) { pass ->
            work("Не удалось создать копию. Проверьте объём данных и свободное место.", {
                try {
                    val key = BackupFormat.material(pass)
                    try {
                        val bytes = BackupFormat.seal(BrowserBackup.snapshot(ctx), key)
                        if (daily) DailyBackup.enable(ctx, key, bytes)
                        bytes
                    } finally { key.fill(0) }
                } finally { pass.fill(0.toChar()) }
            }) { bytes ->
                if (daily) { refresh(); toast(a, "Копия создана. Расписание включено") }
                else save(bytes)
            }
        }
    }

    private fun launch(intent: Intent, code: Int) {
        try { a.startActivityForResult(intent, code) }
        catch (_: Exception) { export = null; toast(a, "Не удалось открыть выбор файла") }
    }

    private fun save(bytes: ByteArray) {
        export = bytes
        launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/octet-stream"
            putExtra(Intent.EXTRA_TITLE, "Polaris-" + System.currentTimeMillis() + ".polaris")
        }, create)
    }

    fun result(request: Int, result: Int, uri: Uri?): Boolean {
        if (request != load && request != create && request != verify) return false
        val bytes = export
        export = null
        if (result != Activity.RESULT_OK || uri == null) return true
        if (uri.scheme != "content") { toast(a, "Выберите файл через системный диалог"); return true }
        if (request != create) unlock(uri, request == verify)
        else if (bytes == null) toast(a, "Повторите создание копии")
        else work("Не удалось записать файл", {
            requireNotNull(ctx.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
            runCatching {
                ctx.contentResolver.openInputStream(uri)?.use { BackupFormat.matches(it, bytes) }
            }.getOrNull()
        }) { status ->
            toast(a, when (status) {
                true -> "Копия сохранена и проверена"
                false -> "Файл не совпадает с копией. Сохраните заново"
                null -> "Файл записан. Проверьте копию перед удалением данных"
            })
        }
        return true
    }

    private fun unlock(uri: Uri?, verifyOnly: Boolean = false) {
        password("Открыть копию", false) { pass ->
            work("Проверьте пароль и файл копии. Максимальный размер — 8 МБ.", {
                try {
                    val bytes = if (uri == null) DailyBackup.read(ctx) else
                        requireNotNull(ctx.contentResolver.openInputStream(uri)).use(BackupFormat::read)
                    BackupFormat.open(bytes, pass)
                } finally { pass.fill(0.toChar()) }
            }) { data -> if (verifyOnly) report(data) else choose(data) }
        }
    }

    private fun report(data: BrowserCopy) {
        val sheet = GlassSheet(a).title("Копия читается")
        val groups = data.tabs.map { it.group }.filter { it.isNotBlank() }.distinct().size
        val message = """
            Пароль верный. Целостность файла подтверждена.

            Закладки · ${data.bookmarks.size}
            Вкладки · ${data.tabs.size}
            Группы · $groups
            Настройки · ${data.options.size}
            Скрипты и стили · ${data.scripts.size}

            Данные браузера не изменены.
        """.trimIndent()
        sheet.content.addView(label(a, message, 15f, Palette.cur.text).apply { maxLines = 16 })
        sheet.row(Ic.CHECK, "Готово") { sheet.dismiss() }
        showForm(sheet)
    }

    private fun choose(data: BrowserCopy) {
        val sheet = GlassSheet(a).title("Что восстановить?")
        val counts = listOf(data.bookmarks.size, data.tabs.size, data.options.size, data.scripts.size)
        val boxes = listOf("Закладки", "Вкладки и группы", "Настройки", "Скрипты и стили").mapIndexed { i, name ->
            CheckBox(a).apply {
                text = a.getString(R.string.backup_count, name, counts[i])
                setTextColor(Palette.cur.text)
                isEnabled = counts[i] > 0
                isChecked = isEnabled && i < 2
                sheet.content.addView(this, lp(MATCH, a.dp(42)))
            }
        }
        sheet.content.addView(label(a, "Данные добавятся к существующим. Выбранные настройки заменят текущие. Новые расширения будут выключены.",
            14f, Palette.cur.dim).apply { maxLines = 6 })
        sheet.row(Ic.CHECK, "Восстановить") {
            val selected = BooleanArray(4) { boxes[it].isChecked }
            if (selected.none { it }) { toast(a, "Выберите данные"); return@row }
            sheet.dismiss()
            work("Восстановление прервано. Проверьте данные перед повтором.", {
                BrowserBackup.restore(ctx, data, selected)
            }) { refresh(); toast(a, "Готово. Повторы пропущены") }
        }
        showForm(sheet)
    }
}
