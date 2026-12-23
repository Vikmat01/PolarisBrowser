package com.polaris.browser

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.IBinder
import android.provider.MediaStore
import androidx.core.net.toUri
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * Polaris' own downloader. The system DownloadManager on some firmwares (Honor/Huawei among
 * them) leaves jobs sitting "pending" forever; this one runs in our foreground service,
 * follows redirects, resumes after network drops and writes straight into Downloads.
 */
object Downloader {
    const val QUEUED = 0; const val RUNNING = 1; const val DONE = 2; const val FAILED = 3; const val RETRYING = 4

    class Job(
        val id: Long, val url: String, @Volatile var name: String, @Volatile var mime: String,
        val headers: Map<String, String>, val record: Boolean,
    ) {
        @Volatile var state = QUEUED
        internal val transfer = DownloadTransfer()
        val done get() = transfer.done
        val total get() = transfer.total
        @Volatile var uri: Uri? = null
        val cancelled get() = transfer.cancelled
        @Volatile var interruption: String? = null
        @Volatile var error = ""
    }

    val jobs = ConcurrentHashMap<Long, Job>()
    private val pool = Executors.newFixedThreadPool(3)
    private val tmpIds = AtomicLong(-1)
    private const val CH = "downloads"

    fun active() = jobs.values.count { it.state == QUEUED || it.state == RUNNING || it.state == RETRYING }

    private var checked = false
    private val checking = ConcurrentHashMap.newKeySet<Long>()
    fun checking(id: Long) = id in checking

    // Snapshot before new jobs can be enqueued. Never store private downloads or headers.
    fun reconcile(ctx: Context, db: Db) {
        if (checked) return
        val rows = db.unfinished()
        checking.addAll(rows.map { it.first })
        checked = true
        val resolver = ctx.applicationContext.contentResolver
        pool.execute {
            for ((id, raw) in rows) try {
                val uri = raw?.takeIf { it.isNotBlank() }?.toUri()
                var size = 0L
                val pending = uri?.let {
                    resolver.query(it, arrayOf(MediaStore.Downloads.IS_PENDING, MediaStore.Downloads.SIZE),
                        null, null, null)?.use { c ->
                        if (!c.moveToFirst()) null else {
                            size = c.getLong(1)
                            c.getInt(0) == 1
                        }
                    }
                }
                val action = recovery(jobs.containsKey(id), pending)
                if (action == Recovery.KEEP) continue
                if (action == Recovery.DISCARD) resolver.delete(requireNotNull(uri), null, null)
                db.writableDatabase.update("downloads", ContentValues().apply {
                    if (action == Recovery.FINISHED) {
                        put("state", DONE)
                        put("total", size)
                    } else {
                        put("state", FAILED)
                        putNull("uri")
                    }
                }, "id=?", arrayOf(id.toString()))
            } catch (_: Exception) {
                // Leave the row retryable when MediaStore is temporarily unavailable.
            } finally {
                checking.remove(id)
            }
        }
    }

    internal fun interrupt(reason: String, only: Job? = null) {
        for (j in if (only == null) jobs.values else listOf(only)) {
            synchronized(j) {
                if (j.state == DONE || j.state == FAILED || j.cancelled) return@synchronized
                val connection = j.transfer.cancel()
                if (!j.cancelled) return@synchronized
                j.interruption = reason
                j.error = reason
                j.state = FAILED
                if (connection != null) disconnects.execute { runCatching { connection.disconnect() } }
            }
        }
    }

    /** Start a download; returns its job id (the Db row id when recorded). */
    fun start(ctx: Context, db: Db?, url: String, name: String, mime: String, headers: Map<String, String>): Long {
        val app = ctx.applicationContext
        val id = db?.addDownload(0, name, url, mime) ?: tmpIds.getAndDecrement()
        val j = Job(id, url, name, mime, headers, db != null)
        jobs[id] = j
        if (!DownloadService.ping(app)) interrupt(tr(R.string.ui_android_blocked_the_background_download_from_starting), j)
        pool.execute { run(app, db, j) }
        return id
    }

