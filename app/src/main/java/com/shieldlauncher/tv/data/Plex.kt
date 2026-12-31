package com.shieldlauncher.tv.data

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shieldlauncher.tv.model.Title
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
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** One movie or show on one Plex server. */
data class PlexItem(val server: String, val id: String)

/**
 * Looks titles up in the user's own Plex library. Signing in happens on plex.tv with a
 * short code, so no password is ever typed here. The sign-in stays on this device, out
 * of backups, and goes only to plex.tv and the user's servers, always encrypted.
 */
class Plex(context: Context, private val send: (Call) -> ByteArray?) {
    @Serializable
    private data class Server(val id: String, val token: String, val addresses: List<String>)

    @Serializable
    private data class Saved(val client: String, val token: String? = null, val servers: List<Server> = emptyList(), val listed: Long = 0)

    @Serializable
    private data class Pin(val id: Long, val code: String, val authToken: String? = null)

    @Serializable
    private data class Resource(
        val clientIdentifier: String, val provides: String = "", val owned: Boolean = false,
        val accessToken: String? = null, val connections: List<Connection> = emptyList(),
    )

    @Serializable
    private data class Connection(val uri: String, val local: Boolean = false, val relay: Boolean = false)

    @Serializable
    private data class Found(val MediaContainer: Container = Container())

    @Serializable
    private data class Container(val Hub: List<Hub> = emptyList())

    @Serializable
    private data class Hub(val type: String = "", val Metadata: List<Item> = emptyList())

    @Serializable
    private data class Item(val ratingKey: String, val title: String = "", val year: Int = 0, val Guid: List<Id> = emptyList())

    @Serializable
    private data class Id(val id: String = "")

    private class Answer(val item: PlexItem?, val at: Long)

    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val file = File(context.noBackupFilesDir, "plex.json")
    private val reachable = ConcurrentHashMap<String, String>()
    private val answers = ConcurrentHashMap<String, Answer>()
    @Volatile private var saved = Saved(UUID.randomUUID().toString())

    var connected by mutableStateOf(false)
        private set

    fun start(scope: CoroutineScope) {
        scope.launch {
            withContext(Dispatchers.IO) { read() }?.let { saved = it }
            connected = saved.token != null
        }
    }

    /** Servers move to new addresses now and then. */
    suspend fun follow() {
        while (true) {
            if (saved.token != null && System.currentTimeMillis() - saved.listed > RELIST) listServers()
            delay(RELIST)
        }
    }

    /** Shows a code to enter at plex.tv/link and waits for that. False if Plex can't be reached or the code runs out. */
    suspend fun link(show: (String) -> Unit): Boolean {
        val pin = withContext(Dispatchers.IO) { ask<Pin>("https://plex.tv/api/v2/pins", post = true) } ?: return false
        show(pin.code)
        repeat(CODE_LIFE / POLL) {
            withContext(Dispatchers.Main) { delay(POLL * 1000L) }
            val token = withContext(Dispatchers.IO) { ask<Pin>("https://plex.tv/api/v2/pins/${pin.id}") }?.authToken
            if (!token.isNullOrEmpty()) {
                keep(saved.copy(token = token))
                listServers()
                connected = true
                return true
            }
        }
        return false
    }

    suspend fun disconnect() {
        keep(Saved(saved.client))
        reachable.clear()
        answers.clear()
        connected = false
    }

    /** Null if it is not in the library, or if that can't be told right now. */
    suspend fun find(title: Title): PlexItem? {
        if (!connected) return null
        val now = System.currentTimeMillis()
        answers[title.key]?.takeIf { now - it.at < REMEMBER }?.let { return it.item }
        var sure = true
        val item = withContext(Dispatchers.IO) {
            saved.servers.map { server -> async { search(server, title) } }.awaitAll()
        }.onEach { if (it == null) sure = false }.firstNotNullOfOrNull { it?.firstOrNull() }
        if (item != null || sure) answers[title.key] = Answer(item, now)
        return item
    }

