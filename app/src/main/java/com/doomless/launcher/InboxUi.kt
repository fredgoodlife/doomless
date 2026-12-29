package com.doomless.launcher

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.telephony.PhoneNumberUtils
import android.telephony.SmsManager
import android.telephony.TelephonyManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale

private enum class View { List, Channels, New }

@Composable
fun InboxScreen(refresh: Int, start: String?, open: (AppEntry) -> Unit, onBack: () -> Unit) {
    val c = LocalContext.current
    LaunchedEffect(Unit) { Inbox.load(c) }
    var chatId by remember(start) { mutableStateOf(start) }
    var view by remember { mutableStateOf(View.List) }
    val chats by Inbox.chats.collectAsState()
    BackHandler(chatId != null || view != View.List) { if (chatId != null) chatId = null else view = View.List }
    val chat = chats.firstOrNull { it.id == chatId }
    when {
        chat != null -> ChatView(chat) { chatId = null }
        view == View.Channels -> Channels(refresh, open) { view = View.List }
        view == View.New -> NewMessage(open, { chatId = it; view = View.List }) { view = View.List }
        else -> ChatList(chats, refresh, { chatId = it }, { view = it }, onBack)
    }
}

@Composable
private fun ChatList(chats: List<Chat>, refresh: Int, onChat: (String) -> Unit, onView: (View) -> Unit, onBack: () -> Unit) {
    val c = LocalContext.current
    val allowed = remember(refresh) { Inbox.allowed(c) }
    var app by remember { mutableStateOf("All") }
    var q by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        TopBar("Inbox", onBack) {
            RoundButton(Icons.SETTINGS, "Channels") { onView(View.Channels) }
            Spacer(Modifier.width(8.dp))
            RoundButton(Icons.PLUS, "New message", accent = true) { onView(View.New) }
        }
        if (!allowed) Card(Modifier.padding(vertical = 8.dp)) {
            Text("Let your messages in", style = Heading)
            Text("Doomless takes over the notifications from Email, Slack, WhatsApp, Messenger and Messages and keeps the conversations here. They never leave this phone.", Modifier.padding(top = 6.dp, bottom = 16.dp), style = Body.copy(color = C.muted))
            Pill("Allow", true) { Inbox.ask(c) }
        }
        Field(q, "Search messages", "Search people and messages", Modifier.padding(top = 4.dp)) { q = it }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("All", "Unread", "Email", "Slack", "WhatsApp", "Messenger", "Messages").forEach { Pill(it, app == it) { app = it } }
        }
        val list = chats.filter { t ->
            (app == "All" || t.app == app || (app == "Unread" && t.unread)) &&
                (q.isBlank() || t.name.contains(q.trim(), true) || t.messages.any { it.text.contains(q.trim(), true) })
        }
        if (list.isEmpty() && allowed) Text(if (q.isNotBlank()) "Nothing found." else if (app == "All") "Nothing here yet. New messages land here as they arrive." else "Nothing here.", Modifier.padding(top = 16.dp), style = Body.copy(color = C.muted))
        LazyColumn {
            items(list, key = { it.id }) { t ->
                Row(Modifier.fillMaxWidth().clickable { onChat(t.id) }.padding(vertical = 13.dp)) {
                    Box(Modifier.padding(top = 8.dp).size(8.dp).background(if (t.unread) C.accent else C.bg, CircleShape))
                    Column(Modifier.padding(start = 10.dp)) {
                        Row {
                            Text(t.name, Modifier.weight(1f), style = Body.copy(fontWeight = if (t.unread) FontWeight.Medium else FontWeight.Normal), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${t.app} · ${whenAt(c, t.last.at)}", Modifier.padding(start = 10.dp, top = 3.dp), style = Small)
                        }
                        Text((if (t.last.mine) "You: " else if (t.group && t.last.from.isNotEmpty()) "${t.last.from}: " else "") + t.last.text.replace('\n', ' '), style = Body.copy(color = C.muted), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatView(t: Chat, onBack: () -> Unit) {
    val c = LocalContext.current
    var words by remember(t.id) { mutableStateOf("") }
    var note by remember(t.id) { mutableStateOf<String?>(null) }
    var sure by remember(t.id) { mutableStateOf(false) }
    DisposableEffect(t.id) { Inbox.showing = t.id; onDispose { Inbox.showing = null } }
    LaunchedEffect(t.id, t.unread) { Inbox.markRead(c, t.id) }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        TopBar(t.name, onBack) {
            if (t.app == "WhatsApp" || t.app == "Messenger") {
                RoundButton(Icons.PHONE, "Call") { if (!Inbox.call(c, t, false)) note = "${t.app} isn't on this phone" }
                Spacer(Modifier.width(8.dp))
                RoundButton(Icons.CONTENT, "Video call") { if (!Inbox.call(c, t, true)) note = "${t.app} isn't on this phone" }
                Spacer(Modifier.width(8.dp))
            }
            if (sure) Pill("Remove?", true) { Inbox.remove(c, t.id); onBack() } else RoundButton(Icons.CROSS, "Remove chat") { sure = true }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), reverseLayout = true, verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom)) {
            itemsIndexed(t.messages.asReversed()) { i, m ->
                val before = t.messages.asReversed().getOrNull(i + 1)
                Bubble(m, showName = t.group && !m.mine && before?.from != m.from)
            }
        }
        note?.let { Text(it, Modifier.padding(top = 8.dp), style = Small.copy(color = C.accent)) }
        if (Inbox.canReply(t.id)) Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.Bottom) {
            Field(words, "Reply", "Reply in ${t.app}", Modifier.weight(1f), minHeight = 53) { words = it }
            Spacer(Modifier.width(10.dp))
            RoundButton(Icons.SEND, "Send", accent = words.isNotBlank(), size = 52.dp) {
                if (words.isNotBlank()) { if (Inbox.answer(c, t.id, words.trim())) { words = ""; note = null } else note = "That didn't send. Try it in ${t.app}." }
            }
        } else Text("You can reply here as soon as ${t.name} writes again. To write first, open the chat in ${t.app}.", Modifier.padding(top = 10.dp), style = Small)
        Text("Photos, calls and older messages in ${t.app}", Modifier.clip(RoundedCornerShape(12.dp)).clickable { if (!Inbox.openApp(c, t)) note = "${t.app} isn't on this phone" }.padding(vertical = 14.dp), style = Small.copy(color = C.accent))
    }
}

@Composable
private fun Bubble(m: Message, showName: Boolean) {
    val c = LocalContext.current
    Column(Modifier.fillMaxWidth(), horizontalAlignment = if (m.mine) Alignment.End else Alignment.Start) {
        if (showName) Text(m.from, Modifier.padding(start = 6.dp, top = 6.dp, bottom = 3.dp), style = Small)
        Column(Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(20.dp)).background(if (m.mine) C.raised else C.card).padding(horizontal = 16.dp, vertical = 11.dp)) {
            Text(m.text, style = Body)
            LinkRules.find(m.text).take(4).forEach { u -> Pill("Open ${LinkRules.site(Uri.parse(u).host)}", true, Modifier.padding(top = 8.dp)) { Device.link(c, u) } }
        }
        Text(whenAt(c, m.at), Modifier.padding(horizontal = 6.dp, vertical = 2.dp), style = Small)
    }
}

/** Where each channel is installed and signed in, once. After that the apps stay out of sight. */
@Composable
private fun Channels(refresh: Int, open: (AppEntry) -> Unit, onBack: () -> Unit) {
    val c = LocalContext.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
        TopBar("Channels", onBack)
        Text("Sign in to each one once. They have no icon anywhere else: everything they receive comes to your Inbox.", Modifier.padding(top = 8.dp, bottom = 18.dp), style = Body.copy(color = C.muted))
        key(refresh) {
            Catalog.channels.forEach { app ->
                val there = Device.installed(c, app) != null
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(app, 48.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text(app.name, style = Heading)
                        Text(if (there) "On this phone" else "Not set up yet", style = Small)
                    }
                    Pill(if (there) "Open" else "Set up", !there) { open(app) }
                }
            }
        }
        Text("If a channel stays silent, open it and check that you're signed in and its notifications are on.", Modifier.padding(vertical = 18.dp), style = Small)
    }
}

