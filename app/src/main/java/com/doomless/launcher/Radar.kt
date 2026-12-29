package com.doomless.launcher

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

// ---------- Ads Radar ----------

/** What to watch from day one. Added only when the owner taps. */
private data class Starter(val kind: String, val name: String, val url: String?, val why: String)
private val starters = listOf(
    Starter("reddit", "r/Biohackers", "https://www.reddit.com/r/Biohackers/", "What people ask, doubt and recommend about red light, saunas, cold and hydrogen, in their own words."),
    Starter("reddit", "r/redlighttherapy", "https://www.reddit.com/r/redlighttherapy/", "Questions and objections before buying a panel."),
    Starter("reddit", "r/Sauna", "https://www.reddit.com/r/Sauna/", "How sauna people talk about home and infrared saunas, sceptics included."),
    Starter("tiktok", "TikTok: healthy home, red light, sauna blanket, shower filter", null, "Search TikTok for these topics. Note the openings and formats of videos doing well this week."),
    Starter("ads", "Competitors' ads", null, "The brands under Competitors in the brand book: new and long-running ads in the Meta Ad Library and TrendTrack."),
    Starter("comments", "Comments on our own ads and posts", null, "Questions and objections under Prasanna's ads (Growth HQ, client prasanna) and Instagram posts. Every sceptical question is an ad idea."),
    Starter("website", "The wider internet", null, "Search the news and blogs for healthy lighting, red light, saunas, cold plunges, hydrogen water and shower filters from the last seven days."),
)
private val kinds = listOf("reddit" to "Reddit", "tiktok" to "TikTok", "ads" to "Ads", "comments" to "Comments", "youtube" to "YouTube", "podcast" to "Podcast", "newsletter" to "Newsletter", "website" to "Website")

