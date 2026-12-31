package com.shieldlauncher.tv.model

import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin

enum class Season { Winter, Spring, Summer, Autumn }

fun seasonOf(date: LocalDate, south: Boolean): Season =
    Season.entries[(date.monthValue % 12 / 3 + if (south) 2 else 0) % 4]

/** What comes down the screen, or up, or just hovers. */
enum class Falling { Snow, Rain, Petals, Motes, Leaves, Hearts, Clovers, Confetti }

/** Movies that suit a time of year, as a TMDB question. */
class Festive(val id: String, val label: String, val query: Map<String, String>)

/** Dates are written as month * 100 + day. */
private val LocalDate.short get() = monthValue * 100 + dayOfMonth

class Holiday(
    val name: String,
    val colors: List<Long>,
    val falling: Falling?,
    val lights: Boolean = false,
    val bats: Boolean = false,
    /** Nights with fireworks. */
    internal val fireworks: Set<Int> = emptySet(),
    /** Where it is celebrated; everywhere if empty. */
    internal val countries: Set<String> = emptySet(),
    internal val greeting: (LocalDate) -> String?,
    internal val on: (LocalDate) -> Boolean,
)

val HOLIDAYS = listOf(
    Holiday(
        "New Year's", listOf(0xFF5B34D6, 0xFFE0A82E, 0xFFF7E7B4), Falling.Confetti, fireworks = setOf(1231, 101),
        greeting = { mapOf(1231 to "New Year's Eve", 101 to "Happy New Year")[it.short] },
    ) { it.short >= 1229 || it.short == 101 },
    Holiday(
        "Valentine's Day", listOf(0xFFB3204F, 0xFFFF6B9A, 0xFFFFB3C9), Falling.Hearts,
        greeting = { "Happy Valentine's Day".takeIf { _ -> it.short == 214 } },
    ) { it.short in 212..214 },
    Holiday(
        "St. Patrick's Day", listOf(0xFF1E8A46, 0xFFE0B040, 0xFF7BD389), Falling.Clovers,
        greeting = { "Happy St. Patrick's Day".takeIf { _ -> it.short == 317 } },
    ) { it.short in 316..317 },
    Holiday(
        "Easter", listOf(0xFF8E6BC9, 0xFFF2C94C, 0xFF9AD9C0, 0xFFF5A9C6), Falling.Petals,
        greeting = { "Happy Easter".takeIf { _ -> it == easter(it.year) } },
    ) { it in easter(it.year).minusDays(2)..easter(it.year).plusDays(1) },
    Holiday(
        "Fourth of July", listOf(0xFF1F4FB8, 0xFFD6303F, 0xFFF4F6FF), Falling.Confetti, fireworks = setOf(704), countries = setOf("US"),
        greeting = { "Happy Fourth of July".takeIf { _ -> it.short == 704 } },
    ) { it.short in 703..704 },
    Holiday(
        "Halloween", listOf(0xFFB8500F, 0xFF6A2C91, 0xFFFF8A1F), Falling.Leaves, bats = true,
        greeting = { "Happy Halloween".takeIf { _ -> it.short == 1031 } },
    ) { it.short in 1020..1031 },
    Holiday(
        "Thanksgiving", listOf(0xFF9C4F1C, 0xFFD9962E, 0xFFB5341F), Falling.Leaves, countries = setOf("US", "CA"),
        greeting = { "Happy Thanksgiving".takeIf { _ -> it == thanksgiving(it) } },
    ) { it in thanksgiving(it).minusDays(3)..thanksgiving(it) },
    Holiday(
        "Christmas", listOf(0xFF1C7A43, 0xFFC92A35, 0xFFF2C14E), Falling.Snow, lights = true,
        greeting = { mapOf(1224 to "Christmas Eve", 1225 to "Merry Christmas")[it.short] },
    ) { it.short in 1210..1228 },
)

/** Canada's in October, the American one in November; which one counts is decided by [holidayOf]. */
private fun thanksgiving(date: LocalDate): LocalDate =
    if (date.monthValue <= 10) date.withMonth(10).with(TemporalAdjusters.dayOfWeekInMonth(2, DayOfWeek.MONDAY))
    else date.withDayOfMonth(1).withMonth(11).with(TemporalAdjusters.dayOfWeekInMonth(4, DayOfWeek.THURSDAY))

