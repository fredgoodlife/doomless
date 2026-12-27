package com.doomless.launcher

import android.app.ActivityOptions
import android.app.Notification
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class Message(val id: String, val pkg: String, val app: String, val from: String, val text: String, val at: Long, val unread: Boolean, val key: String)

/**
 * One inbox built from the notifications of Email, Slack, WhatsApp and Messages.
 * Nothing leaves the phone, and no account needs connecting.
 */
object Inbox {
    val messages = MutableStateFlow<List<Message>>(emptyList())
    private val live = mutableMapOf<String, StatusBarNotification>()
    internal var service: InboxService? = null
    private var loaded = false

    fun load(c: Context) {
        if (loaded) return
        loaded = true
        messages.value = runCatching {
            JSONArray(Store(c).inbox).objects().map { Message(it.getString("id"), it.getString("pkg"), it.getString("app"), it.getString("from"), it.getString("text"), it.getLong("at"), it.getBoolean("unread"), it.getString("key")) }
        }.getOrDefault(emptyList())
    }
    private fun set(c: Context, list: List<Message>) {
        messages.value = list.sortedByDescending { it.at }.take(80)
        val a = JSONArray()
        messages.value.forEach { a.put(JSONObject().put("id", it.id).put("pkg", it.pkg).put("app", it.app).put("from", it.from).put("text", it.text).put("at", it.at).put("unread", it.unread).put("key", it.key)) }
        Store(c).inbox = a.toString()
    }

    fun allowed(c: Context) = Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners").orEmpty()
        .split(':').any { ComponentName.unflattenFromString(it)?.packageName == c.packageName }
    fun ask(c: Context) {
        val me = ComponentName(c, InboxService::class.java).flattenToString()
        runCatching { c.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, me)) }
            .onFailure { runCatching { c.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } }
    }

    @Synchronized fun received(c: Context, n: StatusBarNotification) {
        load(c)
        val app = Catalog.inboxApps[n.packageName] ?: if (n.packageName == c.packageName && n.notification.channelId == CHECK_CHANNEL) "Slack" else return
        val x = n.notification
        if (x.flags and (Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_ONGOING_EVENT) != 0) return
        val e = x.extras
        val from = (e.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE) ?: e.getCharSequence(Notification.EXTRA_TITLE))?.toString()?.trim().orEmpty()
        val chat = e.getParcelableArray(Notification.EXTRA_MESSAGES)?.lastOrNull() as? Bundle
        val text = (chat?.getCharSequence("text") ?: e.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: e.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim().orEmpty()
        if (from.isEmpty() || text.isEmpty()) return
        live[n.key] = n
        // Chats keep one row per person; every email is its own row.
        val id = if (app == "Email") n.key else "${n.packageName}|$from"
        set(c, messages.value.filter { it.id != id } + Message(id, n.packageName, app, from, text.take(1500), n.postTime, true, n.key))
    }
    @Synchronized fun gone(c: Context, key: String) {
        load(c); live.remove(key)
        if (messages.value.any { it.key == key && it.unread }) set(c, messages.value.map { if (it.key == key) it.copy(unread = false) else it })
    }
    fun done(c: Context, m: Message) { runCatching { service?.cancelNotification(m.key) }; gone(c, m.key) }
    @Synchronized fun remove(c: Context, m: Message) { runCatching { service?.cancelNotification(m.key) }; live.remove(m.key); set(c, messages.value.filter { it.id != m.id }) }

    private fun reply(m: Message) = live[m.key]?.notification?.actions?.firstOrNull { a -> a.remoteInputs?.any { it.allowFreeFormInput } == true }
    fun canReply(m: Message) = reply(m) != null
    fun answer(c: Context, m: Message, words: String): Boolean = runCatching {
        val a = reply(m)!!
        val data = Intent()
        RemoteInput.addResultsToIntent(a.remoteInputs, data, Bundle().apply { a.remoteInputs.forEach { putCharSequence(it.resultKey, words) } })
        a.actionIntent.send(c, 0, data)
        gone(c, m.key)
    }.isSuccess

    /** The exact chat when the app still offers it, otherwise the app. */
    fun open(c: Context, m: Message): Boolean {
        val chat = live[m.key]?.notification?.contentIntent
        val options = if (Build.VERSION.SDK_INT >= 34) ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle() else null
        val ok = chat != null && runCatching { chat.send(c, 0, null, null, null, null, options) }.isSuccess
        if (ok) done(c, m) else gone(c, m.key)
        return ok || runCatching { c.startActivity(c.packageManager.getLaunchIntentForPackage(m.pkg)!!) }.isSuccess
    }

    /** Used only by the automatic checks to post a pretend message. */
    const val CHECK_CHANNEL = "inbox_check"
}

