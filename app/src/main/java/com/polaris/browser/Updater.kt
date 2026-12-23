package com.polaris.browser

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.graphics.Typeface
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread
import org.json.JSONArray
import org.json.JSONObject

/**
 * Self-update from GitHub Releases: the latest release's tag is the version (v2.2 → 2.2),
 * its .apk asset is downloaded and handed to the system installer. The APK must be signed
 * with the same key, otherwise Android refuses to install it over the current app.
 */
object Updater {
    const val REPO = "Vikmat01/PolarisBrowser"
    private const val API = "https://api.github.com/repos/$REPO/releases"
    const val RELEASES_PAGE = "https://github.com/$REPO/releases"
    private const val ACTION_DONE = "com.polaris.browser.INSTALL_DONE"

    data class Release(val version: String, val notes: String, val apkUrl: String, val size: Long, val page: String)

    fun current(ctx: Context): String = try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "0"
    } catch (_: Exception) { "0" }

    fun stableOnly(ctx: Context) = Prefs(ctx).sp.getBoolean("stableOnly", true)

    private fun release(o: JSONObject, stable: Boolean): Release? {
        val tag = o.optString("tag_name")
        UpdateVersion.candidate(tag, o.optBoolean("draft", true),
            o.optBoolean("prerelease", true), stable) ?: return null
        val version = tag.removePrefix("v")
        val name = "PolarisBrowser-$version.apk"
        val expected = "https://github.com/$REPO/releases/download/$tag/$name"
        val assets = o.optJSONArray("assets") ?: return null
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            if (asset.optString("name") == name && asset.optString("browser_download_url") == expected)
                return Release(version, o.optString("body"), expected, asset.optLong("size"),
                    o.optString("html_url", RELEASES_PAGE))
        }
        return null
    }

    private fun fetchLatest(stable: Boolean): Release? = runCatching {
        val endpoint = if (stable) "$API/latest" else "$API?per_page=100"
        val c = URL(endpoint).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 10000
            c.readTimeout = 15000
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.setRequestProperty("User-Agent", "PolarisBrowser")
            if (c.responseCode != 200) return null
            val body = c.inputStream.bufferedReader().use { it.readText() }
            if (stable) release(JSONObject(body), true)
            else {
                val list = JSONArray(body)
                (0 until list.length()).mapNotNull { i ->
                    list.optJSONObject(i)?.let { release(it, false) }
                }.maxByOrNull { requireNotNull(UpdateVersion.parse(it.version)) }
            }
        } finally { c.disconnect() }
    }.getOrNull()

    private fun eligible(ctx: Context, version: String) =
        UpdateVersion.newer(version, current(ctx), stableOnly(ctx))

    /** Background check on launch, at most every 12 hours; shows the sheet only when there is something new. */
    fun autoCheck(act: MainActivity) {
        val p = act.prefs
        if (!p.sp.getBoolean("autoUpdate", true)) return
        val last = p.sp.getLong("updateChecked", 0)
        if (System.currentTimeMillis() - last < 12 * 3600_000L) return
        val stable = stableOnly(act)
        thread {
            val r = fetchLatest(stable)
            act.main.post {
                if (act.isDestroyed || act.isFinishing || stableOnly(act) != stable ||
                    !p.sp.getBoolean("autoUpdate", true)) return@post
                p.sp.edit { putLong("updateChecked", System.currentTimeMillis()) }
                if (r != null && eligible(act, r.version) && p.sp.getString("skipVersion", "") != r.version && !act.isFinishing)
                    offer(act, r)
            }
        }
    }

    /** Manual check from Settings: always reports the result. */
    fun manualCheck(act: Activity) {
        toast(act, tr(R.string.ui_checking_for_updates))
        val stable = stableOnly(act)
        thread {
            val r = fetchLatest(stable)
            act.runOnUiThread {
                if (act.isDestroyed || act.isFinishing || stableOnly(act) != stable) return@runOnUiThread
                when {
                    r == null -> toast(act, tr(R.string.ui_could_not_reach_github))
                    eligible(act, r.version) -> offer(act, r)
                    else -> toast(act, tr(R.string.ui_no_updates_for_this_channel))
                }
            }
        }
    }

    fun offer(act: Activity, r: Release) {
        val p = Palette.cur
        val test = UpdateVersion.parse(r.version)?.preview != null
        val s = GlassSheet(act)
        val body = vbox(act)
        val title = if (test) tr(R.string.ui_test_version, r.version) else tr(R.string.ui_version_available, r.version)
        body.addView(label(act, title, 19f, p.text, true).apply {
            maxLines = Int.MAX_VALUE
            ellipsize = null
            setPadding(act.dp(8), act.dp(2), act.dp(8), act.dp(12))
        })
        val sizeTxt = if (r.size > 0) android.text.format.Formatter.formatShortFileSize(act, r.size) else ""
        body.addView(label(act, tr(R.string.ui_installed_491, current(act)) + if (sizeTxt.isNotEmpty()) " · $sizeTxt" else "", 13.5f, p.dim)
            .apply { setPadding(act.dp(8), 0, act.dp(8), act.dp(8)) })
        if (r.notes.isNotBlank()) {
            val notes = label(act, r.notes.replace(Regex("[#*`>]+ ?"), "").trim(), 14.5f, p.text).apply {
                maxLines = Int.MAX_VALUE
                ellipsize = null
                setPadding(act.dp(8), act.dp(4), act.dp(8), act.dp(12))
            }
            body.addView(notes, lp(MATCH, WRAP))
        }
        // Only the scrollable body can shrink. Measure the footer at its natural
        // height even when the progress bar appears or the display rotates.
        s.content.addView(ScrollView(act).apply {
            addView(body)
            isVerticalScrollBarEnabled = true
        }, lp(MATCH, WRAP, 1f))
        val bar = ProgressBar(act, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; visibility = android.view.View.GONE
            progressTintList = android.content.res.ColorStateList.valueOf(p.accent)
        }
        s.content.addView(bar, lp(MATCH, act.dp(6)).apply { setMargins(act.dp(8), 0, act.dp(8), act.dp(10)) })
        val row = hbox(act)
        fun btn(text: String, primary: Boolean, on: (TextView) -> Unit) = TextView(act).apply {
            this.text = text; gravity = Gravity.CENTER
            minimumHeight = act.dp(48)
            setPadding(act.dp(4), act.dp(6), act.dp(4), act.dp(6))
            setAutoSizeTextTypeUniformWithConfiguration(11, 15, 1, TypedValue.COMPLEX_UNIT_SP)
            maxLines = 2
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(if (primary) p.onAccent else p.text)
            background = ripple(act, rounded(act, if (primary) p.accent else p.field, 22f), 22f)
            setOnClickListener { on(this) }
            pressable(0.95f)
        }
        row.addView(btn(tr(R.string.ui_later), false) {
            act.getSharedPreferences("polaris", 0).edit { putString("skipVersion", r.version) }; s.dismiss()
        }, lp(0, WRAP, 1f).apply { marginEnd = act.dp(8) })
        row.addView(btn(tr(R.string.ui_update_242), true) { b ->
            if (!eligible(act, r.version)) { s.dismiss(); return@btn }
            if (!act.packageManager.canRequestPackageInstalls()) {
                toast(act, tr(R.string.ui_allow_polaris_to_install_apps_then_tap))
                act.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${act.packageName}".toUri()))
                return@btn
            }
            b.isEnabled = false; b.text = tr(R.string.ui_downloading_494); bar.visibility = android.view.View.VISIBLE
            download(act, r, { pct -> bar.progress = pct; b.text = tr(R.string.download_percent, pct) }) { file ->
                if (!s.isShowing || act.isDestroyed || act.isFinishing || !eligible(act, r.version)) {
                    file?.delete()
                    return@download
                }
                if (file == null) { b.isEnabled = true; b.text = tr(R.string.ui_retry); toast(act, tr(R.string.ui_could_not_download_or_verify_update)); return@download }
                b.text = tr(R.string.ui_installing)
                try { install(act, file) } finally { file.delete() }
                s.dismiss()
            }
        }, lp(0, WRAP, 1f))
        s.content.addView(row, lp(MATCH, WRAP))
        s.show()
    }

    private fun download(act: Activity, r: Release, progress: (Int) -> Unit, done: (File?) -> Unit) {
        thread {
            val out = try { File.createTempFile("update-", ".apk", act.cacheDir) }
            catch (_: Exception) { act.runOnUiThread { done(null) }; return@thread }
            val ok = try {
                val c = URL(r.apkUrl).openConnection() as HttpURLConnection
                c.instanceFollowRedirects = true
                c.connectTimeout = 15000; c.readTimeout = 30000
                c.setRequestProperty("User-Agent", "PolarisBrowser")
                val total = c.contentLengthLong.takeIf { it > 0 } ?: r.size
                c.inputStream.use { inp ->
                    out.outputStream().use { o ->
                        val buf = ByteArray(64 * 1024); var n: Int; var got = 0L; var last = -1
                        while (inp.read(buf).also { n = it } > 0) {
                            o.write(buf, 0, n); got += n
                            if (total > 0) { val pct = (got * 100 / total).toInt(); if (pct != last) { last = pct; act.runOnUiThread { progress(pct) } } }
                        }
                    }
                }
                validApk(act, out, r.version)
            } catch (_: Exception) { false }
            if (!ok) out.delete()
            act.runOnUiThread { done(if (ok) out else null) }
        }
    }

    private fun validApk(ctx: Context, file: File, expected: String): Boolean {
        val pm = ctx.packageManager
        val flags = android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES
        val installed = pm.getPackageInfo(ctx.packageName, flags)
        val apk = pm.getPackageArchiveInfo(file.absolutePath, flags) ?: return false
        return eligible(ctx, expected) &&
            SecurityPolicy.validUpdate(apk.packageName, ctx.packageName, apk.versionName, expected,
                apk.longVersionCode, installed.longVersionCode,
                apk.signingInfo?.apkContentsSigners?.toSet() ?: return false,
                installed.signingInfo?.apkContentsSigners?.toSet() ?: return false)
    }

    private fun install(act: Activity, apk: File) {
        try {
            val pi = act.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(act.packageName)
                if (android.os.Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            val id = pi.createSession(params)
            pi.openSession(id).use { session ->
                session.openWrite("polaris.apk", 0, apk.length()).use { o -> apk.inputStream().use { it.copyTo(o) }; session.fsync(o) }
                val app = act.applicationContext
                ContextCompat.registerReceiver(app, object : BroadcastReceiver() {
                    override fun onReceive(c: Context, i: Intent) {
                        when (i.getIntExtra(PackageInstaller.EXTRA_STATUS, -999)) {
                            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                                @Suppress("DEPRECATION") val confirm = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                                confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                try { c.startActivity(confirm) } catch (_: Exception) {}
                            }
                            PackageInstaller.STATUS_SUCCESS -> { try { app.unregisterReceiver(this) } catch (_: Exception) {} }
                            else -> {
                                try { app.unregisterReceiver(this) } catch (_: Exception) {}
                                toast(c, tr(R.string.ui_installation_failed) + (i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: tr(R.string.ui_error)))
                            }
                        }
                    }
                }, IntentFilter(ACTION_DONE), ContextCompat.RECEIVER_NOT_EXPORTED)
                val pending = PendingIntent.getBroadcast(app, id, Intent(ACTION_DONE).setPackage(act.packageName),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
                session.commit(pending.intentSender)
            }
        } catch (e: Exception) {
            toast(act, tr(R.string.ui_installation_failed_500, e.message))
        }
    }
}
