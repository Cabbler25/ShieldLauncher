package com.shieldlauncher.tv.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.shieldlauncher.tv.model.Detail
import com.shieldlauncher.tv.model.DetailReply
import com.shieldlauncher.tv.model.Festive
import com.shieldlauncher.tv.model.Length
import com.shieldlauncher.tv.model.Mood
import com.shieldlauncher.tv.model.SERVICES
import com.shieldlauncher.tv.model.Service
import com.shieldlauncher.tv.model.Title
import com.shieldlauncher.tv.model.TitlesReply
import com.shieldlauncher.tv.model.accentOf
import com.shieldlauncher.tv.model.bothGenres
import com.shieldlauncher.tv.model.genres
import com.shieldlauncher.tv.model.pickQuery
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Movies and shows from TMDB. The home screen draws the list saved last time; a new
 * one is fetched in the background twice a day, and pictures are kept on disk.
 */
class Titles(context: Context, private val key: String, private val get: (String) -> ByteArray?) {
    @Serializable
    private class Saved(
        val fetched: Long, val titles: List<Title>,
        val known: Map<String, Detail> = emptyMap(), val inPlex: Set<String> = emptySet(),
        val festive: List<Title> = emptyList(), val occasion: String = "", val occasionLabel: String = "",
    )

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val file = File(context.cacheDir, "trending.json")
    private val pictures = File(context.cacheDir, "pictures")
    private val workers = Dispatchers.IO.limitedParallelism(3)
    private val disk = Dispatchers.IO.limitedParallelism(1)
    private val details = ConcurrentHashMap<String, Detail>()
    private val posters = object : LruCache<String, Art>(10 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Art) = value.bytes
    }
    private val backdrops = LruCache<String, ImageBitmap>(4)
    private val region = Locale.getDefault().country.ifEmpty { "US" }
    private var fetched = 0L

    /** Without a key there is nothing to show, and nothing is ever requested. */
    val enabled = key.isNotEmpty()

    var trending by mutableStateOf(emptyList<Title>())
        private set

    /** Where to watch the titles of the slideshow, by [Title.key]. */
    var known by mutableStateOf(emptyMap<String, Detail>())
        private set

    /** Which of them are in the user's Plex library, as far as is known. */
    var inPlex by mutableStateOf(emptySet<String>())
        private set

    /** Movies for the time of year, called [occasion]. */
    var festive by mutableStateOf(emptyList<Title>())
        private set
    private var occasion = ""
    var occasionLabel = ""
        private set

    /** Finds the movies for [wanted], once per occasion. */
    suspend fun celebrate(wanted: Festive?) {
        if (!enabled || wanted?.id.orEmpty() == occasion) return
        while (wanted != null) {
            val found = withContext(Dispatchers.IO) {
                (1..2).map { page -> async(workers) { ask<TitlesReply>("discover/movie", FESTIVE + wanted.query + ("page" to "$page"))?.titles() } }.awaitAll()
            }.filterNotNull().flatten().distinctBy { it.key }
            if (found.isNotEmpty()) {
                occasionLabel = wanted.label
                festive = found
                break
            }
            delay(RETRY)
        }
        if (wanted == null) festive = emptyList()
        occasion = wanted?.id.orEmpty()
        keep()
    }

    fun start(scope: CoroutineScope) {
        if (!enabled) return
        scope.launch {
            val saved = withContext(Dispatchers.IO) { read() } ?: return@launch
            if (fetched == 0L) {
                fetched = saved.fetched
                trending = saved.titles
                known = saved.known
                inPlex = saved.inPlex
                festive = saved.festive
                occasion = saved.occasion
                occasionLabel = saved.occasionLabel
            }
        }
    }

    /** Keeps [trending], and what is known about it and the user's [kept] titles, fresh while the launcher is showing. */
    suspend fun follow(kept: List<Title>) {
        if (!enabled) return
        while (true) {
            val age = System.currentTimeMillis() - fetched
            if (age !in 0 until FRESH) {
                val list = withContext(Dispatchers.IO) { ask<TitlesReply>("trending/all/week")?.titles() }
                if (list.isNullOrEmpty()) {
                    delay(RETRY)
                    continue
                }
                if (trending.isEmpty()) trending = list // the very first time there is nothing else to show
                val all = (list + kept + festive).distinctBy { it.key }
                val fresh = lookUp(all)
                fetched = System.currentTimeMillis()
                known = all.mapNotNull { title -> (fresh[title.key] ?: known[title.key])?.let { title.key to it } }.toMap()
                trending = list
                keep()
            } else {
                val missing = (trending + kept + festive).distinctBy { it.key }.filter { it.key !in known }
                if (missing.isNotEmpty()) {
                    known = known + lookUp(missing)
                    keep()
                }
            }
            delay((FRESH - (System.currentTimeMillis() - fetched)).coerceAtLeast(1_000))
        }
    }

    private suspend fun lookUp(titles: List<Title>): Map<String, Detail> = coroutineScope {
        titles.map { title -> async(workers) { fetch(title)?.let { title.key to it } } }.awaitAll().filterNotNull().toMap()
    }

    /** [has] answers null when it can't tell, and then the last answer stands. */
    suspend fun checkPlex(titles: List<Title>, has: suspend (Title) -> Boolean?) {
        val answers = titles.associate { it.key to has(it) }
        val now = inPlex.filterTo(HashSet()) { answers[it] != false } + answers.filterValues { it == true }.keys
        if (now == inPlex) return
        inPlex = now
        keep()
    }

    suspend fun forgetPlex() {
        inPlex = emptySet()
        keep()
    }

    suspend fun detail(title: Title): Detail? =
        known[title.key] ?: details[title.key] ?: withContext(Dispatchers.IO) { fetch(title) }

    private fun fetch(title: Title): Detail? =
        ask<DetailReply>(title.key, mapOf("append_to_response" to "watch/providers,videos"))
            ?.detail(region)?.also { details[title.key] = it }

    suspend fun search(name: String): List<Title>? = withContext(Dispatchers.IO) {
        ask<TitlesReply>("search/multi", mapOf("query" to name, "include_adult" to "false"))?.titles()
    }

    /** A shuffled handful to suggest from, or null if TMDB could not be reached. */
    suspend fun pick(mood: Mood, length: Length, installed: Set<String>, other: Mood? = null): List<Title>? = withContext(Dispatchers.IO) {
        val genres = if (other == null) listOf(mood.genres(length)) else bothGenres(mood.genres(length), other.genres(length)).take(6)
        val mine = SERVICES.filter { it.app in installed }
        // Something the user can start right now if possible, otherwise anything that fits.
        val tries = listOf(mine to (1..3).random(), mine to 1, emptyList<Service>() to 1)
        var answered = false
        for ((services, page) in tries) {
            val replies = genres.map { wanted ->
                async(workers) {
                    val (path, query) = pickQuery(mood, length, region, services, page, wanted)
                    ask<TitlesReply>(path, query)
                }
            }.awaitAll().filterNotNull()
            if (replies.isEmpty()) continue
            answered = true
            val found = replies.flatMap { it.titles(length.show) }.distinctBy { it.key }
            if (found.isNotEmpty()) return@withContext found.shuffled()
        }
        if (answered) emptyList() else null
    }

    suspend fun poster(title: Title): Art? {
        val path = title.poster ?: return null
        return posters[path] ?: withContext(workers) {
            val bitmap = picture("w185", path)?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } ?: return@withContext null
            val accent = accentOf(sample(bitmap))
            val hardware = bitmap.copy(Bitmap.Config.HARDWARE, false)
            if (hardware != null) bitmap.recycle()
            val shown = hardware ?: bitmap
            Art(shown.asImageBitmap(), accent, false, shown.width * shown.height * 4).also { posters.put(path, it) }
        }
    }

    suspend fun backdrop(path: String): ImageBitmap? = backdrops[path] ?: withContext(workers) {
        val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.HARDWARE }
        picture("w1280", path)?.let { BitmapFactory.decodeByteArray(it, 0, it.size, options) }
            ?.asImageBitmap()?.also { backdrops.put(path, it) }
    }

    fun trim() {
        posters.trimToSize(posters.maxSize() / 3)
        backdrops.evictAll()
    }

    private fun picture(size: String, path: String): ByteArray? {
        val saved = File(pictures, size + path.replace('/', '_'))
        try {
            if (saved.exists()) return saved.readBytes().also { saved.setLastModified(System.currentTimeMillis()) }
        } catch (e: IOException) {
            Log.i("Titles", "Unreadable picture", e)
        }
        val bytes = get("https://image.tmdb.org/t/p/$size$path") ?: return null
        try {
            pictures.mkdirs()
            // Renamed into place, so a half-written file is never read.
            val part = File.createTempFile("part", null, pictures)
            part.writeBytes(bytes)
            part.renameTo(saved)
        } catch (e: IOException) {
            Log.i("Titles", "Could not keep a picture", e)
        }
        return bytes
    }

    private fun read(): Saved? = try {
        if (file.exists()) json.decodeFromString<Saved>(file.readText()) else null
    } catch (_: IOException) {
        null
    } catch (_: SerializationException) {
        null
    }

    private suspend fun keep() = withContext(disk) {
        val value = Saved(fetched, trending, known, inPlex, festive, occasion, occasionLabel)
        try {
            file.writeText(json.encodeToString(Saved.serializer(), value))
        } catch (e: IOException) {
            Log.w("Titles", "Could not save the list", e)
        }
        val old = System.currentTimeMillis() - KEEP
        pictures.listFiles()?.filter { it.lastModified() < old }?.forEach { it.delete() }
    }

    private inline fun <reified T> ask(path: String, query: Map<String, String> = emptyMap()): T? {
        val all = query + mapOf("language" to Locale.getDefault().toLanguageTag(), "api_key" to key)
        val address = all.entries.joinToString("&", "https://api.themoviedb.org/3/$path?") { (name, value) ->
            "$name=${URLEncoder.encode(value, "UTF-8")}"
        }
        return try {
            get(address)?.let { json.decodeFromString<T>(it.decodeToString()) }
        } catch (_: SerializationException) {
            Log.w("Titles", "Unexpected answer for $path")
            null
        }
    }

    private companion object {
        val FESTIVE = mapOf("sort_by" to "popularity.desc", "include_adult" to "false", "vote_count.gte" to "200", "vote_average.gte" to "6")
        const val FRESH = 12 * 60 * 60_000L
        const val RETRY = 10 * 60_000L
        const val KEEP = 10 * 24 * 60 * 60_000L
    }
}
