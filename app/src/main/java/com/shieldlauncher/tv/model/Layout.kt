package com.shieldlauncher.tv.model

import kotlinx.serialization.Serializable

/** An installed app, identified by package name so layout survives app updates. */
@Serializable
data class AppEntry(
    val key: String,
    val label: String,
    val activity: String,
    val isTv: Boolean = true,
    val isGame: Boolean = false,
    val updated: Long = 0,
    /** ApplicationInfo.category, or -1. */
    val category: Int = -1,
)

@Serializable
data class Folder(val id: String, val name: String, val apps: List<String> = emptyList())

@Serializable
data class Prefs(
    val columns: Int = 6,
    /** ARGB, or 0 to follow the focused app. */
    val accent: Long = 0,
    val wallpaper: String = "aurora",
    val blurPhoto: Boolean = false,
    val idleMinutes: Int = 5,
    /** "auto" follows the sun, or "always" or "off". */
    val evening: String = "auto",
    /** How much moves in the background: "off", "subtle" or "full". */
    val effects: String = "full",
    /** Looks for the seasons, holidays and [days]. */
    val seasons: Boolean = true,
    val days: List<SpecialDay> = emptyList(),
    val sounds: Boolean = false,
    /** Weather is off until a city is chosen. */
    val city: City? = null,
    /** Keeps [city] at the Shield's own position. */
    val autoWeather: Boolean = false,
    /** The row of movies and shows. */
    val discover: Boolean = true,
)

/**
 * Everything the user has arranged. Keys of uninstalled apps are kept on purpose,
 * so reinstalling an app puts it back where it was.
 */
@Serializable
data class Layout(
    val favorites: List<String> = emptyList(),
    val order: List<String> = emptyList(),
    val hidden: Set<String> = emptySet(),
    val folders: List<Folder> = emptyList(),
    val prefs: Prefs = Prefs(),
    val seeded: Boolean = false,
    /** Only read from older versions, by [withoutScenes]. */
    val scene: String = "everyday",
    val looks: Map<String, Look> = emptyMap(),
    /** Newest first. */
    val saved: List<SavedTitle> = emptyList(),
)

/** What the home screen shows, derived from the installed apps and the layout. */
data class HomeModel(
    val favorites: List<AppEntry> = emptyList(),
    val folders: List<Folder> = emptyList(),
    val apps: List<AppEntry> = emptyList(),
    val byKey: Map<String, AppEntry> = emptyMap(),
)

fun buildHome(installed: List<AppEntry>, layout: Layout): HomeModel {
    val byKey = installed.associateBy { it.key }
    val rank = HashMap<String, Int>()
    layout.order.forEachIndexed { i, key -> rank[key] = i }
    val favorites = layout.favorites.toSet()
    val foldered = layout.folders.flatMapTo(HashSet()) { it.apps }
    return HomeModel(
        favorites = layout.favorites.mapNotNull(byKey::get).filter { it.key !in layout.hidden },
        folders = layout.folders,
        apps = installed
            .filter { it.key !in layout.hidden && it.key !in foldered && it.key !in favorites }
            .sortedWith(
                compareBy<AppEntry> { rank[it.key] ?: Int.MAX_VALUE }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.label }
                    .thenBy { it.key },
            ),
        byKey = byKey,
    )
}

/** Moves [key] by [delta] places among the [visible] items, leaving hidden ones in place. */
fun List<String>.moveBy(key: String, delta: Int, visible: Set<String>): List<String> {
    val shown = filter { it in visible }
    val from = shown.indexOf(key)
    if (from < 0) return this
    val to = (from + delta).coerceIn(0, shown.lastIndex)
    if (to == from) return this
    val target = shown[to]
    val result = toMutableList()
    result.remove(key)
    result.add(result.indexOf(target) + if (delta > 0) 1 else 0, key)
    return result
}

fun Layout.toggleFavorite(key: String): Layout =
    copy(favorites = if (key in favorites) favorites - key else favorites + key)

fun Layout.moveFavorite(key: String, delta: Int, visible: Set<String>): Layout =
    copy(favorites = favorites.moveBy(key, delta, visible))

/** [shown] is the grid as currently displayed; it becomes the explicit order. */
fun Layout.moveApp(key: String, delta: Int, shown: List<String>): Layout {
    val shownSet = shown.toSet()
    return copy(order = shown.moveBy(key, delta, shownSet) + order.filter { it !in shownSet })
}

fun Layout.setHidden(key: String, hide: Boolean): Layout =
    copy(hidden = if (hide) hidden + key else hidden - key)

/** Puts [key] in one folder only; a null [folderId] takes it out of every folder. */
fun Layout.moveToFolder(key: String, folderId: String?): Layout =
    copy(
        folders = folders.map { folder ->
            val without = folder.apps - key
            folder.copy(apps = if (folder.id == folderId) without + key else without)
        },
    )

fun Layout.addFolder(firstApp: String): Layout {
    val number = generateSequence(1) { it + 1 }.first { n -> folders.none { it.id == "f$n" } }
    return copy(folders = folders + Folder("f$number", "Folder $number")).moveToFolder(firstApp, "f$number")
}

fun Layout.renameFolder(id: String, name: String): Layout =
    if (name.isBlank()) this
    else copy(folders = folders.map { if (it.id == id) it.copy(name = name.trim()) else it })

fun Layout.deleteFolder(id: String): Layout = copy(folders = folders.filter { it.id != id })
