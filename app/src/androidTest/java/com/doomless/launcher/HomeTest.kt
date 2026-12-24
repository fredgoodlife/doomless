package com.doomless.launcher

import android.content.Context
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.Assert.*
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File

/** Uses the app the way a person would and keeps a picture of every screen. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class HomeTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val c: Context = ins.targetContext
    private val d = UiDevice.getInstance(ins)

    private fun text(t: String): UiObject2 = d.wait(Until.findObject(By.text(t)), 20000) ?: run { shot("fail"); throw AssertionError("Not on screen: $t") }
    private fun desc(t: String): UiObject2 = d.wait(Until.findObject(By.desc(t)), 20000) ?: run { shot("fail"); throw AssertionError("Not on screen: $t") }
    private fun shot(name: String) { Thread.sleep(700); d.takeScreenshot(File(c.getExternalFilesDir("shots"), "$name.png")) }
    private fun type(field: String, words: String) {
        desc(field).click(); Thread.sleep(1500)
        d.executeShellCommand("input text ${words.replace(" ", "%s")}"); Thread.sleep(1000)
    }
    private fun closeKeyboard() {
        Thread.sleep(500)
        if (d.executeShellCommand("dumpsys input_method").contains("mInputShown=true")) d.pressBack()
    }
    private fun launch() {
        c.startActivity(c.packageManager.getLaunchIntentForPackage(c.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK))
        text("Widgets")
    }

    /** A slow build server can freeze Android's own system screens; wait those out. */
    private fun dismissSystemFreezes() = repeat(10) {
        val wait = d.wait(Until.findObject(By.res("android:id/aerr_wait")), 1500) ?: return
        wait.click(); Thread.sleep(8000)
    }

    @Before fun start() {
        dismissSystemFreezes()
        launch()
        dismissSystemFreezes()
    }

    @Test fun t1_widgets() { text("Results today"); text("Sample numbers"); shot("1-widgets") }

    @Test fun t2_goalsAreKept() {
        text("Goals").click(); text("Vision"); shot("2-goals-empty")
        type("Vision", "Test vision"); shot("2-goals-typing")
        closeKeyboard()
        type("Goal 1", "Test goal")
        closeKeyboard()
        launch(); text("Goals").click()
        text("Test vision"); text("Test goal"); text("3 daily non-negotiables")
        shot("2-goals-filled")
    }

    @Test fun t3_business() {
        text("Business").click(); text("Running the business"); text("Email"); text("WhatsApp"); shot("3-business")
        text("AIs").click(); text("Claude"); text("ChatGPT"); shot("3-business-ais")
        text("Slack").click(); text("Slack isn't on this phone yet"); shot("3-missing")
    }

    @Test fun t4_adsTinder() {
        text("Content").click(); text("Camera"); shot("4-content")
        text("Ads Tinder").click(); text("Women").click(); text("35–54").click(); shot("4-ads-audience")
        text("Start swiping").click(); text("1 of 6"); shot("4-ads-card")
        val y = d.displayHeight / 2; val w = d.displayWidth
        d.swipe(w / 4, y, w - 40, y, 25)
        text("2 of 6"); text("Saved 1")
        d.swipe(w * 3 / 4, y, 40, y, 25)
        text("3 of 6"); text("Saved 1")
        text("Saved 1").click(); shot("4-ads-saved")
    }

    @Test fun t5_videoDrafts() {
        text("Content").click(); text("AI Video Editor").click()
        type("Describe the edit", "15 seconds, fast cuts")
        closeKeyboard(); text("Save draft").click()
        text("UGC · 0 clips"); text("15 seconds, fast cuts"); shot("5-video")
    }

    @Test fun t6_search() {
        desc("Search").click(); text("Phone"); text("Settings"); shot("6-search")
    }

    @Test fun t7_camera() {
        text("Content").click(); text("Camera").click()
        assertTrue("Camera opened", d.wait(Until.gone(By.pkg(c.packageName)), 20000)); d.pressHome()
    }

    /** Only when the build script has given Doomless control of the virtual phone. */
    @Test fun t8_feedsHidden() {
        assertTrue("Doomless controls the phone", Device.inControl(c))
        Thread.sleep(1500)
        assertNull("YouTube is hidden", c.packageManager.getLaunchIntentForPackage("com.google.android.youtube"))
        assertNotNull("Settings still opens", c.packageManager.getLaunchIntentForPackage("com.android.settings"))
    }
}