// ---------- new message ----------

private fun international(c: Context, number: String): String? {
    val tm = c.getSystemService(TelephonyManager::class.java)
    val country = listOf(tm.simCountryIso, tm.networkCountryIso, Locale.getDefault().country).firstOrNull { !it.isNullOrBlank() } ?: "NL"
    return PhoneNumberUtils.formatNumberToE164(number, country.uppercase())
}

@Composable
private fun NewMessage(open: (AppEntry) -> Unit, onSent: (String) -> Unit, onBack: () -> Unit) {
    val c = LocalContext.current
    var app by remember { mutableStateOf("WhatsApp") }
    var to by remember(app == "Email") { mutableStateOf("") }
    var name by remember(app == "Email") { mutableStateOf("") }
    var subject by remember { mutableStateOf("") }
    var words by remember { mutableStateOf("") }
    var note by remember(app) { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.data?.let { uri ->
            runCatching {
                c.contentResolver.query(uri, arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.Contacts.DISPLAY_NAME), null, null, null)?.use { q ->
                    if (q.moveToFirst()) { to = q.getString(0).orEmpty(); name = q.getString(1).orEmpty() }
                }
            }.onFailure { note = "Couldn't read that contact" }
        }
    }
    fun go(i: Intent, entry: AppEntry) { if (Device.installed(c, entry) == null) open(entry) else if (runCatching { c.startActivity(i) }.isFailure) note = "Couldn't open ${entry.name}" else onBack() }
    fun send() {
        note = null
        if (app == "Slack") { open(Catalog.slack); return }
        if (app == "Messenger") { open(Catalog.messenger); return }
        if (to.isBlank()) { note = "Who is it for?"; return }
        if (app == "Email") return go(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + Uri.encode(to.trim()) + "?subject=" + Uri.encode(subject) + "&body=" + Uri.encode(words))).setPackage("com.google.android.gm"), Catalog.email)
        val number = international(c, to)
        if (number == null) { note = "That number doesn't look right. Try it with the country code, like +31."; return }
        if (app == "WhatsApp") {
            return go(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/${number.drop(1)}?text=" + Uri.encode(words))).setPackage(Device.installed(c, Catalog.whatsapp) ?: "com.whatsapp"), Catalog.whatsapp)
        }
        if (words.isBlank()) { note = "Write something first"; return }
        if (c.getSystemService(TelephonyManager::class.java).simState != TelephonyManager.SIM_STATE_READY) { note = "Text messages need a SIM card in this phone."; return }
        val ok = runCatching { c.getSystemService(SmsManager::class.java).let { it.sendMultipartTextMessage(number, null, it.divideMessage(words.trim()), null, null) } }.isSuccess
        if (ok) onSent(Inbox.startText(c, name.ifBlank { to.trim() }, words.trim())) else note = "That didn't send"
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
        TopBar("New message", onBack)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("WhatsApp", "Email", "Slack", "Text", "Messenger").forEach { Pill(it, app == it) { app = it } }
        }
        if (app != "Slack" && app != "Messenger") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Field(to, "To", if (app == "Email") "Email address" else "Phone number", Modifier.weight(1f)) { to = it; name = "" }
                Spacer(Modifier.width(10.dp))
                Pill("Contacts", false) {
                    pick.launch(Intent(Intent.ACTION_PICK).setType(if (app == "Email") ContactsContract.CommonDataKinds.Email.CONTENT_TYPE else ContactsContract.CommonDataKinds.Phone.CONTENT_TYPE))
                }
            }
            if (name.isNotBlank()) Text(name, Modifier.padding(start = 6.dp, top = 6.dp), style = Small)
            if (app == "Email") Field(subject, "Subject", "Subject", Modifier.padding(top = 10.dp)) { subject = it }
            Field(words, "Message", "Message", Modifier.padding(top = 10.dp), minHeight = 140) { words = it }
        }
        note?.let { Text(it, Modifier.padding(top = 12.dp), style = Body.copy(color = C.accent)) }
        Pill(if (app == "Text") "Send" else if (app == "Slack" || app == "Messenger") "Pick the person in $app" else "Review and send in $app", true, Modifier.padding(top = 16.dp).fillMaxWidth()) { send() }
        if (app != "Text") Text("$app only lets its own app start a conversation. Replies come back here.", Modifier.padding(vertical = 14.dp), style = Small)
    }
}
