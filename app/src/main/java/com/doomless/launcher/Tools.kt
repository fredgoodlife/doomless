package com.doomless.launcher

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.abs

// ---------- Ads Tinder ----------

enum class Who { Women, Men }
enum class Age(val label: String) { Young("18–34"), Mid("35–54"), Older("55+") }

data class Ad(
    val id: String, val brand: String, val format: String, val hook: String, val why: String,
    val who: Set<Who>, val ages: Set<Age>, val from: Long, val to: Long,
)

private val all = Who.entries.toSet()

/** Invented brands and ads, so the swiping can be tested before live ad data is connected. */
val sampleAds = listOf(
    Ad("a1", "Mossline", "Talking head", "I stopped buying three serums. Here's the one I kept.", "Opens on a decision the viewer is already weighing up.", setOf(Who.Women), setOf(Age.Young, Age.Mid), 0xFF5B3A4E, 0xFF1E1720),
    Ad("a2", "Harbour Oats", "Split screen", "Your breakfast vs. mine, at 11am.", "The comparison lands before a word is read.", all, setOf(Age.Young, Age.Mid), 0xFF6B4A1E, 0xFF1F1810),
    Ad("a3", "Tallow & Pine", "Founder story", "Nobody would make this soap, so I did it in my garage.", "Origin story earns attention before the pitch.", setOf(Who.Men), setOf(Age.Mid, Age.Older), 0xFF2F4A3A, 0xFF131B17),
    Ad("a4", "Stillwater", "Text on screen", "3 things I wish I knew about sleep at 45.", "Calls out the exact age, so the right people stop.", all, setOf(Age.Mid, Age.Older), 0xFF27395E, 0xFF11151F),
    Ad("a5", "Fernwick", "Unboxing", "My sister sent me this and I'm annoyed she was right.", "Feels like a message from a friend, not a brand.", setOf(Who.Women), setOf(Age.Mid, Age.Older), 0xFF6A2F2F, 0xFF1F1212),
    Ad("a6", "Pacer Club", "Street interview", "How many press-ups can you do right now?", "Asks a question viewers answer in their head.", setOf(Who.Men), setOf(Age.Young), 0xFF7A3B14, 0xFF20140D),
    Ad("a7", "Loft Linen", "Demo", "One sheet. Five nights. No ironing.", "The whole promise fits in six words.", all, setOf(Age.Young, Age.Mid, Age.Older), 0xFF4A4A40, 0xFF171714),
    Ad("a8", "Bramble Tea", "Static", "The 4pm biscuit is a habit, not a need.", "Names a daily moment instead of a product benefit.", setOf(Who.Women), setOf(Age.Young, Age.Mid, Age.Older), 0xFF4B2B55, 0xFF18111B),
    Ad("a9", "Northfold", "Before and after", "Same desk. Same chair. Different back.", "Shows the change without claiming a cure.", setOf(Who.Men), setOf(Age.Mid, Age.Older), 0xFF1F4C55, 0xFF0F1A1D),
    Ad("a10", "Pocket Garden", "Time lapse", "I forgot about it for 12 days. Look.", "The payoff is promised in the first line.", all, setOf(Age.Young, Age.Older), 0xFF35561F, 0xFF141B0F),
)

/** One card in the deck, real or sample. */
data class DeckCard(
    val key: String, val brand: String, val format: String, val hook: String, val why: String,
    val from: Long, val to: Long, val real: SwipeCard? = null,
)
private fun Ad.card() = DeckCard(id, brand, format, hook, why, from, to)
private fun SwipeCard.card() = DeckCard("$id", brand, listOfNotNull(days?.let { "$it days live" }, reach).joinToString(" · ").ifEmpty { type },
    headline ?: body?.take(120) ?: brand, why ?: "", 0xFF1C1F23, 0xFF0F1113, this)