class InboxService : NotificationListenerService() {
    override fun onListenerConnected() { Inbox.service = this; runCatching { activeNotifications.forEach { Inbox.received(this, it) } } }
    override fun onListenerDisconnected() { Inbox.service = null }
    override fun onNotificationPosted(n: StatusBarNotification) = Inbox.received(this, n)
    override fun onNotificationRemoved(n: StatusBarNotification) = Inbox.gone(this, n.key)
}

fun whenAt(c: Context, at: Long): String {
    val t = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
    return if (t.toLocalDate() == LocalDate.now()) t.format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(c)) "HH:mm" else "h:mm a")) else t.format(DateTimeFormatter.ofPattern("d MMM"))
}

@Composable
fun InboxScreen(refresh: Int, onBack: () -> Unit) {
    val c = LocalContext.current
    LaunchedEffect(Unit) { Inbox.load(c) }
    val all by Inbox.messages.collectAsState()
    val allowed = remember(refresh) { Inbox.allowed(c) }
    var app by remember { mutableStateOf("All") }
    var openId by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        TopBar("Inbox", onBack) { if (all.any { it.unread }) Pill("Mark all read", false) { all.filter { it.unread }.forEach { Inbox.done(c, it) } } }
        if (!allowed) {
            Card(Modifier.padding(top = 8.dp, bottom = 8.dp)) {
                Text("Let your messages in", style = Heading)
                Text("Doomless reads the notifications from Email, Slack, WhatsApp and Messages and puts them in one place. They never leave this phone.", Modifier.padding(top = 6.dp, bottom = 16.dp), style = Body.copy(color = C.muted))
                Pill("Allow", true) { Inbox.ask(c) }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("All", "Email", "Slack", "WhatsApp", "Messages").forEach { Pill(it, app == it) { app = it } }
        }
        val list = all.filter { app == "All" || it.app == app }
        if (list.isEmpty()) Text(if (allowed) "Nothing here. New messages land here as they arrive." else "", Modifier.padding(top = 16.dp), style = Body.copy(color = C.muted))
        LazyColumn { items(list, key = { it.id }) { m -> Row1(m, openId == m.id) { openId = if (openId == m.id) null else m.id } } }
    }
}

@Composable
private fun Row1(m: Message, open: Boolean, onTap: () -> Unit) {
    val c = LocalContext.current
    var words by remember(m.id) { mutableStateOf("") }
    var note by remember(m.id) { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth().clickable(onClick = onTap).padding(vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).background(if (m.unread) C.accent else C.bg, CircleShape))
            Text(m.from, Modifier.weight(1f).padding(start = 10.dp), style = Body.copy(fontWeight = if (m.unread) FontWeight.Medium else FontWeight.Normal, color = if (m.unread) C.ink else C.muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${m.app} · ${whenAt(c, m.at)}", Modifier.padding(start = 10.dp), style = Small)
        }
        Text(m.text, Modifier.padding(start = 18.dp, top = 3.dp), style = Body.copy(color = if (open) C.ink else C.muted), maxLines = if (open) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
        if (open) Column(Modifier.padding(start = 18.dp, top = 12.dp)) {
            LinkRules.find(m.text).take(4).forEach { u -> Pill("Open ${LinkRules.site(android.net.Uri.parse(u).host)}", true, Modifier.padding(bottom = 10.dp)) { Device.link(c, u) } }
            if (Inbox.canReply(m)) {
                Field(words, "Reply", "Reply to ${m.from}", Modifier.padding(bottom = 10.dp), minHeight = 53) { words = it }
                if (words.isNotBlank()) Pill("Send", true, Modifier.padding(bottom = 10.dp)) { if (Inbox.answer(c, m, words.trim())) { words = ""; note = "Sent" } else note = "That didn't send. Open ${m.app} to reply." }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Open ${m.app}", false) { if (!Inbox.open(c, m)) note = "Couldn't open ${m.app}" }
                Pill("Remove", false) { Inbox.remove(c, m) }
            }
            note?.let { Text(it, Modifier.padding(top = 8.dp), style = Small) }
        }
    }
}
