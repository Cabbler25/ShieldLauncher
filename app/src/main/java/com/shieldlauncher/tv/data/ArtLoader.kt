package com.shieldlauncher.tv.data

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.text.TextPaint
import android.text.TextUtils
import android.util.LruCache
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import com.shieldlauncher.tv.model.AppEntry
import com.shieldlauncher.tv.model.accentOf
import com.shieldlauncher.tv.model.isGlaring
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A few pixels to take colors from. */
internal fun sample(bitmap: Bitmap): IntArray {
    val small = bitmap.scale(24, 24)
    val pixels = IntArray(24 * 24)
    small.getPixels(pixels, 0, 24, 0, 0, 24, 24)
    if (small !== bitmap) small.recycle()
    return pixels
}

/** Tile artwork, already the size it is drawn at, plus the color taken from it. */
@Immutable
class Art(
    val image: ImageBitmap, val accent: Int, val glaring: Boolean, internal val bytes: Int,
    /** The app's name is part of the picture. */
    val named: Boolean = false,
)

/**
 * Turns banners and icons into ready-to-draw tiles off the main thread. Tiles are
 * hardware bitmaps, so scrolling never uploads textures or lays out text.
 */
class ArtLoader(context: Context) {
    private val pm = context.packageManager
    private val workers = Dispatchers.IO.limitedParallelism(3)
    private val cache = object : LruCache<String, Art>(32 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Art) = value.bytes
    }

    private fun id(app: AppEntry) = "${app.key}@${app.updated}"

    fun cached(app: AppEntry): Art? = cache.get(id(app))

    suspend fun load(app: AppEntry): Art? = cached(app) ?: withContext(workers) {
        cached(app) ?: render(app)?.also { cache.put(id(app), it) }
    }

    fun trim() = cache.trimToSize(cache.maxSize() / 3)

    private fun render(app: AppEntry): Art? = try {
        val info = pm.getActivityInfo(ComponentName(app.key, app.activity), 0)
        val banner = info.loadBanner(pm) ?: info.applicationInfo.loadBanner(pm)
        val bitmap = createBitmap(WIDTH, HEIGHT)
        val accent = if (banner != null) {
            drawBanner(Canvas(bitmap), banner)
            accentOf(sample(bitmap))
        } else {
            drawIcon(Canvas(bitmap), info.loadIcon(pm), app.label)
        }
        val glaring = isGlaring(sample(bitmap))
        val hardware = bitmap.copy(Bitmap.Config.HARDWARE, false)
        if (hardware != null) bitmap.recycle()
        Art((hardware ?: bitmap).asImageBitmap(), accent, glaring, WIDTH * HEIGHT * 4, named = banner == null)
    } catch (_: PackageManager.NameNotFoundException) {
        null
    } catch (_: OutOfMemoryError) {
        cache.evictAll()
        null
    }

    /** Fills the tile, cropping rather than stretching banners that are not 16:9. */
    private fun drawBanner(canvas: Canvas, banner: Drawable) {
        val w = banner.intrinsicWidth.takeIf { it > 0 } ?: WIDTH
        val h = banner.intrinsicHeight.takeIf { it > 0 } ?: HEIGHT
        val scale = maxOf(WIDTH / w.toFloat(), HEIGHT / h.toFloat())
        val dw = (w * scale).toInt()
        val dh = (h * scale).toInt()
        val left = (WIDTH - dw) / 2
        val top = (HEIGHT - dh) / 2
        canvas.drawColor(0xFF161B24.toInt())
        banner.setBounds(left, top, left + dw, top + dh)
        banner.draw(canvas)
    }

    private fun drawIcon(canvas: Canvas, icon: Drawable, label: String): Int {
        val size = 88
        val iconBitmap = createBitmap(size, size)
        icon.setBounds(0, 0, size, size)
        icon.draw(Canvas(iconBitmap))
        val accent = accentOf(sample(iconBitmap))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        paint.shader = LinearGradient(
            0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(),
            ColorUtils.blendARGB(accent, 0xFF10141B.toInt(), 0.55f),
            ColorUtils.blendARGB(accent, 0xFF10141B.toInt(), 0.88f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), paint)
        paint.shader = null
        canvas.drawBitmap(iconBitmap, (WIDTH - size) / 2f, 34f, paint)
        iconBitmap.recycle()
        val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFF2F5FA.toInt()
            textSize = 40f
            textAlign = Paint.Align.CENTER
        }
        val line = TextUtils.ellipsize(label, text, WIDTH - 52f, TextUtils.TruncateAt.END)
        canvas.drawText(line.toString(), WIDTH / 2f, 180f, text)
        return accent
    }

    private companion object {
        // The largest tile is 200dp wide, which is 400px on the Shield's 1080p UI.
        const val WIDTH = 400
        const val HEIGHT = 225
    }
}
