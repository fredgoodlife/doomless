package com.doomless.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate

data class Asset(val url: String, val kind: String, val label: String) {
    fun json(): JSONObject = JSONObject().put("url", url).put("kind", kind).put("label", label).put("filename", label)
}
data class Work(
    val id: Int, val code: String?, val title: String, val status: String, val agent: String, val type: String, val text: String,
    val assets: List<Asset>, val links: List<Asset>, val caption: String?, val publishAt: Instant?, val score: Int?, val snoozed: Boolean, val byFounder: Boolean,
) {
    val waiting get() = status == "needs_fred" && !snoozed
    val todo get() = agent == "fred"
}
data class Reply(val taskId: Int, val title: String, val from: String, val text: String)
data class Desk(val work: List<Work>, val replies: List<Reply>, val newIdeas: Int) {
    val waiting get() = work.filter { it.waiting }
    fun of(agent: String) = work.filter { it.agent == agent && it.status != "killed" }
}
data class Day(val date: LocalDate, val currency: String, val values: Map<String, Double>)
data class Section(val key: String, val title: String, val body: String, val files: List<Asset>)
data class Idea(val id: Int, val title: String, val hook: String?, val body: String, val channel: String, val claims: String?, val confidence: Int?, val source: String?, val url: String?, val status: String)
data class Source(val id: Int, val name: String, val kind: String, val url: String?, val on: Boolean, val ideas: Int, val approved: Int, val read: Boolean)
data class Post(val id: String, val caption: String, val kind: String, val image: String?, val link: String?, val at: String, val likes: Int?, val comments: Int, val reach: Int?, val saved: Int?)
data class Comment(val id: String, val who: String, val text: String, val post: String, val answered: Boolean)
data class Social(val name: String, val followers: Int, val posts: List<Post>, val comments: List<Comment>)

/** Talks to Prasanna's Control Center with the same sign-in and the same addresses its own web app uses. */
class Cc(private val c: Context) {
    private val store = Store(c)
    val signedIn get() = store.ccSession != null
    class CcError(val code: Int, message: String) : Exception(message)

    private fun open(path: String, method: String = "GET", timeout: Int = 25_000, base: String = store.ccUrl): HttpURLConnection {
        val h = URL(base + path).openConnection() as HttpURLConnection
        h.requestMethod = method; h.connectTimeout = 15_000; h.readTimeout = timeout; h.instanceFollowRedirects = false
        store.ccSession?.let { h.setRequestProperty("Cookie", it) }
        return h
    }
    private fun read(h: HttpURLConnection): String {
        if (h.responseCode == 401) { store.ccSession = null; throw SignedOut() }
        if (h.responseCode !in 200..299) {
            val said = h.errorStream?.use { it.bufferedReader().readText() }.orEmpty()
            throw CcError(h.responseCode, runCatching { JSONObject(said).getString("error") }.getOrDefault("Prasanna's Control Center answered with an error (${h.responseCode})"))
        }
        return h.inputStream.use { it.bufferedReader().readText() }
    }
    private suspend fun call(path: String, method: String = "GET", body: JSONObject? = null, timeout: Int = 25_000): String = withContext(Dispatchers.IO) {
        val h = open(path, method, timeout)
        try {
            if (body != null) { h.doOutput = true; h.setRequestProperty("Content-Type", "application/json"); h.outputStream.use { it.write(body.toString().toByteArray()) } }
            read(h)
        } finally { h.disconnect() }
    }
    private suspend fun json(path: String, method: String = "GET", body: JSONObject? = null, timeout: Int = 25_000) = JSONObject(call(path, method, body, timeout))

    suspend fun signIn(address: String, password: String): String? = withContext(Dispatchers.IO) {
        val base = address.trim().trimEnd('/').let { if ("://" in it) it else "https://$it" }
        if (!base.startsWith("https://") && !base.startsWith("http://localhost")) return@withContext "The address has to start with https://"
        try {
            store.ccSession = null
            val h = open("/api/login", "POST", base = base)
            try {
                h.doOutput = true; h.setRequestProperty("Content-Type", "application/json")
                h.outputStream.use { it.write(JSONObject().put("password", password).toString().toByteArray()) }
                when (h.responseCode) {
                    200 -> {
                        val cookie = h.headerFields.entries.filter { it.key.equals("Set-Cookie", true) }.flatMap { it.value }.firstOrNull { it.startsWith("ph_session=") }?.substringBefore(';')
                        if (cookie == null) "The Control Center didn't start a session" else { store.ccUrl = base; store.ccSession = cookie; null }
                    }
                    401 -> "Wrong password"
                    else -> "The Control Center answered with an error (${h.responseCode})"
                }
            } finally { h.disconnect() }
        } catch (e: Exception) { "Couldn't reach the Control Center. Check the address and your connection" }
    }
    fun signOut() { store.ccSession = null; store.numbersCache = null }

