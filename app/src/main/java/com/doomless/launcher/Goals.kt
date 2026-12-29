package com.doomless.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

@Composable
fun GoalsTab(onPicture: (File) -> Unit, refresh: Int, onFocus: () -> Unit) = Page {
    val store = Store(LocalContext.current)
    VisionBoard(store, onPicture, refresh)
    GoalBlock("Vision") { GoalField(store, "vision", "Vision", "Where is this all going?", big = true) }
    GoalBlock("Mission") { GoalField(store, "mission", "Mission", "What do you do, and for whom?") }
    GoalBlock("Top 3 goals for 2027") { repeat(3) { Numbered(it) { GoalField(store, "goal_$it", "Goal ${it + 1}", "Goal ${it + 1}") } }; Spacer(Modifier.height(10.dp)); Pill("Measure them with key results", false, onClick = onFocus) }
    GoalBlock("3 daily non-negotiables") {
        repeat(3) { Numbered(it) { GoalField(store, "daily_$it", "Non-negotiable ${it + 1}", "Every day, no matter what") } }
        Spacer(Modifier.height(10.dp)); Pill("Track them as habits", false, onClick = onFocus)
    }
}

// ---------- vision board ----------

object Board {
    private fun dir(c: Context) = File(c.filesDir, "board").apply { mkdirs() }
    fun pictures(c: Context): List<File> = dir(c).listFiles()?.sortedBy { it.name }.orEmpty()

    fun save(c: Context, bmp: Bitmap) = File(dir(c), "${System.currentTimeMillis()}-${System.nanoTime() % 1000}.jpg").also { f -> f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) } }

    /** Copies a picked photo into the app, scaled down, so it stays when the original goes. */
    fun add(c: Context, uri: Uri) {
        val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, uri)) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val k = 1600f / maxOf(info.size.width, info.size.height)
            if (k < 1) d.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1))
        }
        save(c, bmp)
    }

    /** Made on the phone from the owner's own words, when no AI is connected. */
    fun draw(c: Context, words: List<String>): Bitmap {
        val bmp = Bitmap.createBitmap(1080, 1350, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp); canvas.drawColor(0xFF0B0C0E.toInt())
        val inks = listOf(0xFFFF6A2B to 0xFF0B0C0E, 0xFF22362B to 0xFFF2F3F0, 0xFFE9E4D8 to 0xFF0B0C0E, 0xFF27395E to 0xFFF2F3F0, 0xFF4B2B55 to 0xFFF2F3F0, 0xFFFFC247 to 0xFF0B0C0E)
        val list = words.take(6); val gap = 16f
        // The vision gets the full width; everything else shares rows of two.
        val rows = listOf(list.take(1)) + list.drop(1).chunked(2)
        val h = (1350 - gap * (rows.size + 1)) / rows.size
        var n = 0
        rows.forEachIndexed { r, row ->
            val w = (1080 - gap * (row.size + 1)) / row.size
            row.forEachIndexed { i, text ->
                val (back, ink) = inks[n % inks.size]; n++
                val x = gap + i * (w + gap); val y = gap + r * (h + gap)
                canvas.drawRoundRect(x, y, x + w, y + h, 40f, 40f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = back.toInt() })
                val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = ink.toInt(); typeface = ResourcesCompat.getFont(c, R.font.space_grotesk_700); textSize = if (r == 0) 92f else 58f }
                fun lay() = StaticLayout.Builder.obtain(text, 0, text.length, p, (w - 80).toInt()).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
                var l = lay()
                while (l.height > h - 80 && p.textSize > 22f) { p.textSize *= 0.92f; l = lay() }
                canvas.save(); canvas.translate(x + 40, y + h - 40 - l.height); l.draw(canvas); canvas.restore()
            }
        }
        return bmp
    }
}

