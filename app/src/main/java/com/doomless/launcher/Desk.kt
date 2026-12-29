package com.doomless.launcher

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

// ---------- Approvals ----------

@Composable
fun ApprovalsScreen(onSignIn: () -> Unit, onBack: () -> Unit) {
    val c = LocalContext.current
    val cc = remember { Cc(c) }
    val scope = rememberCoroutineScope()
    var desk by remember { mutableStateOf<Desk?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var openId by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(Unit) {
        if (cc.signedIn) try { desk = cc.desk() } catch (e: SignedOut) { onSignIn() } catch (e: Exception) { note = e.message ?: "Couldn't reach Prasanna's Control Center" }
    }
    val open = desk?.work?.firstOrNull { it.id == openId }
    if (open != null) return WorkScreen(open, { openId = null }) { line -> note = line; desk = desk?.let { d -> d.copy(work = d.work.filter { it.id != open.id }, replies = d.replies.filter { it.taskId != open.id }) }; openId = null }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        TopBar("Approvals", onBack)
        note?.let { Text(it, Modifier.padding(vertical = 8.dp), style = Small) }
        if (!cc.signedIn) return@Column NeedsPrasanna("Work that's waiting for your yes.", onSignIn)
        val d = desk
        if (d == null) { if (note == null) Text("Loading…", Modifier.padding(top = 12.dp), style = Body.copy(color = C.muted)); return@Column }
        val (todos, work) = d.waiting.partition { it.todo }
        if (d.waiting.isEmpty() && d.replies.isEmpty()) Text("Nothing is waiting for you.", Modifier.padding(top = 12.dp), style = Body.copy(color = C.muted))
        Column(Modifier.verticalScroll(rememberScrollState())) {
            work.forEach { WorkRow(it) { note = null; openId = it.id } }
            if (todos.isNotEmpty()) Text("Only you can do these", Modifier.padding(top = 14.dp, bottom = 10.dp), style = Heading)
            todos.forEach { WorkRow(it) { note = null; openId = it.id } }
            if (d.replies.isNotEmpty()) Text("Replies from your team", Modifier.padding(top = 14.dp, bottom = 10.dp), style = Heading)
            d.replies.forEach { r ->
                Card(Modifier.padding(bottom = 12.dp)) {
                    Text("${agent(r.from)} · ${r.title}", style = Small)
                    Text(plain(r.text), Modifier.padding(vertical = 8.dp), style = Body, maxLines = 12, overflow = TextOverflow.Ellipsis)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Pill("Got it", true) { scope.launch { try { cc.seen(r.taskId); desk = d.copy(replies = d.replies - r) } catch (e: Exception) { note = e.message } } }
                        if (d.work.any { it.id == r.taskId }) Pill("Answer", false) { note = null; openId = r.taskId }
                    }
                }
            }
        }
    }
}

fun agent(id: String) = when (id) {
    "chief-of-staff" -> "Chief of Staff"; "designer" -> "Graphic Designer"; "video-editor" -> "Video Editor"; "organic-social" -> "Organic Social"; "email" -> "Email"
    "cro" -> "Website"; "paid-strategist" -> "Paid Strategist"; "media-buyer" -> "Media Buyer"; "scout" -> "Ads Radar"; "fred" -> "For you"; "gabriel" -> "Gabriel"; else -> "Team"
}
private fun status(w: Work) = when (w.status) { "needs_fred" -> "Waiting for you"; "inbox", "planned" -> "Queued"; "in_progress" -> "Being made"; "in_review" -> "Being checked"; "approved" -> "Approved"; "done" -> "Done"; else -> "Dropped" }

@Composable
fun WorkRow(w: Work, onOpen: () -> Unit) = Card(Modifier.padding(bottom = 12.dp).clickable(onClick = onOpen)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(if (w.waiting) agent(w.agent) else status(w), style = Small.copy(color = if (w.waiting) C.accent else C.muted))
            Text(w.title, Modifier.padding(top = 4.dp), style = Heading.copy(fontSize = 17.sp), maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
        w.assets.firstOrNull { it.kind == "image" }?.let { WebImage(it.url, it.label, Modifier.padding(start = 14.dp).size(72.dp).clip(RoundedCornerShape(16.dp))) }
    }
}

