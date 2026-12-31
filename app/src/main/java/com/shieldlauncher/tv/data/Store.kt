package com.shieldlauncher.tv.data

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shieldlauncher.tv.model.AppEntry
import com.shieldlauncher.tv.model.Layout
import com.shieldlauncher.tv.model.buildHome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileNotFoundException

/**
 * Process-wide launcher state. All writes happen on the main thread; files are
 * read and written on IO. The last app list is kept on disk so a cold start can
 * draw the full home screen before the package manager has answered.
 */
class Store(
    context: Context, private val scope: CoroutineScope,
    /** A last change to the saved layout before it is first shown. */
    private val arrange: (Layout, List<AppEntry>) -> Layout = { layout, _ -> layout },
) {
    private val app = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true }
    private val io = Dispatchers.IO.limitedParallelism(1)
    private val layoutFile = File(app.filesDir, "layout.json")
    private val snapshotFile = File(app.cacheDir, "apps.json")

    var apps by mutableStateOf(emptyList<AppEntry>())
        private set
    var layout by mutableStateOf(Layout())
        private set
    var ready by mutableStateOf(false)
        private set
    val home by derivedStateOf { buildHome(apps, layout) }

    private var saving: Job? = null
    private val source = AppSource(app) { scheduleRefresh() }
    private var refreshing: Job? = null

    fun start() {
        scope.launch {
            val (saved, snapshot) = withContext(io) {
                read(layoutFile, Layout.serializer()) to read(snapshotFile, ListSerializer(AppEntry.serializer()))
            }
            layout = saved ?: Layout()
            apps = snapshot.orEmpty()
            ready = true
            update { arrange(it, apps) }
            source.watch()
            refresh()
        }
    }

    fun update(change: (Layout) -> Layout) {
        val next = change(layout)
        if (!ready || next == layout) return
        layout = next
        saving?.cancel()
        saving = scope.launch {
            delay(250)
            withContext(io) { write(layoutFile, Layout.serializer(), next) }
        }
    }

    /** Writes a pending change at once; called when the launcher leaves the screen. */
    fun flush() {
        if (saving?.isActive != true) return
        saving?.cancel()
        val current = layout
        saving = scope.launch(io) { write(layoutFile, Layout.serializer(), current) }
    }

    private fun scheduleRefresh() {
        refreshing?.cancel()
        refreshing = scope.launch {
            delay(300) // an update fires several package events in a row
            refresh()
        }
    }

    private suspend fun refresh() {
        val fresh = withContext(Dispatchers.IO) { source.load() }
        if (!layout.seeded && fresh.isNotEmpty()) {
            update { it.copy(seeded = true, favorites = it.favorites.ifEmpty { suggestFavorites(fresh) }) }
        }
        if (fresh == apps) return
        apps = fresh
        withContext(io) { write(snapshotFile, ListSerializer(AppEntry.serializer()), fresh) }
    }

    private fun suggestFavorites(installed: List<AppEntry>): List<String> {
        val keys = installed.map { it.key }
        return (POPULAR.filter { it in keys } + installed.filter { it.isTv }.map { it.key }).distinct().take(6)
    }

    private fun <T> read(file: File, serializer: KSerializer<T>): T? = try {
        json.decodeFromString(serializer, AtomicFile(file).readFully().decodeToString())
    } catch (_: FileNotFoundException) {
        null
    } catch (e: Exception) {
        // Keep the unreadable file for recovery rather than overwriting it.
        Log.w("Store", "Could not read ${file.name}", e)
        file.renameTo(File(file.path + ".bad"))
        null
    }

    private fun <T> write(file: File, serializer: KSerializer<T>, value: T) {
        val target = AtomicFile(file)
        val out = try {
            target.startWrite()
        } catch (e: java.io.IOException) {
            Log.e("Store", "Could not open ${file.name}", e)
            return
        }
        try {
            out.write(json.encodeToString(serializer, value).encodeToByteArray())
            target.finishWrite(out)
        } catch (e: java.io.IOException) {
            Log.e("Store", "Could not write ${file.name}", e)
            target.failWrite(out)
        }
    }

    private companion object {
        val POPULAR = listOf(
            "com.google.android.youtube.tv",
            "com.netflix.ninja",
            "com.plexapp.android",
            "com.nvidia.tegrazone3",
            "com.disney.disneyplus",
            "com.amazon.amazonvideo.livingroom",
        )
    }
}
