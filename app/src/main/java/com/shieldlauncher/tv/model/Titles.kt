package com.shieldlauncher.tv.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.Locale

/** A movie or a show. */
@Serializable
data class Title(
    val id: Int,
    val show: Boolean,
    val name: String,
    val year: String = "",
    val overview: String = "",
    val rating: Double = 0.0,
    val genres: List<Int> = emptyList(),
    val poster: String? = null,
    val backdrop: String? = null,
) {
    val key get() = if (show) "tv/$id" else "movie/$id"

    /** "Movie · 2026 · ★ 7.4 · Drama, Action" */
    fun line(vararg extra: String): String = listOf(
        if (show) "Show" else "Movie",
        year,
        *extra,
        if (rating > 0) "★ %.1f".format(Locale.US, rating) else "",
        genres.mapNotNull(GENRES::get).take(2).joinToString(", "),
    ).filter { it.isNotEmpty() }.joinToString("  ·  ")
}

/** [stream] and [rent] are TMDB's numbers for services; [next] and [last] are the days episodes air. */
@Serializable
data class Detail(
    val length: String = "",
    val stream: List<Int> = emptyList(),
    val rent: List<Int> = emptyList(),
    val trailer: String? = null,
    /** 0 for shows. */
    val minutes: Int = 0,
    val next: String? = null,
    val last: String? = null,
) {
    /** The user's own apps that have it at no extra cost. Plex is left out: it would read like the user's library. */
    fun streaming(installed: Set<String>): List<Service> =
        SERVICES.filter { it.app in installed && it.name != "Plex" && it.ids.any(stream::contains) }

    /** The user's own apps that stream it, or failing that, those that rent or sell it. */
    fun services(installed: Set<String>): List<Service> {
        fun own(from: List<Int>) = from.mapNotNull { id -> SERVICES.firstOrNull { id in it.ids && it.app in installed } }.distinct()
        return own(stream).ifEmpty { own(rent) }
    }
}

/** A streaming app and the numbers TMDB knows it by. */
class Service(val name: String, val app: String, vararg val ids: Int)

val SERVICES = listOf(
    Service("Netflix", "com.netflix.ninja", 8, 1796),
    Service("Prime Video", "com.amazon.amazonvideo.livingroom", 9, 2100, 613),
    Service("Disney+", "com.disney.disneyplus", 337),
    Service("Hulu", "com.hulu.livingroomplus", 15),
    Service("HBO Max", "com.wbd.stream", 1899),
    Service("Apple TV", "com.apple.atve.androidtv.appletv", 350),
    Service("Paramount+", "com.cbs.ott", 2303, 2616),
    Service("Peacock", "com.peacocktv.peacockandroid", 386, 387),
    Service("Tubi", "com.tubitv", 73),
    Service("Plex", "com.plexapp.android", 538),
    Service("Pluto TV", "tv.pluto.android", 300),
    Service("Crunchyroll", "com.crunchyroll.crunchyroid", 283),
    Service("YouTube", "com.google.android.youtube.tv", 235),
    Service("Fandango at Home", "air.com.vudu.air.DownloaderTablet", 332, 7),
)

private val GENRES = mapOf(
    28 to "Action", 12 to "Adventure", 16 to "Animation", 35 to "Comedy", 80 to "Crime", 99 to "Documentary",
    18 to "Drama", 10751 to "Family", 14 to "Fantasy", 36 to "History", 27 to "Horror", 10402 to "Music",
    9648 to "Mystery", 10749 to "Romance", 878 to "Science fiction", 10770 to "TV movie", 53 to "Thriller",
    10752 to "War", 37 to "Western", 10759 to "Action", 10762 to "Kids", 10763 to "News", 10764 to "Reality",
    10765 to "Sci-fi & fantasy", 10766 to "Soap", 10767 to "Talk", 10768 to "War & politics",
)

class Mood(val name: String, val movies: String, val shows: String)

val MOODS = listOf(
    Mood("Anything", "", ""),
    Mood("Funny", "35", "35"),
    Mood("Exciting", "28|53|12", "10759|80"),
    Mood("Cozy", "10751|10749", "10751|35"),
    Mood("Thoughtful", "18|36|99", "18|99"),
    Mood("Mind-bending", "878|9648", "10765|9648"),
    Mood("Spooky", "27", "9648"),
)

fun Mood.genres(length: Length) = if (length.show) shows else movies

/** Genres that suit two moods at once. TMDB takes "and" or "or" but not both, so this is one question per pair. */
fun bothGenres(one: String, two: String): List<String> {
    if (one.isEmpty() || two.isEmpty() || one == two) return listOf(one.ifEmpty { two })
    return one.split('|').flatMap { a -> two.split('|').map { b -> setOf(a, b) } }.distinct()
        .sortedBy { it.size }.map { it.joinToString(",") }
}

