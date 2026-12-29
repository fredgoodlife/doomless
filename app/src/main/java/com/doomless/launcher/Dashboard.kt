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
fun DashboardTab(refresh: Int, onSignIn: () -> Unit, go: (Screen) -> Unit) = Page {
    val c = LocalContext.current
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(refresh) {
        while (true) { now = LocalDateTime.now(); delay(1000L * (60 - now.second)) }
    }
    Text(now.format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(c)) "HH:mm" else "h:mm")), style = Title.copy(fontSize = 64.sp, lineHeight = 66.sp, letterSpacing = (-2).sp))
    Text(now.format(DateTimeFormatter.ofPattern("EEEE d MMMM")), Modifier.padding(bottom = 22.dp), style = Body.copy(fontSize = 17.sp, color = C.muted))
    CalendarCard(now.toLocalDate(), refresh, now.minute)
    Spacer(Modifier.height(14.dp))
    Prasanna(now.toLocalDate(), refresh, now.minute / 10, onSignIn, go)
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

// ---------- Prasanna ----------

fun lightColor(light: String) = when (light) { "green" -> C.good; "amber" -> Color(0xFFFFC247); "red" -> Color(0xFFFF5449); else -> C.muted }
fun lightWord(light: String) = when (light) { "green" -> "On track"; "amber" -> "Watch"; "red" -> "Off track"; else -> "Not enough data" }
fun money(x: Double, currency: String): String = NumberFormat.getCurrencyInstance(Locale.UK).run { this.currency = Currency.getInstance(currency); maximumFractionDigits = 0; minimumFractionDigits = 0; format(x) }
fun count(x: Double): String = NumberFormat.getIntegerInstance(Locale.UK).format(x)

