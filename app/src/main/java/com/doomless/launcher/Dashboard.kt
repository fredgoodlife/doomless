package com.doomless.launcher

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Currency
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun DashboardTab(refresh: Int, onSignIn: () -> Unit) = Page {
    val c = LocalContext.current
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(refresh) {
        while (true) { now = LocalDateTime.now(); delay(1000L * (60 - now.second)) }
    }
    Text(now.format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(c)) "HH:mm" else "h:mm")), style = Title.copy(fontSize = 64.sp, lineHeight = 66.sp, letterSpacing = (-2).sp))
    Text(now.format(DateTimeFormatter.ofPattern("EEEE d MMMM")), Modifier.padding(bottom = 22.dp), style = Body.copy(fontSize = 17.sp, color = C.muted))
    CalendarCard(now.toLocalDate(), refresh, now.minute)
    Spacer(Modifier.height(14.dp))
    Results(refresh, now.minute / 10, onSignIn)
}

// ---------- calendar ----------

private data class Event(val title: String, val time: String)
private const val WEEKS = 2001

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CalendarCard(today: LocalDate, refresh: Int, minute: Int) {
    val c = LocalContext.current
    val scope = rememberCoroutineScope()
    var allowed by remember(refresh) { mutableStateOf(c.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
    var picked by remember { mutableStateOf<LocalDate?>(null) } // null = today, so it rolls over at midnight
    val day = picked ?: today
    val pager = rememberPagerState(WEEKS / 2) { WEEKS }
    val monday = today.minusDays((today.dayOfWeek.value - 1).toLong())
    val events by produceState<List<Event>?>(null, allowed, day, refresh, minute) {
        value = null
        if (allowed) value = withContext(Dispatchers.IO) { runCatching { loadEvents(c, day, day == today) }.getOrDefault(emptyList()) }
    }
    Card {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(monday.plusWeeks((pager.currentPage - WEEKS / 2).toLong()).plusDays(3).format(DateTimeFormatter.ofPattern("MMMM yyyy")), Modifier.weight(1f), style = Heading)
            if (picked != null || pager.currentPage != WEEKS / 2) {
                Text("Today", Modifier.clip(RoundedCornerShape(14.dp)).clickable { picked = null; scope.launch { pager.animateScrollToPage(WEEKS / 2) } }.padding(14.dp), style = Body.copy(color = C.accent))
            }
            RoundButton(Icons.BACK, "Previous week", size = 44.dp) { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }
            Spacer(Modifier.width(8.dp))
            RoundButton(Icons.NEXT, "Next week", size = 44.dp) { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }
        }
        HorizontalPager(pager, Modifier.padding(vertical = 14.dp)) { page ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                repeat(7) { i ->
                    val d = monday.plusWeeks((page - WEEKS / 2).toLong()).plusDays(i.toLong())
                    val on = d == day
                    Column(
                        Modifier.width(40.dp).clip(RoundedCornerShape(14.dp)).background(if (on) C.accent else C.card)
                            .clickable { picked = d.takeIf { it != today } }
                            .semantics { contentDescription = d.format(DateTimeFormatter.ofPattern("EEEE d MMMM")) }.padding(vertical = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(d.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()), style = Small.copy(color = if (on) C.bg else C.muted))
                        Text("${d.dayOfMonth}", style = Heading.copy(fontSize = 17.sp, color = if (on) C.bg else if (d == today) C.accent else C.ink))
                    }
                }
            }
        }
        val list = events
        when {
            !allowed -> Text("Tap to show your calendar", Modifier.fillMaxWidth().clickable { ask.launch(Manifest.permission.READ_CALENDAR) }.padding(vertical = 8.dp), style = Body)
            list == null -> Text(" ", style = Body)
            list.isEmpty() -> Text(if (day == today) "Nothing left today" else "Nothing on ${day.format(DateTimeFormatter.ofPattern("EEEE d MMMM"))}", style = Body.copy(color = C.muted))
            else -> Column(Modifier.fillMaxWidth().clickable { Device.open(c, Catalog.utilities.first { it.name == "Calendar" }) }) {
                list.take(6).forEach {
                    Row(Modifier.padding(vertical = 4.dp)) {
                        Text(it.time, Modifier.width(76.dp), style = Body.copy(color = C.muted))
                        Text(it.title, style = Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (list.size > 6) Text("and ${list.size - 6} more", style = Small)
            }
        }
    }
}

private fun loadEvents(c: Context, day: LocalDate, fromNow: Boolean): List<Event> {
    val zone = ZoneId.systemDefault()
    val from = if (fromNow) System.currentTimeMillis() else day.atStartOfDay(zone).toInstant().toEpochMilli()
    val to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
    val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().let { ContentUris.appendId(it, from); ContentUris.appendId(it, to); it.build() }
    val cols = arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.END)
    val time = DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(c)) "HH:mm" else "h:mm a")
    val out = mutableListOf<Event>()
    c.contentResolver.query(uri, cols, "${CalendarContract.Instances.VISIBLE} = 1", null, "${CalendarContract.Instances.ALL_DAY} DESC, ${CalendarContract.Instances.BEGIN} ASC")?.use { q ->
        while (q.moveToNext()) {
            val begin = Instant.ofEpochMilli(q.getLong(1)); val end = Instant.ofEpochMilli(q.getLong(3))
            val title = q.getString(0) ?: "Busy"
            if (q.getInt(2) == 1) {
                // All-day events are stored in UTC, so a neighbouring day can match too.
                if (begin.atZone(ZoneOffset.UTC).toLocalDate() <= day && end.atZone(ZoneOffset.UTC).toLocalDate() > day) out += Event(title, "All day")
            } else out += Event(title, if (begin.atZone(zone).toLocalDate() < day) "Until ${end.atZone(zone).format(time)}" else begin.atZone(zone).format(time))
        }
    }
    return out
}

