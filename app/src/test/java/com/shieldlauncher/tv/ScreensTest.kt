package com.shieldlauncher.tv

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.PixelCopy
import android.view.ViewTreeObserver
import androidx.test.platform.app.InstrumentationRegistry
import com.shieldlauncher.tv.data.Plex
import com.shieldlauncher.tv.data.Titles
import com.shieldlauncher.tv.data.Voice
import com.shieldlauncher.tv.model.addFolder
import com.shieldlauncher.tv.model.moveToFolder
import com.shieldlauncher.tv.model.renameFolder
import com.shieldlauncher.tv.ui.Overlay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import java.io.File
import java.time.Duration

private val SAMPLES = listOf(
    "Cinema" to 0xFFC62839, "Streamly" to 0xFF1E88E5, "Night Arcade" to 0xFF7B3FE4, "Tunes" to 0xFF1DB87A,
    "Live Sports" to 0xFFF2811D, "Photos" to 0xFFE0B020, "Kids Corner" to 0xFFE84A9C, "Weather" to 0xFF29A9C9,
    "Racer X" to 0xFFD9432F, "Media Server" to 0xFFE5A00D, "News Now" to 0xFF33559B, "Podcasts" to 0xFF9146E0,
    "Files" to 0xFF5C7C99, "Browser" to 0xFF2F80ED, "Emulator" to 0xFF45A049, "Fitness" to 0xFFE2504A,
    "Recipes" to 0xFFB8682C, "Travel" to 0xFF12908E,
)

/** Hears whatever a test puts in [words]; null means broken. */
class PretendVoice(context: android.content.Context) : Voice(context) {
    var words: String? = ""
    var allowed = true
    var active = false
    var takes = 2_000L
    override val available = true
    override val mayListen get() = allowed
    override suspend fun listen(words: (String) -> Unit, level: (Float) -> Unit): String? {
        active = true
        try {
            level(0.6f)
            withContext(Dispatchers.Main) { delay(takes) }
            this.words?.let { words(it.substringBefore(' ')) }
            withContext(Dispatchers.Main) { delay(takes) }
            return this.words
        } finally {
            active = false
        }
    }
}

/** The real app with invented sample apps installed; every fourth has only an icon. */
open class DemoApp : LauncherApp() {
    /** No movies here, whatever key this PC has; see DiscoverApp. */
    override val titles by lazy { Titles(this, "") { null } }
    override val plex by lazy { Plex(this) { null } }
    val says = PretendVoice(this)
    override val voice get() = says

    /** Noon, so that scenes don't depend on when the tests run. */
    @Volatile var hour = 12
    override fun now() = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, hour); set(java.util.Calendar.MINUTE, 0) }.timeInMillis

    /** More apps to install, by package. */
    open val extras = emptyMap<String, Pair<String, Long>>()

    override fun onCreate() {
        val pm = shadowOf(packageManager)
        val all = SAMPLES.mapIndexed { i, sample -> "demo.app$i" to sample } + extras.toList()
        all.forEachIndexed { i, (pkg, sample) ->
            val (label, color) = sample
            val iconOnly = i % 4 == 3
            val app = ApplicationInfo().apply { packageName = pkg; name = label; nonLocalizedLabel = label }
            val main = ActivityInfo().apply {
                packageName = pkg; name = "$pkg.Main"; nonLocalizedLabel = label; applicationInfo = app; exported = true
                if (iconOnly) icon = 1 else banner = 2
            }
            pm.installPackage(PackageInfo().apply { packageName = pkg; applicationInfo = app })
            pm.addOrUpdateActivity(main)
            pm.addIntentFilterForActivity(
                ComponentName(pkg, main.name),
                IntentFilter(Intent.ACTION_MAIN).apply {
                    addCategory(if (iconOnly) Intent.CATEGORY_LAUNCHER else Intent.CATEGORY_LEANBACK_LAUNCHER)
                },
            )
            pm.addDrawableResolution(pkg, 1, BitmapDrawable(resources, art(label.take(1), color.toInt(), 128, 128, 80f)))
            pm.addDrawableResolution(pkg, 2, BitmapDrawable(resources, art(label, color.toInt(), 320, 180, 40f)))
        }
        super.onCreate()
    }

    private fun art(text: String, color: Int, w: Int, h: Int, size: Float): Bitmap {
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val hsv = FloatArray(3).also { Color.colorToHSV(color, it) }
        val dark = Color.HSVToColor(floatArrayOf((hsv[0] + 24) % 360, hsv[1], hsv[2] * 0.45f))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), color, dark, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        paint.shader = null
        paint.color = 0x26FFFFFF
        canvas.drawCircle(w * 0.85f, h * 0.2f, h * 0.45f, paint)
        paint.color = Color.WHITE
        paint.typeface = Typeface.create("sans-serif", Typeface.BOLD)
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = size
        canvas.drawText(text, w / 2f, h / 2f + size * 0.35f, paint)
        return bitmap
    }
}