    // ---------- work ----------

    suspend fun desk(): Desk {
        val o = json("/api/state")
        val now = Instant.now()
        return Desk(
            o.getJSONArray("tasks").objects().map { t ->
                fun files(k: String) = t.optJSONArray(k)?.objects().orEmpty().mapNotNull(::asset)
                Work(t.getInt("id"), t.str("code"), t.getString("title"), t.getString("status"), t.str("agent_id") ?: "", t.str("type") ?: "", t.str("description") ?: "",
                    files("assets"), files("links"), t.str("caption"), t.time("publish_at"), t.num("score")?.toInt(), t.time("snoozed_until")?.isAfter(now) == true, t.optString("created_by") == "fred")
            },
            o.optJSONArray("updates")?.objects().orEmpty().map { u ->
                val said = u.getJSONArray("comments").objects()
                Reply(u.getInt("id"), u.getString("title"), said.last().getString("author"), said.joinToString("\n\n") { it.getString("body") })
            },
            if (o.optInt("new_ideas") == 0) 0 else radar().first.count { it.status == "new" }, // the server counts every brand's
        )
    }
    private fun asset(o: JSONObject): Asset? = o.str("url")?.takeIf { it.startsWith("http") }?.let { Asset(it, o.str("kind") ?: "file", o.str("label") ?: it.substringAfterLast('/')) }

    /** approve | edit | kill. The last two need words. */
    suspend fun verdict(id: Int, verdict: String, note: String?) { call("/api/tasks/$id/verdict", "POST", JSONObject().put("verdict", verdict).put("note", note ?: "")) }
    suspend fun done(id: Int, note: String) { call("/api/tasks/$id/done", "POST", JSONObject().put("note", note)) }
    suspend fun comment(id: Int, words: String) { call("/api/tasks/$id/comments", "POST", JSONObject().put("body", words)) }
    suspend fun seen(id: Int) { call("/api/tasks/$id/seen", "POST", JSONObject()) }

    suspend fun request(agent: String, title: String, words: String, files: List<Asset> = emptyList()): Int = json("/api/tasks", "POST",
        JSONObject().put("agent_id", agent).put("title", title).put("description", words).put("attachments", JSONArray(files.map { it.json() }))).getInt("id")

    /** Starts an agent straight away. False when it can't be started from here, so it waits for its own schedule. */
    suspend fun start(run: String): Boolean {
        val ready = JSONArray(call("/api/runs")).objects().any { it.getString("key") == run && it.optBoolean("configured") }
        return ready && runCatching { call("/api/runs/$run", "POST", JSONObject()) }.isSuccess
    }

    // ---------- numbers ----------

    /** Null when this Control Center doesn't keep daily numbers yet. */
    suspend fun numbers(): List<Day>? {
        val o = try { json("/api/phone/numbers") } catch (e: CcError) { if (e.code == 404) return null else throw e }
        store.numbersCache = JSONObject().put("at", System.currentTimeMillis()).put("days", o.getJSONArray("days")).toString()
        return days(o.getJSONArray("days"))
    }
    fun cached(): Pair<Long, List<Day>>? = store.numbersCache?.let { runCatching { val o = JSONObject(it); o.getLong("at") to days(o.getJSONArray("days")) }.getOrNull() }
    private fun days(a: JSONArray) = a.objects().map { d -> Day(LocalDate.parse(d.getString("date")), d.str("currency") ?: "EUR", d.keys().asSequence().filter { it != "date" && it != "currency" }.mapNotNull { k -> d.num(k)?.let { k to it } }.toMap()) }

    // ---------- brand ----------

