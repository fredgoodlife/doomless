package com.doomless.launcher

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.Manifest
import android.net.Uri
import android.os.Bundle
import android.os.UserManager
import android.provider.MediaStore
import org.json.JSONArray

class AdminReceiver : DeviceAdminReceiver()

object Device {
    private fun dpm(c: Context) = c.getSystemService(DevicePolicyManager::class.java)
    private fun admin(c: Context) = ComponentName(c, AdminReceiver::class.java)

    fun inControl(c: Context) = dpm(c).isDeviceOwnerApp(c.packageName)

    /** Hides every feed app that is installed and removes the browser. */
    fun enforce(c: Context) {
        if (!inControl(c)) return
        Catalog.feeds.forEach { hide(c, it, true) }
        val chrome = chromeOut(c)
        Catalog.browsers.forEach { hide(c, it, !(chrome && it == BROWSER)) }
        preferOurs(c, links = !chrome)
        // For the minutes Chrome is out, feed websites stay blocked in it.
        runCatching {
            dpm(c).setApplicationRestrictions(admin(c), BROWSER, Bundle().apply {
                putString("URLBlocklist", JSONArray(Catalog.blockedSites).toString())
                putString("URLAllowlist", JSONArray(Catalog.allowedSites).toString())
            })
        }
        listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.CAMERA).forEach {
            runCatching { dpm(c).setPermissionGrantState(admin(c), c.packageName, it, DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED) }
        }
    }

    /** While locked, nothing can be installed or updated, from the Play Store or anywhere else. */
    fun storeLocked(c: Context) = c.getSystemService(UserManager::class.java).hasUserRestriction(UserManager.DISALLOW_INSTALL_APPS)
    fun lockStore(c: Context, locked: Boolean) {
        if (!inControl(c)) return
        if (locked) dpm(c).addUserRestriction(admin(c), UserManager.DISALLOW_INSTALL_APPS)
        else dpm(c).clearUserRestriction(admin(c), UserManager.DISALLOW_INSTALL_APPS)
    }

    /** Some apps only sign in through a real browser, so Chrome can come out for a few minutes. */
    fun chromeOut(c: Context) = System.currentTimeMillis() < Store(c).chromeUntil
    fun lendChrome(c: Context, minutes: Int) { Store(c).chromeUntil = System.currentTimeMillis() + minutes * 60_000L; enforce(c) }

    private fun preferOurs(c: Context, links: Boolean) = runCatching {
        val d = dpm(c); val a = admin(c)
        d.clearPackagePersistentPreferredActivities(a, c.packageName)
        d.addPersistentPreferredActivity(a, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_HOME); addCategory(Intent.CATEGORY_DEFAULT) }, ComponentName(c, MainActivity::class.java))
        if (links) listOf("http", "https").forEach { scheme ->
            d.addPersistentPreferredActivity(a, IntentFilter(Intent.ACTION_VIEW).apply { addCategory(Intent.CATEGORY_DEFAULT); addCategory(Intent.CATEGORY_BROWSABLE); addDataScheme(scheme) }, ComponentName(c, LinkActivity::class.java))
        }
    }

    private const val BROWSER = "com.android.chrome"

    private fun hide(c: Context, pkg: String, hidden: Boolean) {
        runCatching { dpm(c).setApplicationHidden(admin(c), pkg, hidden) }
    }

    /** Test phones only: hands control back without a factory reset. */
    @Suppress("DEPRECATION")
    fun release(c: Context) {
        if (!inControl(c)) return
        Catalog.feeds.forEach { hide(c, it, false) }
        Catalog.browsers.forEach { hide(c, it, false) }
        lockStore(c, false)
        runCatching { dpm(c).clearPackagePersistentPreferredActivities(admin(c), c.packageName) }
        runCatching { dpm(c).setApplicationRestrictions(admin(c), BROWSER, Bundle()) }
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

    /** Opens one link in the locked in-app page. */
    fun link(c: Context, url: String) = start(c, Intent(c, LinkActivity::class.java).setAction(Intent.ACTION_VIEW).setData(Uri.parse(url)))

    private fun start(c: Context, i: Intent) =
        runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
}