/**
 * Drives the whole launcher with remote-control keys and saves what it draws.
 *
 * One test per class: Compose binds to the first main looper of a process and
 * Robolectric replaces that looper between tests, which would leave later tests
 * looking at a frozen screen. The build gives every class its own process.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30], application = DemoApp::class, qualifiers = "w960dp-h540dp-land-television-xhdpi-notouch")
abstract class LauncherTest {
    protected lateinit var controller: ActivityController<MainActivity>
    protected lateinit var activity: MainActivity
    protected val app get() = RuntimeEnvironment.getApplication() as LauncherApp
    protected val ui get() = activity.ui
    protected val favorites get() = app.store.home.favorites.map { it.label }

    @Before fun launch() {
        // One frame per 16 ms of simulated time, like a real 60 Hz display.
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false) // a TV has no touchscreen
        controller = Robolectric.buildActivity(MainActivity::class.java, Intent(Intent.ACTION_MAIN)).setup()
        activity = controller.get()
        waitFor("focus on the first favorite") { app.store.apps.size == SAMPLES.size + (app as DemoApp).extras.size && ui.title == favorites.first() }
        settle()
    }

    /** Runs frames; real threads load the artwork, so give them a moment too. */
    protected fun settle(frames: Int = 40) = repeat(frames) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
        if (it % 8 == 0) Thread.sleep(1)
    }

    /** The simulator lays new items out only when it draws; a TV does so in every frame. */
    protected fun settleDrawn(frames: Int) {
        settle(frames)
        capture()
        settle()
    }

    protected fun waitFor(what: String, condition: () -> Boolean) {
        repeat(300) {
            if (condition()) return
            settle(1)
            Thread.sleep(2)
            if (it % 60 == 59) capture() // see settleDrawn
        }
        val view = activity.window.decorView
        File(screensDir, "timeout.png").outputStream().use { capture().compress(Bitmap.CompressFormat.PNG, 100, it) }
        throw AssertionError(
            "Timed out waiting for $what: ready=${app.store.ready} apps=${app.store.apps.size} favorites=$favorites " +
                "focus=${ui.homeFocus.last} title=${ui.title} touch=${view.isInTouchMode} window=${view.hasWindowFocus()} size=${view.width}x${view.height}",
        )
    }

    protected fun send(action: Int, code: Int, down: Long, repeat: Int = 0) =
        activity.dispatchKeyEvent(KeyEvent(down, SystemClock.uptimeMillis(), action, code, repeat))

    protected fun press(vararg codes: Int) = codes.forEach { code ->
        val down = SystemClock.uptimeMillis()
        send(KeyEvent.ACTION_DOWN, code, down)
        settle(2)
        send(KeyEvent.ACTION_UP, code, down)
        settle(16)
    }

    /** Presses [code] until [there]. A target that can't be reached fails instead of running forever. */
    protected fun pressUntil(there: () -> Boolean, code: () -> Int) {
        repeat(30) { if (there()) return; press(code()) }
        val overlay = ui.overlays.lastOrNull()
        throw AssertionError("Never got there: home=${ui.homeFocus.last} overlay=$overlay focus=${overlay?.let { ui.focusOf(it).last }} slide=${ui.slideKey}")
    }

    protected fun hold(code: Int) {
        val down = SystemClock.uptimeMillis()
        send(KeyEvent.ACTION_DOWN, code, down)
        repeat(12) { settle(4); send(KeyEvent.ACTION_DOWN, code, down, it + 1) }
        send(KeyEvent.ACTION_UP, code, down)
        settle(20)
    }

    /** Frames drawn during one second in which nobody touches the remote. */
    protected fun framesWhileResting(): Int {
        var frames = 0
        val listener = ViewTreeObserver.OnDrawListener { frames++ }
        activity.window.decorView.viewTreeObserver.addOnDrawListener(listener)
        settle(60)
        activity.window.decorView.viewTreeObserver.removeOnDrawListener(listener)
        return frames
    }

    private val screensDir get() = File(System.getProperty("screens.dir")!!).apply { mkdirs() }

    private fun capture(): Bitmap {
        val bitmap = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        var result = -1
        PixelCopy.request(activity.window, bitmap, { result = it }, Handler(Looper.getMainLooper()))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("PixelCopy", PixelCopy.SUCCESS, result)
        return bitmap
    }

    private var clipFrame = 0

    /** Records [frames] at 30 per second of simulated time. */
    protected fun record(frames: Int) = repeat(frames) {
        repeat(2) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)) }
        val small = Bitmap.createScaledBitmap(capture(), 1280, 720, true)
        val dir = File(screensDir, "clip").apply { mkdirs() }
        File(dir, "%04d.jpg".format(clipFrame++)).outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 95, it) }
    }

    protected fun recordPress(code: Int, after: Int = 9, holdFor: Int = 0) {
        val down = SystemClock.uptimeMillis()
        send(KeyEvent.ACTION_DOWN, code, down)
        record(2)
        repeat(holdFor) { send(KeyEvent.ACTION_DOWN, code, down, it + 1); record(1) }
        send(KeyEvent.ACTION_UP, code, down)
        record(after)
    }

    protected fun shoot(name: String) {
        settle(560) // the living background drifts to a stop
        Thread.sleep(150) // artwork for newly shown tiles loads on real threads
        settle(20)
        assertTrue("$name keeps redrawing: ${framesWhileResting()} frames", framesWhileResting() <= 1)
        val bitmap = capture()
        File(screensDir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val colors = HashSet<Int>()
        for (x in 0 until 1920 step 40) for (y in 0 until 1080 step 40) colors += bitmap.getPixel(x, y)
        assertTrue("$name is blank", colors.size > 3)
    }

    protected val left = KeyEvent.KEYCODE_DPAD_LEFT
    protected val right = KeyEvent.KEYCODE_DPAD_RIGHT
    protected val up = KeyEvent.KEYCODE_DPAD_UP
    protected val down = KeyEvent.KEYCODE_DPAD_DOWN
    protected val ok = KeyEvent.KEYCODE_DPAD_CENTER
    protected val back = KeyEvent.KEYCODE_BACK
}

