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

import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale

// ---------- habits, key results and reviews: everything stays on this phone ----------

data class Habit(val id: Long, val name: String, val perWeek: Int, val days: Set<LocalDate>) {
    fun week(monday: LocalDate) = days.count { it in monday..monday.plusDays(6) }
    /** Weeks in a row that reached the target. The running week only counts once it is reached. */
    fun streak(today: LocalDate): Int {
        var m = monday(today); var n = 0
        if (week(m) >= perWeek) n++
        m = m.minusWeeks(1)
        while (week(m) >= perWeek) { n++; m = m.minusWeeks(1) }
        return n
    }
}
/** One key result: a number that has to go from [start] to [target] within a quarter ("2027-1"). [auto] fills it from Prasanna's numbers. */
data class Key(val id: Long, val goal: Int, val name: String, val start: Double, val target: Double, val now: Double, val quarter: String, val auto: String?) {
    val progress get() = if (target == start) 0.0 else ((now - start) / (target - start)).coerceIn(0.0, 9.99)
    fun light(today: LocalDate): String {
        val (from, to) = Focus.span(quarter)
        if (progress >= 1) return "green"
        if (today < from) return "none"
        val time = (ChronoUnit.DAYS.between(from, today) + 1).toDouble() / (ChronoUnit.DAYS.between(from, to) + 1)
        if (time < 0.08) return "none"
        val r = progress / time.coerceAtMost(1.0)
        return if (r >= 0.9) "green" else if (r >= 0.6) "amber" else "red"
    }
    fun word(today: LocalDate) = when { progress >= 1 -> "Reached"; today < Focus.span(quarter).first -> "Starts ${Focus.span(quarter).first.format(DateTimeFormatter.ofPattern("d MMM"))}"; light(today) == "none" -> "Just started"; else -> lightWord(light(today)) }
}
fun monday(d: LocalDate): LocalDate = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
fun figure(x: Double): String = if (x % 1.0 == 0.0) count(x) else "%.1f".format(Locale.UK, x)

class Focus(private val store: Store) {
    private var o = JSONObject(store.focus)
    private fun save(change: JSONObject.() -> Unit) { o = JSONObject(store.focus); o.change(); store.focus = o.toString() }

    val habits: List<Habit> get() = o.optJSONArray("habits")?.objects().orEmpty().map { h -> Habit(h.getLong("id"), h.getString("name"), h.getInt("per"), h.getJSONArray("days").let { d -> (0 until d.length()).map { LocalDate.parse(d.getString(it)) }.toSet() }) }
    fun set(all: List<Habit>) = save { put("habits", JSONArray(all.map { JSONObject().put("id", it.id).put("name", it.name).put("per", it.perWeek).put("days", JSONArray(it.days.sorted().map(LocalDate::toString))) })) }
    fun tick(id: Long, day: LocalDate) = set(habits.map { if (it.id != id) it else it.copy(days = if (day in it.days) it.days - day else it.days + day) })

    val keys: List<Key> get() = o.optJSONArray("keys")?.objects().orEmpty().map { Key(it.getLong("id"), it.getInt("goal"), it.getString("name"), it.getDouble("start"), it.getDouble("target"), it.getDouble("now"), it.getString("quarter"), it.str("auto")) }
    fun setKeys(all: List<Key>) = save { put("keys", JSONArray(all.map { JSONObject().put("id", it.id).put("goal", it.goal).put("name", it.name).put("start", it.start).put("target", it.target).put("now", it.now).put("quarter", it.quarter).put("auto", it.auto ?: "") })) }

    /** Brings the key results that follow Prasanna's numbers up to date. Nothing known means nothing changes. */
    fun refresh(days: List<Day>, today: LocalDate) {
        val fresh = keys.map { k ->
            val (from, to) = span(k.quarter); val by = minOf(to, today)
            val v = when (k.auto) { null -> null; "ig_followers", "email_subs" -> Numbers.latest(days, k.auto, by).takeIf { today <= to }; else -> Numbers.sum(days, k.auto, from, by).takeIf { today <= to } }
            if (v == null) k else k.copy(now = v)
        }
        if (fresh != keys) setKeys(fresh)
    }

