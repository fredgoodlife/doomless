package com.doomless.launcher

import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.text.format.DateFormat
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class Message(val from: String, val text: String, val at: Long, val mine: Boolean)
data class Chat(val id: String, val pkg: String, val app: String, val name: String, val group: Boolean, val key: String, val unread: Boolean, val messages: List<Message>) {
    val last get() = messages.last()
}

/**
 * The one place for Email, Slack, WhatsApp and text messages.
 *
 * Those apps stay installed without an icon and do the sending and receiving. Doomless takes over their
 * notifications: it keeps the conversation, shows its own notification, and answers through the app's own reply
 * button. Nothing goes through a server, and no app's rules are broken.
 */
object Inbox {
    val chats = MutableStateFlow<List<Chat>>(emptyList())
    /** The apps' own notifications, kept for their reply buttons. Lost on a restart. */
    private val live = mutableMapOf<String, StatusBarNotification>()
    internal var service: InboxService? = null
    /** The conversation on screen right now. */
    var showing: String? = null
    private var loaded = false

    private fun file(c: Context) = File(c.filesDir, "inbox.json")

    @Synchronized fun load(c: Context) {
        if (loaded) return
        loaded = true
        chats.value = runCatching {
            if (file(c).exists()) JSONArray(file(c).readText()).objects().map { o ->
                Chat(o.getString("id"), o.getString("pkg"), o.getString("app"), o.getString("name"), o.getBoolean("group"), o.getString("key"), o.getBoolean("unread"),
                    o.getJSONArray("messages").objects().map { Message(it.getString("from"), it.getString("text"), it.getLong("at"), it.getBoolean("mine")) })
            } else JSONArray(Store(c).inbox).objects().map { o -> // from version 2
                Chat(o.getString("id"), o.getString("pkg"), o.getString("app"), o.getString("from"), false, o.getString("key"), o.getBoolean("unread"),
                    listOf(Message(o.getString("from"), o.getString("text"), o.getLong("at"), false)))
            }
        }.getOrDefault(emptyList()).filter { it.messages.isNotEmpty() }
    }

    @Synchronized private fun set(c: Context, list: List<Chat>) {
        chats.value = list.sortedByDescending { it.last.at }.take(200)
        val a = JSONArray()
        chats.value.forEach { t ->
            val m = JSONArray()
            t.messages.forEach { m.put(JSONObject().put("from", it.from).put("text", it.text).put("at", it.at).put("mine", it.mine)) }
            a.put(JSONObject().put("id", t.id).put("pkg", t.pkg).put("app", t.app).put("name", t.name).put("group", t.group).put("key", t.key).put("unread", t.unread).put("messages", m))
        }
        runCatching {
            val next = File(c.filesDir, "inbox.next"); next.writeText(a.toString()); next.renameTo(file(c))
        }
    }
    fun chat(id: String) = chats.value.firstOrNull { it.id == id }
    private fun change(c: Context, id: String, f: (Chat) -> Chat) = set(c, chats.value.map { if (it.id == id) f(it) else it })

    // ---------- access ----------