class HomeTest : LauncherTest() {
    @Test fun homeStartsOnFirstFavoriteAndOpensIt() {
        assertEquals(favorites.first(), ui.title)
        press(right, right)
        assertEquals(favorites[2], ui.title)
        shoot("1-home")
        press(ok)
        val opened = shadowOf(activity.application).nextStartedActivity
        assertEquals(app.store.home.favorites[2].key, opened.component!!.packageName)
    }
}

class GridTest : LauncherTest() {
    @Test fun gridScrollsAndUpReturnsToTheTop() {
        press(down, down, right)
        assertTrue("was ${ui.homeFocus.last}", ui.homeFocus.last!!.startsWith("app:"))
        repeat(8) { press(right) }
        assertEquals("stops at the end of the row", "app:${app.store.home.apps[11].key}", ui.homeFocus.last)
        shoot("2-all-apps")
        repeat(6) { press(up) }
        assertTrue("was ${ui.homeFocus.last}", ui.homeFocus.last!!.startsWith("top:"))
    }
}

class IdleTest : LauncherTest() {
    @Test fun idleClockWakesWithoutActing() {
        val overlays = ui.overlays.size
        repeat(330) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1)) }
        settle()
        assertTrue(ui.idle)
        shoot("8-idle")
        press(ok)
        assertFalse(ui.idle)
        assertEquals(overlays, ui.overlays.size)
        assertNull(shadowOf(activity.application).nextStartedActivity)
    }
}

class AppMenuTest : LauncherTest() {
    @Test fun holdingOkOpensTheMenuWithoutPressingAnything() {
        val name = ui.title
        hold(ok)
        assertTrue(ui.overlays.single() is Overlay.AppMenu)
        assertNull(shadowOf(activity.application).nextStartedActivity)
        shoot("3-app-menu")
        repeat(4) { press(left) } // must not escape to the home screen underneath
        press(back)
        assertTrue(ui.overlays.isEmpty())
        press(right)
        assertEquals("focus came back to where it was", favorites[1], ui.title)
        assertTrue(name in favorites)

        press(KeyEvent.KEYCODE_MENU)
        assertTrue("the Menu key opens it too", ui.overlays.single() is Overlay.AppMenu)
        press(back)

        // A long press reported by the system itself, with no time between the events.
        val now = SystemClock.uptimeMillis()
        send(KeyEvent.ACTION_DOWN, ok, now)
        activity.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, ok, 1, 0, 0, 0, KeyEvent.FLAG_LONG_PRESS))
        send(KeyEvent.ACTION_UP, ok, now)
        settle()
        assertTrue(ui.overlays.single() is Overlay.AppMenu)
        assertNull(shadowOf(activity.application).nextStartedActivity)
    }
}