// ---------- results ----------

fun lightColor(light: String) = when (light) { "green" -> C.good; "amber" -> Color(0xFFFFC247); "red" -> Color(0xFFFF5449); else -> C.muted }
fun lightWord(light: String) = when (light) { "green" -> "On track"; "amber" -> "Watch"; "red" -> "Off track"; else -> "Not enough data" }
fun money(x: Double, currency: String, cents: Boolean = false): String = NumberFormat.getCurrencyInstance(Locale.UK).run {
    this.currency = Currency.getInstance(currency); minimumFractionDigits = if (cents) 2 else 0; maximumFractionDigits = minimumFractionDigits; format(x)
}
fun kpiName(kpi: String) = when (kpi) { "ncac" -> "New customer cost"; "cpa" -> "Cost per purchase"; "mer" -> "MER"; else -> "ROAS" }
fun kpiValue(x: Double?, r: ClientResult) = when { x == null -> "No data"; r.kpi in listOf("ncac", "cpa") -> money(x, r.currency, true); else -> "%.2f".format(Locale.UK, x) }

@Composable
private fun Results(refresh: Int, tick: Int, onSignIn: () -> Unit) {
    val c = LocalContext.current
    val hq = remember { Hq(c) }
    var connected by remember(refresh) { mutableStateOf(hq.signedIn) }
    var today by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf(hq.cached()?.second) }
    LaunchedEffect(refresh, tick, connected) {
        if (!connected) return@LaunchedEffect
        try { results = hq.results(); problem = null }
        catch (e: SignedOut) { connected = false }
        catch (e: Exception) {
            val at = hq.cached()?.first
            problem = if (at == null) "Couldn't reach Growth HQ" else "Offline. Last updated ${Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d MMM, HH:mm"))}"
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Results", Modifier.weight(1f), style = Heading)
        if (connected) { Pill("7 days", !today) { today = false }; Spacer(Modifier.width(8.dp)); Pill("Today", today) { today = true } }
    }
    if (!connected) return Card { Text("See Nu Mind and Hunter & Gather here, with their traffic lights.", style = Body); Pill("Connect Growth HQ", true, Modifier.padding(top = 16.dp), onSignIn) }
    problem?.let { Text(it, Modifier.padding(bottom = 10.dp), style = Small) }
    val list = results
    if (list == null) { if (problem == null) Card { Text("Loading results…", style = Body.copy(color = C.muted)) }; return }
    list.forEach { ResultCard(it, today) { Device.link(c, "${Store(c).hqUrl}/#c/${it.id}") } }
}

@Composable
private fun ResultCard(r: ClientResult, today: Boolean, onClick: () -> Unit) = Card(Modifier.padding(bottom = 14.dp).clickable(onClick = onClick)) {
    val n = if (today) r.today else r.week
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(r.name, Modifier.weight(1f), style = Heading)
        Box(Modifier.size(12.dp).background(lightColor(r.light), CircleShape))
        Text(lightWord(r.light), Modifier.padding(start = 8.dp), style = Small.copy(color = lightColor(r.light)))
    }
    Text(kpiName(r.kpi), Modifier.padding(top = 12.dp), style = Small)
    Row(verticalAlignment = Alignment.Bottom) {
        Text(kpiValue(n.kpi, r), style = Title.copy(fontSize = 34.sp, lineHeight = 40.sp))
        r.target?.let { Text("target ${kpiValue(it, r)}", Modifier.padding(start = 10.dp, bottom = 7.dp), style = Small) }
    }
    if (r.salesMissing) Text("Store sales aren't reaching Growth HQ, so this light can't be trusted yet.", Modifier.padding(top = 4.dp), style = Small.copy(color = Color(0xFFFFC247)))
    else if (!today) r.reasons.firstOrNull()?.let { Text(it, Modifier.padding(top = 4.dp), style = Small) }
    Row(Modifier.padding(top = 14.dp)) {
        Fact("Sales", n.sales?.let { money(it, r.currency) }, change(n.sales, n.salesPrev), true, today)
        Fact("Ad spend", money(n.spend, r.currency), change(n.spend, n.spendPrev), null, today)
        Fact("New customers", n.newCustomers?.toString(), change(n.newCustomers?.toDouble(), n.newPrev?.toDouble()), true, today)
    }
}

private fun change(a: Double?, b: Double?) = if (a == null || b == null || b == 0.0) null else ((a - b) / abs(b) * 100).roundToInt()

/** Today is still running, so it isn't compared with a full day. */
@Composable
private fun RowScope.Fact(name: String, value: String?, change: Int?, upIsGood: Boolean?, today: Boolean) = Column(Modifier.weight(1f)) {
    Text(name, style = Small)
    Text(value ?: "No data", style = Heading.copy(fontSize = 17.sp, color = if (value == null) C.muted else C.ink))
    if (!today && change != null) Text("${if (change > 0) "+" else if (change < 0) "−" else ""}${abs(change)}%", style = Small.copy(color = when { upIsGood == null || change == 0 -> C.muted; (change > 0) == upIsGood -> C.good; else -> C.accent }))
}
