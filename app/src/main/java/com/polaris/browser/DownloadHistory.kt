package com.polaris.browser

import android.app.DownloadManager
import android.content.Intent
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.core.net.toUri
import java.util.concurrent.Executors

internal enum class DownloadPhase {
    ACTIVE, CHECKING, FINISHED, FAILED, MISSING, UNKNOWN;

    val removable get() = this == FINISHED || this == FAILED || this == MISSING
    val live get() = this == ACTIVE || this == CHECKING
}

internal data class DownloadRow(
    val file: Dl, val phase: DownloadPhase, val status: String,
    val uri: Uri? = null, val mime: String = file.mime
)

internal fun clearableIds(rows: List<DownloadRow>) =
    rows.filter { it.phase.removable }.mapTo(linkedSetOf()) { it.file.id }

// Only update rows still present. An older progress read must never undo a removal.
internal fun applyProgress(rows: MutableList<DownloadRow>, updates: List<DownloadRow>,
                           onChanged: (Int, DownloadRow) -> Unit) {
    val byId = updates.associateBy { it.file.id }
    rows.forEachIndexed { index, old ->
        val next = byId[old.file.id] ?: return@forEachIndexed
        if (old.phase.live && old != next) {
            rows[index] = next
            onChanged(index, next)
        }
    }
}

private val historyWorker = Executors.newSingleThreadExecutor()

internal class DownloadHistory(private val a: MainActivity) : BaseAdapter() {
    private val p = Palette.cur
    private val dm = a.getSystemService(DownloadManager::class.java)
    private val rows = mutableListOf<DownloadRow>()
    private val list = ListView(a).apply {
        divider = null
        adapter = this@DownloadHistory
    }
    private val empty = label(a, "", 15f, p.dim).apply {
        setPadding(a.dp(10), a.dp(30), 0, 0)
    }
    val view = FrameLayout(a).apply {
        visibility = View.GONE
        addView(list)
        addView(empty)
        list.emptyView = empty
    }
    private val clear = button(R.string.downloads_clear_all, 0xffe5484d.toInt()) {
        val ids = clearableIds(rows)
        if (ids.isNotEmpty()) a.confirm(tr(R.string.downloads_confirm_clear), tr(R.string.downloads_clear_info),
            tr(R.string.ui_clear_437), tr(R.string.ui_cancel), danger = true, onYes = { remove(ids) })
    }

    private fun button(@androidx.annotation.StringRes title: Int, tint: Int, click: () -> Unit) = TextView(a).apply {
        text = tr(title)
        gravity = Gravity.CENTER
        setTextColor(tint)
        textSize = 15f
        minHeight = a.dp(48)
        background = ripple(a, rounded(a, p.field, 20f), 20f)
        setOnClickListener { click() }
    }

    private var generation = 0
    private val refresh = Runnable { load(progressOnly = true) }

    fun show(footer: LinearLayout) {
        hide()
        view.visibility = View.VISIBLE
        empty.text = tr(R.string.downloads_loading)
        rows.clear()
        changed()
        footer.addView(button(R.string.downloads_folder, p.text) { openFolder() }.apply { contentDescription = tr(R.string.ui_open_downloads_folder) },
            lp(0, WRAP, 1f).apply { marginEnd = a.dp(8) })
        footer.addView(clear, lp(0, WRAP, 1f))
        load(progressOnly = false)
    }

    fun hide() {
        generation++
        view.visibility = View.GONE
        a.main.removeCallbacks(refresh)
    }

