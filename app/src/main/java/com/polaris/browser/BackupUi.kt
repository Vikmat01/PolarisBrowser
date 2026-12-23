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
        add(tr(R.string.ui_create_backup), tr(R.string.ui_bookmarks_tabs_settings_and_extensions)) { make(false) }
        fun pick(code: Int) = launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }, code)
        add(tr(R.string.ui_verify_backup), tr(R.string.ui_check_password_and_file_without_restoring)) { pick(verify) }
        add(tr(R.string.ui_restore_from_file), tr(R.string.ui_enter_the_password_to_select_data)) { pick(load) }
        val on = DailyBackup.enabled(ctx)
        add(tr(R.string.ui_daily_backup), if (on) tr(R.string.ui_on_turn_off) else tr(R.string.ui_off_stored_on_device)) {
            if (!on) make(true) else work(tr(R.string.ui_could_not_turn_off_scheduled_backups), { DailyBackup.disable(ctx) }) { refresh() }
        }
        val last = DailyBackup.last(ctx)
        if (last > 0) {
            val date = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(last))
            add(tr(R.string.ui_last_local_backup), if (DailyBackup.failed(ctx)) tr(R.string.ui_update_failed, date) else date) {
                val sheet = GlassSheet(a).title(tr(R.string.ui_backup_from, date))
                sheet.row(Ic.FOLDER, tr(R.string.ui_save_to_file)) {
                    sheet.dismiss()
                    work(tr(R.string.ui_could_not_read_backup), { DailyBackup.read(ctx) }, ::save)
                }
                sheet.row(Ic.LOCK, tr(R.string.ui_verify_backup)) { sheet.dismiss(); unlock(null, true) }
                sheet.row(Ic.CHECK, tr(R.string.ui_restore)) { sheet.dismiss(); unlock(null) }
                sheet.show()
            }
        }
    }

    private fun <T> work(error: String, action: () -> T, done: (T) -> Unit) {
        if (busy) { toast(a, tr(R.string.ui_wait_for_the_operation_to_finish)); return }
        busy = true
        val dialog = AlertDialog.Builder(a, android.R.style.Theme_Material_Dialog_Alert)
            .setMessage(tr(R.string.ui_processing_backup)).setCancelable(false).show()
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
            tr(R.string.ui_keep_your_password_separately_you_need_it),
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
        val first = field(tr(R.string.ui_password_10_characters))
        val second = if (repeat) field(tr(R.string.ui_repeat_password)) else null
        sheet.row(Ic.CHECK, tr(R.string.ui_continue)) {
            if (first.length() < 10 || first.text.isBlank()) { first.error = tr(R.string.ui_at_least_10_characters); return@row }
            if (second != null && !android.text.TextUtils.equals(first.text, second.text)) {
                second.error = tr(R.string.ui_passwords_do_not_match)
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
        password(if (daily) tr(R.string.ui_daily_backup) else tr(R.string.ui_create_backup), true) { pass ->
            work(tr(R.string.ui_backup_failed_check_data_size_and_available), {
                try {
                    val key = BackupFormat.material(pass)
                    try {
                        val bytes = BackupFormat.seal(BrowserBackup.snapshot(ctx), key)
                        if (daily) DailyBackup.enable(ctx, key, bytes)
                        bytes
                    } finally { key.fill(0) }
                } finally { pass.fill(0.toChar()) }
            }) { bytes ->
                if (daily) { refresh(); toast(a, tr(R.string.ui_backup_created_schedule_enabled)) }
                else save(bytes)
            }
        }
    }

    private fun launch(intent: Intent, code: Int) {
        try { a.startActivityForResult(intent, code) }
        catch (_: Exception) { export = null; toast(a, tr(R.string.ui_could_not_open_file_picker)) }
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
        if (uri.scheme != "content") { toast(a, tr(R.string.ui_use_the_system_file_picker)); return true }
        if (request != create) unlock(uri, request == verify)
        else if (bytes == null) toast(a, tr(R.string.ui_create_the_backup_again))
        else work(tr(R.string.ui_could_not_write_file), {
            requireNotNull(ctx.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
            runCatching {
                ctx.contentResolver.openInputStream(uri)?.use { BackupFormat.matches(it, bytes) }
            }.getOrNull()
        }) { status ->
            toast(a, when (status) {
                true -> tr(R.string.ui_backup_saved_and_verified)
                false -> tr(R.string.ui_file_differs_from_backup_save_again)
                null -> tr(R.string.ui_file_saved_verify_the_backup_before_deleting)
            })
        }
        return true
    }

    private fun unlock(uri: Uri?, verifyOnly: Boolean = false) {
        password(tr(R.string.ui_open_backup), false) { pass ->
            work(tr(R.string.ui_check_the_password_and_backup_file_maximum), {
                try {
                    val bytes = if (uri == null) DailyBackup.read(ctx) else
                        requireNotNull(ctx.contentResolver.openInputStream(uri)).use(BackupFormat::read)
                    BackupFormat.open(bytes, pass)
                } finally { pass.fill(0.toChar()) }
            }) { data -> if (verifyOnly) report(data) else choose(data) }
        }
    }

    private fun report(data: BrowserCopy) {
        val sheet = GlassSheet(a).title(tr(R.string.ui_backup_readable))
        val groups = data.tabs.map { it.group }.filter { it.isNotBlank() }.distinct().size
        val message = tr(R.string.backup_report, data.bookmarks.size, data.tabs.size, groups,
            data.options.size, data.scripts.size)
        sheet.content.addView(label(a, message, 15f, Palette.cur.text).apply { maxLines = 16 })
        sheet.row(Ic.CHECK, tr(R.string.ui_done)) { sheet.dismiss() }
        showForm(sheet)
    }

    private fun choose(data: BrowserCopy) {
        val sheet = GlassSheet(a).title(tr(R.string.ui_what_should_be_restored))
        val counts = listOf(data.bookmarks.size, data.tabs.size, data.options.size, data.scripts.size)
        val boxes = listOf(tr(R.string.ui_bookmarks), tr(R.string.ui_tabs_and_groups), tr(R.string.ui_settings), tr(R.string.ui_scripts_and_styles)).mapIndexed { i, name ->
            CheckBox(a).apply {
                text = tr(R.string.backup_count, name, counts[i])
                setTextColor(Palette.cur.text)
                isEnabled = counts[i] > 0
                isChecked = isEnabled && i < 2
                sheet.content.addView(this, lp(MATCH, a.dp(42)))
            }
        }
        sheet.content.addView(label(a, tr(R.string.ui_data_will_be_added_to_your_existing),
            14f, Palette.cur.dim).apply { maxLines = 6 })
        sheet.row(Ic.CHECK, tr(R.string.ui_restore)) {
            val selected = BooleanArray(4) { boxes[it].isChecked }
            if (selected.none { it }) { toast(a, tr(R.string.ui_select_data)); return@row }
            sheet.dismiss()
            work(tr(R.string.ui_restore_interrupted_check_your_data_before_retrying), {
                BrowserBackup.restore(ctx, data, selected)
            }) { refresh(); toast(a, tr(R.string.ui_done_duplicates_skipped)) }
        }
        showForm(sheet)
    }
}
