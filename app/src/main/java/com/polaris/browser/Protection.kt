package com.polaris.browser

import java.net.URI
import java.net.URLDecoder
import java.util.concurrent.atomic.AtomicIntegerArray

internal enum class Hit { AD, TRACKER, CUSTOM }

internal class HitCounts {
    private val counts = AtomicIntegerArray(Hit.entries.size)
    fun record(hit: Hit) = counts.incrementAndGet(hit.ordinal)
    operator fun get(hit: Hit) = counts.get(hit.ordinal)
    fun take(hit: Hit) = counts.getAndSet(hit.ordinal, 0)
    val total get() = Hit.entries.sumOf { this[it] }
}

internal fun matchingSite(host: String, sites: Set<String>): String? {
    if (sites.isEmpty()) return null
    var h = host.lowercase().trimEnd('.')
    while (true) {
        if (h in sites) return h
        val dot = h.indexOf('.')
        if (dot < 0 || h.indexOf('.', dot + 1) < 0) return null
        h = h.substring(dot + 1)
    }
}

private val secondary = setOf("co", "com", "net", "org", "gov", "edu", "ac", "msk", "spb")
private val shared = setOf("github.io", "pages.dev", "blogspot.com", "appspot.com", "vercel.app", "netlify.app")
internal fun siteKey(host: String): String {
    if (':' in host || host.lastOrNull()?.isDigit() == true) return host
    val parts = host.split('.')
    if (parts.size < 3) return host
    val suffix = parts.takeLast(2).joinToString(".")
    return if (suffix in shared || (parts.last().length == 2 && parts[parts.size - 2] in secondary))
        parts.takeLast(3).joinToString(".") else suffix
}

// Only accept rules that can be represented without broadening their scope.
internal class DomainRules(seed: Set<String> = emptySet()) {
    private val blocked = HashSet(seed)
    private val external = HashSet<String>()
    private val allowed = HashSet<String>()
    private val allowExternal = HashSet<String>()
    val size get() = blocked.size + external.size + allowed.size + allowExternal.size

    fun add(raw: String, local: Boolean = false): Boolean {
        val line = raw.trim()
        if (line.length !in 3..512 || line.first() in "!#[") return false
        val exception = line.startsWith("@@||")
        val body = when {
            exception -> line.drop(4)
            line.startsWith("||") -> line.drop(2)
            local -> {
                // A cosmetic selector such as site.org##.banner is not a host block.
                val entry = line.replace('\t', ' ').substringBefore(" #").trim()
                entry.removePrefix("0.0.0.0 ").removePrefix("127.0.0.1 ").trim()
            }
            else -> return false
        }
        if (!line.startsWith("||") && !exception && ('$' in body || '^' in body)) return false
        val host = body.substringBefore('$').removeSuffix("^").lowercase()
        if (host.length > 253 || !domain.matches(host) || host == "localhost") return false
        val options = body.substringAfter('$', "").split(',')
        if (options.any { it !in supported }) return false
        val third = options.any { it == "third-party" || it == "3p" }
        val target = when {
            exception && third -> allowExternal
            exception -> allowed
            third -> external
            else -> blocked
        }
        target.add(host)
        return true
    }

    fun blocks(host: String, third: Boolean): Boolean {
        if (matchingSite(host, allowed) != null || third && matchingSite(host, allowExternal) != null) return false
        return if (!third) host in blocked
        else matchingSite(host, blocked) != null || matchingSite(host, external) != null
    }

    companion object {
        private val supported = setOf("", "third-party", "3p", "important", "all")
        private val domain = Regex("""(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z][a-z0-9-]{1,62}""")
    }
}

internal object CleanLink {
    private val tracking = setOf("fbclid", "gclid", "dclid", "msclkid", "yclid", "ttclid", "mc_cid", "mc_eid", "igshid")
    private val sensitive = setOf("sig", "signature", "token", "access_token", "auth", "code", "state",
        "redirect_uri", "oauth_signature", "expires", "policy", "key-pair-id", "hash", "hmac")
    fun clean(url: String): String {
        if ('?' !in url || url.length > 16384) return url
        val uri = runCatching { URI(url) }.getOrNull() ?: return url
        if (uri.scheme?.lowercase() !in setOf("http", "https") || uri.host == null || uri.userInfo != null) return url
        val query = uri.rawQuery ?: return url
        val kept = mutableListOf<String>()
        var changed = false
        for (pair in query.split('&')) {
            val name = URLDecoder.decode(pair.substringBefore('='), "UTF-8").lowercase()
            if (name in sensitive || name.startsWith("x-amz-") || name.startsWith("x-goog-")) return url
            if (name.startsWith("utm_") || name in tracking) changed = true else kept.add(pair)
        }
        if (!changed) return url
        return url.substringBefore('?') + (if (kept.isEmpty()) "" else "?" + kept.joinToString("&")) +
            (uri.rawFragment?.let { "#$it" } ?: "")
    }
}
