package com.doomless.launcher

import android.app.KeyguardManager
import android.app.role.RoleManager
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.Manifest
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.UserManager
import android.provider.Settings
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
        Catalog.browsers.forEach { hide(c, it, true) }
        preferOurs(c)
        runCatching { dpm(c).setApplicationRestrictions(admin(c), BROWSER, signInOnly(c)) }
        listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO, Manifest.permission.SEND_SMS, Manifest.permission.READ_CONTACTS).forEach {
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

    /** Chrome may open the sign-in pages, plus the one site being signed in to for the next 15 minutes. */
    private fun signInOnly(c: Context) = Bundle().apply {
        val store = Store(c)
        val now = if (System.currentTimeMillis() < store.signInUntil) store.signInSites else emptySet()
        putString("URLBlocklist", JSONArray(listOf("http://*", "https://*")).toString())
        putString("URLAllowlist", JSONArray(Catalog.signInWindow + now).toString())
        putBoolean("DefaultSearchProviderEnabled", false)
        putBoolean("SearchSuggestEnabled", false)
        putBoolean("NTPContentSuggestionsEnabled", false)
        putInt("IncognitoModeAvailability", 1)
        putInt("TosDialogBehavior", 2)
    }

    /** Opens a page that needs a real browser to sign in, in Chrome's locked sign-in window. */
    fun signInWindow(c: Context, url: Uri) {
        val back = listOf("redirect_uri", "continue", "redirect_url").mapNotNull { k -> runCatching { url.getQueryParameter(k) }.getOrNull() }
            .map { Uri.parse(it) }.filter { it.scheme in listOf("http", "https") && !LinkRules.feed(it) && !LinkRules.refused(it) }
        Store(c).apply {
            signInSites = (back + url).filter { !LinkRules.feed(it) }.map { LinkRules.site(it.host) }.filter { it.isNotEmpty() && !it.startsWith("google.") }.toSet()
            signInUntil = System.currentTimeMillis() + 15 * 60_000L
        }
        enforce(c)
        // Chrome needs a moment to pick up the new rules.
        Handler(Looper.getMainLooper()).postDelayed({
            start(c.applicationContext, Intent(Intent.ACTION_VIEW, url).setPackage(BROWSER).putExtras(Bundle().apply {
                putBinder("android.support.customtabs.extra.SESSION", null)
                putInt("android.support.customtabs.extra.TOOLBAR_COLOR", 0xFF0B0C0E.toInt())
                putInt("androidx.browser.customtabs.extra.SHARE_STATE", 2)
            }))
        }, 1500)
    }

    /** Links from other apps only come to Doomless when it holds Android's browser role, which the owner grants once. */
    fun getsLinks(c: Context) = c.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_BROWSER)
    fun askForLinks(c: Context): Intent = c.getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_BROWSER)

    fun hasScreenLock(c: Context) = c.getSystemService(KeyguardManager::class.java).isDeviceSecure
    fun setScreenLock(c: Context) = start(c, Intent(DevicePolicyManager.ACTION_SET_NEW_PASSWORD)) || start(c, Intent(Settings.ACTION_SECURITY_SETTINGS))

    private fun preferOurs(c: Context) = runCatching {
        val d = dpm(c); val a = admin(c)
        d.clearPackagePersistentPreferredActivities(a, c.packageName)
        d.addPersistentPreferredActivity(a, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_HOME); addCategory(Intent.CATEGORY_DEFAULT) }, ComponentName(c, MainActivity::class.java))
        listOf("http", "https").forEach { scheme ->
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
    /** Every app on the phone that could get a button: no feeds, no browsers, nothing Doomless already shows. */
    fun choices(c: Context): List<AppEntry> {
        val shown = (Catalog.searchable + Catalog.channels).flatMap { it.packages } + Catalog.feeds + Catalog.browsers + BROWSER + c.packageName
        val pm = c.packageManager
        return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .distinctBy { it.first }.filter { it.first !in shown }.sortedBy { it.second.lowercase() }.map { (pkg, name) -> AppEntry(name, Icons.AI, listOf(pkg)) }
    }
    fun pinned(c: Context): List<AppEntry> = Store(c).pinned.let { want -> if (want.isEmpty()) emptyList() else choices(c).let { all -> want.mapNotNull { p -> all.firstOrNull { it.packages.first() == p } } } }

    fun install(c: Context, app: AppEntry) =
        start(c, Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${app.packages.first()}")))

    fun camera(c: Context) = start(c, Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))

    /** Opens one link in the locked in-app page. */
    fun link(c: Context, url: String) = start(c, Intent(c, LinkActivity::class.java).setAction(Intent.ACTION_VIEW).setData(Uri.parse(url)))

    private fun start(c: Context, i: Intent) =
        runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
}
