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
import java.time.LocalDateTime

/** Looks at Prasanna about once an hour, and only speaks up for the morning brief, a review that is due, or a new version. */
class CheckJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(p: JobParameters): Boolean {
        Device.enforce(this) // also closes the sign-in window again after its 15 minutes
        scope.launch {
            runCatching { newVersion(this@CheckJob) }
            val ok = runCatching { run(this@CheckJob) }.isSuccess
            jobFinished(p, !ok)
        }
        return true
    }
    override fun onStopJob(p: JobParameters) = true
    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    companion object {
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
            say(c, 8, "Doomless ${u.name} is ready", u.notes.ifBlank { "Install it from the menu, under This phone." }, null)
        }

        suspend fun run(c: Context, now: LocalDateTime = LocalDateTime.now()) {
            val store = Store(c); val cc = Cc(c); val today = now.toLocalDate()
            val focus = Focus(store)
            Review.due(focus, now)?.let { r ->
                if (store.text("told_review") != r.key) {
                    store.setText("told_review", r.key)
                    say(c, 9, if (r.monthly) "Your monthly review" else "Your weekly review", "Ten minutes, against your goals. The numbers are already filled in.", Screen.Focus)
                }
            }
            if (!cc.signedIn || now.hour !in 7..11 || store.briefedOn == "$today") return
            val b = Briefs.make(cc.desk(), cc.numbers().orEmpty(), store.text("sales_target").toDoubleOrNull(), today)
            store.briefedOn = "$today"
            say(c, 7, "Your morning brief", b.first, Screen.Brief)
        }

        private fun say(c: Context, id: Int, title: String, text: String, screen: Screen?) {
            val nm = c.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("alerts", "Brief and reviews", NotificationManager.IMPORTANCE_DEFAULT))
            val open = PendingIntent.getActivity(c, id, Intent(c, MainActivity::class.java).putExtra("screen", screen?.name), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            nm.notify(id, Notification.Builder(c, "alerts").setSmallIcon(R.drawable.ic_note).setContentTitle(title).setContentText(text).setStyle(Notification.BigTextStyle().bigText(text)).setContentIntent(open).setAutoCancel(true).build())
        }
    }
}