@Composable
fun AdsScreen(onSignIn: () -> Unit, onBack: () -> Unit) {
    val c = LocalContext.current
    if (Hq(c).signedIn) RealAds(onSignIn, onBack) else SampleAds(onSignIn, onBack)
}

@Composable
private fun RealAds(onSignIn: () -> Unit, onBack: () -> Unit) {
    val c = LocalContext.current
    val hq = remember { Hq(c) }
    val scope = rememberCoroutineScope()
    val names = remember { hq.cached()?.second?.associate { it.id to it.name }.orEmpty() }
    var client by remember { mutableStateOf(Catalog.clients.first()) }
    var cards by remember(client) { mutableStateOf<List<SwipeCard>?>(null) }
    var note by remember(client) { mutableStateOf<String?>(null) }
    var last by remember(client) { mutableStateOf<SwipeCard?>(null) }
    var playing by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(client) {
        try { cards = hq.deck(client) } catch (e: SignedOut) { onSignIn() } catch (e: Exception) { note = e.message ?: "Couldn't load the ads" }
    }
    playing?.let { url -> return VideoPlayer(url) { playing = null } }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        TopBar("Ads Tinder", onBack)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Catalog.clients.forEach { id -> Pill(names[id] ?: id, client == id) { client = id } }
        }
        note?.let {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(it, Modifier.weight(1f), style = Small)
                last?.let { card ->
                    Text("Undo", Modifier.clickable {
                        scope.launch {
                            try { hq.swipe(card.id, "undo"); last = null; note = null; cards = hq.deck(client) } catch (e: Exception) { note = e.message }
                        }
                    }.padding(12.dp), style = Body.copy(color = C.accent))
                }
            }
        }
        val list = cards
        if (list == null) { if (note == null) Text("Loading ads…", Modifier.padding(top = 20.dp), style = Body.copy(color = C.muted)); return@Column }
        key(list) {
            Deck(
                list.map { it.card() },
                onVerdict = { card, like ->
                    val ad = card.real!!
                    last = null; note = null
                    scope.launch {
                        try {
                            val n = hq.swipe(ad.id, if (like) "like" else "pass")
                            if (like) note = if (n > 0) "Liked. $n strategist${if (n == 1) " is" else "s are"} briefing it now." else "Liked. No strategist is switched on to brief it."
                            else { note = "Passed on ${ad.brand}."; last = ad }
                        } catch (e: Exception) { note = "That swipe didn't reach Growth HQ, so the ad will come back. ${e.message ?: ""}" }
                    }
                },
                onOpen = { card -> val ad = card.real!!; if (ad.type == "video" && ad.media != null) playing = ad.media else Device.link(c, ad.url) },
                done = { Text("You're through the deck.", style = Title); Text("New ads arrive Monday, Wednesday and Friday morning.", Modifier.padding(top = 8.dp), style = Body.copy(color = C.muted)) },
            )
        }
    }
}

@Composable
private fun VideoPlayer(url: String, onClose: () -> Unit) {
    var failed by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(onBack = onClose)
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        TopBar("Ad", onClose)
        if (failed) Text("This video isn't available any more.", Modifier.padding(top = 20.dp), style = Body.copy(color = C.muted))
        else Box(Modifier.weight(1f).fillMaxWidth().padding(bottom = 20.dp), Alignment.Center) {
            androidx.compose.ui.viewinterop.AndroidView({ ctx ->
                android.widget.VideoView(ctx).apply {
                    setVideoURI(android.net.Uri.parse(url))
                    setMediaController(android.widget.MediaController(ctx).also { it.setAnchorView(this) })
                    setOnErrorListener { _, _, _ -> failed = true; true }
                    setOnPreparedListener { start() }
                }
            }, onRelease = { it.stopPlayback() })
        }
    }
}

