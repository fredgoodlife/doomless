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

@Composable
fun AdsScreen(onBack: () -> Unit) {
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
            !started -> Audience(who, age, { who = it }, { age = it }) { started = true }
            else -> Deck(
                sampleAds.filter { (who == null || who in it.who) && (age == null || age in it.ages) },
                onSave = { saved = saved + it.id; store.savedAds = saved },
                onAudience = { started = false },
            )
        }
    }
}

@Composable
private fun ColumnScope.Audience(who: Who?, age: Age?, onWho: (Who?) -> Unit, onAge: (Age?) -> Unit, onStart: () -> Unit) {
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
    Text("Sample ads from made-up brands for now.", Modifier.align(Alignment.CenterHorizontally).padding(bottom = 12.dp), style = Small)
    Pill("Start swiping", true, Modifier.fillMaxWidth().padding(bottom = 20.dp), onStart)
}

@Composable
private fun ColumnScope.Deck(ads: List<Ad>, onSave: (Ad) -> Unit, onAudience: () -> Unit) {
    var i by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val offset = remember(i) { Animatable(Offset.Zero, Offset.VectorConverter) }
    val ad = ads.getOrNull(i)
    if (ad == null) {
        Spacer(Modifier.weight(1f))
        Text("That's all of them.", style = Title)
        Text("No endless feed here. Change the audience to see more.", Modifier.padding(top = 8.dp, bottom = 24.dp), style = Body.copy(color = C.muted))
        Pill("Change audience", true, onClick = onAudience)
        Spacer(Modifier.weight(1f))
        return
    }
    var leaving by remember(i) { mutableStateOf(false) }
    fun leave(save: Boolean) {
        if (leaving) return
        leaving = true
        scope.launch {
            offset.animateTo(Offset(if (save) 1500f else -1500f, offset.value.y), tween(220))
            if (save) onSave(ad)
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
        )
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
        RoundButton(Icons.CROSS, "Skip", size = 68.dp) { leave(false) }
        Text("${i + 1} of ${ads.size}", style = Small.copy(fontSize = 15.sp))
        RoundButton(Icons.SAVE, "Save", accent = true, size = 68.dp) { leave(true) }
    }
}

@Composable
private fun AdCard(ad: Ad, modifier: Modifier) = Column(
    modifier.fillMaxSize().clip(RoundedCornerShape(32.dp)).background(Brush.verticalGradient(listOf(Color(ad.from), Color(ad.to)))).padding(26.dp),
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(ad.brand, style = Heading)
        Text(ad.format, style = Small.copy(fontSize = 14.sp, color = C.ink))
    }
    Spacer(Modifier.weight(1f))
    Text(ad.hook, style = Title.copy(fontSize = 34.sp, lineHeight = 39.sp))
    Spacer(Modifier.weight(1f))
    Text("Why it works", style = Small.copy(color = C.ink.copy(alpha = 0.75f)))
    Text(ad.why, Modifier.padding(top = 4.dp), style = Body)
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
fun SearchScreen(refresh: Int, open: (AppEntry) -> Unit, onBack: () -> Unit) {
    val c = LocalContext.current
    var q by remember { mutableStateOf("") }
    var controlled by remember(refresh) { mutableStateOf(Device.inControl(c)) }
    var confirm by remember { mutableStateOf(false) }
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
                if (hits.isEmpty()) Text("Not on this phone.", Modifier.padding(top = 12.dp), style = Body.copy(color = C.muted))
                hits.forEach { app ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { open(app) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(app, 44.dp)
                        Text(app.name, Modifier.padding(start = 16.dp), style = Body.copy(fontSize = 17.sp))
                    }
                }
                if (q.isEmpty()) {
                    Text(if (controlled) "Doomless controls this phone. Feed apps are hidden." else "Test mode: Doomless doesn't control this phone yet, so feed apps aren't blocked.", Modifier.padding(top = 20.dp, bottom = 12.dp), style = Small)
                    if (controlled) Pill(if (confirm) "Tap again to release this phone" else "Release control (test only)", false, Modifier.padding(bottom = 20.dp)) {
                        if (confirm) { Device.release(c); controlled = Device.inControl(c); confirm = false } else confirm = true
                    }
                }
            }
        }
    }
}

@Composable
fun MissingApp(app: AppEntry, onClose: () -> Unit) {
    val c = LocalContext.current
    var failed by remember(app) { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(C.bg.copy(alpha = 0.8f)).clickable(onClick = onClose), Alignment.BottomCenter) {
        Card(Modifier.padding(16.dp).clickable(enabled = false) {}) {
            Text("${app.name} isn't on this phone yet", style = Heading)
            Text(if (failed) "There's no app store on this phone to install it from." else "Install it once during set-up. Phones you sell will come with it.", Modifier.padding(top = 6.dp, bottom = 18.dp), style = Body.copy(color = C.muted))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!failed) Pill("Install", true) { if (Device.install(c, app)) onClose() else failed = true }
                Pill("Close", false, onClick = onClose)
            }
        }
    }
}
