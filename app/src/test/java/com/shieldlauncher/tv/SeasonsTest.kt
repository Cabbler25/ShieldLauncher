package com.shieldlauncher.tv

import android.os.SystemClock
import com.shieldlauncher.tv.model.SpecialDay
import com.shieldlauncher.tv.model.previews
import com.shieldlauncher.tv.ui.Overlay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Keeps moving for as long as on a TV. */
class LivelyApp : DiscoverApp() {
    override val effectSeconds = 60f
}

@Config(application = LivelyApp::class)
abstract class LooksTest(private val half: Int) : DiscoverLauncherTest() {
    @Test fun everyLookDraws() {
        awaitTitles()
        press(right)
        val looks = previews(DAY.year, "US")
        assertEquals(16, looks.size)
        looks.forEachIndexed { i, look ->
            if (i / 8 != half) return@forEachIndexed
            ui.preview = i
            press(if (i % 2 == 0) right else left)
            settle(170)
            assertTrue("${look.name} moves", ui.motion.strength > 0.9f)
            snap("look-%02d-%s".format(i, look.name.lowercase().filter { it.isLetter() }))
        }
        controller.pause().stop()
        assertNull("only a preview", ui.preview)
    }
}

class SeasonLooksTest : LooksTest(0)
class WeatherLooksTest : LooksTest(1)

class SnowTest : LauncherTest() {
    @Test fun snowSettlesUntilATileIsSelected() {
        (app as DemoApp).day = LocalDate.of(2026, 1, 20)
        controller.pause().stop()
        controller.start().resume()
        repeat(16) {
            press(right)
            settle(110)
        }
        press(left)
        settle(20)
        assertTrue("was ${ui.motion.snow}", ui.motion.snow >= 12)
        snap("27-snowy-tiles")
        shoot("28-snow-at-rest")
        assertEquals("nothing falls at rest", 0f, ui.motion.strength, 0f)
        app.store.update { it.copy(prefs = it.prefs.copy(effects = "off")) }
        press(right)
        settle(30)
        assertEquals(0f, ui.motion.strength, 0f)
        shoot("29-no-effects")
    }
}

/** Its clock runs, starting shortly before midnight. */
class NewYearApp : DemoApp() {
    private val start = SystemClock.uptimeMillis()
    private val from = LocalDateTime.of(2026, 12, 31, 23, 58, 50).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    override fun now() = from + SystemClock.uptimeMillis() - start
}

@Config(application = NewYearApp::class)
class CountdownTest : LauncherTest() {
    private fun until(second: Int) {
        val target = LocalDateTime.of(2026, 12, 31, 23, 59, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() + second * 1000L
        while (app.now() < target) settle(4)
    }

    @Test fun theLastMinuteCountsDownToFireworks() {
        assertNull(ui.party)
        assertEquals("New Year's Eve", ui.scenery.greeting)
        assertTrue("the Shield stays awake for it", activity.window.decorView.findViewById<android.view.ViewGroup>(android.R.id.content).getChildAt(0).keepsScreenOn())
        ui.idle = true
        until(20)
        assertNotNull(ui.party)
        assertFalse("also from the idle clock", ui.idle)
        snap("30-countdown")
        until(55)
        snap("31-last-seconds")
        until(63)
        assertEquals(2027, ui.party!!.year)
        snap("32-happy-new-year")
        val opened = app.store.layout
        press(ok)
        assertNull("any button ends it", ui.party)
        settle(200)
        assertNull("and it stays away", ui.party)
        assertEquals(opened, app.store.layout)
        assertEquals("Happy New Year", ui.scenery.greeting)
        assertTrue("fireworks go on behind the tiles", ui.scenery.fireworks)
    }

    private fun android.view.View.keepsScreenOn(): Boolean =
        keepScreenOn || (this is android.view.ViewGroup && (0 until childCount).any { getChildAt(it).keepsScreenOn() })
}

class SpecialDayTest : LauncherTest() {
    private val here get() = ui.focusOf(ui.overlays.last()).last

    @Test fun aBirthdayIsAddedCelebratedAndRemoved() {
        ui.open(Overlay.Holidays)
        settle()
        pressUntil({ here == "Add a special day" }) { down }
        press(ok)
        assertEquals("key:a", here)
        press(ok, right, ok)
        pressUntil({ here == "month" }) { right }
        press(up, down)
        assertEquals("up and down stay on the month", "month", here)
        press(right)
        shoot("33-special-day")
        press(right, ok)
        assertEquals(listOf(SpecialDay("Ab", DAY.monthValue, DAY.dayOfMonth)), app.store.layout.prefs.days)
        assertEquals(Overlay.Holidays, ui.overlays.last())
        settle()
        assertEquals("Ab", ui.scenery.greeting)
        pressUntil({ here == "Ab" }) { down }
        shoot("34-holidays")
        press(ok, down, ok)
        assertTrue(app.store.layout.prefs.days.isEmpty())
        settle()
        assertNull(ui.scenery.greeting)

        pressUntil({ here == "Play the countdown" }) { down }
        press(ok)
        assertTrue(ui.overlays.isEmpty())
        assertNotNull("can be tried at any time", ui.party)
        press(back)
        assertNull(ui.party)
    }
}

class DecemberApp : DiscoverApp() {
    init { day = LocalDate.of(2026, 12, 10) }
}

@Config(application = DecemberApp::class)
class FestiveTest : DiscoverLauncherTest() {
    @Test fun christmasMoviesJoinAndLeave() {
        awaitTitles()
        waitFor("Christmas movies") { app.titles.festive.isNotEmpty() }
        settle()
        assertTrue((app as DiscoverApp).asked.any { "with_keywords=207317" in it })
        assertEquals("Christmas movies", app.titles.occasionLabel)
        shoot("35-christmas-movies")
        (app as DemoApp).day = LocalDate.of(2027, 2, 1)
        controller.pause().stop()
        controller.start().resume()
        settle()
        waitFor("them to leave") { app.titles.festive.isEmpty() }
    }
}
