package com.polaris.browser

import java.net.ServerSocket
import kotlin.concurrent.thread
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class DownloadTransferTest {
    private val source = ByteArray(170013) { (it * 31).toByte() }
    private val cut = 32459
    private val rest = source.copyOfRange(cut, source.size)
    private val valid = "bytes $cut-${source.lastIndex}/${source.size}"
    private val transfer = DownloadTransfer()
    private val server = ServerSocket().apply { bind(InetSocketAddress("127.0.0.1", 0)) }
    private val requests = java.util.concurrent.CopyOnWriteArrayList<Pair<String?, String?>>()
    private val sink = object : DownloadTarget {
        val bytes = ByteArrayOutputStream()
        var published = false
        var discarded = false
        var wrongSize = false
        override fun size() = bytes.size().toLong() + if (wrongSize) 1 else 0
        override fun open(append: Boolean, mime: String?): ByteArrayOutputStream {
            if (!append) bytes.reset()
            return bytes
        }
        override fun publish() { published = true }
        override fun discard() { bytes.reset(); discarded = true }
    }
    private data class Reply(val body: ByteArray, val code: Int = 200, val tag: String? = "\"a\"",
                             val range: String? = null, val length: Int = body.size)
    private fun interrupted(tag: String? = "\"a\"") = Reply(source.copyOf(cut), tag = tag, length = source.size)
    private fun run(vararg replies: Reply, progress: () -> Unit = {}) {
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val socket = try { server.accept() } catch (_: IOException) { break }
                socket.use {
                    it.soTimeout = 3000
                    val input = it.getInputStream().bufferedReader()
                    val headers = generateSequence { input.readLine() }.takeWhile { line -> line.isNotEmpty() }
                        .drop(1).associate { line -> line.substringBefore(':').lowercase() to line.substringAfter(':').trim() }
                    val reply = replies[requests.size.coerceAtMost(replies.lastIndex)]
                    requests.add(headers["range"] to headers["if-range"])
                    val head = buildString {
                        append("HTTP/1.1 ${reply.code} Response\r\nConnection: close\r\n")
                        append("Content-Length: ${reply.length}\r\n")
                        reply.tag?.let { tag -> append("ETag: $tag\r\n") }
                        reply.range?.let { range -> append("Content-Range: $range\r\n") }
                        append("\r\n")
                    }
                    try {
                        it.getOutputStream().apply { write(head.toByteArray()); write(reply.body); flush() }
                    } catch (_: IOException) { /* response rejected before body */ }
                }
            }
        }
        transfer.run("http://127.0.0.1:${server.localPort}/file", emptyMap(), sink, 0, progress = progress)
    }

    @After fun stop() { server.close() }

    @Test fun resumeAfterDisconnectMatchesEveryByte() {
        run(interrupted(), Reply(rest, 206, range = valid))
        assertEquals("bytes=$cut-" to "\"a\"", requests[1])
        assertArrayEquals(source, sink.bytes.toByteArray())
        assertTrue(sink.published)
        assertFalse(sink.discarded)
    }

    @Test fun fullResponseOnChangeTruncatesOldPrefix() {
        val newer = ByteArray(1234) { 42 }
        run(interrupted(), Reply(newer, tag = "\"b\""))
        assertArrayEquals(newer, sink.bytes.toByteArray())
        assertEquals(1234L, transfer.total)
    }

    @Test fun changedTagEvenWithSameLengthForcesFullRequest() {
        val newer = ByteArray(source.size) { 14 }
        run(interrupted(), Reply(rest, 206, "\"b\"", valid), Reply(newer, tag = "\"b\""))
        assertNull(requests[2].first)
        assertArrayEquals(newer, sink.bytes.toByteArray())
    }

    @Test fun incorrectOffsetIsNeverAppended() {
        run(interrupted(), Reply(rest, 206, range = "bytes 0-${rest.lastIndex}/${source.size}"), Reply(source))
        assertNull(requests[2].first)
        assertArrayEquals(source, sink.bytes.toByteArray())
    }

    @Test fun rangeRejectedRestartsWithoutRange() {
        run(interrupted(), Reply(byteArrayOf(0), 416), Reply(source))
        assertNull(requests[2].first)
        assertArrayEquals(source, sink.bytes.toByteArray())
    }

    @Test fun weakOrMissingValidatorsPreventAppend() {
        run(interrupted(null), interrupted("W/\"a\""), Reply(source))
        assertEquals(3, requests.size)
        assertTrue(requests.all { it.first == null && it.second == null })
        assertArrayEquals(source, sink.bytes.toByteArray())
    }

    private fun expectDiscard(block: () -> Unit) {
        assertThrows(IOException::class.java) { block() }
        assertFalse(sink.published)
        assertTrue(sink.discarded)
        assertEquals(0, sink.bytes.size())
    }

    @Test fun cancelledWhileWriting() = expectDiscard {
        run(Reply(source)) { transfer.cancel() }
    }

    @Test fun finalNetworkErrorDiscardsPendingBytes() = expectDiscard {
        run(interrupted(), Reply(byteArrayOf(0), 404))
    }

    @Test fun rejectUnexpectedPartialResponse() = expectDiscard {
        run(Reply(rest, 206, range = valid))
    }

    @Test fun checkStorageSizeBeforePublish() = expectDiscard {
        sink.wrongSize = true
        run(Reply(source))
    }

    @Test fun exhaustedRetriesLeaveNoFile() = expectDiscard {
        run(interrupted(null))
    }
}
