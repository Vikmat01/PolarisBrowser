package com.polaris.browser

import java.io.IOException
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

internal interface DownloadTarget {
    fun size(): Long
    fun open(append: Boolean, mime: String?): OutputStream
    fun publish()
    fun discard()
}

internal class DownloadFailure(@param:androidx.annotation.StringRes val reason: Int, vararg val details: Any) : IOException()

/** One worker owns the pending file. Only a strong validator for the same final URL permits append. */
internal class DownloadTransfer {
    @Volatile var done = 0L
        private set
    @Volatile var total = -1L
        private set
    private var tag: String? = null
    private var source: String? = null
    private val stop = CountDownLatch(1)
    val cancelled get() = stop.count == 0L
    @Volatile private var connection: HttpURLConnection? = null
    private var committed = false

    @Synchronized fun cancel(): HttpURLConnection? {
        if (committed) return null
        stop.countDown()
        return connection
    }

    private fun checkActive() {
        if (cancelled) throw IOException("Cancelled")
    }

    fun run(url: String, headers: Map<String, String>, target: DownloadTarget,
            retryDelayMs: Long = 1500, state: (Boolean) -> Unit = {}, progress: () -> Unit = {}) {
        try {
            for (attempt in 0..5) {
                checkActive()
                state(false)
                try {
                    fetch(URL(url), headers, target, progress)
                    break
                } catch (e: IOException) {
                    if (cancelled || e is DownloadFailure || attempt == 5) throw e
                    state(true)
                    stop.await(retryDelayMs * (attempt + 1), TimeUnit.MILLISECONDS)
                }
            }
            checkActive()
            if (target.size() != done || (total >= 0 && done != total))
                throw DownloadFailure(R.string.ui_file_size_mismatch)
            total = done
            target.publish()
            synchronized(this) {
                checkActive()
                committed = true
            }
        } finally {
            if (!committed) target.discard()
        }
    }

    private fun fetch(initial: URL, headers: Map<String, String>, target: DownloadTarget, progress: () -> Unit) {
        var url = initial
        var trusted = true
        var resume = done > 0 && tag != null && (total < 0 || done < total) && target.size() == done
        repeat(12) {
            checkActive()
            if (url.protocol !in setOf("https", "http") || url.userInfo != null)
                throw DownloadFailure(R.string.ui_invalid_download_url)
            val c = url.openConnection() as HttpURLConnection
            connection = c
            try {
                checkActive()
                c.instanceFollowRedirects = false
                c.connectTimeout = 20_000
                c.readTimeout = 30_000
                headers.forEach { (k, v) ->
                    if (k.lowercase() !in setOf("range", "if-range", "accept-encoding") &&
                        SecurityPolicy.allowHeader(k, trusted)) c.setRequestProperty(k, v)
                }
                c.setRequestProperty("Accept-Encoding", "identity")
                val ranged = resume && source == url.toExternalForm()
                if (ranged) {
                    c.setRequestProperty("Range", "bytes=$done-")
                    c.setRequestProperty("If-Range", tag)
                }
                val code = c.responseCode
                if (code in listOf(301, 302, 303, 307, 308)) {
                    val next = URL(url, c.getHeaderField("Location") ?: throw DownloadFailure(R.string.ui_missing_redirect_url))
                    trusted = trusted && SecurityPolicy.sameOrigin(url, next)
                    url = next
                    return@repeat
                }
                if (ranged && code in listOf(412, 416)) {
                    resume = false
                    tag = null
                    return@repeat
                }
                if (code != 200 && code != 206) throw DownloadFailure(R.string.ui_server_error, code)
                if (!c.contentEncoding.isNullOrBlank() && !c.contentEncoding.equals("identity", true))
                    throw DownloadFailure(R.string.ui_unsupported_response_encoding)
                val length = c.getHeaderField("Content-Length")?.let {
                    it.trim().toLongOrNull()?.takeIf { n -> n >= 0 } ?: throw DownloadFailure(R.string.ui_invalid_size)
                } ?: -1L
                val validator = c.getHeaderField("ETag")?.trim()?.takeIf { strongTag.matches(it) }
                if (code == 206) {
                    if (!ranged) throw DownloadFailure(R.string.ui_unexpected_file_segment)
                    val size = rangeSize(c.getHeaderField("Content-Range"), length)
                    if (size == null || validator != tag) {
                        resume = false
                        tag = null
                        return@repeat
                    }
                    total = size
                } else {
                    if (c.getHeaderField("Content-Range") != null) throw DownloadFailure(R.string.ui_invalid_range)
                    done = 0
                    total = length
                    source = url.toExternalForm()
                    tag = validator
                }
                checkActive()
                target.open(code == 206, c.contentType).use { out ->
                    c.inputStream.use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            checkActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            checkActive()
                            if (total >= 0 && n > total - done) throw DownloadFailure(R.string.ui_file_size_exceeded)
                            out.write(buffer, 0, n)
                            done += n
                            progress()
                        }
                    }
                }
                if (total >= 0 && done != total) throw IOException("Incomplete file")
                return
            } finally {
                connection = null
                c.disconnect()
            }
        }
        throw DownloadFailure(R.string.ui_too_many_redirects)
    }

    private fun rangeSize(value: String?, length: Long): Long? {
        val fields = range.matchEntire(value?.trim() ?: return null)?.groupValues ?: return null
        val start = fields[1].toLongOrNull() ?: return null
        val end = fields[2].toLongOrNull() ?: return null
        val size = fields[3].toLongOrNull() ?: return null
        if (start != done || start > end || end != size - 1) return null
        if (total >= 0 && total != size) return null
        if (length >= 0 && length != size - start) return null
        return size
    }

    private companion object {
        val range = Regex("""bytes ([0-9]+)-([0-9]+)/([0-9]+)""", RegexOption.IGNORE_CASE)
        val strongTag = Regex("\"[^\\x00-\\x20\"\\x7F]*\"")
    }
}
