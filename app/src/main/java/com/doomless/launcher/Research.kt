package com.doomless.launcher

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

data class Finding(val id: Int, val product: String, val kind: String, val title: String, val detail: String, val quote: String?, val evidence: String?, val source: String, val url: String, val use: String?, val status: String)
data class Issue(val week: LocalDate, val headline: String, val summary: String, val read: List<String>, val missed: List<String>, val findings: List<Finding>) {
    val name: String get() = "Week of ${week.format(DateTimeFormatter.ofPattern("d MMMM"))}"
}

private val groups = listOf("pain" to "Pains", "want" to "Wants", "objection" to "Objections", "question" to "Questions", "science" to "Science", "trend" to "Trends")
private fun one(kind: String) = groups.firstOrNull { it.first == kind }?.second?.removeSuffix("s") ?: "Finding"

/** The weekly issue: what people say about products like ours, and what studies find. */
@Composable
fun ResearchTab(refresh: Int, onSignIn: () -> Unit) = Page {
    val c = LocalContext.current
    val cc = remember { Cc(c) }
    val store = remember { Store(c) }
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf<Pair<List<Issue>, List<Pair<Int, String>>>?>(null) }
    var state by remember { mutableStateOf("Loading…") }
    var week by remember { mutableStateOf<LocalDate?>(null) }
    var kind by remember { mutableStateOf<String?>(null) }
    var product by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf(store.text("research_ask")) }
    var all by remember { mutableStateOf(false) }
    var connected by remember(refresh) { mutableStateOf(cc.signedIn) }
    suspend fun load() { val r = cc.research(); data = r; if (r == null) state = "Research switches on with the next Control Center update." }
    LaunchedEffect(refresh, connected) {
        if (connected) try { load() } catch (e: SignedOut) { connected = false } catch (e: Exception) { state = "Couldn't reach Prasanna's Control Center. Open this tab again in a moment." }
    }
    fun act(done: String, what: suspend () -> Unit) {
        if (busy) return
        busy = true; note = null
        scope.launch { try { what(); note = done; load() } catch (e: SignedOut) { connected = false } catch (e: Exception) { note = e.message ?: "That didn't go through. Try again." }; busy = false }
    }
    Text("Research", Modifier.padding(bottom = 14.dp), style = Title)
    if (!connected) return@Page NeedsPrasanna("Every Monday: what people say about products like yours, and what new studies find.", onSignIn)
    val (issues, waiting) = data ?: return@Page Text(state, style = Body.copy(color = C.muted))
    val issue = issues.firstOrNull { it.week == week } ?: issues.firstOrNull()
    if (issue == null) Text("The first issue arrives Monday morning. Tell it below what you want to know.", Modifier.padding(bottom = 18.dp), style = Body.copy(color = C.muted))
    else {
        if (issues.size > 1) Row(Modifier.padding(bottom = 14.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            issues.forEach { i -> Pill(i.week.format(DateTimeFormatter.ofPattern("d MMM")), i.week == issue.week) { week = i.week; kind = null; product = null } }
        }
        Card(Modifier.padding(bottom = 14.dp)) {
            Text(issue.name, style = Small.copy(color = C.accent))
            Text(issue.headline, Modifier.padding(vertical = 8.dp), style = Title.copy(fontSize = 24.sp, lineHeight = 29.sp))
            Text(issue.summary, style = Body)
            Text((if (issue.read.isEmpty()) "" else "Read: ${issue.read.joinToString(", ")}. ") + (if (issue.missed.isEmpty()) "" else "Not read: ${issue.missed.joinToString(", ")}."), Modifier.padding(top = 12.dp), style = Small)
        }
        val live = issue.findings.filter { it.status != "hidden" }
        Row(Modifier.padding(bottom = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("All", kind == null) { kind = null }
            groups.filter { g -> live.any { it.kind == g.first } }.forEach { (id, name) -> Pill(name, kind == id) { kind = id } }
        }
        val products = live.map { it.product }.distinct()
        if (products.size > 1) Row(Modifier.padding(bottom = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            products.forEach { p -> Pill(p, product == p) { product = if (product == p) null else p } }
        }
        note?.let { Text(it, Modifier.padding(vertical = 6.dp), style = Small.copy(color = C.accent)) }
        val shown = live.filter { (kind == null || it.kind == kind) && (product == null || it.product == product) }
        if (shown.isEmpty()) Text("Nothing here with both of those chosen.", Modifier.padding(vertical = 12.dp), style = Body.copy(color = C.muted))
        shown.take(if (all) 99 else 6).forEach { f ->
            Card(Modifier.padding(top = 6.dp, bottom = 8.dp)) {
                Text("${one(f.kind)} · ${f.product}", style = Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(f.title, Modifier.padding(vertical = 6.dp), style = Heading)
                f.quote?.let { Text("“$it”", Modifier.padding(bottom = 8.dp), style = Body.copy(color = C.accent)) }
                Text(f.detail, style = Body)
                f.evidence?.let { Text(it, Modifier.padding(top = 6.dp), style = Small) }
                f.use?.let { Text("Use it: $it", Modifier.padding(top = 10.dp), style = Body) }
                Text("From ${f.source}", Modifier.clickable { Device.link(c, f.url) }.padding(vertical = 10.dp), style = Small.copy(color = C.accent))
                if (f.status == "used") Text("Your Chief of Staff has it.", style = Small.copy(color = C.good))
                else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Make something from it", true) { act("Your Chief of Staff is getting it made.") { cc.useFinding(f.id) } }
                    Pill("Hide", false) { act("Hidden.") { cc.hideFinding(f.id) } }
                }
            }
        }
        if (!all && shown.size > 6) Pill("Show ${shown.size - 6} more", false, Modifier.padding(vertical = 8.dp)) { all = true }
    }
    Text("For next week", Modifier.padding(top = 18.dp, bottom = 4.dp), style = Heading)
    Text("Ask a question, or paste a Reddit thread, comments or a link.", Modifier.padding(bottom = 10.dp), style = Small)
    Field(ask, "For next week", "Like: why do people return red light panels?", minHeight = 96) { ask = it; store.setText("research_ask", it) }
    Pill(if (busy) "One moment…" else "Add", ask.isNotBlank(), Modifier.padding(vertical = 12.dp)) { if (ask.isNotBlank()) act("Added. Monday's issue covers it.") { cc.askResearch(ask.trim()); ask = ""; store.setText("research_ask", "") } }
    note?.let { Text(it, Modifier.padding(bottom = 10.dp), style = Small.copy(color = C.accent)) }
    waiting.forEach { (id, words) ->
        Card(Modifier.padding(bottom = 8.dp)) {
            Text(words, style = Body, maxLines = 4, overflow = TextOverflow.Ellipsis)
            Pill("Remove", false, Modifier.padding(top = 10.dp)) { act("Removed.") { cc.dropAsk(id) } }
        }
    }
    Spacer(Modifier.height(16.dp))
}
