package com.polaris.browser

import java.io.*
import java.net.URI
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

internal data class SavedLink(val url: String, val title: String, val group: String = "",
    val color: Int = 0, val pinned: Boolean = false, val desktop: Boolean = false, val y: Int = 0)

internal data class BrowserCopy(
    val bookmarks: List<SavedLink>, val tabs: List<SavedLink>,
    val options: Map<String, String>, val scripts: List<Pair<String, String>>
)

// A v1 file authenticates its header, random salt and nonce as well as the payload.
internal object BackupFormat {
    private const val LIMIT = 8 * 1024 * 1024
    private val magic = "POLARIS1".toByteArray()
    private val random = SecureRandom()
    private fun randomBytes(n: Int) = ByteArray(n).also(random::nextBytes)

    private val secretParam = Regex(
        "(?:^|[?&#;])(?:access_token|refresh_token|id_token|token|password|passwd|authorization|session|sessionid|sid|code|api_key|x-amz-signature)=",
        RegexOption.IGNORE_CASE
    )

    fun safeAddress(url: String): Boolean = runCatching {
        val uri = URI(url)
        uri.scheme?.lowercase() in setOf("https", "http") && !uri.rawAuthority.isNullOrBlank() &&
            '@' !in uri.authority && uri.rawUserInfo == null && url.length <= 8192 &&
            !secretParam.containsMatchIn(uri.query.orEmpty()) && !secretParam.containsMatchIn(uri.fragment.orEmpty())
    }.getOrDefault(false)

    fun read(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16384)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            require(n > 0 && out.size() + n <= LIMIT)
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    fun matches(input: InputStream, expected: ByteArray): Boolean {
        val buffer = ByteArray(16384)
        var offset = 0
        while (offset < expected.size) {
            val n = input.read(buffer, 0, minOf(buffer.size, expected.size - offset))
            if (n <= 0) return false
            for (i in 0 until n) if (buffer[i] != expected[offset + i]) return false
            offset += n
        }
        return input.read() == -1
    }

    private fun derive(password: CharArray, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password, salt, 600000, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally { spec.clearPassword() }
    }

    // Only the Keystore-wrapped form of this material may be persisted for scheduled jobs.
    fun material(password: CharArray): ByteArray {
        require(password.size in 10..256)
        val salt = randomBytes(16)
        val key = derive(password, salt)
        return try { salt + key } finally { key.fill(0) }
    }

    private fun cipher(mode: Int, key: ByteArray, header: ByteArray): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, header, 24, 12))
            updateAAD(header)
        }

    fun seal(copy: BrowserCopy, material: ByteArray): ByteArray {
        require(material.size == 48)
        val header = magic + material.copyOf(16) + randomBytes(12)
        val raw = ByteArrayOutputStream()
        DataOutputStream(raw).use { out ->
            fun str(value: String) {
                val bytes = value.toByteArray()
                require(bytes.size <= 1024 * 1024 && raw.size() + bytes.size < LIMIT - 64)
                out.writeInt(bytes.size)
                out.write(bytes)
            }
            fun count(size: Int, max: Int) { require(size in 0..max); out.writeInt(size) }
            count(copy.bookmarks.size, 20000)
            copy.bookmarks.forEach { str(it.url); str(it.title) }
            count(copy.tabs.size, 1000)
            copy.tabs.forEach {
                str(it.url); str(it.title); str(it.group); out.writeInt(it.color)
                out.writeBoolean(it.pinned); out.writeBoolean(it.desktop); out.writeInt(it.y)
            }
            count(copy.options.size, 64)
            copy.options.forEach { (k, v) -> str(k); str(v) }
            count(copy.scripts.size, 200)
            copy.scripts.forEach { (kind, src) -> str(kind); str(src) }
        }
        require(raw.size() <= LIMIT - 52)
        val key = material.copyOfRange(16, 48)
        return try { header + cipher(Cipher.ENCRYPT_MODE, key, header).doFinal(raw.toByteArray()) }
        finally { key.fill(0) }
    }

    fun open(bytes: ByteArray, password: CharArray): BrowserCopy {
        require(bytes.size in 52..LIMIT && bytes.copyOf(8).contentEquals(magic))
        require(password.size in 10..256)
        val key = derive(password, bytes.copyOfRange(8, 24))
        val data = try {
            cipher(Cipher.DECRYPT_MODE, key, bytes.copyOf(36)).doFinal(bytes, 36, bytes.size - 36)
        } finally { key.fill(0) }
        try {
            val input = DataInputStream(ByteArrayInputStream(data))
            fun count(max: Int) = input.readInt().also { require(it in 0..max) }
            fun str(): String {
                val n = count(minOf(input.available(), 1024 * 1024))
                return ByteArray(n).also(input::readFully).toString(Charsets.UTF_8)
            }
            val marks = List(count(20000)) {
                SavedLink(str().also { require(safeAddress(it)) }, str())
            }
            val tabs = List(count(1000)) {
                SavedLink(str().also { require(it.isEmpty() || safeAddress(it)) }, str(),
                    str().take(40), count(4), input.readBoolean(), input.readBoolean(), count(Int.MAX_VALUE))
            }
            val options = List(count(64)) { str() to str() }.toMap()
            val scripts = List(count(200)) { str().also { require(it == "css" || it == "js") } to str() }
            require(input.available() == 0)
            return BrowserCopy(marks, tabs, options, scripts)
        } finally { data.fill(0) }
    }
}
