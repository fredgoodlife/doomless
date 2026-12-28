package com.doomless.launcher

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.provider.CalendarContract
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import java.net.URL
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Uses the app the way a person would and keeps a picture of every screen. */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class HomeTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val c: Context = ins.targetContext
    private val d = UiDevice.getInstance(ins)

    /** Looks again with a fresh copy of the screen each time: on a slow server Android can hand out an old one. */
    private fun find(by: BySelector): UiObject2? {
        val until = System.currentTimeMillis() + 20000
        while (System.currentTimeMillis() < until) { ins.uiAutomation.clearCache(); d.findObject(by)?.let { return it }; Thread.sleep(400) }
        return null
    }
    private fun text(t: String) = find(By.text(t)) ?: miss(t)
    private fun part(t: String) = find(By.textContains(t)) ?: miss(t)
    private fun desc(t: String) = find(By.desc(t)) ?: miss(t)
    private fun miss(t: String): Nothing { shot("fail-${t.filter { it.isLetterOrDigit() }.take(20)}"); throw AssertionError("Not on screen: $t") }
    private fun gone(t: String) = assertTrue("Still on screen: $t", d.wait(Until.gone(By.text(t)), 10000))
    private fun shot(name: String) { Thread.sleep(900); d.takeScreenshot(File(c.getExternalFilesDir("shots"), "$name.png")) }
    private fun type(field: String, words: String) {
        desc(field).click()
        repeat(20) { if (!d.executeShellCommand("dumpsys input_method").contains("mInputShown=true")) Thread.sleep(500) }
        Thread.sleep(1500)
        d.executeShellCommand("input text ${words.replace(" ", "%s")}"); Thread.sleep(1500L + words.length * 150)
    }
    private fun closeKeyboard() {
        Thread.sleep(500)
        if (d.executeShellCommand("dumpsys input_method").contains("mInputShown=true")) d.pressBack()
        Thread.sleep(700)
    }
    private fun down() { d.swipe(d.displayWidth / 2, d.displayHeight * 7 / 10, d.displayWidth / 2, d.displayHeight * 3 / 10, 20); Thread.sleep(800) }
    private fun launch() {
        c.startActivity(c.packageManager.getLaunchIntentForPackage(c.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK))
        text("Dashboard")
    }
    private fun seen() = d.executeShellCommand("true").let { JSONArray(URL("http://localhost:8787/seen").readText()).toString() }
    private fun signIn() { if (!Hq(c).signedIn) assertNull(runBlocking { Hq(c).signIn("http://localhost:8787", "check") }) }

    /** A slow build server can freeze Android's own system screens; wait those out. */
    private fun dismissSystemFreezes() = repeat(10) {
        val wait = d.wait(Until.findObject(By.res("android:id/aerr_wait")), 1500) ?: return
        wait.click(); Thread.sleep(8000)
    }
    @Before fun start() { dismissSystemFreezes(); launch(); dismissSystemFreezes() }

    @Test fun a1_calendarWeeks() {
        text("Connect Growth HQ")
        val f = DateTimeFormatter.ofPattern("EEEE d MMMM")
        val later = LocalDate.now().plusDays(7)
        desc("Next week").click(); desc(later.format(f)).click()
        text("Nothing on ${later.format(f)}"); shot("1-calendar-next-week")
        text("Today").click(); text("Nothing left today")
    }
    @Test fun a2_calendarEvent() {
        val n = c.contentResolver.query(CalendarContract.Events.CONTENT_URI, arrayOf("_id"), "title='Lunch'", null, null)?.use { it.count } ?: 0
        assumeTrue("the build server could add a calendar entry", n > 0)
        val day = LocalDate.now(ZoneOffset.UTC).plusDays(3)
        if (day > LocalDate.now().plusDays((7 - LocalDate.now().dayOfWeek.value).toLong())) desc("Next week").click()
        desc(day.format(DateTimeFormatter.ofPattern("EEEE d MMMM"))).click(); text("Lunch"); shot("1-calendar-event")
    }
    @Test fun b1_goalsAndBoardFromWords() {
        text("Goals").click(); text("Vision"); shot("2-goals-empty")
        text("Create one for me").click(); part("Write your vision")
        val vision = "A calm business that runs without me"
        desc("Vision").click(); repeat(20) { if (!d.executeShellCommand("dumpsys input_method").contains("mInputShown=true")) Thread.sleep(500) }
        val log = StringBuilder()
        var typed = ""
        vision.split(" ").forEach { w ->
            val next = if (typed.isEmpty()) w else " $w"
            d.executeShellCommand("input text ${next.replace(" ", "%s")}"); typed += next
            var waited = 0
            while (Store(c).text("vision") != typed && waited < 20) { Thread.sleep(500); waited++ }
            ins.uiAutomation.clearCache()
            log.append("[$typed] stored=[${Store(c).text("vision")}] waited=${waited * 500}ms focused=${d.findObject(By.focused(true).pkg(c.packageName)) != null} keyboard=${d.executeShellCommand("dumpsys input_method").contains("mInputShown=true")}\n")
        }
        shot("2-goals-typing")
        assertEquals("Every letter arrives\n$log", vision, Store(c).text("vision")); closeKeyboard()
        // The same words in one burst, far faster than anyone types: written down, not judged.
        type("Mission", vision); File(c.getExternalFilesDir("shots"), "typing.txt").writeText("$log\nburst=[${Store(c).text("mission")}]"); closeKeyboard()
        type("Goal 1", "Ten clients we love"); closeKeyboard()
        launch(); text("Goals").click()
        text("A calm business that runs without me")
        text("Create one for me").click(); part("Made from your words"); desc("Vision board picture"); shot("2-goals-board")
        desc("Vision board picture").click(); text("Remove").click(); text("Tap to remove").click()
        text("Vision"); assertTrue(Board.pictures(c).isEmpty())
    }
    @Test fun c1_business() {
        text("Business").click()
        listOf("Inbox", "Claude", "ChatGPT", "Gemini", "Ads Tinder", "Video Editor", "Approvals", "Voice brief", "Morning brief", "Phone", "Camera", "Scan QR").forEach { text(it) }
        listOf("Email", "Slack", "WhatsApp").forEach { assertFalse("$it has no icon of its own", d.hasObject(By.text(it))) }
        shot("3-business")
        text("Inbox").click(); desc("Channels").click(); text("WhatsApp"); shot("4-channels")
        text("Slack"); d.findObjects(By.text("Set up")).first().click(); part("on this phone yet")
    }
    @Test fun c2_inbox() {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(Inbox.CHECK_CHANNEL, "Check", NotificationManager.IMPORTANCE_LOW))
        var answered: String? = null
        c.registerReceiver(object : BroadcastReceiver() { override fun onReceive(x: Context, i: Intent) { answered = RemoteInput.getResultsFromIntent(i)?.getCharSequence("r")?.toString() } }, IntentFilter("check.reply"), Context.RECEIVER_NOT_EXPORTED)
        val reply = PendingIntent.getBroadcast(c, 1, Intent("check.reply").setPackage(c.packageName), PendingIntent.FLAG_MUTABLE)
        val me = Person.Builder().setName("Me").build()
        val at = System.currentTimeMillis() - 60_000
        fun post(id: Int, group: String?, vararg said: Pair<String, String>) = nm.notify(id, Notification.Builder(c, Inbox.CHECK_CHANNEL).setSmallIcon(R.drawable.ic_note)
            .setStyle(Notification.MessagingStyle(me).also { st -> if (group != null) st.setConversationTitle(group).setGroupConversation(true)
                said.forEachIndexed { i, (who, words) -> st.addMessage(words, at + id * 1000 + i, Person.Builder().setName(who).build()) } })
            .setContentTitle(group ?: said.last().first).setContentText(said.last().second)
            .addAction(Notification.Action.Builder(null, "Reply", reply).addRemoteInput(RemoteInput.Builder("r").build()).build()).build())
        fun mine() = nm.activeNotifications.filter { it.tag == "inbox" }
        post(1, null, "Priya" to "Can you check this before noon? http://localhost:8787/page/first")
        post(2, null, "Tom" to "The new cut is ready"); Thread.sleep(1500)
        post(2, null, "Tom" to "The new cut is ready", "Tom" to "Want to see it?")
        post(3, "Launch team", "Ana" to "Landing page is live", "Bruno" to "Checking it now"); Thread.sleep(3000)
        assertTrue("The app's own notifications are gone", nm.activeNotifications.none { it.notification.channelId == Inbox.CHECK_CHANNEL })
        assertEquals("One Doomless notification per conversation", 3, mine().size)
        text("Business").click(); text("3 new"); shot("3-business-messages")
        text("Inbox").click(); text("Priya"); part("Bruno: Checking"); shot("4-inbox")
        text("Tom").click(); text("The new cut is ready"); text("Want to see it?")
        type("Reply", "Great thanks"); closeKeyboard(); desc("Send").click(); text("Great thanks"); shot("4-inbox-chat")
        assertEquals("Great thanks", answered); assertEquals(2, mine().size)
        // The app repeats everything, our own answer included: nothing may show twice.
        post(2, null, "Tom" to "The new cut is ready", "Tom" to "Want to see it?"); Thread.sleep(1500)
        assertEquals(3, Inbox.chats.value.first { it.name == "Tom" }.messages.size)
        desc("Back").click()
        // Answering from the notification, without opening Doomless.
        answered = null
        val note = mine().first { it.notification.extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE).toString().startsWith("Launch team") }.notification
        val data = Intent(); RemoteInput.addResultsToIntent(note.actions[0].remoteInputs, data, android.os.Bundle().apply { putCharSequence("words", "Nice work both") })
        note.actions[0].actionIntent.send(c, 0, data); Thread.sleep(2500)
        assertEquals("Nice work both", answered); part("You: Nice work both"); assertEquals(1, mine().size)
        text("Priya").click(); text("Open localhost").click()
        text("First page"); text("Same site").click(); text("Second page")
        text("Somewhere else").click(); text("This link only opens localhost."); text("Second page"); shot("5-link")
        desc("Back").click(); desc("Back").click()
        type("Search messages", "landing"); closeKeyboard(); text("Launch team"); assertFalse(d.hasObject(By.text("Tom")))
        desc("New message").click(); text("Text").click(); type("To", "0612345678"); closeKeyboard(); type("Message", "Hi"); closeKeyboard(); shot("4-new-message")
        nm.cancelAll()
    }
    @Test fun d1_signInAndResults() {
        Store(c).hqUrl = "http://localhost:8787"
        text("Connect Growth HQ").click(); desc("Growth HQ address")
        type("Password", "wrong"); closeKeyboard(); shot("1-sign-in"); d.findObjects(By.text("Sign in")).last().click(); text("Wrong password")
        type("Password", "check"); closeKeyboard(); d.findObjects(By.text("Sign in")).last().click()
        text("Nu Mind Wellness"); shot("1-dashboard")
        down(); down(); part("Store sales aren't reaching"); text("Hunter & Gather"); part("£26.82"); text("Watch"); shot("1-dashboard-results")
        assertFalse("Only the two clients", d.hasObject(By.text("Swanwick Sleep")))
    }
    @Test fun e1_adsTinder() {
        signIn(); launch(); text("Business").click(); text("Ads Tinder").click()
        text("Willow & Wick"); text("1 of 3"); shot("6-ads")
        val y = d.displayHeight / 2; val w = d.displayWidth
        d.swipe(w / 4, y, w - 40, y, 25); part("2 strategists are briefing"); assertTrue(seen().contains("\"like\""))
        d.swipe(w * 3 / 4, y, 40, y, 25); text("Passed on Kindroot."); text("Undo").click(); text("Kindroot"); assertTrue(seen().contains("\"undo\""))
    }
    @Test fun f1_approvals() {
        signIn(); launch(); text("Business").click(); text("Approvals").click()
        text("January hooks, round 2"); shot("7-approvals"); assertFalse(d.hasObject(By.text("Not on the phone")))
        text("Three collagen statics").click(); part("Concept 1: The empty jar"); shot("7-approval")
        text("Ask for changes").click(); type("What should change", "Shorter hook"); closeKeyboard(); text("Send back").click(); text("Sent back with your note.")
        text("January hooks, round 2").click(); text("Approve").click(); text("Nothing is waiting for you.")
        assertTrue(seen().contains("Shorter hook") && seen().contains("\"approve\""))
    }
    @Test fun g1_briefAndAlerts() {
        signIn(); launch(); text("Business").click(); text("Morning brief").click(); part("store sales flowing again"); shot("8-brief")
        val nm = c.getSystemService(NotificationManager::class.java)
        Store(c).lights = JSONObject().put("hunter-gather", "green").put("nu-mind", "green").toString(); Store(c).briefedOn = ""
        runBlocking { CheckJob.run(c, LocalTime.of(8, 0)) }; Thread.sleep(1500)
        val titles = nm.activeNotifications.mapNotNull { it.notification.extras.getString(Notification.EXTRA_TITLE) }
        assertTrue("$titles", "Hunter & Gather: watch" in titles && "Your morning brief" in titles && titles.none { it.startsWith("Nu Mind") })
        nm.cancelAll(); runBlocking { CheckJob.run(c, LocalTime.of(9, 0)) }; Thread.sleep(1000)
        assertTrue("Says nothing twice", nm.activeNotifications.isEmpty())
    }
    @Test fun g2_aiBoard() {
        signIn(); launch(); text("Goals").click(); text("Create one for me").click(); desc("Vision board picture"); assertFalse(d.hasObject(By.textContains("Made from your words")))
    }
    @Test fun g3_voiceBrief() {
        signIn(); launch(); text("Business").click(); text("Voice brief").click(); desc("Talk"); shot("8-voice-brief-empty")
        type("Brief", "A mum at 3am"); closeKeyboard(); text("Hunter & Gather").click(); text("Video").click(); shot("8-voice-brief")
        text("Send to the strategists").click(); part("2 strategists are on it")
        assertTrue(seen().contains("Voice brief: A mum at 3am") && seen().contains("Format: Video"))
    }
    @Test fun h1_video() {
        text("Business").click(); text("Video Editor").click()
        type("Describe the edit", "15 seconds, fast cuts"); closeKeyboard(); text("Save draft").click(); text("UGC · 0 clips")
    }
    @Test fun h2_scannerOpens() { text("Business").click(); text("Scan QR"); Thread.sleep(1000); text("Scan QR").click(); text("Point at a QR code"); d.pressBack(); text("Business") }
    @Test fun i1_blocking() {
        assertTrue("Doomless controls the phone", Device.inControl(c)); Thread.sleep(1500)
        fun there(p: String) = c.packageManager.getLaunchIntentForPackage(p) != null
        assertFalse("YouTube is hidden", there("com.google.android.youtube"))
        assertTrue("Settings still opens", there("com.android.settings"))
        val web = c.packageManager.resolveActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.org")).addCategory(Intent.CATEGORY_BROWSABLE), 0)
        assertEquals("Links open in Doomless", LinkActivity::class.java.name, web?.activityInfo?.name)
        desc("Search").click(); text("Phone"); assertFalse(d.hasObject(By.text("Browser"))); shot("9-search")
        repeat(4) { down() }; text("Lock").click(); text("App store locked"); assertTrue(Device.storeLocked(c)); shot("9-controls")
        text("Unlock").click(); text("App store open"); assertFalse(Device.storeLocked(c)); text("No screen lock"); part("Doomless 3.0")
    }
    /** Google sign-in moves to Chrome's window, which opens the site being signed in to and nothing else. */
    @Test fun j1_signInWindow() {
        assumeTrue("Chrome is on this phone", c.packageManager.getLaunchIntentForPackage("com.android.chrome") != null)
        c.startActivity(Intent(c, LinkActivity::class.java).setData(Uri.parse("http://localhost:8787/page/first")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        text("Sign in with Google").click(); text("Continue with Google"); shot("5-google"); text("Continue with Google").click()
        assertTrue("Chrome opened", d.wait(Until.hasObject(By.pkg("com.android.chrome")), 25000))
        Thread.sleep(6000); shot("5-sign-in-window"); text("First page")
        text("Somewhere else").click(); Thread.sleep(4000); shot("5-sign-in-blocked"); assertTrue("Other sites are blocked", d.hasObject(By.textContains("blocked")) || d.hasObject(By.textContains("BLOCKED")))
    }
    @Test fun i2_linkRules() {
        fun u(s: String) = Uri.parse(s)
        fun go(a: String, b: String) = LinkRules.mayFollow(u(a), u(b))
        assertTrue(go("https://www.brand.co.uk/a", "https://shop.brand.co.uk/b")); assertFalse(go("https://brand.co.uk/", "https://other.co.uk/"))
        assertTrue(go("https://www.instagram.com/p/abc/", "https://www.instagram.com/p/abc?x=1")); assertFalse(go("https://www.instagram.com/p/abc/", "https://www.instagram.com/explore"))
        assertFalse(go("https://youtube.com/shorts/1", "https://youtube.com/shorts/2"))
        listOf("https://www.instagram.com/", "https://m.youtube.com", "https://www.google.com/search?q=x", "https://google.com", "https://duckduckgo.com/?q=a").forEach { assertTrue(it, LinkRules.refused(u(it))) }
        listOf("https://docs.google.com/document/d/1", "https://www.facebook.com/ads/library/?id=1", "https://business.facebook.com/", "https://www.tiktok.com/@a/video/1").forEach { assertFalse(it, LinkRules.refused(u(it))) }
        assertTrue(LinkRules.signInWindow(u("https://acme.slack.com/signin"))); assertTrue(go("https://app.brand.com/", "https://login.microsoftonline.com/x")); assertFalse(go("https://www.instagram.com/p/a", "https://www.facebook.com/login"))
        assertEquals(listOf("https://a.com/x?y=1", "http://b.co"), LinkRules.find("See https://a.com/x?y=1, or (http://b.co)."))
    }
}