    private val disconnects = Executors.newSingleThreadExecutor()

    fun cancel(id: Long) {
        val job = jobs[id] ?: return
        if (job.state == FAILED || job.state == DONE) {
            jobs.remove(id, job)
            return
        }
        job.transfer.cancel()?.let { c -> disconnects.execute { runCatching { c.disconnect() } } }
    }

    private fun run(ctx: Context, db: Db?, j: Job) {
        try {
            var last = 0L
            j.transfer.run(j.url, j.headers, PendingDownload(ctx, j, db),
                state = { retry -> synchronized(j) { if (!j.cancelled) j.state = if (retry) RETRYING else RUNNING } },
                progress = {
                    val now = android.os.SystemClock.elapsedRealtime()
                    if (now - last > 700) { last = now; DownloadService.ping(ctx) }
                })
            // Neither a notification nor a history failure may restart a completed transfer.
            j.state = DONE
            runCatching { db?.finishDownload(j.id, j.name, j.mime, j.total, j.uri.toString(), DONE) }
            runCatching { notifyDone(ctx, j) }
        } catch (e: Exception) {
            val interruption = synchronized(j) { j.interruption }
            if (interruption == null && j.cancelled && j.uri == null) {
                jobs.remove(j.id, j)
                runCatching { db?.deleteDownload(j.id) }
            } else {
                j.error = interruption ?: (e as? DownloadFailure)?.let { tr(it.reason, *it.details) } ?: tr(R.string.ui_could_not_download_the_entire_file)
                j.state = FAILED
                runCatching { db?.finishDownload(j.id, j.name, j.mime, j.total, "", FAILED) }
                runCatching { notifyFailed(ctx, j) }
            }
        } finally {
            if (j.interruption == null) DownloadService.ping(ctx)
        }
    }

    private class PendingDownload(ctx: Context, private val j: Job, private val db: Db?) : DownloadTarget {
        private val cr = ctx.contentResolver

        override fun size(): Long = j.uri?.let { uri ->
            cr.openFileDescriptor(uri, "r")?.use { it.statSize }
        } ?: -1L

