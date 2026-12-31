package com.shieldlauncher.tv.data

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import android.util.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.scale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** The user's own photo as a background, stored as a screen-sized copy. */
class Wallpapers(private val context: Context) {
    private val file = File(context.filesDir, "wallpaper.jpg")

    suspend fun load(blurred: Boolean): ImageBitmap? = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext null
        try {
            val source = ImageDecoder.createSource(file)
            if (!blurred) {
                ImageDecoder.decodeBitmap(source).asImageBitmap()
            } else {
                // Android 11 has no live blur. Shrinking hard and letting the GPU
                // stretch the result looks the same and costs nothing per frame.
                val soft = ImageDecoder.decodeBitmap(source) { d, _, _ ->
                    d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    d.setTargetSize(240, 135)
                }
                soft.scale(48, 27).scale(240, 135).asImageBitmap()
            }
        } catch (e: IOException) {
            Log.w("Wallpapers", "Could not read the wallpaper", e)
            null
        }
    }

    /** Copies [uri] in, center-cropped to 16:9. Returns false if it can't be read. */
    suspend fun import(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val temp = File(context.cacheDir, "wallpaper.tmp")
        try {
            val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val scale = maxOf(WIDTH / info.size.width.toFloat(), HEIGHT / info.size.height.toFloat())
                val w = maxOf(WIDTH, (info.size.width * scale).toInt())
                val h = maxOf(HEIGHT, (info.size.height * scale).toInt())
                d.setTargetSize(w, h)
                val left = (w - WIDTH) / 2
                val top = (h - HEIGHT) / 2
                d.crop = android.graphics.Rect(left, top, left + WIDTH, top + HEIGHT)
            }
            temp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            temp.copyTo(file, overwrite = true)
            true
        } catch (e: IOException) {
            Log.w("Wallpapers", "Could not import the photo", e)
            false
        } catch (e: SecurityException) {
            Log.w("Wallpapers", "No access to the photo", e)
            false
        } finally {
            temp.delete()
        }
    }

    suspend fun photos(): List<Uri> = withContext(Dispatchers.IO) {
        val base = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val result = ArrayList<Uri>()
        context.contentResolver.query(
            base, arrayOf(MediaStore.Images.Media._ID), null, null,
            "${MediaStore.Images.Media.DATE_ADDED} DESC",
        )?.use { cursor ->
            while (cursor.moveToNext() && result.size < 300) {
                result += ContentUris.withAppendedId(base, cursor.getLong(0))
            }
        }
        result
    }

    suspend fun thumbnail(uri: Uri): ImageBitmap? = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.loadThumbnail(uri, Size(320, 180), null).asImageBitmap()
        } catch (_: IOException) {
            null
        }
    }

    private companion object {
        const val WIDTH = 1920
        const val HEIGHT = 1080
    }
}
