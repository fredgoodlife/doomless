package com.doomless.launcher

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore

class AdminReceiver : DeviceAdminReceiver()

object Device {
    private fun dpm(c: Context) = c.getSystemService(DevicePolicyManager::class.java)
    private fun admin(c: Context) = ComponentName(c, AdminReceiver::class.java)

    fun inControl(c: Context) = dpm(c).isDeviceOwnerApp(c.packageName)

    /** Hides every feed app that is installed. */
    fun enforce(c: Context) {
        if (!inControl(c)) return
        Catalog.feeds.forEach { hide(c, it, true) }
    }

    private fun hide(c: Context, pkg: String, hidden: Boolean) {
        runCatching { dpm(c).setApplicationHidden(admin(c), pkg, hidden) }
    }

    /** Test phones only: hands control back without a factory reset. */
    @Suppress("DEPRECATION")
    fun release(c: Context) {
        if (!inControl(c)) return
        Catalog.feeds.forEach { hide(c, it, false) }
        dpm(c).clearDeviceOwnerApp(c.packageName)
    }

    fun installed(c: Context, app: AppEntry): String? =
        app.packages.firstOrNull { c.packageManager.getLaunchIntentForPackage(it) != null }

    fun open(c: Context, app: AppEntry): Boolean {
        val pkg = installed(c, app) ?: return false
        return start(c, c.packageManager.getLaunchIntentForPackage(pkg)!!)
    }

    /** Set-up only. Phones we ship will arrive with the apps already on them. */
    fun install(c: Context, app: AppEntry) =
        start(c, Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${app.packages.first()}")))

    fun camera(c: Context) = start(c, Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))

    private fun start(c: Context, i: Intent) =
        runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
}
