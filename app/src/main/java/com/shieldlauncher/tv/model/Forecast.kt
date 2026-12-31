package com.shieldlauncher.tv.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

/** A city for the weather, rounded to about a kilometer. */
@Serializable
data class City(val name: String, val latitude: Double, val longitude: Double)

@Serializable
data class Forecast(val city: String, val temperature: Double, val fahrenheit: Boolean, val code: Int, val fetched: Long, val day: Boolean = true) {
    val degrees: String get() = "${temperature.roundToInt()}°"
    val text: String get() = "$degrees  ${skyOf(code)?.label.orEmpty()}"

    fun isFor(place: City, fahrenheit: Boolean) = city == place.name && this.fahrenheit == fahrenheit
}

enum class Sky(val label: String) {
    Clear("Clear"), Partly("Partly cloudy"), Cloudy("Cloudy"), Fog("Fog"),
    Drizzle("Drizzle"), Rain("Rain"), Snow("Snow"), Storms("Storms"),
}

/** WMO weather codes, in the few kinds that fit beside a clock. */
fun skyOf(code: Int): Sky? = when (code) {
    0, 1 -> Sky.Clear
    2 -> Sky.Partly
    3 -> Sky.Cloudy
    45, 48 -> Sky.Fog
    in 51..57 -> Sky.Drizzle
    in 61..67, in 80..82 -> Sky.Rain
    in 71..77, 85, 86 -> Sky.Snow
    in 95..99 -> Sky.Storms
    else -> null
}

fun usesFahrenheit(country: String) = country in setOf("US", "BS", "BZ", "KY", "PW", "FM", "MH", "LR")

// The parts of Open-Meteo's answers that are used.
@Serializable
internal data class ForecastReply(val current: Current) {
    @Serializable
    data class Current(@SerialName("temperature_2m") val temperature: Double, @SerialName("weather_code") val code: Int, @SerialName("is_day") val day: Int = 1)
}

@Serializable
internal data class CityReply(val results: List<Result> = emptyList()) {
    @Serializable
    data class Result(
        val name: String, val latitude: Double, val longitude: Double,
        val admin1: String? = null, @SerialName("country_code") val country: String? = null,
    )

    fun cities() = results.map { r ->
        City(
            listOfNotNull(r.name, r.admin1?.takeIf { it != r.name }, r.country).joinToString(", "),
            (r.latitude * 100).roundToInt() / 100.0, (r.longitude * 100).roundToInt() / 100.0,
        )
    }.distinctBy { it.name }
}
