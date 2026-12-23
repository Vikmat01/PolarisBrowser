package com.polaris.browser

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceResponse
import androidx.core.content.edit
import java.io.ByteArrayInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * Network-level ad blocking built from EasyList + RuAdList ("||domain^" rules),
 * plus element hiding (generic and per-site "##selector" rules).
 */
object AdBlocker {
    @Volatile private var ads = DomainRules()
    @Volatile private var privacy = DomainRules()
    @Volatile private var custom = DomainRules()
    val privacyCount get() = privacy.size
    val customCount get() = custom.size
    @Volatile var localLists: Map<String, Int> = emptyMap()
        private set
    private const val PRIVACY = "https://easylist.to/easylist/easyprivacy.txt"
    private const val WEEK = 7L * 24 * 3600 * 1000
    private val lock = Any()
    @Volatile var genericCss: String = ""; private set
    @Volatile private var siteCss: Map<String, String> = emptyMap()
    @Volatile var ruleCount = 0; private set
    @Volatile var updating = false; private set

    private val LISTS = listOf(
        "https://easylist-downloads.adblockplus.org/ruadlist+easylist.txt",
        "https://easylist.to/easylist/easylist.txt",
    )

    private fun initialRules(ctx: Context, cached: String, asset: String): List<String> =
        read(ctx, cached).ifEmpty { ctx.assets.open(asset).bufferedReader().use { it.readLines() } }

    private fun cache(ctx: Context, name: String) = android.util.AtomicFile(File(ctx.filesDir, name))