    private fun openFolder() {
        try { a.startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)) }
        catch (_: Exception) { toast(a, tr(R.string.ui_no_app_can_open_this_file)) }
    }

    // Serialize reads and edits. A callback from a previous library tab must not restart polling.
    private fun <T> work(reloadOnError: Boolean = false, task: () -> T, done: (T) -> Unit) {
        val token = generation
        historyWorker.execute {
            val result = runCatching(task)
            a.main.post {
                if (a.isDestroyed || a.isFinishing || token != generation) return@post
                result.onSuccess(done).onFailure {
                    empty.text = tr(R.string.downloads_error)
                    toast(a, empty.text.toString())
                    if (reloadOnError) reload()
                }
            }
        }
    }

    private fun reload() {
        a.main.removeCallbacks(refresh)
        generation++
        load(false)
    }

    private fun load(progressOnly: Boolean) {
        val live = if (progressOnly) rows.filter { it.phase.live }.map { it.file } else null
        if (live != null && live.isEmpty()) return
        work(task = {
            val files = when {
                live == null -> a.db.downloads()
                live.any { it.sysId == 0L && !Downloader.checking(it.id) && Downloader.jobs[it.id] == null } -> {
                    // Recovery can change the stored URI and size after the first read.
                    val ids = live.mapTo(hashSetOf()) { it.id }
                    a.db.downloads().filter { it.id in ids }
                }
                else -> live
            }
            val legacy = systemRows(files.filter { it.sysId != 0L })
            files.map { d -> if (d.sysId == 0L) localRow(d) else legacy.getValue(d.id) }
        }) { result ->
            empty.text = tr(R.string.ui_no_downloads_yet)
            if (live == null) {
                rows.clear()
                rows.addAll(result)
                changed()
            } else {
                // Keep the touched view attached during progress updates.
                applyProgress(rows, result) { index, next ->
                    val cell = list.getChildAt(index - list.firstVisiblePosition)?.tag as? Cell
                    if (cell?.item?.file?.id == next.file.id) cell.bind(next)
                }
                if (result.size < live.size) {
                    val missing = live.map { it.id }.toSet() - result.map { it.file.id }.toSet()
                    if (rows.removeAll { it.file.id in missing }) changed()
                }
                updateClear()
            }
            if (rows.any { it.phase.live }) a.main.postDelayed(refresh, 700)
        }
    }

    private fun localRow(d: Dl): DownloadRow {
        if (Downloader.checking(d.id)) return DownloadRow(d, DownloadPhase.CHECKING, tr(R.string.ui_checking_file))
        val job = Downloader.jobs[d.id]
        if (job != null) {
            val phase = when (job.state) {
                Downloader.DONE -> DownloadPhase.FINISHED
                Downloader.FAILED -> DownloadPhase.FAILED
                else -> DownloadPhase.ACTIVE
            }
            return DownloadRow(d, phase, Downloader.status(a, job), job.uri, job.mime)
        }
        return if (d.state == Downloader.DONE)
            DownloadRow(d, DownloadPhase.FINISHED, tr(R.string.ui_done_441, Downloader.fmt(a, d.total)), d.uri.toUri())
        else DownloadRow(d, DownloadPhase.FAILED, tr(R.string.ui_interrupted_tap_to_retry))
    }

    // One provider query per batch, including MIME. A failed query is not evidence of deletion.
    private fun systemRows(files: List<Dl>): Map<Long, DownloadRow> {
        val result = mutableMapOf<Long, DownloadRow>()
        for (batch in files.chunked(400)) {
            val bySystemId = batch.associateBy { it.sysId }
            val success = runCatching {
                val query = DownloadManager.Query().setFilterById(*bySystemId.keys.toLongArray())
                requireNotNull(dm.query(query)).use { c ->
                    while (c.moveToNext()) {
                        val d = bySystemId[c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_ID))] ?: continue
                        val done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                        val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                        val mime = c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_MEDIA_TYPE)) ?: d.mime
                        val fmt = { b: Long -> Downloader.fmt(a, b) }
                        result[d.id] = when (c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))) {
                            DownloadManager.STATUS_SUCCESSFUL -> DownloadRow(d, DownloadPhase.FINISHED,
                                tr(R.string.ui_done_443, fmt(total)), mime = mime)
                            DownloadManager.STATUS_FAILED -> DownloadRow(d, DownloadPhase.FAILED,
                                tr(R.string.ui_system_download_stalled_tap_to_download_again))
                            DownloadManager.STATUS_RUNNING -> DownloadRow(d, DownloadPhase.ACTIVE,
                                if (total > 0) tr(R.string.ui_downloading_of, done * 100 / total, fmt(done), fmt(total))
                                else tr(R.string.ui_downloading, fmt(done)))
                            DownloadManager.STATUS_PENDING, DownloadManager.STATUS_PAUSED ->
                                DownloadRow(d, DownloadPhase.ACTIVE, tr(R.string.ui_connecting))
                            else -> DownloadRow(d, DownloadPhase.UNKNOWN, tr(R.string.ui_unknown))
                        }
                    }
                }
            }.isSuccess
            for (d in batch) if (d.id !in result) result[d.id] =
                if (success) DownloadRow(d, DownloadPhase.MISSING, tr(R.string.ui_file_deleted))
                else DownloadRow(d, DownloadPhase.UNKNOWN, tr(R.string.ui_unknown))
        }
        return result
    }

    private fun changed() {
        notifyDataSetChanged()
        updateClear()
    }

    private fun updateClear() {
        clear.isEnabled = rows.any { it.phase.removable }
        clear.alpha = if (clear.isEnabled) 1f else .45f
    }

    private fun remove(ids: Set<Long>) {
        rows.removeAll { it.file.id in ids }
        changed()
        work(reloadOnError = true, task = {
            a.db.deleteDownloads(ids)
            ids.forEach { Downloader.jobs.remove(it) }
        }) {}
    }

    private fun open(row: DownloadRow) {
        val d = row.file
        when {
            row.phase == DownloadPhase.FAILED -> {
                remove(setOf(d.id))
                Downloader.start(a, a.db, d.url, d.name, d.mime, mapOf("User-Agent" to a.mobileUa))
                reload()
            }
            row.phase != DownloadPhase.FINISHED -> toast(a, row.status)
            d.sysId != 0L -> work(task = { dm.getUriForDownloadedFile(d.sysId) }) { launch(row, it) }
            else -> launch(row, row.uri)
        }
    }

    private fun launch(row: DownloadRow, uri: Uri?) {
        if (uri == null) return toast(a, tr(R.string.ui_file_deleted))
        try {
            if (row.video) PlayerActivity.openLocal(a, uri, row.file.name)
            else a.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, row.mime.ifEmpty { "*/*" })
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (_: Exception) { toast(a, tr(R.string.ui_no_app_can_open_this_file)) }
    }

    private val DownloadRow.video get() = mime.startsWith("video/") || MainActivity.VIDEO_EXT.matches(file.name)

    private inner class Cell {
        lateinit var item: DownloadRow
        val root = hbox(a)
        val image = ImageView(a)
        val name = label(a, "", 15f, p.text).apply { maxLines = 1 }
        val status = label(a, "", 12f, p.dim).apply { maxLines = 1 }
        val close = iconButton(a, Ic.CLOSE, 48, 16, p.dim) {
            if (item.phase.removable) remove(setOf(item.file.id))
            else if (item.file.sysId != 0L) openFolder()
            else if (item.phase == DownloadPhase.ACTIVE) {
                if (Downloader.cancel(item.file.id)) {
                    rows.removeAll { it.file.id == item.file.id }
                    changed()
                }
            }
        }
        init {
            root.tag = this
            root.setPadding(a.dp(10), a.dp(4), a.dp(2), a.dp(4))
            root.background = ripple(a, null, 16f)
            root.setOnClickListener { open(item) }
            root.addView(image, lp(a.dp(20), a.dp(20)).apply { marginEnd = a.dp(14) })
            root.addView(vbox(a).apply { addView(name); addView(status) }, lp(0, WRAP, 1f))
            root.addView(close)
        }
        fun bind(row: DownloadRow) {
            if (!::item.isInitialized || item.file.id != row.file.id || item.mime != row.mime) {
                image.setImageDrawable(icon(a, if (row.video) Ic.PLAY else Ic.DOWNLOAD, p.dim))
                name.text = row.file.name
            }
            item = row
            if (status.text != row.status) status.text = row.status
            val system = row.file.sysId != 0L && !row.phase.removable
            close.visibility = if (row.phase.removable || system || row.phase == DownloadPhase.ACTIVE) View.VISIBLE else View.INVISIBLE
            val action = when {
                system -> R.string.ui_open_downloads_folder
                row.phase.removable -> R.string.downloads_remove
                else -> R.string.downloads_cancel
            }
            if (close.tag != action) {
                close.tag = action
                close.setImageDrawable(icon(a, if (system) Ic.FOLDER else Ic.CLOSE, p.dim))
            }
            close.contentDescription = tr(action) + " · " + row.file.name
        }
    }

    override fun getCount() = rows.size
    override fun getItem(position: Int) = rows[position]
    override fun getItemId(position: Int) = rows[position].file.id
    override fun hasStableIds() = true
    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val cell = convertView?.tag as? Cell ?: Cell()
        cell.bind(rows[position])
        return cell.root
    }
}