@Composable
fun RadarScreen(onSignIn: () -> Unit, onBack: () -> Unit) {
    val c = LocalContext.current
    val cc = remember { Cc(c) }
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf<Pair<List<Idea>, List<Source>>?>(null) }
    var view by remember { mutableStateOf("New") }
    var note by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var killing by remember { mutableStateOf<Int?>(null) }
    var kind by remember { mutableStateOf("reddit") }
    var name by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { if (cc.signedIn) try { data = cc.radar() } catch (e: SignedOut) { onSignIn() } catch (e: Exception) { note = e.message } }
    fun act(line: String?, what: suspend () -> Unit) {
        if (busy) return
        busy = true; note = null
        scope.launch { try { what(); note = line; data = cc.radar() } catch (e: SignedOut) { onSignIn() } catch (e: Exception) { note = e.message ?: "That didn't go through. Try again." }; busy = false }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        TopBar("Ads Radar", onBack)
        if (!cc.signedIn) return@Column NeedsPrasanna("It reads Reddit, TikTok, competitors' ads and comments, so you never have to scroll them.", onSignIn)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("New", "Saved", "Sources").forEach { Pill(it, view == it) { view = it; note = null } } }
        note?.let { Text(it, Modifier.padding(top = 12.dp), style = Small.copy(color = C.accent)) }
        val (ideas, sources) = data ?: return@Column run { if (note == null) Text("Loading…", Modifier.padding(top = 16.dp), style = Body.copy(color = C.muted)) }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 14.dp)) {
            if (view == "Sources") {
                if (sources.isNotEmpty()) Pill(if (busy) "One moment…" else "Look now", true, Modifier.padding(bottom = 14.dp)) {
                    if (!busy) { busy = true; scope.launch { note = if (runCatching { cc.start("scout") }.getOrDefault(false)) "It's reading now. New ideas land here in about ten minutes." else "It reads by itself on Monday and Thursday morning."; busy = false } }
                }
                sources.forEach { s ->
                    Card(Modifier.padding(bottom = 10.dp)) {
                        Text(s.name, style = Heading.copy(fontSize = 17.sp))
                        Text(listOf(kinds.firstOrNull { it.first == s.kind }?.second ?: "Other", if (!s.on) "off" else if (s.read) "${s.ideas} idea${if (s.ideas == 1) "" else "s"}, ${s.approved} used" else "not read yet").joinToString(" · "), Modifier.padding(top = 2.dp, bottom = 10.dp), style = Small)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill(if (s.on) "Pause" else "Switch on", false) { act(null) { cc.switchSource(s.id, !s.on) } }; if (!s.on) Pill("Delete", false) { act(null) { cc.removeSource(s.id) } } }
                    }
                }
                val missing = starters.filter { st -> sources.none { it.name.equals(st.name, true) } }
                if (missing.isNotEmpty()) Card(Modifier.padding(bottom = 14.dp)) {
                    Text("Good places to start", Modifier.padding(bottom = 8.dp), style = Heading)
                    missing.forEach { Text(it.name, Modifier.padding(vertical = 3.dp), style = Body) }
                    Pill(if (busy) "Adding…" else "Watch these ${missing.size}", sources.isEmpty(), Modifier.padding(top = 14.dp)) { act("Watching them from the next run.") { missing.forEach { cc.addSource(it.kind, it.name, it.url, it.why) } } }
                }
                Text("Add your own", Modifier.padding(top = 8.dp, bottom = 10.dp), style = Heading)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { kinds.forEach { (id, label) -> Pill(label, kind == id) { kind = id } } }
                Field(name, "Source", when (kind) { "reddit" -> "r/something"; "tiktok" -> "@account or a topic"; "ads" -> "A brand's name"; "comments" -> "Whose comments?"; else -> "Name or link" }, Modifier.padding(top = 12.dp)) { name = it }
                Pill("Add", name.isNotBlank(), Modifier.padding(vertical = 14.dp)) {
                    if (name.isNotBlank()) act("Added.") { val n = name.trim(); cc.addSource(kind, n, if (n.startsWith("http")) n else if (kind == "reddit") "https://www.reddit.com/r/${n.substringAfterLast("r/")}/" else null, "Added by Fred on his phone: ad and content ideas for Prasanna."); name = "" }
                }
                return@Column
            }
            val list = ideas.filter { it.status == if (view == "New") "new" else "saved" }
            if (list.isEmpty()) {
                Text(if (view == "Saved") "Ideas you save for later land here." else if (sources.none { it.on }) "The radar has nothing to read yet." else "No new ideas right now.", style = Body.copy(color = C.muted))
                if (view == "New" && sources.none { it.on }) Pill("Choose what it watches", true, Modifier.padding(top = 16.dp)) { view = "Sources" }
            }
            list.forEach { i ->
                Card(Modifier.padding(bottom = 14.dp)) {
                    Text(listOfNotNull(when (i.channel) { "paid" -> "Ad"; "organic" -> "Post"; "email" -> "Email"; "site" -> "Website"; else -> null }, i.source).joinToString(" · "), style = Small)
                    Text(i.hook ?: i.title, Modifier.padding(vertical = 8.dp), style = Title.copy(fontSize = 23.sp, lineHeight = 28.sp))
                    var more by remember(i.id) { mutableStateOf(false) }
                    Text(plain(i.body), Modifier.clickable { more = !more }, style = Body, maxLines = if (more) 200 else 5, overflow = TextOverflow.Ellipsis)
                    if (more) i.claims?.let { Text("Claims check: ${plain(it)}", Modifier.padding(top = 8.dp), style = Small) }
                    i.url?.let { u -> Text("See where it came from", Modifier.clickable { Device.link(c, u) }.padding(vertical = 10.dp), style = Body.copy(color = C.accent)) }
                    if (killing == i.id) {
                        Text("Why not? The radar learns from it.", Modifier.padding(top = 10.dp, bottom = 8.dp), style = Small)
                        listOf(listOf("Too generic", "Off brand"), listOf("Done before", "Risky claim", "Wrong time")).forEach { row -> Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEach { why -> Pill(why, false) { killing = null; act("Passed.") { cc.judge(i.id, "kill", why) } } } } }
                    } else Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill("Use it", true) { act("Your Chief of Staff is getting it made.") { cc.judge(i.id, "approve") } }
                        if (i.status == "new") Pill("Save", false) { act("Saved.") { cc.judge(i.id, "save") } }
                        Pill("Pass", false) { killing = i.id }
                    }
                }
            }
        }
    }
}

