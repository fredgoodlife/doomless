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
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter

// ---------- Approvals ----------

@Composable
fun ApprovalsScreen(onSignIn: () -> Unit, onBack: () -> Unit) {
    val c = LocalContext.current
    val hq = remember { Hq(c) }
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf<List<Approval>?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var openId by remember { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (hq.signedIn) try { list = hq.approvals() } catch (e: SignedOut) { onSignIn() } catch (e: Exception) { note = e.message ?: "Couldn't reach Growth HQ" }
    }
    val open = list?.firstOrNull { it.id == openId }
    androidx.activity.compose.BackHandler(open != null) { openId = null }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        TopBar(if (open != null) open.client else "Approvals", { if (open != null) openId = null else onBack() })
        note?.let { Text(it, Modifier.padding(vertical = 8.dp), style = Small) }
        if (!hq.signedIn) return@Column NeedsHq("Work that's waiting for your yes, from Growth HQ.", onSignIn)
        if (open != null) {
            ApprovalDetail(open, busy) { verdict, words ->
                if (busy) return@ApprovalDetail
                busy = true
                scope.launch {
                    try {
                        hq.verdict(open.id, verdict, words)
                        list = list?.filter { it.id != open.id }; openId = null
                        note = if (verdict == "approve") "Approved. The team has it." else "Sent back with your note."
                    } catch (e: Exception) { note = e.message ?: "That didn't go through. Try again." }
                    busy = false
                }
            }
            return@Column
        }
        val l = list
        if (l == null) { if (note == null) Text("Loading…", Modifier.padding(top = 12.dp), style = Body.copy(color = C.muted)); return@Column }
        if (l.isEmpty()) Text("Nothing is waiting for you.", Modifier.padding(top = 12.dp), style = Body.copy(color = C.muted))
        Column(Modifier.verticalScroll(rememberScrollState())) {
            l.forEach { a ->
                Card(Modifier.padding(bottom = 12.dp).clickable { note = null; openId = a.id }) {
                    Text("${a.client} · ${role(a.role)}", style = Small)
                    Text(a.title, Modifier.padding(top = 4.dp), style = Heading)
                    if (a.images.isNotEmpty() || a.videos > 0) Text(listOfNotNull(a.images.size.takeIf { it > 0 }?.let { "$it image${if (it == 1) "" else "s"}" }, a.videos.takeIf { it > 0 }?.let { "$it video${if (it == 1) "" else "s"}" }).joinToString(", "), Modifier.padding(top = 4.dp), style = Small)
                }
            }
        }
    }
}

private fun role(r: String) = when {
    r.startsWith("strategist") -> "Strategist"; r.startsWith("designer") -> "Designer"; r.startsWith("video_editor") -> "Video editor"
    r == "media_buyer" -> "Media buyer"; r == "landing_pages" -> "Landing pages"; else -> "Team"
}

@Composable
private fun ColumnScope.ApprovalDetail(a: Approval, busy: Boolean, onVerdict: (String, String?) -> Unit) {
    val c = LocalContext.current
    var changing by remember { mutableStateOf(false) }
    var words by remember { mutableStateOf("") }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        Text(a.title, Modifier.padding(vertical = 8.dp), style = Title.copy(fontSize = Heading.fontSize * 1.25f))
        a.images.take(12).forEach { HqImage("/api/outputs/$it/raw", "Ad to approve", Modifier.fillMaxWidth().heightIn(min = 200.dp).padding(bottom = 12.dp).clip(RoundedCornerShape(20.dp)), ContentScale.FillWidth) }
        if (a.videos > 0) Pill("Watch in Growth HQ", false, Modifier.padding(bottom = 12.dp)) { Device.link(c, "${Store(c).hqUrl}/#c/${a.clientId}/approvals") }
        Text(plain(a.text), Modifier.padding(bottom = 16.dp), style = Body)
    }
    if (changing) {
        Field(words, "What should change", "What should change?", minHeight = 96) { words = it }
        Row(Modifier.padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill(if (busy) "Sending…" else "Send back", words.isNotBlank()) { if (words.isNotBlank()) onVerdict("changes", words.trim()) }
            Pill("Cancel", false) { changing = false }
        }
    } else Row(Modifier.padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Pill(if (busy) "Approving…" else "Approve", true, Modifier.weight(1f)) { onVerdict("approve", null) }
        Pill("Ask for changes", false, Modifier.weight(1f)) { changing = true }
    }
}