/** The western date, by the method of Meeus, Jones and Butcher. */
fun easter(year: Int): LocalDate {
    val a = year % 19
    val b = year / 100
    val c = year % 100
    val h = (19 * a + b - b / 4 - (b - (b + 8) / 25 + 1) / 3 + 15) % 30
    val l = (32 + 2 * (b % 4) + 2 * (c / 4) - h - c % 4) % 7
    val m = (a + 11 * h + 22 * l) / 451
    val n = h + l - 7 * m + 114
    return LocalDate.of(year, n / 31, n % 31 + 1)
}

fun holidayOf(date: LocalDate, country: String): Holiday? = HOLIDAYS.firstOrNull {
    it.on(date) && when {
        it.countries.isEmpty() -> true
        country !in it.countries -> false
        it.name == "Thanksgiving" -> (date.monthValue == 10) == (country == "CA")
        else -> true
    }
}

fun festiveOf(date: LocalDate): Festive? {
    fun about(keyword: Int) = mapOf("with_keywords" to "$keyword")
    return when (date.short) {
        in 1001..1031 -> Festive("halloween", "Halloween movies", about(3335))
        in 1201..1226 -> Festive("christmas", "Christmas movies", about(207317))
        in 1229..1231, 101 -> Festive("new-year", "New Year's Eve movies", about(613))
        in 207..214 -> Festive("valentine", "Love stories", mapOf("with_genres" to "10749"))
        else -> null
    }
}

/** A day of the user's own, every year. */
@Serializable
data class SpecialDay(val name: String, val month: Int, val day: Int) {
    /** The 29th of February is kept on the 28th in other years. */
    fun on(date: LocalDate) = month == date.monthValue &&
        (day == date.dayOfMonth || (month == 2 && day == 29 && date.dayOfMonth == 28 && !date.isLeapYear))
}

fun daysIn(month: Int) = when (month) { 2 -> 29; 4, 6, 9, 11 -> 30; else -> 31 }

/** Everything the background shows apart from the user's own colors. */
data class Scenery(
    /** How much of each, around 1. */
    val falling: Map<Falling, Float> = emptyMap(),
    val colors: List<Long> = emptyList(),
    val greeting: String? = null,
    val clouds: Float = 0f,
    val fog: Boolean = false,
    val lightning: Boolean = false,
    val lights: Boolean = false,
    val bats: Boolean = false,
    val fireworks: Boolean = false,
)

private val PARTY = listOf(0xFFB0399A, 0xFF2BA8C9, 0xFFF2C14E, 0xFFFF7A59)

/** Real weather comes first, then the holiday, and the season fills what is left. */
fun sceneryOf(
    date: LocalDate, sky: Sky?, dark: Boolean, south: Boolean, country: String,
    days: List<SpecialDay> = emptyList(), seasons: Boolean = true,
): Scenery {
    val holiday = if (seasons) holidayOf(date, country) else null
    val special = if (seasons) days.firstOrNull { it.on(date) } else null
    val weather = when (sky) {
        Sky.Drizzle -> Falling.Rain to 0.45f
        Sky.Rain -> Falling.Rain to 1f
        Sky.Storms -> Falling.Rain to 1.3f
        Sky.Snow -> Falling.Snow to 1.3f
        else -> null
    }
    val festive = if (special != null) Falling.Confetti else holiday?.falling
    val seasonal = when (seasonOf(date, south)) {
        Season.Winter -> Falling.Snow
        Season.Spring -> Falling.Petals
        Season.Summer -> Falling.Motes
        Season.Autumn -> Falling.Leaves
    }
    return Scenery(
        falling = buildMap {
            if (weather != null) put(weather.first, weather.second)
            // Snow for Christmas would look wrong in the rain.
            if (festive != null && !(festive == Falling.Snow && weather != null)) put(festive, 0.9f)
            if (isEmpty() && seasons) put(seasonal, 0.8f)
        },
        colors = if (special != null) PARTY else holiday?.colors.orEmpty(),
        greeting = special?.name ?: holiday?.greeting?.invoke(date),
        clouds = when (sky) {
            Sky.Partly -> 0.35f
            Sky.Cloudy, Sky.Fog -> 0.7f
            Sky.Drizzle, Sky.Snow -> 0.8f
            Sky.Rain, Sky.Storms -> 1f
            else -> 0f
        },
        fog = sky == Sky.Fog,
        lightning = sky == Sky.Storms,
        lights = holiday?.lights == true,
        bats = holiday?.bats == true,
        fireworks = dark && holiday != null && date.short in holiday.fireworks,
    )
}

