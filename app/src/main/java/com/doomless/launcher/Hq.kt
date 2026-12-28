package com.doomless.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class SignedOut : Exception("Sign in to Growth HQ again")

data class Numbers(val kpi: Double?, val kpiPrev: Double?, val sales: Double?, val salesPrev: Double?, val spend: Double, val spendPrev: Double, val newCustomers: Int?, val newPrev: Int?)
data class ClientResult(
    val id: String, val name: String, val currency: String, val light: String, val reasons: List<String>,
    val kpi: String, val target: Double?, val week: Numbers, val today: Numbers, val salesMissing: Boolean,
)
data class SwipeCard(
    val id: Int, val brand: String, val url: String, val media: String?, val type: String, val headline: String?,
    val body: String?, val days: Int?, val reach: String?, val why: String?, val hasThumb: Boolean,
)
data class Approval(val id: Int, val clientId: String, val client: String, val title: String, val role: String, val text: String, val images: List<Int>, val videos: Int)

/** Talks to Growth HQ with the same sign-in and the same addresses its own web app uses. */
class Hq(private val c: Context) {
    private val store = Store(c)
    val signedIn get() = store.hqSession != null

    private fun open(path: String, method: String = "GET", body: JSONObject? = null, base: String = store.hqUrl, timeout: Int = 25_000): HttpURLConnection {
        val h = URL(base + path).openConnection() as HttpURLConnection
        h.requestMethod = method; h.connectTimeout = 15_000; h.readTimeout = timeout
        h.instanceFollowRedirects = false
        store.hqSession?.let { h.setRequestProperty("Cookie", it) }
        if (body != null) {
            h.doOutput = true; h.setRequestProperty("Content-Type", "application/json")
            h.outputStream.use { it.write(body.toString().toByteArray()) }
        }
        return h
    }

    private fun check(h: HttpURLConnection) {
        if (h.responseCode == 401) { store.hqSession = null; throw SignedOut() }
        if (h.responseCode !in 200..299) {
            val said = h.errorStream?.use { it.bufferedReader().readText() }.orEmpty()
            throw HqError(h.responseCode, runCatching { JSONObject(said).getString("error") }.getOrDefault("Growth HQ answered with an error (${h.responseCode})"))
        }
    }
    class HqError(val code: Int, message: String) : Exception(message)

    private suspend fun json(path: String, method: String = "GET", body: JSONObject? = null, timeout: Int = 25_000): JSONObject = withContext(Dispatchers.IO) {
        val h = open(path, method, body, timeout = timeout)
        try { check(h); JSONObject(h.inputStream.use { it.bufferedReader().readText() }) } finally { h.disconnect() }
    }

    suspend fun signIn(address: String, password: String): String? = withContext(Dispatchers.IO) {
        val base = address.trim().trimEnd('/').let { if ("://" in it) it else "https://$it" }
        if (!base.startsWith("https://") && !base.startsWith("http://localhost")) return@withContext "The address has to start with https://"
        try {
            store.hqSession = null
            val h = open("/api/login", "POST", JSONObject().put("password", password), base)
            try {
                when (h.responseCode) {
                    200 -> {
                        val cookie = h.headerFields.entries.filter { it.key.equals("Set-Cookie", true) }.flatMap { it.value }
                            .firstOrNull { it.startsWith("glg_session=") }?.substringBefore(';')
                        if (cookie == null) "Growth HQ didn't start a session"
                        else { store.hqUrl = base; store.hqSession = cookie; null }
                    }
                    400 -> "That's the team password. Use your own, so approvals work"
                    401 -> "Wrong password"
                    else -> "Growth HQ answered with an error (${h.responseCode})"
                }
            } finally { h.disconnect() }
        } catch (e: Exception) { "Couldn't reach Growth HQ. Check the address and your connection" }
    }

    fun signOut() { store.hqSession = null; store.hqCache = null }

    /** Fresh results, also kept on the phone so the Dashboard has something to show offline. */
    suspend fun results(): List<ClientResult> {
        val all = json("/api/overview").getJSONArray("clients").objects()
        val mine = JSONArray()
        Catalog.clients.forEach { id -> all.firstOrNull { it.getString("id") == id }?.let { mine.put(slim(it)) } }
        store.hqCache = JSONObject().put("at", System.currentTimeMillis()).put("clients", mine).toString()
        return mine.objects().map(::client)
    }
    fun cached(): Pair<Long, List<ClientResult>>? = store.hqCache?.let {
        runCatching { val o = JSONObject(it); o.getLong("at") to o.getJSONArray("clients").objects().map(::client) }.getOrNull()
    }

