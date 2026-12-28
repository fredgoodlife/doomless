package com.doomless.launcher

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class Update(val code: Long, val name: String, val notes: String, val url: String, val sha256: String)

/**
 * Finds, downloads and installs new versions of Doomless. The download has to match the published fingerprint,
 * and Android itself only accepts an update signed with the same key as the version already on the phone.
 */
object Updater {
    fun current(c: Context) = c.packageManager.getPackageInfo(c.packageName, 0)

    private fun open(url: String): HttpURLConnection {
        require(url.startsWith("https://") || url.startsWith("http://localhost:")) { "Updates only come over https" }
        return (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout = 15_000; readTimeout = 60_000 }
    }

    /** Null when this is the newest version, or nothing has been published yet. */
    suspend fun check(c: Context): Update? = withContext(Dispatchers.IO) {
        val h = open(Store(c).updateUrl)
        try {
            if (h.responseCode == 404) return@withContext null
            check(h.responseCode == 200) { "The update page answered with an error (${h.responseCode})" }
            val o = JSONObject(h.inputStream.use { it.bufferedReader().readText() })
            Update(o.getLong("version"), o.getString("name"), o.optString("notes"), o.getString("url"), o.getString("sha256")).takeIf { it.code > current(c).longVersionCode }
        } finally { h.disconnect() }
    }

    suspend fun install(c: Context, u: Update, progress: (Int) -> Unit) = withContext(Dispatchers.IO) {
        val apk = File(c.cacheDir, "update.apk")
        val h = open(u.url); val digest = MessageDigest.getInstance("SHA-256")
        try {
            check(h.responseCode == 200) { "Couldn't download the update (${h.responseCode})" }
            val size = h.contentLengthLong
            apk.outputStream().use { out ->
                h.inputStream.use { input ->
                    val b = ByteArray(1 shl 16); var done = 0L
                    while (true) { val n = input.read(b); if (n < 0) break; out.write(b, 0, n); digest.update(b, 0, n); done += n; if (size > 0) progress((done * 100 / size).toInt()) }
                }
            }
        } finally { h.disconnect() }
        check(digest.digest().joinToString("") { "%02x".format(it) } == u.sha256.lowercase()) { "The download was damaged. Try again" }

        // A locked app store also blocks our own update, so it opens for this one and locks again afterwards.
        val store = Store(c)
        if (Device.storeLocked(c)) { store.relock = true; Device.lockStore(c, false) }
        try {
            val pi = c.packageManager.packageInstaller
            val id = pi.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(c.packageName); setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            })
            pi.openSession(id).use { s ->
                s.openWrite("doomless", 0, apk.length()).use { out -> apk.inputStream().use { it.copyTo(out) }; s.fsync(out) }
                s.commit(PendingIntent.getBroadcast(c, id, Intent(c, UpdateReceiver::class.java).setAction(DONE), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT).intentSender)
            }
        } catch (e: Exception) { relock(c); throw e } finally { apk.delete() }
    }

    fun relock(c: Context) { if (Store(c).relock) { Device.lockStore(c, true); Store(c).relock = false } }
    const val DONE = "com.doomless.launcher.UPDATE"
}

class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == Intent.ACTION_MY_PACKAGE_REPLACED) return Updater.relock(c)
        if (i.action != Updater.DONE) return
        when (i.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)) {
            // Only on a phone Doomless doesn't control: Android asks first.
            PackageInstaller.STATUS_PENDING_USER_ACTION -> @Suppress("DEPRECATION") i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)?.let { runCatching { c.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
            PackageInstaller.STATUS_SUCCESS -> Updater.relock(c)
            else -> { Updater.relock(c); Store(c).updateProblem = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Android refused the update" }
        }
    }
}