// ---------- Social ----------

@Composable
fun SocialScreen(onSignIn: () -> Unit, onBack: () -> Unit) {
    val c = LocalContext.current
    val cc = remember { Cc(c) }
    val store = remember { Store(c) }
    val scope = rememberCoroutineScope()
    var view by remember { mutableStateOf("Post") }
    var social by remember { mutableStateOf<Social?>(null) }
    var state by remember { mutableStateOf("loading") } // loading | on | off | failed
    var note by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var file by remember { mutableStateOf<Uri?>(null) }
    var caption by remember { mutableStateOf(store.text("caption")) }
    var sure by remember { mutableStateOf(false) }
    var answering by remember { mutableStateOf<String?>(null) }
    var words by remember { mutableStateOf("") }
    suspend fun load() { val s = cc.social(); social = s; state = if (s == null) "off" else "on" }
    LaunchedEffect(Unit) { if (cc.signedIn) try { load() } catch (e: SignedOut) { onSignIn() } catch (e: Exception) { state = "failed"; note = e.message } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { if (it != null) { file = it; sure = false } }
    fun send(doing: String, what: suspend (Asset, Boolean) -> String) {
        val f = file ?: return
        if (busy != null) return
        busy = doing; note = null; sure = false
        scope.launch {
            try {
                val video = c.contentResolver.getType(f)?.startsWith("video/") == true
                val up = if (video) cc.upload(f) else cc.uploadPhoto(f)
                note = what(up, video); file = null; caption = ""; store.setText("caption", "")
            } catch (e: SignedOut) { onSignIn() }
            catch (e: java.net.SocketTimeoutException) { note = "No answer yet, so it may have gone through. Check Results before you try again." }
            catch (e: Exception) { note = "Nothing was posted. ${e.message ?: ""}" }
            busy = null
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        TopBar("Social", onBack)
        if (!cc.signedIn) return@Column NeedsPrasanna("Post, see how it did and answer people, without ever opening a feed.", onSignIn)
        val open = social?.comments?.count { !it.answered } ?: 0
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("Post", "Results", "Comments").forEach { v -> Pill(if (v == "Comments" && open > 0) "Comments $open" else v, view == v) { view = v; note = null } } }
        note?.let { Text(it, Modifier.padding(top = 12.dp), style = Small.copy(color = C.accent)) }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 14.dp, bottom = 20.dp)) {
            if (view != "Post" && state != "on") {
                Text(when (state) { "loading" -> "Loading…"; "off" -> "Instagram isn't connected yet. Once it is, your results and comments show up here."; else -> "Couldn't get this from Instagram just now." }, style = Body.copy(color = C.muted))
                return@Column
            }
            when (view) {
                "Post" -> {
                    Card(Modifier.clickable { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }) {
                        Text(if (file == null) "Pick a photo or video" else "Ready. Tap to change it", style = Heading)
                        Text("One photo, or a video under 40 MB", Modifier.padding(top = 4.dp), style = Small)
                    }
                    Field(caption, "Caption", "Write the caption", Modifier.padding(top = 12.dp), minHeight = 130) { caption = it; store.setText("caption", it) }
                    Text("${caption.length} of 2,200", Modifier.padding(top = 6.dp, bottom = 14.dp), style = Small.copy(color = if (caption.length > 2200) C.accent else C.muted))
                    val ready = file != null && caption.length <= 2200 && busy == null
                    if (busy != null) Text(busy!!, style = Body.copy(color = C.accent))
                    else if (sure) Card {
                        Text("Post this to @${social?.name} now? Everyone can see it straight away.", style = Body)
                        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Pill("Post it", true) { send("Posting. A video can take two minutes.") { up, _ -> cc.post(up, caption.trim()); runCatching { load() }; "It's live on Instagram." } }
                            Pill("Not yet", false) { sure = false }
                        }
                    } else {
                        if (state == "on") Pill("Post to Instagram now", ready, Modifier.fillMaxWidth().padding(bottom = 10.dp)) { if (ready) sure = true }
                        Pill("Let Organic Social schedule it", ready && state != "on", Modifier.fillMaxWidth()) {
                            if (ready) send("Sending…") { up, video ->
                                cc.request("organic-social", "Schedule this post: ${if (caption.isBlank()) "new ${if (video) "video" else "photo"}" else headline(caption)}", "Fred made this post on his phone. Schedule this exact ${if (video) "video as a Reel" else "photo"} on Instagram at the next good time, with this caption word for word${if (caption.isBlank()) " (there is none yet: write one and send it for approval)" else ""}.\n\n${caption.trim()}", listOf(up))
                                "Sent. Organic Social schedules it and tells you when it goes live."
                            }
                        }
                    }
                    Text("Instagram only for now: it's the one network Prasanna has connected.", Modifier.padding(top = 14.dp), style = Small)
                }
                "Results" -> social?.let { s ->
                    Text(count(s.followers.toDouble()), style = Title.copy(fontSize = 38.sp, lineHeight = 44.sp)); Text("followers on @${s.name}", Modifier.padding(bottom = 16.dp), style = Small)
                    if (s.posts.isEmpty()) Text("Nothing posted yet.", style = Body.copy(color = C.muted))
                    s.posts.forEach { p ->
                        Card(Modifier.padding(bottom = 12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                p.image?.let { WebImage(it, "Post", Modifier.padding(end = 14.dp).size(64.dp).clip(RoundedCornerShape(14.dp))) }
                                Column { Text(p.caption.lineSequence().firstOrNull()?.ifBlank { null } ?: "No caption", style = Body, maxLines = 2, overflow = TextOverflow.Ellipsis); Text("${if (p.kind == "reel") "Reel" else "Post"} · ${p.at}", style = Small) }
                            }
                            Row(Modifier.padding(top = 12.dp)) { listOf("Reach" to p.reach, "Likes" to p.likes, "Saves" to p.saved, "Comments" to p.comments).forEach { (n, v) -> Column(Modifier.weight(1f)) { Text(n, style = Small); Text(v?.let { count(it.toDouble()) } ?: "–", style = Heading.copy(fontSize = 17.sp)) } } }
                        }
                    }
                }
                else -> social?.let { s ->
                    if (open == 0) Text("Everyone has an answer.", Modifier.padding(bottom = 14.dp), style = Body.copy(color = C.muted))
                    s.comments.filter { !it.answered }.forEach { m ->
                        Card(Modifier.padding(bottom = 12.dp)) {
                            Text("@${m.who} on “${m.post.ifBlank { "a post" }}”", style = Small, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(m.text, Modifier.padding(vertical = 8.dp), style = Body)
                            if (answering == m.id) {
                                Field(words, "Answer", "Everyone can read your answer", minHeight = 80) { words = it }
                                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Pill(busy ?: "Send", words.isNotBlank()) {
                                        if (words.isNotBlank() && busy == null) { busy = "Sending…"; note = null; scope.launch {
                                            try { cc.answer(m.id, words.trim()); social = s.copy(comments = s.comments.map { if (it.id == m.id) it.copy(answered = true) else it }); answering = null; words = ""; note = "Answered @${m.who}." }
                                            catch (e: Exception) { note = e.message ?: "That didn't send. Try again." }
                                            busy = null
                                        } }
                                    }
                                    Pill("Cancel", false) { answering = null }
                                }
                            } else Pill("Answer", false) { answering = m.id; words = "" }
                        }
                    }
                }
            }
        }
    }
}