/** One piece of work: what it looks like, and what you can do with it. */
@Composable
fun WorkScreen(w: Work, onBack: () -> Unit, onDecided: (String) -> Unit) {
    val c = LocalContext.current
    val cc = remember { Cc(c) }
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var writing by remember { mutableStateOf(false) }
    var words by remember { mutableStateOf("") }
    var note by remember { mutableStateOf<String?>(null) }
    var playing by remember { mutableStateOf<String?>(null) }
    fun act(line: String, what: suspend () -> Unit) {
        if (busy) return
        busy = true; note = null
        scope.launch { try { what(); onDecided(line) } catch (e: Exception) { note = e.message ?: "That didn't go through. Try again." }; busy = false }
    }
    playing?.let { url -> return VideoPlayer(url) { playing = null } }
    androidx.activity.compose.BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        TopBar(agent(w.agent), onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Text(w.title, Modifier.padding(vertical = 8.dp), style = Title.copy(fontSize = Heading.fontSize * 1.25f))
            w.publishAt?.let { Text((if (w.waiting) "Approve it and it goes live " else "Goes live ") + it.atZone(java.time.ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("EEEE d MMMM, HH:mm")), Modifier.padding(bottom = 10.dp), style = Body.copy(color = C.accent)) }
            w.assets.filter { it.kind == "image" }.take(16).forEach { WebImage(it.url, it.label, Modifier.fillMaxWidth().heightIn(min = 160.dp).padding(bottom = 12.dp).clip(RoundedCornerShape(20.dp)), ContentScale.FillWidth) }
            w.assets.filter { it.kind == "video" }.forEach { v -> Pill("Watch ${v.label.take(40)}", false, Modifier.padding(bottom = 12.dp)) { playing = v.url } }
            w.caption?.let { Text("Caption", style = Small.copy(color = C.accent)); Text(it, Modifier.padding(top = 4.dp, bottom = 16.dp), style = Body) }
            w.links.filter { !it.url.contains("#task-") }.forEach { l -> Pill(l.label.take(44), false, Modifier.padding(bottom = 10.dp)) { Device.link(c, l.url) } }
            Text(plain(w.text), Modifier.padding(bottom = 16.dp), style = Body)
        }
        note?.let { Text(it, Modifier.padding(top = 8.dp), style = Small.copy(color = C.accent)) }
        val yours = w.waiting && !w.todo
        if (writing) {
            Field(words, if (yours) "What should change" else "Your note", if (yours) "What should change?" else "Write a note", Modifier.padding(top = 10.dp), minHeight = 96) { words = it }
            Row(Modifier.padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(if (busy) "Sending…" else if (yours) "Send back" else "Send", words.isNotBlank()) {
                    if (words.isNotBlank()) if (yours) act("Sent back with your note.") { cc.verdict(w.id, "edit", words.trim()) } else act("Sent.") { cc.comment(w.id, words.trim()) }
                }
                if (yours) Pill("Drop it", false) { if (words.isBlank()) note = "Say why in a few words, so the team learns." else act("Dropped.") { cc.verdict(w.id, "kill", words.trim()) } }
                Pill("Cancel", false) { writing = false; note = null }
            }
        } else Row(Modifier.padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            when {
                yours -> { Pill(if (busy) "Approving…" else "Approve", true, Modifier.weight(1f)) { act("Approved. The team has it.") { cc.verdict(w.id, "approve", null) } }; Pill("Ask for changes", false, Modifier.weight(1f)) { writing = true } }
                w.waiting -> { Pill(if (busy) "Saving…" else "I did this", true, Modifier.weight(1f)) { act("Done. The team knows.") { cc.done(w.id, "") } }; Pill("Reply", false, Modifier.weight(1f)) { writing = true } }
                else -> Pill("Add a note", false, Modifier.weight(1f)) { writing = true }
            }
        }
    }
}

/** The team writes in markdown; the phone shows it without the marks. */
fun plain(md: String) = md.lines().joinToString("\n") { it.replace(Regex("^\\s*#{1,6}\\s*"), "").replace(Regex("^\\s*[-*]\\s+"), "•  ").replace(Regex("^>\\s?"), "") }
    .replace("**", "").replace("`", "").replace(Regex("\\[([^\\]]+)]\\(([^)]+)\\)"), "$1").replace(Regex("\n{3,}"), "\n\n").trim()

// ---------- Morning brief ----------