    suspend fun brand(): List<Section> = json("/api/brand").getJSONArray("sections").objects().map { s ->
        Section(s.getString("key"), s.getString("title"), s.str("body") ?: "", s.optJSONArray("files")?.objects().orEmpty().mapNotNull(::asset))
    }
    /** Reads the section again first, so files somebody added in the meantime stay. */
    suspend fun addToBrand(key: String, files: List<Asset>) {
        val now = brand().first { it.key == key }
        call("/api/brand/$key", "PUT", JSONObject().put("files", JSONArray((now.files + files).map { it.json() })))
    }
    suspend fun removeFromBrand(key: String, url: String) {
        val now = brand().first { it.key == key }
        call("/api/brand/$key", "PUT", JSONObject().put("files", JSONArray(now.files.filter { it.url != url }.map { it.json() })))
    }
    suspend fun writeBrand(key: String, body: String) { call("/api/brand/$key", "PUT", JSONObject().put("body", body)) }

    // ---------- radar ----------

    suspend fun radar(): Pair<List<Idea>, List<Source>> {
        val o = json("/api/ideas")
        return o.getJSONArray("ideas").objects().filter { it.optString("brand") == "prasanna" }.map {
            Idea(it.getInt("id"), it.getString("title"), it.str("hook"), it.str("body") ?: "", it.str("channel") ?: "any", it.str("compliance"), it.num("confidence")?.toInt(),
                it.str("source_label") ?: it.str("source_name"), it.str("source_url"), it.getString("status"))
        } to o.getJSONArray("sources").objects().filter { it.optString("scope") == "prasanna" }.map {
            Source(it.getInt("id"), it.getString("name"), it.getString("kind"), it.str("url"), it.optBoolean("active"), it.optInt("ideas"), it.optInt("approved"), !it.isNull("last_checked_at"))
        }
    }
    suspend fun judge(id: Int, verdict: String, note: String? = null) { call("/api/ideas/$id/verdict", "POST", JSONObject().put("verdict", verdict).put("note", note ?: "")) }
    suspend fun addSource(kind: String, name: String, url: String?, why: String) { call("/api/sources", "POST", JSONObject().put("kind", kind).put("name", name).put("url", url ?: "").put("scope", "prasanna").put("why", why)) }
    suspend fun switchSource(id: Int, on: Boolean) { call("/api/sources/$id", "PATCH", JSONObject().put("active", on)) }
    suspend fun removeSource(id: Int) { call("/api/sources/$id", "DELETE") }

    // ---------- research ----------

    /** Issues, newest first, and what is waiting for the next one. Null when this Control Center doesn't do research yet. */
    suspend fun research(): Pair<List<Issue>, List<Pair<Int, String>>>? {
        val o = try { json("/api/research") } catch (e: CcError) { if (e.code == 404) return null else throw e }
        return o.getJSONArray("issues").objects().map { i ->
            val (read, missed) = i.getJSONArray("checked").objects().partition { it.optBoolean("read") }
            Issue(LocalDate.parse(i.getString("week")), i.getString("headline"), i.getString("summary"), read.map { it.getString("source") }, missed.map { it.getString("source") }, i.getJSONArray("findings").objects().map { f ->
                Finding(f.getInt("id"), f.getString("product"), f.getString("kind"), f.getString("title"), f.getString("detail"), f.str("quote"), f.str("evidence"), f.getString("source_label"), f.getString("source_url"), f.str("use_it"), f.getString("status"))
            })
        } to o.getJSONArray("notes").objects().map { it.getInt("id") to it.getString("body") }
    }
    suspend fun useFinding(id: Int) { call("/api/research/findings/$id/use", "POST", JSONObject()) }
    suspend fun hideFinding(id: Int) { call("/api/research/findings/$id/hide", "POST", JSONObject()) }
    suspend fun askResearch(words: String) { call("/api/research/notes", "POST", JSONObject().put("body", words)) }
    suspend fun dropAsk(id: Int) { call("/api/research/notes/$id", "DELETE") }

    // ---------- social ----------