class Length(val name: String, val show: Boolean, val from: Int? = null, val to: Int? = null)

val LENGTHS = listOf(
    Length("Half an hour", show = true, from = 10, to = 35),
    Length("Under 1h 45m", show = false, from = 60, to = 105),
    Length("A long movie", show = false, from = 105),
    Length("A new series", show = true, from = 36),
)

/** Fandango and Plex also sell. TMDB would count a title they sell as streaming if anyone at all streams it. */
private val STORES = setOf(7, 538)

/** The TMDB question behind "Pick something for me"; [services] narrows it to apps the user has. */
fun pickQuery(
    mood: Mood, length: Length, region: String, services: List<Service>, page: Int, genres: String = mood.genres(length),
): Pair<String, Map<String, String>> =
    (if (length.show) "discover/tv" else "discover/movie") to buildMap {
        put("sort_by", "popularity.desc")
        put("include_adult", "false")
        put("vote_average.gte", "7")
        put("vote_count.gte", if (length.show) "150" else "400")
        put("page", "$page")
        if (genres.isNotEmpty()) put("with_genres", genres)
        length.from?.let { put("with_runtime.gte", "$it") }
        length.to?.let { put("with_runtime.lte", "$it") }
        val ids = services.flatMap { it.ids.toList() } - STORES
        if (ids.isNotEmpty()) {
            put("watch_region", region)
            put("with_watch_providers", ids.joinToString("|"))
            put("with_watch_monetization_types", "flatrate|free|ads")
        }
    }

// The parts of TMDB's answers that are used.
@Serializable
internal data class TitlesReply(val results: List<Item> = emptyList()) {
    @Serializable
    data class Item(
        val id: Int,
        @SerialName("media_type") val type: String? = null,
        val title: String? = null,
        val name: String? = null,
        @SerialName("release_date") val released: String? = null,
        @SerialName("first_air_date") val aired: String? = null,
        val overview: String? = null,
        @SerialName("vote_average") val rating: Double = 0.0,
        @SerialName("genre_ids") val genres: List<Int> = emptyList(),
        @SerialName("poster_path") val poster: String? = null,
        @SerialName("backdrop_path") val backdrop: String? = null,
    )

    /** Skips people and anything without pictures. */
    fun titles(show: Boolean = false): List<Title> = results.mapNotNull { r ->
        val isShow = when (r.type) { null -> show; "tv" -> true; "movie" -> false; else -> return@mapNotNull null }
        val name = r.title ?: r.name
        if (name.isNullOrBlank() || r.poster == null || r.backdrop == null) null
        else Title(
            r.id, isShow, name, (r.released ?: r.aired).orEmpty().take(4), r.overview.orEmpty(), r.rating, r.genres, r.poster, r.backdrop,
        )
    }.distinctBy { it.key }
}

@Serializable
internal data class DetailReply(
    val runtime: Int? = null,
    @SerialName("number_of_seasons") val seasons: Int? = null,
    @SerialName("watch/providers") val providers: Providers = Providers(),
    val videos: Videos = Videos(),
    @SerialName("next_episode_to_air") val next: Episode? = null,
    @SerialName("last_episode_to_air") val last: Episode? = null,
) {
    @Serializable
    data class Episode(@SerialName("air_date") val day: String? = null)

    @Serializable
    data class Providers(val results: Map<String, Region> = emptyMap())

    @Serializable
    data class Region(
        val flatrate: List<Entry> = emptyList(), val free: List<Entry> = emptyList(), val ads: List<Entry> = emptyList(),
        val rent: List<Entry> = emptyList(), val buy: List<Entry> = emptyList(),
    )

    @Serializable
    data class Entry(@SerialName("provider_id") val id: Int)

    @Serializable
    data class Videos(val results: List<Video> = emptyList())

    @Serializable
    data class Video(val key: String, val site: String = "", val type: String = "", val official: Boolean = false)

    fun detail(region: String): Detail {
        val here = providers.results[region] ?: Region()
        fun List<Entry>.all() = map { it.id }.distinct()
        val length = when {
            (runtime ?: 0) > 0 -> if (runtime!! < 60) "${runtime}m" else "${runtime / 60}h ${runtime % 60}m"
            (seasons ?: 0) > 0 -> if (seasons == 1) "1 season" else "$seasons seasons"
            else -> ""
        }
        val onYouTube = videos.results.filter { it.site == "YouTube" && it.type in setOf("Trailer", "Teaser") }
        return Detail(
            length, (here.flatrate + here.free + here.ads).all(), (here.rent + here.buy).all(),
            onYouTube.maxByOrNull { (if (it.type == "Trailer") 2 else 0) + (if (it.official) 1 else 0) }?.key,
            runtime ?: 0, next?.day, last?.day,
        )
    }
}