    private fun write(ctx: Context, name: String, lines: List<String>) {
        val file = cache(ctx, name)
        val out = file.startWrite()
        try {
            out.write(lines.joinToString("\n").toByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }

    private fun read(ctx: Context, name: String) = runCatching {
        cache(ctx, name).openRead().bufferedReader().use { it.readLines() }
    }.getOrDefault(emptyList())

    private fun domains(lines: List<String>) = DomainRules().apply { lines.forEach { add(it) } }

    fun init(ctx: Context, prefs: Prefs) {
        val app = ctx.applicationContext
        thread(name = "adblock-init") {
            synchronized(lock) {
                parse(initialRules(app, "filters.txt", "adblock_seed.txt"))
                privacy = domains(initialRules(app, "privacy.txt", "privacy_seed.txt"))
                loadLocal(read(app, "custom.txt"))
            }
            val now = System.currentTimeMillis()
            if (ads.size == 0 || !File(app.filesDir, "filters.txt").exists() || now - prefs.listsUpdated > WEEK || privacy.size == 0 ||
                !File(app.filesDir, "privacy.txt").exists() ||
                now - prefs.sp.getLong("privacyUpdated", 0) > WEEK) update(app, prefs, null)
        }
    }

    private fun loadLocal(lines: List<String>) {
        val rules = DomainRules()
        val sizes = linkedMapOf<String, Int>()
        var name = ""
        for (line in lines) {
            if (line.startsWith("! ")) name = line.drop(2)
            else if (rules.add(line, true)) sizes[name] = sizes.getOrDefault(name, 0) + 1
        }
        localLists = sizes
        custom = rules
    }

    private fun without(lines: List<String>, name: String): List<String> {
        var keep = true
        return lines.filter {
            if (it.startsWith("! ")) keep = it.drop(2) != name
            keep
        }
    }

    fun importCustom(ctx: Context, input: java.io.InputStream, filename: String): Int {
        val name = filename.filter { it >= ' ' && it !in '\u202a'..'\u202e' }.trim().take(80).ifEmpty { tr(R.string.ui_filters) }
        val lines = linkedSetOf<String>()
        val next = DomainRules()
        var bytes = 0
        input.bufferedReader().use { reader ->
            val line = StringBuilder()
            while (true) {
                val ch = reader.read()
                require(++bytes <= 4 * 1024 * 1024)
                if (ch == -1 || ch == 10) {
                    val raw = line.toString().trim()
                    if (next.add(raw, true)) lines.add(raw)
                    require(lines.size <= 50000)
                    line.setLength(0)
                    if (ch == -1) break
                } else if (line.length <= 512) line.append(ch.toChar())
            }
        }
        require(next.size > 0)
        synchronized(lock) {
            val merged = without(read(ctx, "custom.txt"), name) + "! $name" + lines
            require(merged.count { it.startsWith("! ") } <= 10 && merged.size <= 50010)
            require(merged.sumOf { it.length } <= 4000000)
            write(ctx, "custom.txt", merged)
            loadLocal(merged)
        }
        return next.size
    }

    fun removeCustom(ctx: Context, name: String) = synchronized(lock) {
        val remaining = without(read(ctx, "custom.txt"), name)
        write(ctx, "custom.txt", remaining)
        loadLocal(remaining)
    }

    private fun download(url: String): List<String> {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15000
            c.readTimeout = 30000
            c.setRequestProperty("User-Agent", "Mozilla/5.0 PolarisBrowser")
            require(c.responseCode == 200 && c.url.protocol == "https")
            val lines = ArrayList<String>()
            c.inputStream.bufferedReader().use { reader ->
                val buffer = CharArray(16384)
                val line = StringBuilder()
                var length = 0
                while (true) {
                    val n = reader.read(buffer)
                    if (n < 0) break
                    length += n
                    require(length <= 16000000)
                    for (i in 0 until n) {
                        if (buffer[i] == '\n') {
                            require(lines.size < 350000)
                            if (line.length <= 8192) lines.add(line.toString().trimEnd('\r'))
                            line.setLength(0)
                        } else if (line.length <= 8192) line.append(buffer[i])
                    }
                }
                if (line.length in 1..8192) lines.add(line.toString())
            }
            require(lines.size in 1001..350000 && lines.first().startsWith("[Adblock"))
            return lines
        } finally { c.disconnect() }
    }

    @Synchronized fun update(ctx: Context, prefs: Prefs, done: ((Boolean) -> Unit)?) {
        if (updating) { done?.invoke(false); return }
        updating = true
        val app = ctx.applicationContext
        thread(name = "adblock-update") {
            var adsOk = false
            var privacyOk = false
            try {
                for (u in LISTS) {
                    try {
                        val lines = download(u)
                        require(lines.count { it.startsWith("||") } > 500)
                        synchronized(lock) {
                            write(app, "filters.txt", lines)
                            parse(lines)
                        }
                        prefs.listsUpdated = System.currentTimeMillis()
                        adsOk = true
                        break
                    } catch (_: Exception) {}
                }
                val lines = download(PRIVACY)
                val rules = domains(lines)
                require(rules.size > 1000)
                synchronized(lock) {
                    write(app, "privacy.txt", lines)
                    privacy = rules
                }
                prefs.sp.edit { putLong("privacyUpdated", System.currentTimeMillis()) }
                privacyOk = true
            } catch (_: Exception) {
                // Keep the last working list when a download fails.
            } finally {
                updating = false
                done?.invoke(adsOk && privacyOk)
            }
        }
    }

    private val SIMPLE_SEL = Regex("^[#.\\[a-zA-Z][^{}]*$")

    private fun parse(lines: List<String>) {
        val rules = DomainRules()
        val generic = StringBuilder()
        val site = HashMap<String, StringBuilder>()
        for (raw in lines) {
            val l = raw.trim()
            if (l.isEmpty() || l[0] == '!' || l[0] == '[') continue
            when {
                l.startsWith("@@||") || l.startsWith("||") -> rules.add(l)
                l.startsWith("##") -> {
                    val sel = l.substring(2)
                    if (sel.length < 200 && SIMPLE_SEL.matches(sel) && !sel.contains(":-abp") && !sel.contains(":has-text") &&
                        !sel.contains(":contains") && !sel.contains(":xpath") && !sel.contains(":upward") &&
                        !sel.contains(":remove") && !sel.contains(":style")
                    ) generic.append(sel).append("{display:none!important}\n")
                }
                l.contains("##") && !l.contains("#@#") && !l.contains("#?#") && !l.contains("#$#") -> {
                    val doms = l.substringBefore("##")
                    val sel = l.substringAfter("##")
                    if (sel.length > 512 || !SIMPLE_SEL.matches(sel) || sel.contains(":-abp") || sel.contains(":has-text") || sel.contains(":contains") ||
                        sel.contains(":xpath") || sel.contains(":upward") || sel.contains(":remove") || sel.contains(":style")) continue
                    for (d in doms.split(',')) {
                        val dd = d.trim()
                        if (dd.isEmpty() || dd.startsWith("~") || dd.contains('*')) continue
                        site.getOrPut(dd) { StringBuilder() }.append(sel).append("{display:none!important}\n")
                    }
                }
            }
        }
        ads = rules
        genericCss = generic.toString()
        siteCss = site.mapValues { it.value.toString() }
        ruleCount = rules.size + site.size
    }

    internal fun classify(url: Uri, pageHost: String?, prefs: Prefs): Hit? {
        val host = url.host?.lowercase()?.trimEnd('.') ?: return null
        val third = pageHost != null && siteKey(host) != siteKey(pageHost.lowercase().trimEnd('.'))
        return when {
            prefs.useCustom && custom.blocks(host, third) -> Hit.CUSTOM
            prefs.usePrivacy && (third || prefs.firstPartyPrivacy) && privacy.blocks(host, third) -> Hit.TRACKER
            ads.blocks(host, third) -> Hit.AD
            else -> null
        }
    }

    fun cssFor(host: String?): String {
        if (host == null) return ""
        val sb = StringBuilder()
        var h = host.lowercase()
        while (h.contains('.')) {
            siteCss[h]?.let { sb.append(it) }
            h = h.substringAfter('.')
        }
        return sb.toString()
    }

    fun empty(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))

    fun injectJs(css: String, id: String): String =
        "(function(){if(document.getElementById('$id'))return;var s=document.createElement('style');s.id='$id';" +
                "s.textContent=${org.json.JSONObject.quote(css)};(document.head||document.documentElement).appendChild(s);})();"
}