@Composable
private fun SampleAds(onSignIn: () -> Unit, onBack: () -> Unit) {
    val store = Store(LocalContext.current)
    var saved by remember { mutableStateOf(store.savedAds) }
    var who by remember { mutableStateOf<Who?>(null) }
    var age by remember { mutableStateOf<Age?>(null) }
    var started by remember { mutableStateOf(false) }
    var showSaved by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        TopBar(if (showSaved) "Saved ads" else "Ads Tinder", { if (showSaved) showSaved = false else if (started) started = false else onBack() }) {
            if (!showSaved) Pill("Saved ${saved.size}", false) { showSaved = true }
        }
        when {
            showSaved -> SavedAds(sampleAds.filter { it.id in saved }) { saved = saved - it; store.savedAds = saved }
            !started -> Audience(who, age, { who = it }, { age = it }, onSignIn) { started = true }
            else -> Deck(
                sampleAds.filter { (who == null || who in it.who) && (age == null || age in it.ages) }.map { it.card() },
                onVerdict = { card, like -> if (like) { saved = saved + card.key; store.savedAds = saved } },
                done = {
                    Text("That's all of them.", style = Title)
                    Text("No endless feed here. Change the audience to see more.", Modifier.padding(top = 8.dp, bottom = 24.dp), style = Body.copy(color = C.muted))
                    Pill("Change audience", true) { started = false }
                },
            )
        }
    }
}

@Composable
private fun ColumnScope.Audience(who: Who?, age: Age?, onWho: (Who?) -> Unit, onAge: (Age?) -> Unit, onSignIn: () -> Unit, onStart: () -> Unit) {
    Spacer(Modifier.height(20.dp))
    Text("Who are you selling to?", style = Title)
    Text("You'll see the ads that group would see.", Modifier.padding(top = 8.dp, bottom = 28.dp), style = Body.copy(color = C.muted))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill("Everyone", who == null) { onWho(null) }
        Who.entries.forEach { Pill(it.name, who == it) { onWho(it) } }
    }
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill("Any age", age == null) { onAge(null) }
        Age.entries.forEach { Pill(it.label, age == it) { onAge(it) } }
    }
    Spacer(Modifier.weight(1f))
    Text("Sample ads from made-up brands. Connect Growth HQ to swipe real ones.", Modifier.clickable(onClick = onSignIn).padding(vertical = 12.dp), style = Small)
    Pill("Start swiping", true, Modifier.fillMaxWidth().padding(bottom = 20.dp), onStart)
}

@Composable
private fun ColumnScope.Deck(ads: List<DeckCard>, onVerdict: (DeckCard, Boolean) -> Unit, onOpen: ((DeckCard) -> Unit)? = null, done: @Composable ColumnScope.() -> Unit) {
    var i by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val offset = remember(i) { Animatable(Offset.Zero, Offset.VectorConverter) }
    val ad = ads.getOrNull(i)
    if (ad == null) {
        Spacer(Modifier.weight(1f))
        done()
        Spacer(Modifier.weight(1f))
        return
    }
    var leaving by remember(i) { mutableStateOf(false) }
    fun leave(save: Boolean) {
        if (leaving) return
        leaving = true
        scope.launch {
            offset.animateTo(Offset(if (save) 1500f else -1500f, offset.value.y), tween(220))
            onVerdict(ad, save)
            i++
        }
    }
    Box(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp)) {
        ads.getOrNull(i + 1)?.let { AdCard(it, Modifier.graphicsLayer { scaleX = 0.95f; scaleY = 0.95f; alpha = 0.6f }) }
        AdCard(
            ad,
            Modifier.graphicsLayer {
                translationX = offset.value.x; translationY = offset.value.y; rotationZ = offset.value.x / 60f
            }.pointerInput(i) {
                detectDragGestures(
                    onDragEnd = {
                        if (abs(offset.value.x) > size.width * 0.25f) leave(offset.value.x > 0)
                        else scope.launch { offset.animateTo(Offset.Zero) }
                    },
                    onDragCancel = { scope.launch { offset.animateTo(Offset.Zero) } },
                ) { change, drag ->
                    change.consume()
                    if (!leaving) scope.launch { offset.snapTo(offset.value + drag) }
                }
            },
            onOpen,
        )
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
        RoundButton(Icons.CROSS, "Skip", size = 68.dp) { leave(false) }
        Text("${i + 1} of ${ads.size}", style = Small.copy(fontSize = 15.sp))
        RoundButton(Icons.SAVE, "Save", accent = true, size = 68.dp) { leave(true) }
    }
}

