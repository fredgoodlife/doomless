package com.doomless.launcher

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime

/** Looks at Growth HQ about once an hour, and only speaks up when a client gets worse or the morning brief is ready. */
class CheckJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(p: JobParameters): Boolean {
        Device.enforce(this) // also closes the sign-in window again after its 15 minutes
        scope.launch {
            runCatching { newVersion(this@CheckJob) }
            val ok = runCatching { if (Hq(this@CheckJob).signedIn) run(this@CheckJob) }.isSuccess
            jobFinished(p, !ok)
        }
        return true
    }
    override fun onStopJob(p: JobParameters) = true
    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    companion object {
        private val rank = mapOf("green" to 0, "amber" to 1, "red" to 2)

        fun schedule(c: Context) {
            val js = c.getSystemService(JobScheduler::class.java)
            if (js.getPendingJob(1) != null) return
            runCatching { js.schedule(JobInfo.Builder(1, ComponentName(c, CheckJob::class.java)).setPeriodic(60 * 60_000L).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build()) }
        }

        /** Mentions each new version once. */
        private suspend fun newVersion(c: Context) {
            Updater.relock(c)
            val u = Updater.check(c) ?: return
            if (Store(c).updateTold == u.code) return
            Store(c).updateTold = u.code
            say(c, 8, "Doomless ${u.name} is ready", u.notes.ifBlank { "Install it from the search button, under This phone." }, false)
        }

        suspend fun run(c: Context, now: LocalTime = LocalTime.now()) {
            val store = Store(c); val hq = Hq(c)
            val results = hq.results()
            val before = JSONObject(store.lights)
            results.filter { !it.salesMissing }.forEach { r ->
                val was = rank[before.optString(r.id)]; val isNow = rank[r.light]
                if (was != null && isNow != null && isNow > was) say(c, r.id.hashCode(), "${r.name}: ${lightWord(r.light).lowercase()}", r.reasons.firstOrNull() ?: "", false)
            }
            store.lights = JSONObject().apply { results.forEach { put(it.id, it.light) } }.toString()
            val today = LocalDate.now().toString()
            if (now.hour in 7..11 && store.briefedOn != today) {
                store.briefedOn = today
                say(c, 7, "Your morning brief", Briefs.make(results, runCatching { hq.approvals().size }.getOrDefault(0)).first, true)
            }
        }

        private fun say(c: Context, id: Int, title: String, text: String, brief: Boolean) {
            val nm = c.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("alerts", "Results", NotificationManager.IMPORTANCE_DEFAULT))
            val open = PendingIntent.getActivity(c, id, Intent(c, MainActivity::class.java).putExtra("brief", brief), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            nm.notify(id, Notification.Builder(c, "alerts").setSmallIcon(R.drawable.ic_note).setContentTitle(title).setContentText(text).setStyle(Notification.BigTextStyle().bigText(text)).setContentIntent(open).setAutoCancel(true).build())
        }
    }
}
