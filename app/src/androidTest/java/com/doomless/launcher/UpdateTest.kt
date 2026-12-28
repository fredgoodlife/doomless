package com.doomless.launcher

import android.content.Context
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Updates the app from inside the app, with the app store locked. Being cut off halfway is the point. */
@RunWith(AndroidJUnit4::class)
class UpdateTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val c: Context = ins.targetContext
    private val d = UiDevice.getInstance(ins)
    private fun tap(by: androidx.test.uiautomator.BySelector) {
        val until = System.currentTimeMillis() + 25000
        while (System.currentTimeMillis() < until) { ins.uiAutomation.clearCache(); d.findObject(by)?.let { it.click(); return }; Thread.sleep(400) }
        fail("Not on screen: $by")
    }
    @Test fun updatesItself() {
        Store(c).updateUrl = "http://localhost:8787/latest.json"
        Device.lockStore(c, true)
        c.startActivity(c.packageManager.getLaunchIntentForPackage(c.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK))
        tap(By.desc("Search")); Thread.sleep(1500)
        repeat(5) { d.swipe(d.displayWidth / 2, d.displayHeight * 7 / 10, d.displayWidth / 2, d.displayHeight * 3 / 10, 20); Thread.sleep(700) }
        tap(By.text("Check")); Thread.sleep(3000)
        d.takeScreenshot(File(c.getExternalFilesDir("shots"), "9-update.png"))
        tap(By.text("Update")); Thread.sleep(60000)
        fail("Still the old version: ${Store(c).updateProblem}")
    }
}