class MoveTest : LauncherTest() {
    @Test fun movingAFavoriteCanBeKeptOrCancelled() {
        val before = favorites
        fun startMove() { hold(ok); press(down, down, ok) }
        startMove()
        assertNotNull(ui.moving)
        press(right, right)
        shoot("4-moving")
        press(back)
        assertNull(ui.moving)
        assertEquals(before, favorites)
        shoot("4b-move-cancelled")
        startMove()
        press(right, ok)
        assertNull(ui.moving)
        assertEquals(listOf(before[1], before[0]) + before.drop(2), favorites)
    }
}

class RemoveFocusedTest : LauncherTest() {
    @Test fun removingTheFocusedFavoriteKeepsFocusSomewhere() {
        val before = favorites
        hold(ok)
        press(down, ok)
        assertEquals(before.drop(1), favorites)
        assertEquals("focus moves to the app that took its place", before[1], ui.title)
        press(right)
        assertEquals(before[2], ui.title)
    }
}

class SearchTest : LauncherTest() {
    @Test fun searchFindsAppsFromTheLetterGrid() {
        press(up, up)
        press(left, left, left, left, left)
        assertEquals("stops at the first button", "top:scene", ui.homeFocus.last)
        press(right, right)
        assertEquals("top:search", ui.homeFocus.last)
        press(ok)
        assertEquals(Overlay.Search, ui.overlays.single())
        press(right, right, ok) // c
        shoot("5-search")
        press(back)
        assertTrue(ui.overlays.isEmpty())
    }
}

class FolderTest : LauncherTest() {
    @Test fun foldersOpen() {
        app.store.update { it.addFolder("demo.app2").moveToFolder("demo.app8", "f1").moveToFolder("demo.app14", "f1").renameFolder("f1", "Games") }
        settle()
        press(down)
        repeat(6) { press(left) }
        assertEquals("folder:f1", ui.homeFocus.last)
        press(ok)
        shoot("6-folder")
        hold(ok)
        assertEquals(2, ui.overlays.size)
        press(back, back)
        assertTrue(ui.overlays.isEmpty())
    }
}

class SettingsTest : LauncherTest() {
    @Test fun settingsChangeTheLookAndHomeStaysOffByDefault() {
        ui.open(Overlay.Settings)
        settle()
        press(down, ok)
        assertEquals("ocean", app.store.layout.prefs.wallpaper)
        shoot("7-settings")
        assertFalse(app.device.offeredAsHome)
        assertEquals("only the panel is open", 1, ui.overlays.size)

        press(back)
        app.device.offeredAsHome = true
        assertTrue(app.device.isOnlyHome())
        ui.open(Overlay.Settings)
        settle()
        val panel = { ui.focusOf(Overlay.Settings).last }
        pressUntil({ panel() == "Home app" }) { down }
        press(ok)
        assertTrue("the last Home app can't be turned off", app.device.offeredAsHome)
        press(back)

        val other = ComponentName("other.launcher", "Main")
        shadowOf(app.packageManager).addActivityIfNotPresent(other)
        shadowOf(app.packageManager).addIntentFilterForActivity(other, IntentFilter(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME); addCategory(Intent.CATEGORY_DEFAULT)
        })
        assertFalse(app.device.isOnlyHome())
        ui.open(Overlay.Settings)
        settle()
        pressUntil({ panel() == "Offer as Home app" }) { down }
        press(ok)
        assertFalse("with another one it can", app.device.offeredAsHome)
    }
}

class SceneTest : LauncherTest() {
    @Test fun onePressSwitchesTheMoodAndFourComeBackAround() {
        val before = app.store.layout
        press(up)
        press(left, left, left, left, left)
        press(ok)
        assertEquals("Movie Night", ui.title)
        assertEquals("movies", app.store.layout.scene)
        assertTrue("Cinema" !in app.store.home.apps.map { it.label } || "Cinema" !in favorites)
        assertEquals("focus stays on the button", "top:scene", ui.homeFocus.last)
        press(ok)
        assertTrue("Night Arcade" in favorites)
        shoot("9-gaming")
        press(ok, ok)
        assertEquals(before.favorites to before.prefs, app.store.layout.favorites to app.store.layout.prefs.copy(sceneDay = before.prefs.sceneDay))
    }
}

class EveningTest : LauncherTest() {
    @Test fun nightIsWarmerAndDimmer() {
        app.store.update { it.copy(prefs = it.prefs.copy(evening = "off")) }
        settle(100)
        assertEquals(0f, ui.warmth.value, 0f)
        app.store.update { it.copy(prefs = it.prefs.copy(evening = "always")) }
        settle(100)
        assertEquals(1f, ui.warmth.value, 0f)
        shoot("10-evening")
    }
}