/** Something to look at before its time. */
class Preview(val name: String, val date: LocalDate? = null, val sky: Sky? = null, val dark: Boolean? = null)

fun previews(year: Int, country: String): List<Preview> = buildList {
    add(Preview("Winter", LocalDate.of(year, 1, 20), Sky.Clear))
    add(Preview("Spring", LocalDate.of(year, 5, 8), Sky.Clear))
    add(Preview("Summer", LocalDate.of(year, 7, 20), Sky.Clear, dark = true))
    add(Preview("Autumn", LocalDate.of(year, 10, 5), Sky.Clear))
    val all = generateSequence(LocalDate.of(year, 1, 1)) { it.plusDays(1) }.takeWhile { it.year == year }
        .filter { holidayOf(it, country)?.greeting?.invoke(it) != null }.toList()
    for (holiday in HOLIDAYS) {
        val day = all.firstOrNull { holidayOf(it, country) === holiday } ?: continue
        add(Preview(holiday.name, day, Sky.Clear, dark = if (day.short in holiday.fireworks || holiday.bats || holiday.lights) true else null))
    }
    for (sky in listOf(Sky.Rain, Sky.Snow, Sky.Fog, Sky.Storms)) add(Preview(sky.label, sky = sky))
}

/** [sun] is its height in degrees, below zero at night. [moon] goes from 0, new, over 0.5, full, to 1. */
data class Heavens(val sun: Float, val moon: Float)

/**
 * With a [city] in the device's own time zone this is right to a few minutes; without one,
 * to about an hour.
 */
fun heavensAt(time: Long, city: City? = null, zone: TimeZone = TimeZone.getDefault()): Heavens {
    val at = Instant.ofEpochMilli(time).atZone(zone.toZoneId())
    val offset = zone.getOffset(time) / 60_000.0
    val near = city?.takeIf { abs(offset - it.longitude * 4) <= 150 }
    val noon = if (near != null) 720 + offset - near.longitude * 4 else 720.0 + if (zone.inDaylightTime(java.util.Date(time))) 60 else 0
    val latitude = (near?.latitude ?: guessLatitude(zone)) * PI / 180
    val tilt = -23.44 * cos(2 * PI * (at.dayOfYear + 10) / 365) * PI / 180
    val turn = (at.hour * 60 + at.minute - noon) / 4 * PI / 180
    val height = asin(sin(latitude) * sin(tilt) + cos(latitude) * cos(tilt) * cos(turn)) * 180 / PI
    val age = (time / 86_400_000.0 - NEW_MOON) / 29.530588853
    return Heavens(height.toFloat(), (age - kotlin.math.floor(age)).toFloat())
}

/** The one of January 6th, 2000, in days since 1970. */
private const val NEW_MOON = 10962.7597

/** Midnight of the coming New Year. */
fun nextNewYear(time: Long, zone: TimeZone = TimeZone.getDefault()): Long {
    val here = zone.toZoneId()
    return LocalDate.of(Instant.ofEpochMilli(time).atZone(here).year + 1, 1, 1).atStartOfDay(here).toInstant().toEpochMilli()
}

/** For the last three hours of the year: "42 min to 2027". */
fun untilNewYear(time: Long, zone: TimeZone = TimeZone.getDefault()): String? {
    val midnight = nextNewYear(time, zone)
    val minutes = ((midnight - time + 59_999) / 60_000).toInt()
    if (minutes > 180) return null
    val year = Instant.ofEpochMilli(midnight).atZone(zone.toZoneId()).year
    return if (minutes >= 60) "${minutes / 60} h ${minutes % 60} min to $year" else "$minutes min to $year"
}