    fun allowed(c: Context) = Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners").orEmpty()
        .split(':').any { ComponentName.unflattenFromString(it)?.packageName == c.packageName }
    fun ask(c: Context) {
        val me = ComponentName(c, InboxService::class.java).flattenToString()
        runCatching { c.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, me)) }
            .onFailure { runCatching { c.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } }
    }

    // ---------- arriving ----------

    private val counter = Regex("""\s*\(\d+ [^)]*\)$""")

    /** Returns true when the message is safely in the Inbox, so the app's own notification can go. */
    @Synchronized fun received(c: Context, n: StatusBarNotification): Boolean {
        load(c)
        val check = n.packageName == c.packageName && n.notification.channelId == CHECK_CHANNEL
        val app = Catalog.inboxApps[n.packageName] ?: if (check) "Slack" else return false
        val x = n.notification
        // Calls and "checking for messages" stay with the app that shows them.
        if (x.flags and Notification.FLAG_ONGOING_EVENT != 0 || x.category == Notification.CATEGORY_CALL) return false
        if (x.flags and Notification.FLAG_GROUP_SUMMARY != 0) return chats.value.any { it.pkg == n.packageName && it.unread }
        val e = x.extras
        val title = (e.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) ?: e.getCharSequence(Notification.EXTRA_TITLE))?.toString()?.replace(counter, "")?.trim().orEmpty()
        if (title.isEmpty()) return false
        val styled = e.getParcelableArray(Notification.EXTRA_MESSAGES)?.filterIsInstance<Bundle>().orEmpty().mapNotNull { b ->
            val text = b.getCharSequence("text")?.toString()?.trim().orEmpty()
            @Suppress("DEPRECATION") val who = (b.getParcelable<Person>("sender_person")?.name ?: b.getCharSequence("sender"))?.toString()
            if (text.isEmpty()) null else Message(who ?: "", text.take(4000), b.getLong("time"), who == null)
        }
        val plain = (e.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: e.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim().orEmpty()
        val fresh = styled.ifEmpty { if (plain.isEmpty()) return false else listOf(Message(title, plain.take(4000), n.postTime, false)) }
        // Chats have one conversation per person or group; email has one per person and subject.
        val subject = if (app == "Email") e.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.replace(Regex("^((re|fwd?|aw|res|enc):\\s*)+", RegexOption.IGNORE_CASE), "")?.trim().orEmpty() else ""
        val id = listOf(n.packageName, title, subject).filter { it.isNotEmpty() }.joinToString("|")
        val old = chat(id)
        val added = fresh.filter { m -> old?.messages.orEmpty().none { same(it, m) } }
        live[id] = n
        if (added.isEmpty()) return true
        val news = added.any { !it.mine }
        val now = Chat(id, n.packageName, app, title, e.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION), n.key, if (news) showing != id else old?.unread ?: false,
            (old?.messages.orEmpty() + added).sortedBy { it.at }.takeLast(150))
        set(c, chats.value.filter { it.id != id } + now)
        if (news && now.unread) announce(c, now) else if (news) markRead(c, id)
        return true
    }
    /** Apps repeat old messages with every new one, and echo ours back with their own time. */
    private fun same(a: Message, b: Message) = a.text == b.text && a.mine == b.mine && (a.at == b.at || (a.mine && kotlin.math.abs(a.at - b.at) < 180_000))

    private const val CHANNEL = "messages"
    private fun number(id: String) = id.hashCode()

    /** One Doomless notification per conversation, with a reply box. The app already made the sound. */
    private fun announce(c: Context, t: Chat) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Messages", NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null); enableVibration(false) })
        val open = PendingIntent.getActivity(c, number(t.id), Intent(c, MainActivity::class.java).putExtra("chat", t.id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val style = Notification.MessagingStyle(Person.Builder().setName("You").build()).setConversationTitle("${t.name} · ${t.app}").setGroupConversation(true)
        t.messages.takeLast(5).forEach { style.addMessage(it.text, it.at, if (it.mine) null else Person.Builder().setName(it.from.ifEmpty { t.name }).build()) }
        val b = Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_note).setStyle(style).setContentIntent(open).setAutoCancel(true).setCategory(Notification.CATEGORY_MESSAGE).setShowWhen(true).setWhen(t.last.at)
        if (canReply(t.id)) {
            val send = PendingIntent.getBroadcast(c, number(t.id), Intent(c, ReplyReceiver::class.java).putExtra("chat", t.id), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            b.addAction(Notification.Action.Builder(null, "Reply", send).addRemoteInput(RemoteInput.Builder("words").setLabel("Reply to ${t.name}").build()).build())
        }
        nm.notify("inbox", number(t.id), b.build())
    }
    fun quiet(c: Context, id: String) = c.getSystemService(NotificationManager::class.java).cancel("inbox", number(id))

    // ---------- answering ----------

    private fun reply(id: String) = live[id]?.notification?.actions?.firstOrNull { a -> a.remoteInputs?.any { it.allowFreeFormInput } == true }
    fun canReply(id: String) = reply(id) != null

    fun answer(c: Context, id: String, words: String): Boolean {
        val ok = runCatching {
            val a = reply(id)!!
            val data = Intent()
            RemoteInput.addResultsToIntent(a.remoteInputs, data, Bundle().apply { a.remoteInputs.forEach { putCharSequence(it.resultKey, words) } })
            a.actionIntent.send(c, 0, data, null, null, null, startFromHere())
        }.isSuccess
        if (ok) sent(c, id, words)
        return ok
    }
    fun sent(c: Context, id: String, words: String) {
        change(c, id) { it.copy(unread = false, messages = (it.messages + Message("", words, System.currentTimeMillis(), true)).takeLast(150)) }
        quiet(c, id)
    }
    /** A text message sent from here starts (or continues) a conversation with that person. */
    fun startText(c: Context, name: String, words: String): String {
        load(c)
        val pkg = "com.google.android.apps.messaging"; val id = "$pkg|$name"
        if (chat(id) == null) set(c, chats.value + Chat(id, pkg, "Messages", name, false, "", false, listOf(Message("", words, System.currentTimeMillis(), true)))) else sent(c, id, words)
        return id
    }

    /** Also tells the app itself, where it offers that, so other devices show it as read. */
    fun markRead(c: Context, id: String) {
        val t = chat(id) ?: return
        quiet(c, id)
        runCatching { live[id]?.notification?.actions?.firstOrNull { it.semanticAction == Notification.Action.SEMANTIC_ACTION_MARK_AS_READ }?.actionIntent?.send() }
        if (t.unread) change(c, id) { it.copy(unread = false) }
    }
    fun remove(c: Context, id: String) { quiet(c, id); live.remove(id); set(c, chats.value.filter { it.id != id }) }

    private fun startFromHere() = if (Build.VERSION.SDK_INT >= 34) ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle() else null

    /** The app behind a conversation, for what only it can do: photos, calls, older messages. */
    fun openApp(c: Context, t: Chat): Boolean =
        runCatching { live[t.id]!!.notification.contentIntent.send(c, 0, null, null, null, null, startFromHere()) }.isSuccess ||
            runCatching { c.startActivity(c.packageManager.getLaunchIntentForPackage(t.pkg)!!) }.isSuccess

    /**
     * WhatsApp gives every contact its own call button in the phone book, and that starts the call straight away.
     * Anywhere else (Messenger, groups, people who aren't a contact) the chat opens in its own app, where the call button is.
     */
    fun call(c: Context, t: Chat, video: Boolean): Boolean {
        val kind = (if (t.pkg == "com.whatsapp.w4b") "vnd.com.whatsapp.w4b." else "vnd.com.whatsapp.") + if (video) "video.call" else "voip.call"
        val id = if (t.app != "WhatsApp" || t.group) null else runCatching {
            c.contentResolver.query(ContactsContract.Data.CONTENT_URI, arrayOf(ContactsContract.Data._ID), "${ContactsContract.Data.MIMETYPE}=? AND ${ContactsContract.Data.DISPLAY_NAME}=?", arrayOf("vnd.android.cursor.item/$kind", t.name), null)
                ?.use { q -> if (q.count == 1 && q.moveToFirst()) q.getLong(0) else null } // two people with one name: let the chat decide
        }.getOrNull()
        return (id != null && runCatching { c.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, id), "vnd.android.cursor.item/$kind").setPackage(t.pkg)) }.isSuccess) || openApp(c, t)
    }

    /** Used only by the automatic checks to post a pretend message. */
    const val CHECK_CHANNEL = "inbox_check"
}