    fun answers(key: String): Map<String, String> = o.optJSONObject("reviews")?.optJSONObject(key)?.let { r -> r.keys().asSequence().associateWith { r.getString(it) } }.orEmpty()
    fun answer(key: String, q: String, words: String) = save { val all = optJSONObject("reviews") ?: JSONObject(); val r = all.optJSONObject(key) ?: JSONObject(); r.put(q, words); all.put(key, r); put("reviews", all) }
    val reviews: List<String> get() = o.optJSONObject("reviews")?.keys()?.asSequence()?.filter { answers(it)["done"] == "yes" }?.sortedDescending()?.toList().orEmpty()
    /** What last week's review chose for this week. */
    fun oneThing(today: LocalDate): String? = answers("w${monday(today).minusWeeks(1)}")["next"]?.takeIf { it.isNotBlank() }

    companion object {
        fun quarter(d: LocalDate) = "${d.year}-${(d.monthValue - 1) / 3 + 1}"
        fun span(q: String): Pair<LocalDate, LocalDate> { val (y, n) = q.split('-').map { it.toInt() }; val a = LocalDate.of(y, n * 3 - 2, 1); return a to a.plusMonths(3).minusDays(1) }
        fun quarterName(q: String) = "Q${q.substringAfter('-')} ${q.substringBefore('-')}"
    }
}

/** A week (from its Monday) or a month (from its first day). */
data class Review(val monthly: Boolean, val from: LocalDate) {
    val key get() = (if (monthly) "m" else "w") + from
    val to: LocalDate get() = if (monthly) from.plusMonths(1).minusDays(1) else from.plusDays(6)
    val title: String get() = if (monthly) from.format(DateTimeFormatter.ofPattern("MMMM yyyy")) else "Week of ${from.format(DateTimeFormatter.ofPattern("d MMMM"))}"
    fun before() = if (monthly) Review(true, from.minusMonths(1)) else Review(false, from.minusWeeks(1))
    companion object {
        /** The one worth doing now: this week from Thursday on, this month in its last days, otherwise the one that just ended. */
        fun now(monthly: Boolean, d: LocalDate) = if (monthly) Review(true, d.withDayOfMonth(1)).let { if (d.dayOfMonth >= 25) it else it.before() } else Review(false, monday(d)).let { if (d.dayOfWeek >= DayOfWeek.THURSDAY) it else it.before() }
        /** Friday afternoon for the week, the morning of the 1st for the month. */
        fun due(f: Focus, at: LocalDateTime): Review? {
            if (f.habits.isEmpty() && f.keys.isEmpty()) return null
            val d = at.toLocalDate()
            val r = when { d.dayOfMonth == 1 && at.hour in 8..12 -> now(true, d); d.dayOfWeek == DayOfWeek.FRIDAY && at.hour in 15..20 -> now(false, d); else -> return null }
            return r.takeIf { f.answers(it.key)["done"] != "yes" }
        }
    }
}

@Composable
fun FocusScreen(onBack: () -> Unit) {
    val c = LocalContext.current
    val store = remember { Store(c) }
    val f = remember { Focus(store) }
    val today = LocalDate.now()
    var changed by remember { mutableIntStateOf(0) }
    var view by remember { mutableStateOf("Habits") }
    var past by remember { mutableStateOf<Review?>(null) }
    var days by remember { mutableStateOf(Cc(c).cached()?.second.orEmpty()) }
    LaunchedEffect(Unit) { f.refresh(days, today); if (Cc(c).signedIn) runCatching { Cc(c).numbers() }.getOrNull()?.let { days = it; f.refresh(it, today) }; changed++ }
    BackHandler(past != null) { past = null }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        TopBar(past?.title ?: "Focus", { if (past != null) past = null else onBack() })
        past?.let { r -> return@Column Column(Modifier.verticalScroll(rememberScrollState())) { ReviewPage(f, r, days, today, changed, { changed++ }) {} } }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("Habits", "OKRs", "Week", "Month").forEach { Pill(it, view == it) { view = it } } }
        key(view) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 16.dp, bottom = 24.dp)) {
                when (view) {
                    "Habits" -> Habits(f, store, today, changed) { changed++ }
                    "OKRs" -> Okrs(f, store, today, days, changed) { changed++ }
                    else -> ReviewPage(f, Review.now(view == "Month", today), days, today, changed, { changed++ }) { past = it }
                }
            }
        }
    }
}