/** Growth HQ writes in markdown; the phone shows it without the marks. */
fun plain(md: String) = md.lines().joinToString("\n") { it.replace(Regex("^\\s*#{1,6}\\s*"), "").replace(Regex("^\\s*[-*]\\s+"), "•  ").replace(Regex("^>\\s?"), "") }
    .replace("**", "").replace("`", "").replace(Regex("\\[([^\\]]+)]\\(([^)]+)\\)"), "$1").replace(Regex("\n{3,}"), "\n\n").trim()

// ---------- Morning brief ----------

data class Brief(val first: String, val lines: List<Pair<ClientResult, String>>, val waiting: Int)

object Briefs {
    private val rank = mapOf("red" to 0, "amber" to 1, "green" to 2)
    fun make(results: List<ClientResult>, waiting: Int): Brief {
        val lines = results.map { r -> r to if (r.salesMissing) "Store sales aren't reaching Growth HQ. Fix that before judging the numbers." else r.reasons.firstOrNull() ?: lightWord(r.light) }
        val broken = results.firstOrNull { it.salesMissing }
        val worst = results.filter { !it.salesMissing && it.light in rank }.minByOrNull { rank.getValue(it.light) }
        val first = when {
            worst?.light == "red" -> "Start with ${worst.name}: it's off track."
            broken != null -> "Get ${broken.name}'s store sales flowing again."
            waiting > 0 -> "$waiting piece${if (waiting == 1) "" else "s"} of work can't move until you approve ${if (waiting == 1) "it" else "them"}."
            worst?.light == "amber" -> "Keep an eye on ${worst.name}."
            else -> "Nothing needs you. Work on your goals."
        }
        return Brief(first, lines, waiting)
    }
}

@Composable
fun BriefScreen(go: (Screen) -> Unit, onBack: () -> Unit) {
    val c = LocalContext.current
    val hq = remember { Hq(c) }
    val store = remember { Store(c) }
    var brief by remember { mutableStateOf<Brief?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        if (hq.signedIn) try { brief = Briefs.make(hq.results(), runCatching { hq.approvals().size }.getOrDefault(0)) }
        catch (e: SignedOut) { go(Screen.SignIn) } catch (e: Exception) { note = "Couldn't reach Growth HQ. ${e.message ?: ""}" }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
        TopBar(LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE d MMMM")), onBack)
        if (!hq.signedIn) { NeedsHq("One screen each morning: what changed, and the one thing that needs you.", { go(Screen.SignIn) }); return@Column }
        note?.let { Text(it, Modifier.padding(top = 12.dp), style = Body.copy(color = C.muted)) }
        val b = brief
        if (b == null) { if (note == null) Text("Putting it together…", Modifier.padding(top = 12.dp), style = Body.copy(color = C.muted)); return@Column }
        Text(b.first, Modifier.padding(top = 16.dp, bottom = 28.dp), style = Title)
        b.lines.forEach { (r, line) ->
            Row(Modifier.padding(bottom = 18.dp)) {
                Box(Modifier.padding(top = 7.dp).size(12.dp).background(lightColor(r.light), CircleShape))
                Column(Modifier.padding(start = 14.dp)) {
                    Text("${r.name}: ${lightWord(r.light).lowercase()}", style = Heading)
                    Text(line, style = Body.copy(color = C.muted))
                }
            }
        }
        if (b.waiting > 0) Pill("${b.waiting} waiting for your approval", true, Modifier.padding(bottom = 24.dp)) { go(Screen.Approvals) }
        val daily = (0..2).map { store.text("daily_$it") }.filter { it.isNotBlank() }
        if (daily.isNotEmpty()) {
            Text("Today, no matter what", Modifier.padding(bottom = 6.dp), style = Small.copy(color = C.accent))
            daily.forEach { Text(it, Modifier.padding(vertical = 4.dp), style = Body, maxLines = 3, overflow = TextOverflow.Ellipsis) }
        }
        Text("That's everything. Put the phone down.", Modifier.padding(vertical = 28.dp), style = Body.copy(color = C.muted))
    }
}