    /** Null if that can't be told right now. */
    suspend fun has(title: Title): Boolean? =
        if (find(title) != null) true else answers[title.key]?.let { it.item != null }

    /** Null if the server did not answer. */
    private suspend fun search(server: Server, title: Title): List<PlexItem>? {
        val base = address(server) ?: return null
        val kind = if (title.show) "tv" else "movies"
        val query = URLEncoder.encode(title.name, "UTF-8")
        val found = ask<Found>("$base/hubs/search?query=$query&searchTypes=$kind&includeGuids=1&limit=30", server.token)
        if (found == null) {
            reachable.remove(server.id)
            return null
        }
        return found.MediaContainer.Hub.filter { it.type == if (title.show) "show" else "movie" }.flatMap { it.Metadata }
            .filter { item ->
                val ids = item.Guid.map { it.id }.filter { it.startsWith("tmdb://") }
                // Names repeat, so they count only when Plex has no number to compare.
                if (ids.isNotEmpty()) "tmdb://${title.id}" in ids
                else item.title.equals(title.name, ignoreCase = true) && "${item.year}" == title.year
            }
            .map { PlexItem(server.id, it.ratingKey) }
    }

    /** Tries every address at once and prefers the earlier ones, which are on the home network. */
    private suspend fun address(server: Server): String? = reachable[server.id] ?: coroutineScope {
        server.addresses.map { base -> async(Dispatchers.IO) { base.takeIf { send(call("$it/identity", server.token)) != null } } }
            .awaitAll().firstNotNullOfOrNull { it }
    }?.also { reachable[server.id] = it }

    private suspend fun listServers() {
        val token = saved.token ?: return
        val all = withContext(Dispatchers.IO) {
            ask<List<Resource>>("https://clients.plex.tv/api/v2/resources?includeHttps=1&includeRelay=1", token)
        } ?: return
        val servers = all.filter { "server" in it.provides.split(",") && it.accessToken != null }
        // Servers shared by friends only count for someone without their own.
        val mine = servers.filter { it.owned }.ifEmpty { servers }.map { server ->
            Server(
                server.clientIdentifier, server.accessToken!!,
                server.connections.filter { it.uri.startsWith("https://") }.sortedBy { (if (it.local) 0 else 1) + (if (it.relay) 2 else 0) }.map { it.uri },
            )
        }
        reachable.clear()
        answers.clear()
        keep(saved.copy(servers = mine, listed = System.currentTimeMillis()))
    }

    private fun call(address: String, token: String?, post: Boolean = false) = Call(
        address,
        buildMap {
            put("Accept", "application/json")
            put("X-Plex-Product", "Shield Launcher")
            put("X-Plex-Device-Name", "Shield Launcher")
            put("X-Plex-Client-Identifier", saved.client)
            if (token != null) put("X-Plex-Token", token)
        },
        post, if ("plex.tv/" in address) 8_000 else 2_500,
    )

    private inline fun <reified T> ask(address: String, token: String? = null, post: Boolean = false): T? = try {
        send(call(address, token, post))?.let { json.decodeFromString<T>(it.decodeToString()) }
    } catch (_: SerializationException) {
        Log.w("Plex", "Unexpected answer")
        null
    }

    private suspend fun keep(value: Saved) {
        saved = value
        withContext(Dispatchers.IO) {
            try {
                file.writeText(json.encodeToString(Saved.serializer(), value))
            } catch (e: IOException) {
                Log.w("Plex", "Could not save the sign-in", e)
            }
        }
    }

    private fun read(): Saved? = try {
        if (file.exists()) json.decodeFromString<Saved>(file.readText()) else null
    } catch (_: IOException) {
        null
    } catch (_: SerializationException) {
        null
    }

    private companion object {
        const val POLL = 2
        const val CODE_LIFE = 14 * 60
        const val REMEMBER = 30 * 60_000L
        const val RELIST = 6 * 60 * 60_000L
    }
}