data class Brief(val first: String, val go: Screen?, val lines: List<String>)

object Briefs {
    fun make(d: Desk, days: List<Day>, target: Double?, today: LocalDate = LocalDate.now()): Brief {
        val light = Numbers.monthLight(Numbers.sum(days, "sales", today.withDayOfMonth(1), today), target, today)
        val (todos, work) = d.waiting.partition { it.todo }
        val first = when {
            todos.isNotEmpty() -> "Your team is stuck on you: ${todos.first().title.trim().trimEnd('.')}." to Screen.Approvals
            work.isNotEmpty() -> "${work.size} piece${if (work.size == 1) "" else "s"} of work can't move until you decide." to Screen.Approvals
            light == "red" -> "Sales are behind this month's target. Look there first." to Screen.Focus
            d.newIdeas > 0 -> "Pick one new idea to test." to Screen.Radar
            else -> "Nothing needs you. Work on your goals." to null
        }
        val y = today.minusDays(1)
        val currency = days.lastOrNull()?.currency ?: "EUR"
        return Brief(first.first, first.second, listOfNotNull(
            Numbers.sum(days, "sales", y, y)?.let { s -> "Yesterday: ${money(s, currency)}" + (Numbers.sum(days, "orders", y, y)?.let { " from ${count(it)} order${if (it == 1.0) "" else "s"}" } ?: "") },
            if (light == "none") null else "This month: ${lightWord(light).lowercase()}",
            work.size.takeIf { it > 0 }?.let { "$it waiting for your yes" }, todos.size.takeIf { it > 0 }?.let { "$it only you can do" },
            d.replies.size.takeIf { it > 0 }?.let { "$it repl${if (it == 1) "y" else "ies"} from your team" }, d.newIdeas.takeIf { it > 0 }?.let { "$it new idea${if (it == 1) "" else "s"}" },
        ))
    }
}

@Composable
fun BriefScreen(go: (Screen) -> Unit, onBack: () -> Unit) {
    val c = LocalContext.current
    val cc = remember { Cc(c) }
    val store = remember { Store(c) }
    var brief by remember { mutableStateOf<Brief?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        if (cc.signedIn) try { brief = Briefs.make(cc.desk(), cc.numbers().orEmpty(), store.text("sales_target").toDoubleOrNull()) }
        catch (e: SignedOut) { go(Screen.SignIn) } catch (e: Exception) { note = "Couldn't reach Prasanna's Control Center. ${e.message ?: ""}" }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
        TopBar(LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE d MMMM")), onBack)
        if (!cc.signedIn) { NeedsPrasanna("One screen each morning: what changed, and the one thing that needs you.", { go(Screen.SignIn) }); return@Column }
        note?.let { Text(it, Modifier.padding(top = 12.dp), style = Body.copy(color = C.muted)) }
        val b = brief
        if (b == null) { if (note == null) Text("Putting it together…", Modifier.padding(top = 12.dp), style = Body.copy(color = C.muted)); return@Column }
        Text(b.first, Modifier.padding(top = 16.dp, bottom = 18.dp), style = Title)
        b.go?.let { to -> Pill("Do it now", true, Modifier.padding(bottom = 24.dp)) { go(to) } }
        b.lines.forEach { Text(it, Modifier.padding(vertical = 5.dp), style = Body) }
        val focus = remember { Focus(store) }
        focus.oneThing(LocalDate.now())?.let { Text("This week's one thing", Modifier.padding(top = 20.dp, bottom = 4.dp), style = Small.copy(color = C.accent)); Text(it, style = Body) }
        val daily = focus.habits.filter { it.days.none { d -> d == LocalDate.now() } }.map { it.name }.ifEmpty { if (focus.habits.isEmpty()) (0..2).map { store.text("daily_$it") }.filter { it.isNotBlank() } else emptyList() }
        if (daily.isNotEmpty()) {
            Text("Today, no matter what", Modifier.padding(top = 20.dp, bottom = 4.dp), style = Small.copy(color = C.accent))
            daily.forEach { Text(it, Modifier.padding(vertical = 4.dp), style = Body, maxLines = 3, overflow = TextOverflow.Ellipsis) }
        }
        Text("That's everything. Put the phone down.", Modifier.padding(vertical = 28.dp), style = Body.copy(color = C.muted))
    }
}
