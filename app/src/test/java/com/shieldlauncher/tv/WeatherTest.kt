package com.shieldlauncher.tv

import com.shieldlauncher.tv.model.City
import com.shieldlauncher.tv.model.Forecast
import com.shieldlauncher.tv.model.usesFahrenheit
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.util.Locale

class WeatherTest : LauncherTest() {
    /** The last forecast must appear by itself; a fresh one means nothing is downloaded. */
    @Test fun theSavedForecastShowsWithoutTheInternet() {
        assertNull("off until a city is chosen", app.weather.current)
        val saved = Forecast("Paris, FR", 11.6, usesFahrenheit(Locale.getDefault().country), 2, System.currentTimeMillis())
        File(app.cacheDir, "weather.json").writeText(Json.encodeToString(Forecast.serializer(), saved))
        app.store.update { it.copy(prefs = it.prefs.copy(city = City("Paris, FR", 48.85, 2.35))) }
        waitFor("the saved forecast") { app.weather.current != null }
        assertEquals(saved, app.weather.current)
        shoot("11-weather")
        app.store.update { it.copy(prefs = it.prefs.copy(city = null)) }
        waitFor("weather to turn off") { app.weather.current == null }
    }
}
