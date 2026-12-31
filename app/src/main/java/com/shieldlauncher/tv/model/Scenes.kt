package com.shieldlauncher.tv.model

import kotlinx.serialization.Serializable
import java.time.Instant
import java.util.Calendar
import java.util.TimeZone

/** The part of the layout that changes with the scene. */
@Serializable
data class Look(val favorites: List<String>, val wallpaper: String, val accent: Long)

class Scene(val id: String, val name: String, val wallpaper: String, internal val categories: Set<Int>, internal val words: List<String>)

// Numbers are ApplicationInfo.CATEGORY_*. Many TV apps don't declare one, hence the words.
private const val GAME = 0
private const val AUDIO = 1
private const val VIDEO = 2
private const val NEWS = 5

val Scenes = listOf(
    Scene("everyday", "Everyday", "aurora", emptySet(), emptyList()),
    Scene(
        "movies", "Movie Night", "ember", setOf(VIDEO),
        listOf("netflix", "plex", "prime", "disney", "hulu", "hbo", "max", "youtube", "tubi", "fandango", "peacock",
            "paramount", "apple tv", "kodi", "jellyfin", "emby", "stremio", "vlc"),
    ),
    Scene(
        "gaming", "Gaming", "neon", setOf(GAME),
        listOf("geforce", "moonlight", "steam", "xbox", "play games", "retroarch", "emulator", "arcade", "kick", "twitch"),
    ),
    Scene(
        "morning", "Morning", "dawn", setOf(AUDIO, NEWS),
        listOf("news", "weather", "spotify", "music", "podcast", "radio", "tunes", "youtube"),
    ),
)

fun sceneOf(id: String): Scene = Scenes.firstOrNull { it.id == id } ?: Scenes.first()

fun sceneAfter(id: String): Scene = Scenes[(Scenes.indexOf(sceneOf(id)) + 1) % Scenes.size]

/** Favorites a scene starts with. Only a first guess; the user edits them like any others. */
fun suggestFor(scene: Scene, installed: List<AppEntry>): List<String> {
    val byWord = scene.words.flatMap { word ->
        installed.filter { app ->
            val label = app.label.lowercase()
            label.split(' ', ':', '-').any { it == word } || (word.length > 4 && word in label)
        }
    }
    return (byWord + installed.filter { it.category in scene.categories || (it.isGame && GAME in scene.categories) })
        .distinct()
        .filterNot { "server" in it.label.lowercase() || (scene.id == "movies" && "music" in it.label.lowercase()) }
        .take(8).map { it.key }
}

/** Stores the current look under its scene and brings back the one of scene [id]. */
fun Layout.switchScene(id: String, installed: List<AppEntry>): Layout {
    if (id == scene) return this
    val saved = looks + (scene to Look(favorites, prefs.wallpaper, prefs.accent))
    val next = sceneOf(id)
    val look = saved[id] ?: Look(suggestFor(next, installed).ifEmpty { favorites }, next.wallpaper, 0)
    return copy(
        scene = next.id, looks = saved, favorites = look.favorites,
        prefs = prefs.copy(wallpaper = look.wallpaper, accent = look.accent),
    )
}

/** Morning until ten, Movie Night once the sun is down. */
fun sceneAt(time: Long, zone: TimeZone = TimeZone.getDefault()): String {
    val hour = Calendar.getInstance(zone).apply { timeInMillis = time }.get(Calendar.HOUR_OF_DAY)
    return when {
        hour in 5..9 -> "morning"
        hour < 5 || (hour >= 12 && warmthAt(time, "auto", zone) >= 0.5f) -> "movies"
        else -> "everyday"
    }
}

/** Days begin at five in the morning, so a choice made at night lasts until bedtime. */
fun sceneDay(time: Long, zone: TimeZone = TimeZone.getDefault()): Long =
    Instant.ofEpochMilli(time).atZone(zone.toZoneId()).minusHours(5).toLocalDate().toEpochDay()

fun Layout.autoScene(time: Long, installed: List<AppEntry>, zone: TimeZone = TimeZone.getDefault()): Layout =
    if (!prefs.autoScenes || prefs.sceneDay == sceneDay(time, zone) || installed.isEmpty()) this
    else switchScene(sceneAt(time, zone), installed)