@Composable
private fun AdCard(ad: DeckCard, modifier: Modifier, onOpen: ((DeckCard) -> Unit)? = null) = Column(
    modifier.fillMaxSize().clip(RoundedCornerShape(32.dp)).background(Brush.verticalGradient(listOf(Color(ad.from), Color(ad.to)))),
) {
    if (ad.real?.hasThumb == true) Box(Modifier.weight(1f).fillMaxWidth()) {
        HqImage("/api/swipes/${ad.real.id}/thumb", "The ad from ${ad.brand}", Modifier.fillMaxSize(), androidx.compose.ui.layout.ContentScale.Fit)
        if (onOpen != null) Box(Modifier.align(Alignment.BottomEnd).padding(16.dp)) { RoundButton(if (ad.real.type == "video") Icons.PLAY else Icons.NEXT, "Open ad", size = 56.dp) { onOpen(ad) } }
    }
    Column(if (ad.real?.hasThumb == true) Modifier.padding(22.dp) else Modifier.weight(1f).padding(26.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(ad.brand, Modifier.weight(1f), style = Heading)
            Text(ad.format, Modifier.padding(start = 10.dp), style = Small.copy(fontSize = 14.sp, color = C.ink))
        }
        if (ad.real?.hasThumb == true) Text(ad.hook, Modifier.padding(vertical = 8.dp), style = Heading, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        else {
            Spacer(Modifier.weight(1f))
            Text(ad.hook, style = Title.copy(fontSize = 34.sp, lineHeight = 39.sp), maxLines = 6, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Spacer(Modifier.weight(1f))
        }
        if (ad.why.isNotEmpty()) {
            Text("Why it works", style = Small.copy(color = C.ink.copy(alpha = 0.75f)))
            Text(ad.why, Modifier.padding(top = 4.dp), style = if (ad.real != null) Body.copy(fontSize = 15.sp, lineHeight = 21.sp) else Body, maxLines = 4, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SavedAds(ads: List<Ad>, onRemove: (String) -> Unit) {
    if (ads.isEmpty()) return Text("Swipe right on an ad and it lands here.", Modifier.padding(top = 20.dp), style = Body.copy(color = C.muted))
    Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 8.dp)) {
        ads.forEach { ad ->
            Card(Modifier.padding(bottom = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${ad.brand} · ${ad.format}", style = Small)
                        Text(ad.hook, Modifier.padding(top = 4.dp), style = Heading)
                    }
                    RoundButton(Icons.CROSS, "Remove ${ad.brand}") { onRemove(ad.id) }
                }
            }
        }
    }
}

// ---------- AI Video Editor ----------

@Composable
fun VideoScreen(onBack: () -> Unit) {
    val c = LocalContext.current
    val store = Store(c)
    var drafts by remember { mutableStateOf(store.drafts) }
    var clips by remember { mutableStateOf(emptyList<String>()) }
    var style by remember { mutableStateOf("UGC") }
    var brief by remember { mutableStateOf("") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { runCatching { c.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
        if (uris.isNotEmpty()) clips = uris.map { it.toString() }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        TopBar("AI Video Editor", onBack)
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Card(Modifier.padding(top = 8.dp).clickable { pick.launch(arrayOf("video/*")) }) {
                Text(if (clips.isEmpty()) "Pick clips" else count(clips.size, "clip"), style = Heading)
                Text(if (clips.isEmpty()) "Choose the footage to cut" else "Tap to change", style = Small.copy(fontSize = 14.sp))
            }
            Row(Modifier.padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("UGC", "Founder", "Demo").forEach { Pill(it, style == it) { style = it } }
            }
            BasicTextField(
                brief, { brief = it },
                Modifier.fillMaxWidth().semantics { contentDescription = "Describe the edit" },
                textStyle = Body, cursorBrush = SolidColor(C.accent),
                decorationBox = { inner ->
                    Box(Modifier.fillMaxWidth().heightIn(min = 150.dp).background(C.card, RoundedCornerShape(24.dp)).padding(20.dp)) {
                        if (brief.isEmpty()) Text("Describe the edit: hook, length, captions, mood", style = Body.copy(color = C.muted))
                        inner()
                    }
                },
            )
            Spacer(Modifier.height(14.dp))
            Pill("Save draft", brief.isNotBlank() || clips.isNotEmpty(), Modifier.fillMaxWidth()) {
                if (brief.isNotBlank() || clips.isNotEmpty()) {
                    drafts = listOf(Draft(style, brief.trim(), clips)) + drafts
                    store.drafts = drafts
                    brief = ""; clips = emptyList()
                }
            }
            Text("The AI edit isn't connected yet. Drafts stay on this phone until it is.", Modifier.padding(top = 12.dp, bottom = 20.dp), style = Small)
            drafts.forEachIndexed { i, d ->
                Card(Modifier.padding(bottom = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${d.style} · ${count(d.clips.size, "clip")}", style = Small)
                            if (d.brief.isNotEmpty()) Text(d.brief, Modifier.padding(top = 4.dp), style = Body)
                        }
                        RoundButton(Icons.CROSS, "Delete draft") { drafts = drafts.filterIndexed { j, _ -> j != i }; store.drafts = drafts }
                    }
                }
            }
        }
    }
}

private fun count(n: Int, noun: String) = "$n $noun${if (n == 1) "" else "s"}"

// ---------- Search ----------

@Composable
fun SearchScreen(refresh: Int, open: (AppEntry) -> Unit, onInbox: () -> Unit, onBack: () -> Unit) {
    val c = LocalContext.current
    var q by remember { mutableStateOf("") }
    var controlled by remember(refresh) { mutableStateOf(Device.inControl(c)) }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        TopBar("Everything on this phone", onBack)
        BasicTextField(
            q, { q = it }, Modifier.fillMaxWidth().semantics { contentDescription = "Search apps" },
            singleLine = true, textStyle = Body, cursorBrush = SolidColor(C.accent),
            decorationBox = { inner ->
                Box(Modifier.fillMaxWidth().height(52.dp).background(C.card, RoundedCornerShape(26.dp)).padding(horizontal = 20.dp), Alignment.CenterStart) {
                    if (q.isEmpty()) Text("Search", style = Body.copy(color = C.muted))
                    inner()
                }
            },
        )
        key(refresh) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 12.dp)) {
                val hits = Catalog.searchable.filter { it.name.contains(q.trim(), ignoreCase = true) }
                val inbox = (Catalog.channels.map { it.name } + "Inbox").any { it.contains(q.trim(), ignoreCase = true) }
                if (inbox) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onInbox).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconTile(Icons.INBOX, 44.dp, true)
                    Text("Inbox", Modifier.padding(start = 16.dp), style = Body.copy(fontSize = 17.sp))
                }
                if (hits.isEmpty() && !inbox) Text("Not on this phone.", Modifier.padding(top = 12.dp), style = Body.copy(color = C.muted))
                hits.forEach { app ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { open(app) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(app, 44.dp)
                        Text(app.name, Modifier.padding(start = 16.dp), style = Body.copy(fontSize = 17.sp))
                    }
                }
                if (q.isEmpty()) PhoneControls(controlled) { controlled = Device.inControl(c) }
            }
        }
    }
}