@Composable
private fun Habits(f: Focus, store: Store, today: LocalDate, changed: Int, onChange: () -> Unit) {
    val all = remember(changed) { f.habits }
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Long?>(null) }
    var name by remember { mutableStateOf("") }
    var per by remember { mutableIntStateOf(7) }
    val mine = (0..2).map { store.text("daily_$it").trim() }.filter { n -> n.isNotEmpty() && all.none { it.name == n } }
    if (all.isEmpty() && !adding) Text("Small things you do again and again. Tick them off, and the review counts them for you.", Modifier.padding(bottom = 16.dp), style = Body.copy(color = C.muted))
    all.forEach { h ->
        val m = monday(today)
        Card(Modifier.padding(bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clickable { editing = if (editing == h.id) null else h.id }) {
                    Text(h.name, style = Heading.copy(fontSize = 17.sp))
                    val s = h.streak(today)
                    Text("${h.week(m)} of ${h.perWeek} this week" + if (s > 0) " · $s week${if (s == 1) "" else "s"} in a row" else "", Modifier.padding(top = 2.dp), style = Small.copy(color = if (h.week(m) >= h.perWeek) C.good else C.muted))
                }
                RoundButton(Icons.CHECK, (if (today in h.days) "Undo " else "Did ") + h.name, today in h.days) { f.tick(h.id, today); onChange() }
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                repeat(7) { i ->
                    val d = m.plusDays(i.toLong()); val on = d in h.days
                    Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(if (on) C.good else C.raised).clickable(enabled = d <= today) { f.tick(h.id, d); onChange() }.semantics { contentDescription = "${h.name} ${d.format(DateTimeFormatter.ofPattern("EEEE"))}" }, Alignment.Center) {
                        Text(d.format(DateTimeFormatter.ofPattern("EEEEE")), style = Small.copy(color = if (on) C.bg else if (d > today) C.line else C.muted))
                    }
                }
            }
            if (editing == h.id) Pill("Remove this habit", false, Modifier.padding(top = 12.dp)) { f.set(all - h); editing = null; onChange() }
        }
    }
    if (mine.isNotEmpty()) Pill("Add your ${mine.size} non-negotiable${if (mine.size == 1) "" else "s"}", all.isEmpty(), Modifier.padding(bottom = 10.dp)) { f.set(all + mine.mapIndexed { i, n -> Habit(System.currentTimeMillis() + i, n, 7, emptySet()) }); onChange() }
    if (adding) Card {
        Field(name, "Habit", "Like: write one ad hook") { name = it }
        Text("Times a week", Modifier.padding(top = 14.dp, bottom = 8.dp), style = Small)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) { (1..7).forEach { Pill("$it", per == it) { per = it } } }
        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Add habit", name.isNotBlank()) { if (name.isNotBlank()) { f.set(all + Habit(System.currentTimeMillis(), name.trim(), per, emptySet())); name = ""; per = 7; adding = false; onChange() } }
            Pill("Cancel", false) { adding = false }
        }
    } else Pill("New habit", all.isEmpty() && mine.isEmpty()) { adding = true }
}

private val follows = listOf(null to "I'll fill it in", "sales" to "Sales", "orders" to "Orders", "new_customers" to "New customers", "ig_followers" to "Followers", "email_subs" to "Subscribers")

@Composable
private fun Okrs(f: Focus, store: Store, today: LocalDate, days: List<Day>, changed: Int, onChange: () -> Unit) {
    val keys = remember(changed) { f.keys }
    var adding by remember { mutableStateOf<Int?>(null) }
    var open by remember { mutableStateOf<Long?>(null) }
    Text("Each goal is the objective. Key results are the numbers that prove it, one quarter at a time.", Modifier.padding(bottom = 16.dp), style = Body.copy(color = C.muted))
    repeat(3) { g ->
        val mine = keys.filter { it.goal == g }
        val goal = store.text("goal_$g").trim()
        Card(Modifier.padding(bottom = 14.dp)) {
            Text("Objective ${g + 1}", style = Small.copy(color = C.accent))
            Text(goal.ifEmpty { "Write goal ${g + 1} on the Goals tab first" }, Modifier.padding(top = 4.dp, bottom = 8.dp), style = Heading.copy(color = if (goal.isEmpty()) C.muted else C.ink))
            mine.forEach { k -> KeyRow(k, today, open == k.id, { open = if (open == k.id) null else k.id }, { v -> f.setKeys(keys.map { if (it.id == k.id) it.copy(now = v) else it }); onChange() }) { f.setKeys(keys - k); onChange() } }
            if (adding == g) NewKey(g, today, days, { adding = null }) { f.setKeys(keys + it); f.refresh(days, today); adding = null; onChange() }
            else if (goal.isNotEmpty() || mine.isNotEmpty()) if (mine.size < 5) Pill("Add a key result", mine.isEmpty(), Modifier.padding(top = 10.dp)) { adding = g }
        }
    }
}