@Composable
private fun Prasanna(today: LocalDate, refresh: Int, tick: Int, onSignIn: () -> Unit, go: (Screen) -> Unit) {
    val c = LocalContext.current
    val cc = remember { Cc(c) }
    val store = remember { Store(c) }
    var connected by remember(refresh) { mutableStateOf(cc.signedIn) }
    var period by remember { mutableStateOf("7 days") }
    var problem by remember { mutableStateOf<String?>(null) }
    var days by remember { mutableStateOf(cc.cached()?.second.orEmpty()) }
    var kept by remember { mutableStateOf(true) }
    var desk by remember { mutableStateOf<Desk?>(null) }
    var target by remember(refresh) { mutableStateOf(store.text("sales_target")) }
    var setting by remember { mutableStateOf(false) }
    LaunchedEffect(refresh, tick, connected) {
        if (!connected) return@LaunchedEffect
        try { val n = cc.numbers(); kept = n != null; if (n != null) days = n; desk = cc.desk(); problem = null }
        catch (e: SignedOut) { connected = false }
        catch (e: Exception) {
            val at = cc.cached()?.first
            problem = if (at == null) "Couldn't reach Prasanna's Control Center" else "Offline. Last updated ${Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d MMM, HH:mm"))}"
        }
    }
    Text("Prasanna", Modifier.padding(top = 10.dp, bottom = 10.dp), style = Heading)
    if (!connected) return Card { Text("See Prasanna's sales, followers and what's waiting for you here.", style = Body); Pill("Connect Prasanna", true, Modifier.padding(top = 16.dp), onSignIn) }
    problem?.let { Text(it, Modifier.padding(bottom = 10.dp), style = Small) }
    desk?.let { d ->
        val lines = listOfNotNull(
            d.waiting.size.takeIf { it > 0 }?.let { "$it waiting for you" to Screen.Approvals },
            d.replies.size.takeIf { it > 0 }?.let { "$it repl${if (it == 1) "y" else "ies"} from your team" to Screen.Approvals },
            d.newIdeas.takeIf { it > 0 }?.let { "$it new idea${if (it == 1) "" else "s"} on the radar" to Screen.Radar },
        )
        if (lines.isNotEmpty()) Card(Modifier.padding(bottom = 14.dp)) {
            lines.forEach { (words, to) ->
                Row(Modifier.fillMaxWidth().clickable { go(to) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { Text(words, Modifier.weight(1f), style = Body); Glyph(Icons.NEXT, 20.dp, C.accent) }
            }
        }
    }
    Row(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("Today", "7 days", "Month").forEach { Pill(it, period == it) { period = it } } }
    // Seven full days against the seven before; the month against the same days last month. Today is still running, so it isn't compared.
    val from = when (period) { "Today" -> today; "7 days" -> today.minusDays(7); else -> today.withDayOfMonth(1) }
    val to = if (period == "7 days") today.minusDays(1) else today
    val was = when (period) { "Today" -> null; "7 days" -> today.minusDays(14) to today.minusDays(8); else -> today.minusMonths(1).let { it.withDayOfMonth(1) to it } }
    fun now(k: String) = Numbers.sum(days, k, from, to)
    fun change(k: String) = was?.let { Numbers.change(now(k), Numbers.sum(days, k, it.first, it.second)) }
    val currency = days.lastOrNull()?.currency ?: "EUR"
    val month = Numbers.sum(days, "sales", today.withDayOfMonth(1), today)
    val goal = target.toDoubleOrNull()
    Card(Modifier.padding(bottom = 14.dp)) {
        val light = Numbers.monthLight(month, goal, today)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Sales", Modifier.weight(1f), style = Small)
            if (light != "none") { Box(Modifier.size(12.dp).background(lightColor(light), CircleShape)); Text(lightWord(light), Modifier.padding(start = 8.dp), style = Small.copy(color = lightColor(light))) }
        }
        Row(verticalAlignment = Alignment.Bottom) {
            val sales = now("sales")
            Text(sales?.let { money(it, currency) } ?: "No data", style = Title.copy(fontSize = 38.sp, lineHeight = 44.sp, color = if (sales == null) C.muted else C.ink))
            change("sales")?.let { Text(signed(it), Modifier.padding(start = 10.dp, bottom = 8.dp), style = Small.copy(color = if (it >= 0) C.good else C.accent)) }
        }
        if (!kept || days.none { "sales" in it.values }) Text("Sales arrive once Shopify is connected again.", Modifier.padding(top = 4.dp), style = Small)
        if (setting) {
            Field(target, "Monthly sales target", "Target for a month, like 20000", Modifier.padding(top = 14.dp)) { target = it.filter(Char::isDigit).take(9); store.setText("sales_target", target) }
            Pill("Done", true, Modifier.padding(top = 10.dp)) { setting = false }
        } else Text(goal?.let { "${month?.let { m -> "${(m / it * 100).roundToInt()}% of " } ?: ""}${money(it, currency)} target this month" } ?: "Set a monthly target", Modifier.clickable { setting = true }.padding(vertical = 8.dp), style = Body.copy(color = if (goal == null) C.accent else C.muted, fontSize = 15.sp))
        Row(Modifier.padding(top = 8.dp)) {
            Fact("Orders", now("orders")?.let(::count), change("orders"))
            Fact("New customers", now("new_customers")?.let(::count), change("new_customers"))
            Fact("Visits", now("visits")?.let(::count), change("visits"))
        }
    }
    Card(Modifier.padding(bottom = 14.dp).clickable { go(Screen.Social) }) {
        Text("Audience", Modifier.padding(bottom = 10.dp), style = Small)
        val before = was?.second ?: today.minusDays(1)
        Row {
            fun total(k: String) = Numbers.latest(days, k, today)
            fun grown(k: String) = total(k)?.let { a -> Numbers.latest(days, k, before)?.let { b -> (a - b).roundToInt() } }
            Fact("Followers", total("ig_followers")?.let(::count), grown("ig_followers"), "")
            Fact("Subscribers", total("email_subs")?.let(::count), grown("email_subs"), "")
            Fact("Reach", now("ig_reach")?.let(::count), change("ig_reach"))
        }
    }
}

private fun signed(n: Int, unit: String = "%") = "${if (n > 0) "+" else if (n < 0) "−" else ""}${abs(n)}$unit"

@Composable
private fun RowScope.Fact(name: String, value: String?, change: Int?, unit: String = "%") = Column(Modifier.weight(1f)) {
    Text(name, style = Small)
    Text(value ?: "No data", style = Heading.copy(fontSize = 17.sp, color = if (value == null) C.muted else C.ink))
    if (change != null && change != 0) Text(signed(change, unit), style = Small.copy(color = if (change > 0) C.good else C.accent))
}
