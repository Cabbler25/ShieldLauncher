package com.shieldlauncher.tv.model

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.tan

/**
 * How warm the screen should be, from 0 by day to 1 at night. Sunset is estimated
 * from the date and a rough latitude, so no location is needed; expect it to be
 * within about an hour.
 */
fun eveningWarmth(minuteOfDay: Int, dayOfYear: Int, latitude: Double, summerTime: Boolean): Float {
    val tilt = -23.44 * cos(2 * PI * (dayOfYear + 10) / 365)
    val halfDay = acos((-tan(latitude.toRadians()) * tan(tilt.toRadians())).coerceIn(-1.0, 1.0)) * 12 / PI * 60
    val noon = 12 * 60 + if (summerTime) 60 else 0
    val afterSunset = (minuteOfDay - (noon + halfDay)) / 60
    val beforeSunrise = ((noon - halfDay) - minuteOfDay) / 45
    return maxOf(afterSunset, beforeSunrise).coerceIn(0.0, 1.0).toFloat()
}

private fun Double.toRadians() = this * PI / 180

/** Zones that change their clocks lie far from the equator; which way round tells the hemisphere. */
fun guessLatitude(zone: TimeZone): Double {
    if (!zone.observesDaylightTime()) return 20.0
    val january = Calendar.getInstance(zone).apply { set(Calendar.MONTH, Calendar.JANUARY); set(Calendar.DAY_OF_MONTH, 15) }
    return if (zone.inDaylightTime(january.time)) -36.0 else 42.0
}

fun warmthAt(time: Long, mode: String, zone: TimeZone = TimeZone.getDefault()): Float = when (mode) {
    "off" -> 0f
    "always" -> 1f
    else -> {
        val now = Calendar.getInstance(zone).apply { timeInMillis = time }
        eveningWarmth(
            now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE),
            now.get(Calendar.DAY_OF_YEAR), guessLatitude(zone), zone.inDaylightTime(now.time),
        )
    }
}

fun greeting(hour: Int): String = when (hour) {
    in 5..11 -> "Good morning"
    in 12..16 -> "Good afternoon"
    in 17..21 -> "Good evening"
    else -> "Winding down"
}