@Composable
private fun VisionBoard(store: Store, onPicture: (File) -> Unit, refresh: Int) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var pictures by remember(refresh) { mutableStateOf(Board.pictures(c)) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(12)) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            val failed = withContext(Dispatchers.IO) { uris.count { u -> runCatching { Board.add(c, u) }.isFailure } }
            note = if (failed > 0) "$failed photo${if (failed == 1) "" else "s"} couldn't be added" else null
            pictures = Board.pictures(c)
        }
    }
    fun create() {
        val goals = (0..2).map { store.text("goal_$it").trim() }.filter { it.isNotEmpty() }
        val vision = store.text("vision").trim(); val mission = store.text("mission").trim()
        val words = (listOf(vision, mission) + goals).filter { it.isNotEmpty() }
        if (words.isEmpty()) { note = "Write your vision or a goal below first. The board is made from your words."; return }
        busy = true; note = null
        scope.launch {
            val hq = Hq(c)
            val ai = if (hq.signedIn) runCatching { hq.visionBoard(JSONObject().put("vision", vision).put("mission", mission).put("goals", JSONArray(goals))) }.getOrNull() else null
            withContext(Dispatchers.IO) {
                val bmp = ai?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                Board.save(c, bmp ?: Board.draw(c, words))
                if (bmp == null) note = "Made from your words. AI pictures aren't switched on yet."
            }
            pictures = Board.pictures(c); busy = false
        }
    }
    GoalBlock("Vision board") {
        Spacer(Modifier.height(8.dp))
        // First picture wide, the rest in pairs.
        (listOf(pictures.take(1)) + pictures.drop(1).chunked(2)).filter { it.isNotEmpty() }.forEach { row ->
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { f -> Picture(f, Modifier.weight(1f).aspectRatio(if (row.size == 1) 1.25f else 1f).clip(RoundedCornerShape(20.dp)).clickable { onPicture(f) }) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill("Add photos", false) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            Pill(if (busy) "Creating…" else "Create one for me", pictures.isEmpty()) { if (!busy) create() }
        }
        note?.let { Text(it, Modifier.padding(top = 10.dp), style = Small) }
    }
}

@Composable
private fun Picture(f: File, modifier: Modifier, scale: ContentScale = ContentScale.Crop) {
    val bmp by produceState<Bitmap?>(null, f) { value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(f.path) } }
    bmp?.let { Image(it.asImageBitmap(), "Vision board picture", modifier, contentScale = scale) } ?: Box(modifier.background(C.card))
}

@Composable
fun PictureScreen(f: File, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    var sure by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        TopBar("Vision board", onBack) { Pill(if (sure) "Tap to remove" else "Remove", sure) { if (sure) { f.delete(); onBack() } else sure = true } }
        Picture(f, Modifier.weight(1f).fillMaxWidth(), ContentScale.Fit)
    }
}

// ---------- text ----------

@Composable
private fun GoalBlock(label: String, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.padding(bottom = 26.dp)) {
    Text(label, Modifier.padding(bottom = 4.dp), style = Small.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium, color = C.accent))
    content()
}

@Composable
private fun Numbered(i: Int, field: @Composable () -> Unit) = Row {
    Text("${i + 1}", Modifier.width(26.dp).padding(top = 10.dp), style = Body.copy(fontSize = 17.sp, color = C.muted))
    field()
}

@Composable
private fun GoalField(store: Store, key: String, label: String, hint: String, big: Boolean = false) {
    var value by remember { mutableStateOf(store.text(key)) }
    val style = if (big) Title.copy(fontSize = 27.sp, lineHeight = 33.sp) else Body.copy(fontSize = 17.sp, lineHeight = 25.sp)
    BasicTextField(
        value, { value = it; store.setText(key, it) },
        Modifier.fillMaxWidth().semantics { contentDescription = label },
        textStyle = style, cursorBrush = SolidColor(C.accent),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        decorationBox = { inner ->
            Box(Modifier.heightIn(min = 44.dp).padding(vertical = 9.dp)) {
                if (value.isEmpty()) Text(hint, style = style.copy(color = C.muted.copy(alpha = 0.6f)))
                inner()
            }
        },
    )
}