@Composable
private fun KeyRow(k: Key, today: LocalDate, open: Boolean, onOpen: () -> Unit, onNow: (Double) -> Unit, onRemove: (() -> Unit)?) = Column(Modifier.padding(vertical = 8.dp)) {
    Column(Modifier.clickable(onClick = onOpen)) {
        Row { Text(k.name, Modifier.weight(1f), style = Body); Text(k.word(today), Modifier.padding(start = 10.dp), style = Small.copy(color = lightColor(k.light(today)))) }
        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(8.dp).background(C.raised, RoundedCornerShape(4.dp))) { Box(Modifier.fillMaxWidth(k.progress.coerceIn(0.0, 1.0).toFloat()).fillMaxHeight().background(if (k.light(today) == "none") C.muted else lightColor(k.light(today)), RoundedCornerShape(4.dp))) }
        Text("${figure(k.now)} of ${figure(k.target)} · ${Focus.quarterName(k.quarter)}" + if (k.auto != null) " · follows Prasanna" else "", style = Small)
    }
    if (open) {
        var v by remember(k.id) { mutableStateOf("") }
        if (k.auto == null) Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Field(v, "Now ${k.name}", "Where is it now?", Modifier.weight(1f)) { v = it }
            Spacer(Modifier.width(8.dp)); Pill("Save", number(v) != null) { number(v)?.let { onNow(it); v = ""; onOpen() } }
        }
        if (onRemove != null) Pill("Remove", false, Modifier.padding(top = 10.dp), onRemove)
    }
}
private fun number(s: String) = s.trim().replace(" ", "").let { if (Regex("\\d{1,3}(,\\d{3})+").matches(it)) it.replace(",", "") else it.replace(',', '.') }.toDoubleOrNull()

@Composable
private fun NewKey(goal: Int, today: LocalDate, days: List<Day>, onCancel: () -> Unit, onAdd: (Key) -> Unit) {
    var name by remember { mutableStateOf("") }
    var start by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("") }
    var auto by remember { mutableStateOf<String?>(null) }
    val quarters = remember { (0..3).map { Focus.quarter(today.withDayOfMonth(1).plusMonths(it * 3L)) } }
    var quarter by remember { mutableStateOf(if (ChronoUnit.DAYS.between(today, Focus.span(quarters[0]).second) < 21) quarters[1] else quarters[0]) }
    val total = auto == "ig_followers" || auto == "email_subs"
    Column(Modifier.padding(top = 10.dp)) {
        Field(name, "Key result", "Like: 50 orders a month") { name = it }
        Text("Who keeps count?", Modifier.padding(top = 14.dp, bottom = 8.dp), style = Small)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { follows.forEach { (id, n) -> Pill(n, auto == id) { auto = id; if (id == "ig_followers" || id == "email_subs") Numbers.latest(days, id, today)?.let { start = it.toLong().toString() } else start = "" } } }
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (auto == null || total) Field(start, "From", "From", Modifier.weight(1f)) { start = it }
            Field(target, "Target", "Target", Modifier.weight(1f)) { target = it }
        }
        Text("Quarter", Modifier.padding(top = 14.dp, bottom = 8.dp), style = Small)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { quarters.forEach { q -> Pill(Focus.quarterName(q), quarter == q) { quarter = q } } }
        val t = number(target); val s = number(start) ?: 0.0
        val ok = name.isNotBlank() && t != null && t != s
        Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Save key result", ok) { if (ok) onAdd(Key(System.currentTimeMillis(), goal, name.trim(), s, t!!, s, quarter, auto)) }
            Pill("Cancel", false, onClick = onCancel)
        }
    }
}

