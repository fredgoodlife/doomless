package com.doomless.launcher

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun Page(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(top = 28.dp, bottom = 12.dp),
    content = content,
)

// ---------- Widgets ----------

@Composable
fun WidgetsTab(refresh: Int) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val c = LocalContext.current
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(refresh) {
        while (true) { now = LocalDateTime.now(); delay(1000L * (60 - now.second)) }
    }
    val pattern = if (DateFormat.is24HourFormat(c)) "HH:mm" else "h:mm"
    // Clock up top, widgets down where the thumb is. Scrolls on small screens.
    Column(
        Modifier.verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(horizontal = 24.dp).padding(top = 28.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Text(now.format(DateTimeFormatter.ofPattern(pattern)), style = Title.copy(fontSize = 84.sp, lineHeight = 88.sp, letterSpacing = (-2.5).sp))
            Text(now.format(DateTimeFormatter.ofPattern("EEEE d MMMM")), style = Body.copy(fontSize = 17.sp, color = C.muted))
        }
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            CalendarWidget(now.toLocalDate(), refresh, now.minute)
            ResultsWidget()
        }
    }
}

private data class Event(val title: String, val time: String)

@Composable
private fun CalendarWidget(today: LocalDate, refresh: Int, minute: Int) {
    val c = LocalContext.current
    var allowed by remember(refresh) {
        mutableStateOf(c.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED)
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
    val events by produceState<List<Event>?>(null, allowed, today, refresh, minute) {
        value = if (allowed) withContext(Dispatchers.IO) { runCatching { loadEvents(c, today) }.getOrDefault(emptyList()) } else null
    }
    val calendar = Catalog.utilities.first { it.name == "Calendar" }
    Card(Modifier.clickable { if (allowed) Device.open(c, calendar) else ask.launch(Manifest.permission.READ_CALENDAR) }) {
        val monday = today.minusDays((today.dayOfWeek.value - 1).toLong())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            repeat(7) { i ->
                val d = monday.plusDays(i.toLong())
                val on = d == today
                Column(
                    Modifier.width(38.dp).clip(RoundedCornerShape(14.dp)).background(if (on) C.accent else C.card).padding(vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(d.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()), style = Small.copy(color = if (on) C.bg else C.muted))
                    Text("${d.dayOfMonth}", style = Heading.copy(fontSize = 17.sp, color = if (on) C.bg else C.ink))
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        val list = events
        when {
            !allowed -> Text("Tap to show your calendar", style = Body)
            list == null -> Text(" ", style = Body)
            list.isEmpty() -> Text("Nothing left today", style = Body.copy(color = C.muted))
            else -> list.take(3).forEach {
                Row(Modifier.padding(vertical = 4.dp)) {
                    Text(it.time, Modifier.width(72.dp), style = Body.copy(color = C.muted))
                    Text(it.title, style = Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

private fun loadEvents(c: Context, today: LocalDate): List<Event> {
    val zone = ZoneId.systemDefault()
    val from = System.currentTimeMillis()
    val to = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
    val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().let {
        ContentUris.appendId(it, from); ContentUris.appendId(it, to); it.build()
    }
    val cols = arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY)
    val time = DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(c)) "HH:mm" else "h:mm a")
    val out = mutableListOf<Event>()
    c.contentResolver.query(uri, cols, "${CalendarContract.Instances.VISIBLE} = 1", null, "${CalendarContract.Instances.BEGIN} ASC")?.use { q ->
        while (q.moveToNext()) {
            val allDay = q.getInt(2) == 1
            val begin = Instant.ofEpochMilli(q.getLong(1))
            // All-day events are stored in UTC, so near midnight a neighbouring day can match too.
            if (allDay && begin.atZone(ZoneOffset.UTC).toLocalDate() > today) continue
            out += Event(q.getString(0) ?: "Busy", if (allDay) "All day" else LocalTime.from(begin.atZone(zone)).format(time))
        }
    }
    return out
}

private data class Metric(val name: String, val value: String, val change: String, val good: Boolean)

/** Placeholder numbers until we connect a source. The tag stays until they are real. */
private val sampleResults = listOf(
    Metric("Revenue", "€4,280", "+12%", true), Metric("Ad spend", "€1,310", "+4%", true),
    Metric("ROAS", "3.27", "+8%", true), Metric("New customers", "61", "−3%", false),
)

@Composable
private fun ResultsWidget() = Card {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Results today", Modifier.weight(1f), style = Heading)
        Text("Sample numbers", Modifier.background(C.raised, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 4.dp), style = Small)
    }
    sampleResults.chunked(2).forEach { row ->
        Row(Modifier.padding(top = 16.dp)) {
            row.forEach { m ->
                Column(Modifier.weight(1f)) {
                    Text(m.name, style = Small)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(m.value, style = Title.copy(fontSize = 26.sp, lineHeight = 32.sp))
                        Text(m.change, Modifier.padding(start = 8.dp, bottom = 5.dp), style = Small.copy(color = if (m.good) C.good else C.accent))
                    }
                }
            }
        }
    }
}

// ---------- Goals ----------

@Composable
fun GoalsTab() = Page {
    val store = Store(LocalContext.current)
    GoalBlock("Vision") { GoalField(store, "vision", "Vision", "Where is this all going?", big = true) }
    GoalBlock("Mission") { GoalField(store, "mission", "Mission", "What do you do, and for whom?") }
    GoalBlock("Top 3 goals for 2027") { repeat(3) { Numbered(it) { GoalField(store, "goal_$it", "Goal ${it + 1}", "Goal ${it + 1}") } } }
    GoalBlock("3 daily non-negotiables") {
        repeat(3) { Numbered(it) { GoalField(store, "daily_$it", "Non-negotiable ${it + 1}", "Every day, no matter what") } }
    }
}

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

// ---------- Running the business ----------

@Composable
fun BusinessTab(open: (AppEntry) -> Unit) = Page {
    var showAis by remember { mutableStateOf(false) }
    Text("Running the business", style = Title)
    Spacer(Modifier.height(24.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        BigTile(Catalog.email.name, { AppIcon(Catalog.email) }) { open(Catalog.email) }
        BigTile(Catalog.slack.name, { AppIcon(Catalog.slack) }) { open(Catalog.slack) }
    }
    Spacer(Modifier.height(14.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        BigTile("AIs", { IconTile(Icons.AI, accent = true) }) { showAis = !showAis }
        BigTile(Catalog.whatsapp.name, { AppIcon(Catalog.whatsapp) }) { open(Catalog.whatsapp) }
    }
    if (showAis) {
        Spacer(Modifier.height(14.dp))
        Card {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                Catalog.ais.forEach { app ->
                    Column(Modifier.clip(RoundedCornerShape(16.dp)).clickable { open(app) }.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        AppIcon(app, 56.dp)
                        Text(app.name, Modifier.padding(top = 8.dp), style = Small.copy(color = C.ink))
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.BigTile(name: String, icon: @Composable () -> Unit, onClick: () -> Unit) = Column(
    Modifier.weight(1f).height(164.dp).clip(RoundedCornerShape(28.dp)).background(C.card).clickable(onClick = onClick).padding(20.dp),
    verticalArrangement = Arrangement.SpaceBetween,
) { icon(); Text(name, style = Heading) }

// ---------- Content ----------

@Composable
fun ContentTab(onAds: () -> Unit, onVideo: () -> Unit) = Page {
    val c = LocalContext.current
    Text("Content", style = Title)
    Spacer(Modifier.height(24.dp))
    WideTile("Camera", "Shoot something", Icons.CAMERA, false) { Device.camera(c) }
    WideTile("Ads Tinder", "Swipe ads your customers would see", Icons.SWIPE, true, onAds)
    WideTile("AI Video Editor", "Pick clips, describe the edit", Icons.CONTENT, true, onVideo)
}

@Composable
private fun WideTile(name: String, line: String, icon: String, accent: Boolean, onClick: () -> Unit) = Row(
    Modifier.padding(bottom = 14.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(C.card).clickable(onClick = onClick).padding(20.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    IconTile(icon, accent = accent)
    Column(Modifier.padding(start = 18.dp)) {
        Text(name, style = Heading)
        Text(line, style = Small.copy(fontSize = 14.sp))
    }
}
