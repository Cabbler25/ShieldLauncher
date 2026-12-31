package com.shieldlauncher.tv.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.CancellationSignal
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shieldlauncher.tv.model.City
import com.shieldlauncher.tv.model.CityReply
import com.shieldlauncher.tv.model.Forecast
import com.shieldlauncher.tv.model.ForecastReply
import com.shieldlauncher.tv.model.usesFahrenheit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/**
 * Weather from Open-Meteo, which needs no account. The screen only ever reads
 * [current]; loading happens elsewhere and a failure leaves the last value in place.
 */
class Weather(private val context: Context) {
    private var located = 0L
    private val json = Json { ignoreUnknownKeys = true }
    private val file = File(context.cacheDir, "weather.json")

    var current by mutableStateOf<Forecast?>(null)
        private set

    /** Keeps [current] fresh for as long as the caller is alive, i.e. while the launcher shows. */
    suspend fun follow(place: City?) {
        if (place == null) {
            current = null
            return
        }
        val fahrenheit = usesFahrenheit(Locale.getDefault().country)
        val known = current ?: withContext(Dispatchers.IO) { readSaved() }
        current = known?.takeIf { it.isFor(place, fahrenheit) && age(it) < TOO_OLD }
        while (true) {
            val wait = REFRESH - (current?.let(::age) ?: REFRESH)
            if (wait > 0) delay(wait)
            val fresh = withContext(Dispatchers.IO) { fetch(place, fahrenheit) }
            if (fresh != null) current = fresh
            else {
                if (current?.let { age(it) > TOO_OLD } == true) current = null
                delay(RETRY)
            }
        }
    }

    val mayLocate get() = context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Roughly where this device is, to about ten kilometers, or null if Android can't tell. */
    @SuppressLint("MissingPermission") // [mayLocate] checks it
    suspend fun locate(): City? {
        if (!mayLocate) return null
        val manager = context.getSystemService(LocationManager::class.java) ?: return null
        val provider = listOf("fused", LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .firstOrNull { it in manager.allProviders && manager.isProviderEnabled(it) } ?: return null
        return try {
            val fresh = withTimeoutOrNull(20_000) {
                suspendCancellableCoroutine { waiting ->
                    val signal = CancellationSignal()
                    waiting.invokeOnCancellation { signal.cancel() }
                    manager.getCurrentLocation(provider, signal, context.mainExecutor) { waiting.resume(it) }
                }
            }
            val found = fresh ?: manager.allProviders.firstNotNullOfOrNull(manager::getLastKnownLocation) ?: return null
            located = SystemClock.elapsedRealtime()
            City(HERE, (found.latitude * 10).roundToInt() / 10.0, (found.longitude * 10).roundToInt() / 10.0)
        } catch (e: SecurityException) {
            Log.w("Weather", "Location was refused", e)
            null
        }
    }

    /** For automatic weather: a new position if the last one is a few hours old. */
    suspend fun relocate(): City? =
        if (located != 0L && SystemClock.elapsedRealtime() - located < LOCATE) null else locate()

    suspend fun findCities(name: String): List<City>? = withContext(Dispatchers.IO) {
        val language = Locale.getDefault().language
        get<CityReply>(
            "https://geocoding-api.open-meteo.com/v1/search?count=6&language=$language&name=${URLEncoder.encode(name, "UTF-8")}",
        )?.cities()
    }

    private fun fetch(place: City, fahrenheit: Boolean): Forecast? {
        val unit = if (fahrenheit) "fahrenheit" else "celsius"
        val reply = get<ForecastReply>(
            "https://api.open-meteo.com/v1/forecast?latitude=${place.latitude}&longitude=${place.longitude}" +
                "&current=temperature_2m,weather_code,is_day&temperature_unit=$unit",
        ) ?: return null
        val forecast = Forecast(place.name, reply.current.temperature, fahrenheit, reply.current.code, System.currentTimeMillis(), reply.current.day != 0)
        try {
            file.writeText(json.encodeToString(Forecast.serializer(), forecast))
        } catch (e: IOException) {
            Log.w("Weather", "Could not save the forecast", e)
        }
        return forecast
    }

    private fun readSaved(): Forecast? = try {
        if (file.exists()) json.decodeFromString<Forecast>(file.readText()) else null
    } catch (_: IOException) {
        null
    } catch (_: SerializationException) {
        null
    }

    private inline fun <reified T> get(address: String): T? = try {
        httpGet(address)?.let { json.decodeFromString<T>(it.decodeToString()) }
    } catch (e: SerializationException) {
        Log.w("Weather", "Unexpected answer", e)
        null
    }

    private fun age(forecast: Forecast) = (System.currentTimeMillis() - forecast.fetched).coerceAtLeast(0)

    private companion object {
        const val REFRESH = 30 * 60_000L
        const val HERE = "Your location"
        const val LOCATE = 6 * 60 * 60_000L
        const val RETRY = 5 * 60_000L
        const val TOO_OLD = 3 * 60 * 60_000L
    }
}