        override fun open(append: Boolean, mime: String?): OutputStream {
            if (j.mime.isEmpty() || j.mime == "application/octet-stream") {
                mime?.substringBefore(';')?.trim()?.takeIf { it.isNotEmpty() }?.let { j.mime = it }
            }
            if (j.uri == null) {
                val cv = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, j.name)
                    put(MediaStore.Downloads.MIME_TYPE, j.mime.ifEmpty { "application/octet-stream" })
                    put(MediaStore.Downloads.RELATIVE_PATH, "Download/")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                j.uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv) ?: throw DownloadFailure(R.string.ui_cannot_access_downloads)
                // the system may have renamed it ("file (1).apk")
                try {
                    cr.query(j.uri!!, arrayOf(MediaStore.Downloads.DISPLAY_NAME), null, null, null)?.use { q ->
                        if (q.moveToFirst()) q.getString(0)?.let { j.name = it }
                    }
                } catch (_: Exception) {}
            }
            db?.finishDownload(j.id, j.name, j.mime, j.total, j.uri.toString(), RUNNING)
            return cr.openOutputStream(j.uri!!, if (append) "wa" else "wt")
                ?: throw DownloadFailure(R.string.ui_could_not_write_file)
        }

        override fun publish() {
            val values = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            if (cr.update(j.uri!!, values, null, null) != 1)
                throw DownloadFailure(R.string.ui_could_not_save_file)
        }

        override fun discard() {
            val uri = j.uri ?: return
            repeat(3) {
                try {
                    if (cr.delete(uri, null, null) > 0) {
                        j.uri = null
                        return
                    }
                } catch (_: java.io.FileNotFoundException) {
                    j.uri = null
                    return
                } catch (_: Exception) { /* retry a transient provider failure */ }
            }
            throw DownloadFailure(R.string.ui_could_not_delete_incomplete_file)
        }
    }

    // ───────── notifications ─────────

    fun channel(ctx: Context): String {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CH) == null)
            nm.createNotificationChannel(NotificationChannel(CH, tr(R.string.ui_downloads), NotificationManager.IMPORTANCE_LOW))
        return CH
    }

    fun openIntent(ctx: Context, j: Job): Intent =
        Intent(Intent.ACTION_VIEW).setDataAndType(j.uri, j.mime.ifEmpty { "*/*" })
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun notifyDone(ctx: Context, j: Job) {
        val pi = PendingIntent.getActivity(ctx, j.id.toInt(), openIntent(ctx, j), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(ctx, channel(ctx))
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(j.name).setContentText(tr(R.string.ui_download_complete))
            .setContentIntent(pi).setAutoCancel(true).build()
        try { ctx.getSystemService(NotificationManager::class.java).notify(("d" + j.id).hashCode(), n) } catch (_: Exception) {}
    }

    private fun notifyFailed(ctx: Context, j: Job) {
        val n = Notification.Builder(ctx, channel(ctx))
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle(j.name).setContentText(tr(R.string.ui_download_failed, j.error))
            .setAutoCancel(true).build()
        try { ctx.getSystemService(NotificationManager::class.java).notify(("d" + j.id).hashCode(), n) } catch (_: Exception) {}
    }

    fun fmt(ctx: Context, b: Long): String = android.text.format.Formatter.formatShortFileSize(ctx, b)

    fun status(ctx: Context, j: Job): String = when (j.state) {
        QUEUED -> tr(R.string.ui_connecting)
        RUNNING -> if (j.total > 0) tr(R.string.ui_downloading_of, j.done * 100 / j.total, fmt(ctx, j.done), fmt(ctx, j.total))
                   else tr(R.string.ui_downloading, fmt(ctx, j.done))
        RETRYING -> tr(R.string.ui_waiting_for_network, fmt(ctx, j.done))
        DONE -> tr(R.string.ui_done_84, fmt(ctx, j.total.coerceAtLeast(j.done)))
        else -> tr(R.string.ui_error_tap_to_retry, j.error)
    }
}

/** Keeps downloads alive while the app is in the background; shows overall progress. */
class DownloadService : Service() {
    companion object {
        fun ping(ctx: Context): Boolean {
            val i = Intent(ctx, DownloadService::class.java)
            try {
                if (Downloader.active() > 0) ctx.startForegroundService(i) else ctx.startService(i)
            } catch (_: Exception) { return false }
            return true
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        Downloader.interrupt(tr(R.string.ui_android_timed_out_the_background_download))
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        val act = Downloader.jobs.values.filter { it.state != Downloader.DONE && it.state != Downloader.FAILED && !it.cancelled }
        if (act.isEmpty()) {
            // we may have been started with startForegroundService: satisfy it, then go away
            try { goForeground(Notification.Builder(this, Downloader.channel(this))
                .setSmallIcon(android.R.drawable.stat_sys_download_done).setContentTitle(tr(R.string.ui_downloads)).build()) } catch (_: Exception) {}
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        val done = act.sumOf { it.done }
        val total = if (act.all { it.total > 0 }) act.sumOf { it.total } else -1L
        val title = if (act.size == 1) act[0].name else tr(R.string.ui_downloading_files, act.size)
        val tap = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val b = Notification.Builder(this, Downloader.channel(this))
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentIntent(tap)
            .setOngoing(true).setOnlyAlertOnce(true)
        if (total > 0) b.setProgress(1000, (done * 1000 / total).toInt(), false)
            .setContentText(tr(R.string.ui_of, Downloader.fmt(this, done), Downloader.fmt(this, total)))
        else b.setProgress(0, 0, true).setContentText(Downloader.fmt(this, done))
        try { goForeground(b.build()) } catch (_: Exception) {
            Downloader.interrupt(tr(R.string.ui_android_blocked_the_background_download))
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun goForeground(n: Notification) {
        startForeground(77, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }
}