    private fun slim(o: JSONObject): JSONObject {
        val s = o.getJSONObject("score"); val p = s.getJSONObject("periods")
        return JSONObject().put("id", o.getString("id")).put("name", o.getString("name")).put("currency", o.getString("currency"))
            .put("kpi", o.optString("kpi", "roas")).put("target_value", o.opt("target_value")).put("has_sales", o.optBoolean("has_sales"))
            .put("score", JSONObject().put("light", s.getString("light")).put("reasons", s.getJSONArray("reasons"))
                .put("periods", JSONObject().put("d7", p.getJSONObject("d7")).put("today", p.getJSONObject("today"))))
    }

    private fun client(o: JSONObject): ClientResult {
        val s = o.getJSONObject("score"); val p = s.getJSONObject("periods"); val kpi = o.getString("kpi")
        fun numbers(period: JSONObject): Numbers {
            val a = period.getJSONObject("cur"); val b = period.getJSONObject("prev")
            fun sales(x: JSONObject) = x.num("sales")?.takeIf { x.optInt("orders") > 0 || it > 0 }
            return Numbers(a.num(kpi), b.num(kpi), sales(a), sales(b), a.num("total_spend") ?: 0.0, b.num("total_spend") ?: 0.0,
                a.num("new_customers")?.toInt(), b.num("new_customers")?.toInt())
        }
        val week = numbers(p.getJSONObject("d7"))
        return ClientResult(
            o.getString("id"), o.getString("name"), o.getString("currency"), s.getString("light"),
            s.getJSONArray("reasons").let { r -> List(r.length()) { r.getString(it) } }, kpi, o.num("target_value"),
            week, numbers(p.getJSONObject("today")), o.optBoolean("has_sales") && week.sales == null,
        )
    }

    suspend fun deck(client: String): List<SwipeCard> = json("/api/clients/$client/swipes").getJSONArray("cards").objects().map {
        SwipeCard(it.getInt("id"), it.getString("brand"), it.getString("ad_url"), it.str("media_url"), it.str("media_type") ?: "video",
            it.str("headline"), it.str("body"), it.num("days_live")?.toInt(), it.str("reach"), it.str("why"), it.optBoolean("has_thumb"))
    }
    /** like | pass | undo. Returns how many strategists were briefed. */
    suspend fun swipe(id: Int, verdict: String): Int = json("/api/swipes/$id", "POST", JSONObject().put("verdict", verdict)).optInt("briefed")

    suspend fun approvals(): List<Approval> = json("/api/approvals").getJSONArray("approvals").objects()
        .filter { it.optString("client_id") in Catalog.clients }.map {
            val outs = it.optJSONArray("outputs")?.objects().orEmpty()
            Approval(it.getInt("id"), it.getString("client_id"), it.str("client_name") ?: "", it.getString("title"), it.str("agent_role") ?: "",
                it.str("deliverable") ?: it.str("description") ?: "", outs.filter { o -> o.optString("kind") == "image" }.map { o -> o.getInt("id") },
                outs.count { o -> o.optString("kind") == "video" })
        }
    suspend fun verdict(id: Int, verdict: String, note: String?) { json("/api/tasks/$id/verdict", "POST", JSONObject().put("verdict", verdict).put("note", note ?: "")) }

    /** Hands an idea to every strategist who is switched on for this client. Returns how many. */
    suspend fun brief(client: String, words: String, format: String): Int {
        val first = words.lineSequence().first().substringBefore(". ").trim().trimEnd('.')
        val title = "Voice brief: " + if (first.length > 80) first.take(80).substringBeforeLast(' ') + "…" else first
        val text = "Fred's voice brief, spoken on his phone, so a word may be misheard. Turn it into a proper brief within the client's rules.\n\nFormat: $format\n\n$words"
        return json("/api/tasks", "POST", JSONObject().put("client_id", client).put("title", title).put("description", text).put("agent_roles", JSONArray(listOf("strategist", "strategist_gemini")))).getJSONArray("tasks").length()
    }

    suspend fun image(path: String): Bitmap? = withContext(Dispatchers.IO) {
        val h = open(path)
        try {
            check(h)
            val bytes = h.inputStream.use { it.readBytes() }
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = maxOf(1, maxOf(size.outWidth, size.outHeight) / 1300) })
        } finally { h.disconnect() }
    }

    /** An AI-made vision board. Null when this Growth HQ doesn't offer it. */
    suspend fun visionBoard(words: JSONObject): ByteArray? = withContext(Dispatchers.IO) {
        val h = open("/api/phone/vision-board", "POST", words, timeout = 180_000)
        try {
            if (h.responseCode == 404 || h.responseCode == 503) return@withContext null
            check(h); h.inputStream.use { it.readBytes() }
        } finally { h.disconnect() }
    }
}

fun JSONArray.objects(): List<JSONObject> = List(length()) { getJSONObject(it) }
fun JSONObject.num(k: String): Double? = if (isNull(k)) null else optDouble(k).takeIf { it.isFinite() }
fun JSONObject.str(k: String): String? = if (isNull(k)) null else optString(k).takeIf { it.isNotBlank() }
