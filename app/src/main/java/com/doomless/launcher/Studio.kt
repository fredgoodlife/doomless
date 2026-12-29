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

// ---------- Graphic Designer and Video Editor ----------

@Composable
fun StudioScreen(video: Boolean, onSignIn: () -> Unit, onBrand: () -> Unit, onBack: () -> Unit) {
    val c = LocalContext.current
    val cc = remember { Cc(c) }
    val store = remember { Store(c) }
    val scope = rememberCoroutineScope()
    val who = if (video) "video-editor" else "designer"
    val shapes = if (video) listOf("Reel", "Ad", "Story") else listOf("Post", "Carousel", "Story", "Ad")
    var brief by remember { mutableStateOf(store.text("brief_$who")) }
    var shape by remember { mutableStateOf(shapes.first()) }
    var picked by remember { mutableStateOf(emptyList<Uri>()) }
    var work by remember { mutableStateOf<List<Work>?>(null) }
    var openId by remember { mutableStateOf<Int?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    suspend fun load() { work = cc.desk().of(who).take(20) }
    LaunchedEffect(Unit) { if (cc.signedIn) try { load() } catch (e: SignedOut) { onSignIn() } catch (e: Exception) { note = e.message } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { if (it.isNotEmpty()) picked = it }
    work?.firstOrNull { it.id == openId }?.let { w -> return WorkScreen(w, { openId = null }) { line -> note = line; openId = null; scope.launch { runCatching { load() } } } }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        TopBar(if (video) "Video Editor" else "Graphic Designer", onBack) { Pill("Brand", false, onClick = onBrand) }
        if (!cc.signedIn) return@Column NeedsPrasanna(if (video) "Say what the video should do. Prasanna's video editor makes it in your brand." else "Say what you need. Prasanna's designer makes it in your brand.", onSignIn)
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Row(Modifier.padding(top = 8.dp, bottom = 12.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { shapes.forEach { Pill(it, shape == it) { shape = it } } }
            Field(brief, "Brief", if (video) "What's the video about, how should it start, how long?" else "What should it say, and which product is it for?", minHeight = 130) { brief = it; store.setText("brief_$who", it) }
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(if (picked.isEmpty()) (if (video) "Add clips" else "Add photos") else "${picked.size} added", false) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
                if (picked.isNotEmpty()) Pill("Remove", false) { picked = emptyList() }
            }
            if (video && picked.isNotEmpty()) Text("Up to 40 MB each, which is around 20 seconds of phone video.", Modifier.padding(top = 8.dp), style = Small)
            note?.let { Text(it, Modifier.padding(top = 14.dp), style = Body.copy(color = C.accent)) }
            Pill(busy ?: "Send to the ${if (video) "video editor" else "designer"}", brief.isNotBlank(), Modifier.padding(vertical = 16.dp).fillMaxWidth()) {
                if (busy != null || brief.isBlank()) return@Pill
                busy = "Sending…"; note = null
                scope.launch {
                    try {
                        val files = picked.mapIndexed { i, u -> if (picked.size > 1) busy = "Uploading ${i + 1} of ${picked.size}…"; cc.upload(u) }
                        cc.request(who, headline(brief), "Format: $shape\n\n${brief.trim()}", files)
                        brief = ""; store.setText("brief_$who", ""); picked = emptyList()
                        val now = cc.start(if (video) "video" else "studio")
                        note = if (now) "Sent, and work has started. It comes back here, already checked." else "Sent. It gets picked up on the next run, and comes back here, already checked."
                        load()
                    } catch (e: SignedOut) { onSignIn() } catch (e: Exception) { note = "That didn't send, so your brief is still here. ${e.message ?: ""}" }
                    busy = null
                }
            }
            if (!work.isNullOrEmpty()) Text("Work", Modifier.padding(top = 8.dp, bottom = 10.dp), style = Heading)
            work?.sortedByDescending { it.waiting }?.forEach { WorkRow(it) { note = null; openId = it.id } }
        }
    }
}

// ---------- Brand ----------

@Composable
fun BrandScreen(onSignIn: () -> Unit, onBack: () -> Unit) {
    val c = LocalContext.current
    val cc = remember { Cc(c) }
    val scope = rememberCoroutineScope()
    var all by remember { mutableStateOf<List<Section>?>(null) }
    var openKey by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var writing by remember(openKey) { mutableStateOf<String?>(null) }
    var removing by remember(openKey) { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { if (cc.signedIn) try { all = cc.brand() } catch (e: SignedOut) { onSignIn() } catch (e: Exception) { note = e.message } }
    fun change(doing: String, done: String?, what: suspend () -> Unit) {
        if (busy != null) return
        busy = doing; note = null
        scope.launch { try { what(); note = done } catch (e: Exception) { note = e.message ?: "That didn't save. Try again." }; runCatching { all = cc.brand() }; busy = null }
    }
    fun add(uris: List<Uri>) { if (uris.isNotEmpty()) change("Uploading…", "Added. The designer and video editor use it from their next job.") {
        val files = uris.mapIndexed { i, u -> busy = "Uploading ${i + 1} of ${uris.size}…"; cc.upload(u) }
        cc.addToBrand(openKey ?: "assets", files)
    } }
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { add(it) }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { add(it) }
    val open = all?.firstOrNull { it.key == openKey }
    BackHandler(open != null) { openKey = null }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        TopBar(open?.title ?: "Brand", { if (open != null) openKey = null else onBack() })
        if (!cc.signedIn) return@Column NeedsPrasanna("Logos, photos, fonts and rules in one place. Your designer and video editor work from it.", onSignIn)
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (writing == null) Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(busy ?: "Add photos", open == null) { if (busy == null) photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
                if (busy == null) Pill("Add files", false) { files.launch(arrayOf("*/*")) }
            }
            note?.let { Text(it, Modifier.padding(vertical = 8.dp), style = Small.copy(color = C.accent)) }
            if (open == null) {
                Text("Logos, product photos, fonts, PDFs. Up to 40 MB each.", Modifier.padding(bottom = 14.dp), style = Small)
                if (all == null && note == null) Text("Loading…", style = Body.copy(color = C.muted))
                all?.sortedByDescending { it.key == "assets" }?.forEach { s ->
                    Row(Modifier.fillMaxWidth().clickable { note = null; openKey = s.key }.padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(s.title, style = Heading.copy(fontSize = 17.sp))
                            Text(if (s.files.isNotEmpty()) "${s.files.size} file${if (s.files.size == 1) "" else "s"}" else plain(s.body).lineSequence().firstOrNull { it.isNotBlank() } ?: "Empty", style = Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Glyph(Icons.NEXT, 20.dp, C.muted)
                    }
                }
                return@Column
            }
            open.files.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { f ->
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable { removing = f.url }) {
                            if (f.kind == "image") WebImage(f.url, f.label, Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp)))
                            else Box(Modifier.fillMaxWidth().aspectRatio(1f).background(C.raised, RoundedCornerShape(16.dp)), Alignment.Center) { Text(f.label.substringAfterLast('.').uppercase().take(5), style = Heading) }
                            Text(f.label, Modifier.padding(4.dp), style = Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            open.files.firstOrNull { it.url == removing }?.let { f ->
                Card(Modifier.padding(vertical = 8.dp)) {
                    Text("Remove ${f.label}?", style = Body)
                    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill("Remove", true) { removing = null; change("Removing…", "Removed.") { cc.removeFromBrand(open.key, f.url) } }; Pill("Keep", false) { removing = null } }
                }
            }
            val w = writing
            if (w == null) {
                if (open.body.isNotBlank()) Text(plain(open.body), Modifier.padding(vertical = 12.dp), style = Body)
                Pill(if (open.body.isBlank()) "Write something" else "Change the words", false, Modifier.padding(bottom = 24.dp)) { writing = open.body }
            } else {
                Field(w, "Words", "What should everyone who makes things for Prasanna know?", Modifier.padding(top = 8.dp), minHeight = 220) { writing = it }
                Row(Modifier.padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill(busy ?: "Save", true) { change("Saving…", "Saved. The old version is kept in the Control Center.") { cc.writeBrand(open.key, w); writing = null } }
                    Pill("Cancel", false) { writing = null }
                }
            }
        }
    }
}