@Composable
private fun ReviewPage(f: Focus, r: Review, days: List<Day>, today: LocalDate, changed: Int, onChange: () -> Unit, onPast: (Review) -> Unit) {
    val said = remember(changed, r) { f.answers(r.key) }
    val habits = remember(changed) { f.habits }; val keys = remember(changed) { f.keys }
    val store = Store(LocalContext.current)
    var open by remember { mutableStateOf<Long?>(null) }
    Text(r.title, Modifier.padding(bottom = 14.dp), style = Title)
    val last = f.answers(r.before().key)["next"]?.takeIf { it.isNotBlank() }
    if (last != null) Card(Modifier.padding(bottom = 12.dp)) {
        Text(if (r.monthly) "You chose to focus on" else "Your one thing was", style = Small)
        Text(last, Modifier.padding(vertical = 8.dp), style = Heading)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("Done", "Not done").forEach { a -> Pill(a, said["kept"] == a) { f.answer(r.key, "kept", a); onChange() } } }
    }
    Card(Modifier.padding(bottom = 12.dp)) {
        Text("The numbers", style = Heading)
        val currency = days.lastOrNull()?.currency ?: "EUR"
        val sales = Numbers.sum(days, "sales", r.from, r.to); val was = r.before().let { Numbers.sum(days, "sales", it.from, it.to) }
        val target = store.text("sales_target").toDoubleOrNull()?.takeIf { r.monthly }
        Text("Sales", Modifier.padding(top = 12.dp), style = Small)
        Text(sales?.let { money(it, currency) + (target?.let { t -> " of ${money(t, currency)}" } ?: "") } ?: "No data", style = Body)
        if (sales != null && was != null && today > r.to) Numbers.change(sales, was)?.let { Text("${if (it >= 0) "+" else "−"}${kotlin.math.abs(it)}% on the ${if (r.monthly) "month" else "week"} before", style = Small.copy(color = if (it >= 0) C.good else C.accent)) }
        habits.forEach { h ->
            val done = h.days.count { it in r.from..r.to }
            val aim = if (r.monthly) Math.round(h.perWeek * r.from.lengthOfMonth() / 7.0).toInt() else h.perWeek
            Text(h.name, Modifier.padding(top = 10.dp), style = Small); Text("$done of $aim", style = Body.copy(color = if (done >= aim) C.good else C.ink))
        }
    }
    val live = keys.filter { val (a, b) = Focus.span(it.quarter); a <= r.to && b >= r.from }
    if (live.isNotEmpty()) Card(Modifier.padding(bottom = 12.dp)) {
        Text("Key results", style = Heading); Text("Tap one to bring it up to date.", style = Small)
        live.forEach { k -> KeyRow(k, today, open == k.id, { open = if (open == k.id) null else k.id }, { v -> f.setKeys(keys.map { if (it.id == k.id) it.copy(now = v) else it }); onChange() }, null) }
    }
    val asks = if (r.monthly) listOf("good" to "What moved your goals most?", "bad" to "What should you stop doing?", "next" to "What gets your focus next month?")
    else listOf("good" to "What worked?", "bad" to "What got in the way?", "next" to "The one thing for next week")
    asks.forEach { (q, ask) ->
        var words by remember(r.key, q) { mutableStateOf(said[q].orEmpty()) }
        Text(ask, Modifier.padding(top = 10.dp, bottom = 8.dp), style = Heading)
        Field(words, ask, "A line or two is enough", minHeight = 84) { words = it; f.answer(r.key, q, it) }
    }
    if (said["done"] == "yes") Text("Finished. It stays here, and you can still change it.", Modifier.padding(vertical = 18.dp), style = Body.copy(color = C.good))
    else Pill("Finish review", true, Modifier.padding(vertical = 18.dp).fillMaxWidth()) { f.answer(r.key, "done", "yes"); onChange() }
    val older = f.reviews.filter { it != r.key && it.startsWith(if (r.monthly) "m" else "w") }.map { Review(r.monthly, LocalDate.parse(it.drop(1))) }.filter { it.from < r.from }
    if (older.isNotEmpty()) Text("Earlier", Modifier.padding(top = 8.dp, bottom = 8.dp), style = Heading)
    older.take(12).forEach { p -> Text(p.title, Modifier.fillMaxWidth().clickable { onPast(p) }.padding(vertical = 12.dp), style = Body) }
}

// ---------- Add apps ----------

@Composable
fun AppsScreen(refresh: Int, open: (AppEntry) -> Unit, onBack: () -> Unit) {
    val c = LocalContext.current
    val store = remember { Store(c) }
    var on by remember { mutableStateOf(store.pinned) }
    val all = remember(refresh) { Device.choices(c) }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        TopBar("Add apps", onBack)
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("Give an app a button on the Business tab. Feed apps and browsers never show up here.", Modifier.padding(vertical = 8.dp), style = Body.copy(color = C.muted))
            if (Device.storeLocked(c)) Text("The app store is locked, so only apps already on the phone can be added. Unlock it from the menu to get a new one.", Modifier.padding(bottom = 8.dp), style = Small)
            else Pill("Get a new app", false, Modifier.padding(bottom = 8.dp)) { open(AppEntry("Play Store", Icons.AI, listOf("com.android.vending"))) }
            all.forEach { app ->
                val pkg = app.packages.first(); val added = pkg in on
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(app, 44.dp); Text(app.name, Modifier.weight(1f).padding(horizontal = 16.dp), style = Body.copy(fontSize = 17.sp))
                    RoundButton(if (added) Icons.CHECK else Icons.PLUS, (if (added) "Remove " else "Add ") + app.name, added) { on = if (added) on - pkg else on + pkg; store.pinned = on }
                }
            }
        }
    }
}
