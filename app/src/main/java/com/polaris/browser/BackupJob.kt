package com.polaris.browser

import android.app.job.*
import androidx.core.content.edit
import android.content.ComponentName
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import android.util.Base64
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.concurrent.thread

internal object DailyBackup {
    private const val JOB = 23301
    private const val ALIAS = "polaris.daily.v1"
    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private fun file(c: Context) = File(c.noBackupFilesDir, "daily.polaris")
    private fun prefs(c: Context) = c.getSharedPreferences(ALIAS, Context.MODE_PRIVATE)
    fun enabled(c: Context) = prefs(c).contains("wrapped")
    fun last(c: Context) = file(c).lastModified()
    fun failed(c: Context) = prefs(c).getBoolean("failed", false)
    @Synchronized fun read(c: Context) = file(c).inputStream().use(BackupFormat::read)

    @Synchronized private fun write(c: Context, bytes: ByteArray) {
        val dest = file(c)
        val staged = File(c.noBackupFilesDir, "daily.polaris.new")
        try {
            staged.outputStream().use { out ->
                out.write(bytes)
                out.fd.sync()
            }
            check(staged.inputStream().use { BackupFormat.matches(it, bytes) })
            Files.move(staged.toPath(), dest.toPath(), StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING)
        } finally {
            staged.delete()
        }
    }

    @Synchronized fun enable(c: Context, material: ByteArray, first: ByteArray) {
        check(!enabled(c))
        val key = KeyGenerator.getInstance("AES", "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes("GCM").setEncryptionPaddings("NoPadding").setKeySize(256).build())
        }.generateKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val wrapped = Base64.encodeToString(cipher.iv + cipher.doFinal(material), Base64.NO_WRAP)
        val job = JobInfo.Builder(JOB, ComponentName(c, BackupJob::class.java))
            .setPeriodic(86400000L).setPersisted(true).setRequiresStorageNotLow(true).build()
        try {
            check(prefs(c).edit().putString("wrapped", wrapped).putBoolean("failed", false).commit())
            check(c.getSystemService(JobScheduler::class.java).schedule(job) == JobScheduler.RESULT_SUCCESS)
            write(c, first)
        } catch (e: Exception) {
            disable(c)
            throw e
        }
    }

    @Synchronized fun disable(c: Context) {
        c.getSystemService(JobScheduler::class.java).cancel(JOB)
        check(prefs(c).edit().clear().commit())
        store().deleteEntry(ALIAS)
    }

    fun run(c: Context) {
        val token = prefs(c).getString("wrapped", null) ?: return
        val success = runCatching {
            val wrapped = Base64.decode(token, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, store().getKey(ALIAS, null) as SecretKey, GCMParameterSpec(128, wrapped, 0, 12))
            val material = cipher.doFinal(wrapped, 12, wrapped.size - 12)
            val bytes = try { BackupFormat.seal(BrowserBackup.snapshot(c), material) }
                finally { material.fill(0) }
            synchronized(this) {
                if (!Thread.currentThread().isInterrupted && prefs(c).getString("wrapped", null) == token) write(c, bytes)
            }
        }.isSuccess
        if (prefs(c).getString("wrapped", null) == token) prefs(c).edit { putBoolean("failed", !success) }
    }
}

class BackupJob : JobService() {
    private var worker: Thread? = null
    override fun onStartJob(params: JobParameters): Boolean {
        worker = thread {
            DailyBackup.run(applicationContext)
            if (!Thread.currentThread().isInterrupted) jobFinished(params, false)
        }
        return true
    }
    override fun onStopJob(params: JobParameters): Boolean {
        worker?.interrupt()
        return true
    }
}