class InboxService : NotificationListenerService() {
    override fun onListenerConnected() { Inbox.service = this; runCatching { activeNotifications.forEach(::take) } }
    override fun onListenerDisconnected() { Inbox.service = null }
    override fun onNotificationPosted(n: StatusBarNotification) = take(n)
    private fun take(n: StatusBarNotification) { if (runCatching { Inbox.received(this, n) }.getOrDefault(false)) cancelNotification(n.key) }
}

/** The reply box inside a Doomless notification. */
class ReplyReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val id = i.getStringExtra("chat") ?: return
        val words = RemoteInput.getResultsFromIntent(i)?.getCharSequence("words")?.toString()?.trim().orEmpty()
        Inbox.load(c)
        if (words.isEmpty() || Inbox.answer(c, id, words)) return Inbox.quiet(c, id)
        val open = PendingIntent.getActivity(c, id.hashCode(), Intent(c, MainActivity::class.java).putExtra("chat", id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        c.getSystemService(NotificationManager::class.java).notify("inbox", id.hashCode(), Notification.Builder(c, "messages").setSmallIcon(R.drawable.ic_note)
            .setContentTitle("Your reply didn't send").setContentText(words).setContentIntent(open).setAutoCancel(true).build())
    }
}

fun whenAt(c: Context, at: Long): String {
    val t = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
    return if (t.toLocalDate() == LocalDate.now()) t.format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(c)) "HH:mm" else "h:mm a")) else t.format(DateTimeFormatter.ofPattern("d MMM"))
}
