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
    private fun prasanna() { if (!Cc(c).signedIn) assertNull(runBlocking { Cc(c).signIn("http://localhost:8787", "check") }) }
    private fun tile(name: String) { text("Business").click(); text("Inbox"); repeat(3) { if (d.findObject(By.text(name)) == null) down() }; text(name).click() }
    private fun signIn() { if (!Hq(c).signedIn) assertNull(runBlocking { Hq(c).signIn("http://localhost:8787", "check") }) }

    /** A slow build server can freeze Android's own system screens; wait those out. */
    private fun dismissSystemFreezes() = repeat(10) {
        val wait = d.wait(Until.findObject(By.res("android:id/aerr_wait")), 1500) ?: return
        wait.click(); Thread.sleep(8000)
    }
    @Before fun start() { dismissSystemFreezes(); launch(); dismissSystemFreezes() }

    @Test fun a1_calendarWeeks() {
        text("Dashboard")
        val f = DateTimeFormatter.ofPattern("EEEE d MMMM")
        val later = LocalDate.now().plusDays(7)
        desc("Next week").click(); Thread.sleep(1500); desc(later.format(f)).click()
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
        listOf("Inbox", "Designer", "Video Editor", "Brand", "Ads Radar", "Ads Tinder", "Social", "Approvals", "Focus").forEach { text(it) }
        listOf("Email", "Slack", "WhatsApp").forEach { assertFalse("$it has no icon of its own", d.hasObject(By.text(it))) }
        shot("3-business"); down(); down()
        listOf("Voice brief", "Morning brief", "Camera", "Scan QR", "Claude", "ChatGPT", "Gemini", "Phone", "Authy", "Spotify", "Podcasts", "Add apps").forEach { text(it) }
        shot("3-business-apps")
        text("Spotify").click(); part("Spotify isn't on this phone yet"); text("Close").click()
        text("Add apps").click(); part("Give an app a button"); assertFalse("No feeds", Device.choices(c).any { it.packages.first() in Catalog.feeds + Catalog.browsers }); shot("3-add-apps")
        val pick = Device.choices(c).first { it.packages.first() != "com.android.vending" }
        repeat(5) { if (d.findObject(By.desc("Add ${pick.name}")) == null) down() }
        desc("Add ${pick.name}").click(); desc("Remove ${pick.name}"); assertEquals(pick.packages, Store(c).pinned); assertEquals(listOf(pick.name), Device.pinned(c).map { it.name }); Store(c).pinned = emptyList()
        launch(); text("Business").click(); text("Inbox").click(); desc("Channels").click(); text("WhatsApp"); shot("4-channels")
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
    @Test fun d1_signInAndNumbers() {
        Store(c).ccUrl = "http://localhost:8787"
        repeat(2) { if (d.findObject(By.text("Connect Prasanna")) == null) down() }; text("Connect Prasanna").click(); desc("Prasanna Control Center address")
        type("Password", "wrong"); closeKeyboard(); shot("1-sign-in"); d.findObjects(By.text("Sign in")).last().click(); text("Wrong password")
        type("Password", "check"); closeKeyboard(); d.findObjects(By.text("Sign in")).last().click()
        text("3 waiting for you"); text("2 new ideas on the radar"); shot("1-dashboard")
        // Days 1 to 7 ago: 201 + … + 207.
        down(); down(); text("€1,428"); text("4,209"); part("−3%"); shot("1-dashboard-numbers")
        text("Set a monthly target").click(); type("Monthly sales target", "20000"); closeKeyboard(); text("Done").click(); part("€20,000 target this month"); shot("1-dashboard-target")
        text("Today").click(); text("No data"); assertFalse("Never a made-up zero", d.hasObject(By.text("€0")))
    }
    @Test fun e1_adsTinder() {
        signIn(); launch(); tile("Ads Tinder")
        text("Willow & Wick"); text("1 of 3"); shot("6-ads")
        val y = d.displayHeight / 2; val w = d.displayWidth
        d.swipe(w / 4, y, w - 40, y, 25); part("2 strategists are briefing"); assertTrue(seen().contains("\"like\""))
        d.swipe(w * 3 / 4, y, 40, y, 25); text("Passed on Kindroot."); text("Undo").click(); text("Kindroot"); assertTrue(seen().contains("\"undo\""))
    }
    @Test fun f1_approvals() {
        prasanna(); launch(); tile("Approvals")
        text("Sauna blanket carousel"); shot("7-approvals"); assertFalse(d.hasObject(By.text("Snoozed thing")))
        text("Shower filter static").click(); part("Hook: the empty shelf"); shot("7-approval")
        text("Ask for changes").click(); type("What should change", "Shorter hook"); closeKeyboard(); text("Send back").click(); text("Sent back with your note.")
        text("Sauna blanket carousel").click(); part("Approve it and it goes live"); shot("7-approval-post"); text("Approve").click(); text("Approved. The team has it.")
        text("Top up the image credits").click(); text("I did this").click(); text("Done. The team knows.")
        val s = seen(); assertTrue(s, s.contains("Shorter hook") && s.contains("\"approve\"") && s.contains("tasks\\/3\\/done"))
    }
    @Test fun f2_designer() {
        prasanna(); launch(); tile("Designer"); text("Carousel").click()
        type("Brief", "Shower filter carousel"); closeKeyboard(); shot("7-designer"); text("Send to the designer").click(); part("work has started"); text("Queued"); shot("7-designer-sent")
        val s = seen(); assertTrue(s, s.contains("Format: Carousel") && s.contains("\"agent_id\":\"designer\"") && s.contains("runs\\/studio"))
    }
    @Test fun f3_video() {
        prasanna(); launch(); tile("Video Editor"); type("Brief", "15 seconds"); closeKeyboard(); shot("7-video"); text("Send to the video editor").click(); part("picked up on the next run"); assertTrue(seen().contains("video-editor"))
    }
    @Test fun f4_brand() {
        prasanna(); launch(); tile("Brand"); text("Assets"); shot("7-brand"); text("Voice and tone").click(); part("Calm and plain"); desc("Back").click()
        val logo = File(c.cacheDir, "Our logo.ttf").apply { writeText("not really a font") }
        runBlocking {
            val a = Cc(c).upload(Uri.fromFile(logo)); Cc(c).addToBrand("assets", listOf(a))
            assertEquals("Nothing already there is lost", 2, Cc(c).brand().first { it.key == "assets" }.files.size)
        }
        val s = seen(); assertTrue(s, s.contains("font\\/ttf") && s.contains("Our%20logo.ttf"))
        text("Assets").click(); text("logo.jpg").click(); text("Remove logo.jpg?"); text("Keep").click(); shot("7-brand-files")
    }
    @Test fun f5_radar() {
        prasanna(); launch(); tile("Ads Radar"); text("I tested my shower water."); assertFalse(d.hasObject(By.text("Not on the phone"))); shot("6-radar")
        d.findObjects(By.text("Use it")).first().click(); text("Your Chief of Staff is getting it made.")
        text("Pass").click(); text("Too generic").click(); text("Passed."); part("nothing to read yet"); text("Choose what it watches").click()
        text("r/Biohackers"); shot("6-radar-start"); text("Watch these 7").click(); text("Watching them from the next run."); shot("6-radar-sources")
        val s = seen(); assertTrue(s, s.contains("\"kill\"") && s.contains("Too generic") && s.contains("\"scope\":\"prasanna\""))
        text("Look now").click(); part("Monday and Thursday")
    }
    @Test fun f6_social() {
        prasanna(); launch(); tile("Social"); text("Let Organic Social schedule it"); shot("6-social-off"); assertFalse(d.hasObject(By.text("Post to Instagram now")))
        URL("http://localhost:8787/ig").readText()
        launch(); tile("Social"); text("Post to Instagram now"); text("Comments 1").click(); text("Does the blanket fit a tall person?"); shot("6-social-comments")
        text("Answer").click(); type("Answer", "Yes up to two metres"); closeKeyboard(); text("Send").click(); text("Everyone has an answer."); assertTrue(seen().contains("Yes up to two metres"))
        text("Results").click(); text("4,210"); text("900"); shot("6-social-results")
    }
    @Test fun f7_focus() {
        val st = Store(c); st.focus = "{}"; st.setText("goal_0", "Double Prasanna"); st.setText("daily_0", "Write one hook")
        prasanna(); launch(); tile("Focus"); text("Add your 1 non-negotiable").click(); desc("Did Write one hook").click(); text("1 of 7 this week"); shot("8-habits")
        text("OKRs").click(); text("Double Prasanna"); text("Add a key result").click(); type("Key result", "Wholesale partners"); closeKeyboard(); shot("8-okr-new")
        type("Target", "10"); closeKeyboard(); down(); text("Save key result").click(); part("0 of 10"); shot("8-okrs")
        text("Week").click(); part("Week of"); shot("8-review"); repeat(4) { down() }; type("The one thing for next week", "Call five shops"); closeKeyboard(); repeat(3) { down() }; text("Finish review").click(); part("Finished."); shot("8-review-done")
        assertEquals("Call five shops", Focus(st).answers(Review.now(false, LocalDate.now()).key)["next"])
        text("Month"); st.setText("daily_0", ""); st.setText("goal_0", "")
    }
    @Test fun f9_research() {
        prasanna(); launch(); text("Research").click(); text("Blanket buyers fear it breaks within weeks"); part("Not read: Reddit"); shot("2-research")
        text("Science").click(); down(); text("A small effect on sleep scores"); assertFalse(d.hasObject(By.text("Never hot enough"))); shot("2-research-science")
        launch(); text("Research").click(); text("Pains").click(); down(); part("gave up on me"); shot("2-research-finding"); text("Make something from it").click(); text("Your Chief of Staff has it.")
        repeat(5) { down() }; type("For next week", "Is it hard to clean"); closeKeyboard(); down(); text("Add").click(); part("Monday's issue covers it"); down(); text("Is it hard to clean"); shot("2-research-ask")
        val s = seen(); assertTrue(s, s.contains("findings\\/1\\/use") && s.contains("Is it hard to clean"))
    }
    @Test fun f8_focusMath() {
        val d0 = LocalDate.of(2027, 2, 14)
        fun k(now: Double, q: String = "2027-1") = Key(1, 0, "x", 0.0, 100.0, now, q, null)
        assertEquals("green", k(50.0).light(d0)); assertEquals("amber", k(35.0).light(d0)); assertEquals("red", k(10.0).light(d0)); assertEquals("none", k(0.0, "2027-2").light(d0)); assertEquals("Reached", k(100.0).word(d0))
        val m = LocalDate.of(2026, 12, 28)
        val h = Habit(1, "x", 2, setOf(m, m.minusWeeks(1), m.minusWeeks(1).plusDays(2), m.minusWeeks(2), m.minusWeeks(2).plusDays(6), m.minusWeeks(4)))
        assertEquals("The running week doesn't break a streak", 2, h.streak(m.plusDays(1))); assertEquals(1, h.week(m))
        assertEquals("green", Numbers.monthLight(9700.0, 20000.0, LocalDate.of(2027, 6, 15))); assertEquals("red", Numbers.monthLight(100.0, 20000.0, LocalDate.of(2027, 6, 15))); assertEquals("none", Numbers.monthLight(null, 20000.0, d0))
        assertEquals("w2026-12-21", Review.now(false, LocalDate.of(2026, 12, 29)).key); assertEquals("w2026-12-28", Review.now(false, LocalDate.of(2027, 1, 1)).key); assertEquals("m2026-12-01", Review.now(true, LocalDate.of(2026, 12, 29)).key); assertEquals("m2026-12-01", Review.now(true, LocalDate.of(2027, 1, 1)).key)
    }
    @Test fun g1_briefAndAlerts() {
        prasanna(); launch(); tile("Morning brief"); part("Yesterday: €201 from 2 orders"); shot("8-brief")
        val nm = c.getSystemService(NotificationManager::class.java); val st = Store(c)
        val keep = st.focus; st.briefedOn = ""; st.setText("told_review", ""); Focus(st).let { it.set(listOf(Habit(5, "x", 7, emptySet()))) }
        val friday = LocalDate.of(2027, 1, 8)
        runBlocking { CheckJob.run(c, friday.atTime(8, 0)); CheckJob.run(c, friday.atTime(16, 0)) }; Thread.sleep(1500)
        val titles = nm.activeNotifications.mapNotNull { it.notification.extras.getString(Notification.EXTRA_TITLE) }
        assertTrue("$titles", "Your morning brief" in titles && "Your weekly review" in titles)
        nm.cancelAll(); runBlocking { CheckJob.run(c, friday.atTime(9, 0)); CheckJob.run(c, friday.atTime(17, 0)) }; Thread.sleep(1000)
        assertTrue("Says nothing twice", nm.activeNotifications.isEmpty()); st.focus = keep
    }
    @Test fun g2_aiBoard() {
        signIn(); launch(); text("Goals").click(); text("Create one for me").click(); desc("Vision board picture"); assertFalse(d.hasObject(By.textContains("Made from your words")))
    }
    @Test fun g3_voiceBrief() {
        prasanna(); launch(); tile("Voice brief"); desc("Talk"); shot("8-voice-brief-empty")
        type("Brief", "A mum at 3am"); closeKeyboard(); text("Social").click(); shot("8-voice-brief")
        text("Send to the team").click(); part("Sent to Organic Social"); assertTrue(seen().contains("A mum at 3am"))
    }
    @Test fun h2_scannerOpens() { tile("Scan QR"); text("Point at a QR code"); d.pressBack(); text("Business") }
    @Test fun i1_blocking() {
        assertTrue("Doomless controls the phone", Device.inControl(c)); Thread.sleep(1500)
        fun there(p: String) = c.packageManager.getLaunchIntentForPackage(p) != null
        assertFalse("YouTube is hidden", there("com.google.android.youtube"))
        assertTrue("Settings still opens", there("com.android.settings"))
        val web = c.packageManager.resolveActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.org")).addCategory(Intent.CATEGORY_BROWSABLE), 0)
        assertEquals("Links open in Doomless", LinkActivity::class.java.name, web?.activityInfo?.name)
        desc("Menu").click(); text("Phone"); assertFalse(d.hasObject(By.text("Browser"))); shot("9-search")
        repeat(5) { if (d.findObject(By.text("Change")) == null) down() }; text("Change").click(); Store(c).setText("goal_0", "Double Prasanna"); val was = android.app.WallpaperManager.getInstance(c).getWallpaperId(android.app.WallpaperManager.FLAG_LOCK)
        down(); text("My goals").click(); text("Your goals are on the lock screen."); assertNotEquals(was, android.app.WallpaperManager.getInstance(c).getWallpaperId(android.app.WallpaperManager.FLAG_LOCK)); Store(c).setText("goal_0", ""); shot("9-lock-picture")
        d.sleep(); Thread.sleep(1500); d.wakeUp(); shot("9-lock-screen"); d.executeShellCommand("wm dismiss-keyguard"); Thread.sleep(1500)
        repeat(4) { down() }; text("Lock").click(); text("App store locked"); assertTrue(Device.storeLocked(c)); shot("9-controls")
        text("Unlock").click(); text("App store open"); assertFalse(Device.storeLocked(c)); text("No screen lock"); part("Doomless 4.0")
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
