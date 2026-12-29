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

class SignedOut : Exception("Sign in again")

data class SwipeCard(
    val id: Int, val brand: String, val url: String, val media: String?, val type: String, val headline: String?,
    val body: String?, val days: Int?, val reach: String?, val why: String?, val hasThumb: Boolean,
)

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

    fun signOut() { store.hqSession = null }

    suspend fun deck(client: String): List<SwipeCard> = json("/api/clients/$client/swipes").getJSONArray("cards").objects().map {
        SwipeCard(it.getInt("id"), it.getString("brand"), it.getString("ad_url"), it.str("media_url"), it.str("media_type") ?: "video",
            it.str("headline"), it.str("body"), it.num("days_live")?.toInt(), it.str("reach"), it.str("why"), it.optBoolean("has_thumb"))
    }
    /** like | pass | undo. Returns how many strategists were briefed. */
    suspend fun swipe(id: Int, verdict: String): Int = json("/api/swipes/$id", "POST", JSONObject().put("verdict", verdict)).optInt("briefed")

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