    /** Null when Instagram isn't connected to the Control Center yet. */
    suspend fun social(): Social? {
        val o = try { json("/api/phone/social", timeout = 60_000) } catch (e: CcError) { if (e.code == 404 || e.code == 503) return null else throw e }
        return Social(o.getString("username"), o.optInt("followers"), o.getJSONArray("posts").objects().map {
            Post(it.getString("id"), it.str("caption") ?: "", it.str("kind") ?: "", it.str("image"), it.str("permalink"), it.str("at")?.take(10) ?: "", it.num("likes")?.toInt(), it.optInt("comments"), it.num("reach")?.toInt(), it.num("saved")?.toInt())
        }, o.getJSONArray("comments").objects().map { Comment(it.getString("id"), it.getString("username"), it.str("text") ?: "", it.str("post") ?: "", it.optBoolean("answered")) })
    }
    suspend fun answer(comment: String, words: String) { call("/api/phone/social/reply", "POST", JSONObject().put("comment_id", comment).put("text", words), 45_000) }
    suspend fun post(file: Asset, caption: String) { call("/api/phone/social/post", "POST", JSONObject().put("url", file.url).put("kind", file.kind).put("caption", caption), 240_000) }

    // ---------- files ----------

    private val kinds = mapOf("ttf" to "font/ttf", "otf" to "font/otf", "woff" to "font/woff", "woff2" to "font/woff2", "md" to "text/markdown", "mov" to "video/quicktime", "mp4" to "video/mp4", "svg" to "image/svg+xml", "jpg" to "image/jpeg", "jpeg" to "image/jpeg")

    suspend fun upload(uri: Uri): Asset = withContext(Dispatchers.IO) {
        val r = c.contentResolver
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "file"; var size = -1L
        r.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { q -> if (q.moveToFirst()) { q.getString(0)?.let { name = it }; if (!q.isNull(1)) size = q.getLong(1) } }
        if (size > MAX) throw CcError(413, "$name is ${size / 1_000_000} MB. The limit is 40 MB")
        val type = kinds[name.substringAfterLast('.', "").lowercase()] ?: r.getType(uri) ?: "application/octet-stream"
        send(name, type, r.openInputStream(uri) ?: throw CcError(0, "Couldn't open $name"), size)
    }
    /** Instagram only takes JPEG, so photos are turned into one first. */
    suspend fun uploadPhoto(uri: Uri): Asset = withContext(Dispatchers.IO) {
        val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, uri)) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val k = 1440f / info.size.width
            if (k < 1) d.setTargetSize(1440, (info.size.height * k).toInt().coerceAtLeast(1))
        }
        val bytes = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray()
        send("post.jpg", "image/jpeg", bytes.inputStream(), bytes.size.toLong())
    }
    private fun send(name: String, type: String, from: InputStream, size: Long): Asset {
        val h = open("/api/uploads", "POST", 240_000)
        try {
            h.doOutput = true; h.setRequestProperty("Content-Type", type); h.setRequestProperty("X-Filename", URLEncoder.encode(name, "UTF-8").replace("+", "%20"))
            if (size > 0) h.setFixedLengthStreamingMode(size) else h.setChunkedStreamingMode(64 * 1024)
            from.use { i -> h.outputStream.use { i.copyTo(it) } }
            val o = JSONObject(read(h))
            return Asset(o.getString("url"), o.getString("kind"), o.getString("filename"))
        } finally { h.disconnect() }
    }

    companion object {
        private const val MAX = 40L * 1024 * 1024
        /** Uploads and generated work sit at public, unguessable addresses, so they need no sign-in. */
        suspend fun picture(url: String): Bitmap? = withContext(Dispatchers.IO) {
            if (!url.startsWith("https://") && !url.startsWith("http://localhost")) return@withContext null
            val h = URL(url).openConnection() as HttpURLConnection
            h.connectTimeout = 15_000; h.readTimeout = 30_000
            try {
                val bytes = h.inputStream.use { it.readBytes() }
                val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = maxOf(1, maxOf(size.outWidth, size.outHeight) / 1300) })
            } finally { h.disconnect() }
        }
    }
}

fun JSONObject.time(k: String): Instant? = str(k)?.let { runCatching { Instant.parse(it) }.getOrNull() }

@Composable
fun WebImage(url: String, label: String, modifier: Modifier = Modifier, scale: ContentScale = ContentScale.Crop) {
    val bmp by produceState<Bitmap?>(null, url) { value = runCatching { Cc.picture(url) }.getOrNull() }
    bmp?.let { Image(it.asImageBitmap(), label, modifier, contentScale = scale) } ?: Box(modifier.background(C.raised))
}
