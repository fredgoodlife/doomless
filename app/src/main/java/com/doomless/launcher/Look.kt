package com.doomless.launcher

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The picture on the lock screen. */
object Look {
    /** Lives outside the screen, because Android restarts the screen as soon as the picture changes. */
    val note = MutableStateFlow<String?>(null)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    fun put(done: String, what: suspend () -> Unit) { note.value = "One moment…"; scope.launch { note.value = if (runCatching { what() }.isSuccess) done else "That didn't work. Try another picture." } }

    private fun size(c: Context) = c.getSystemService(android.view.WindowManager::class.java).maximumWindowMetrics.bounds.let { it.width() to it.height() }
    private fun set(c: Context, b: Bitmap) { WallpaperManager.getInstance(c).setBitmap(b, null, true, WallpaperManager.FLAG_LOCK) }

    suspend fun photo(c: Context, uri: Uri) = withContext(Dispatchers.IO) {
        val (w, h) = size(c)
        val src = ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, uri)) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val k = maxOf(w.toFloat() / info.size.width, h.toFloat() / info.size.height) // fills the screen, cut from the middle
            d.setTargetSize((info.size.width * k).toInt().coerceAtLeast(w), (info.size.height * k).toInt().coerceAtLeast(h))
        }
        set(c, Bitmap.createBitmap(src, (src.width - w) / 2, (src.height - h) / 2, w, h))
    }

    /** The owner's goals on black, low enough to leave the clock alone. No goals: just black. */
    suspend fun goals(c: Context, goals: List<String>) = withContext(Dispatchers.IO) {
        val (w, h) = size(c)
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val canvas = Canvas(b); canvas.drawColor(0xFF0B0C0E.toInt())
        val pad = w * 0.09f; var y = h * 0.42f
        val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF6A2B.toInt() }
        goals.take(3).forEach { g ->
            val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF2F3F0.toInt(); typeface = ResourcesCompat.getFont(c, R.font.space_grotesk_700); textSize = w * 0.062f }
            val l = StaticLayout.Builder.obtain(g, 0, g.length, p, (w - pad * 2.6f).toInt()).setAlignment(Layout.Alignment.ALIGN_NORMAL).setMaxLines(3).setEllipsize(android.text.TextUtils.TruncateAt.END).build()
            canvas.drawCircle(pad + w * 0.012f, y + p.textSize * 0.66f, w * 0.012f, dot)
            canvas.save(); canvas.translate(pad * 1.6f, y); l.draw(canvas); canvas.restore()
            y += l.height + h * 0.028f
        }
        set(c, b)
    }
}