@Composable
private fun PhoneControls(controlled: Boolean, onChange: () -> Unit) {
    val c = LocalContext.current
    var confirm by remember { mutableStateOf(false) }
    var locked by remember { mutableStateOf(Device.storeLocked(c)) }
    Text("This phone", Modifier.padding(top = 26.dp, bottom = 6.dp), style = Heading)
    if (!controlled) return Text("Test mode: Doomless doesn't control this phone yet, so nothing is blocked.", Modifier.padding(bottom = 20.dp), style = Small)
    Text("Doomless controls this phone. Feed apps and browsers are off.", style = Small)
    UpdateControl()
    Control(if (locked) "App store locked" else "App store open", if (locked) "Nothing can be installed or updated until you unlock it." else "Lock it once your apps are on.", if (locked) "Unlock" else "Lock") {
        Device.lockStore(c, !locked); locked = Device.storeLocked(c)
    }
    Control("No browser", "Links open in a locked page. Sign-ins get their own window.", null) {}
    var links by remember { mutableStateOf(Device.getsLinks(c)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { links = Device.getsLinks(c) }
    if (!links) Control("Links from other apps don't open here", "Choose Doomless once, and they will.", "Fix") { ask.launch(Device.askForLinks(c)) }
    if (!Device.hasScreenLock(c)) Control("No screen lock", "Work email and calendars won't sync without one.", "Set one") { Device.setScreenLock(c) }
    if (Hq(c).signedIn) { var on by remember { mutableStateOf(true) }; if (on) Control("Growth HQ connected", "Results, ads and approvals come from it.", "Sign out") { Hq(c).signOut(); on = false } }
    Pill(if (confirm) "Tap again to release this phone" else "Release control (test only)", false, Modifier.padding(vertical = 20.dp)) {
        if (confirm) { Device.release(c); onChange(); confirm = false } else confirm = true
    }
}

@Composable
private fun UpdateControl() {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    val name = remember { Updater.current(c).versionName }
    var found by remember { mutableStateOf<Update?>(null) }
    var line by remember { mutableStateOf(Store(c).updateProblem?.let { "Last update failed: $it" } ?: "New versions install themselves. No cable.") }
    var busy by remember { mutableStateOf(false) }
    Control(found?.let { "Doomless ${it.name} is ready" } ?: "Doomless $name", line, if (busy) null else if (found != null) "Update" else "Check") {
        busy = true; Store(c).updateProblem = null
        scope.launch {
            val u = found
            try {
                if (u == null) {
                    line = "Checking…"; found = Updater.check(c)
                    line = found?.let { it.notes.ifBlank { "Takes about a minute. Everything on the phone stays." } } ?: "You have the newest version."
                } else {
                    Updater.install(c, u) { line = "Downloading $it%" }
                    line = "Installing. Doomless restarts by itself."
                    return@launch
                }
            } catch (e: Exception) { line = e.message ?: "That didn't work. Check your connection." }
            busy = false
        }
    }
}

@Composable
private fun Control(name: String, line: String, action: String?, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f).padding(end = 12.dp)) { Text(name, style = Body); Text(line, style = Small) }
    if (action != null) Pill(action, false, onClick = onClick)
}

@Composable
fun MissingApp(app: AppEntry, onClose: () -> Unit) {
    val c = LocalContext.current
    var failed by remember(app) { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(C.bg.copy(alpha = 0.8f)).clickable(onClick = onClose), Alignment.BottomCenter) {
        Card(Modifier.padding(16.dp).clickable(enabled = false) {}) {
            Text("${app.name} isn't on this phone yet", style = Heading)
            Text(if (Device.storeLocked(c)) "The app store is locked. Unlock it from the search button first." else if (failed) "There's no app store on this phone to install it from." else "Install it once during set-up. Phones you sell will come with it.", Modifier.padding(top = 6.dp, bottom = 18.dp), style = Body.copy(color = C.muted))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!failed && !Device.storeLocked(c)) Pill("Install", true) { if (Device.install(c, app)) onClose() else failed = true }
                Pill("Close", false, onClick = onClose)
            }
        }
    }
}
