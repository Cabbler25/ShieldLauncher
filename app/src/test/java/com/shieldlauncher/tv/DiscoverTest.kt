package com.shieldlauncher.tv

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import android.location.Location
import android.location.LocationManager
import com.shieldlauncher.tv.data.Call
import com.shieldlauncher.tv.data.PLEX
import com.shieldlauncher.tv.data.PLEZY
import com.shieldlauncher.tv.data.Plex
import com.shieldlauncher.tv.data.PlexItem
import com.shieldlauncher.tv.data.Titles
import com.shieldlauncher.tv.data.YOUTUBE
import com.shieldlauncher.tv.model.toggleFavorite
import com.shieldlauncher.tv.model.toggleSaved
import com.shieldlauncher.tv.ui.Overlay
import com.shieldlauncher.tv.ui.SLIDES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import kotlin.math.sin

/** Invented movies and shows, answered the way TMDB would. */
private val FILMS = listOf(
    "The Long Tide", "Signal Hill", "Paper Lanterns", "Midnight Freight", "Orchard Street", "Nine Moons",
    "The Glass Harbor", "Rook & Daughter", "Low Orbit", "Winterkeep", "Second Sunrise", "Copper Canyon",
)

private fun item(i: Int) = """{"id":$i,"media_type":"${if (i % 3 == 1) "tv" else "movie"}","title":"${FILMS[i]}",
    "release_date":"2026-0${i % 9 + 1}-01","overview":"When the harbor lights go out, an unlikely crew has one night to cross the bay, settle an old debt and find out who has been sending the letters.",
    "vote_average":${6.4 + i % 5 * 0.5},"genre_ids":[${listOf(18, 35, 878, 53)[i % 4]},${listOf(12, 9648)[i % 2]}],"poster_path":"/p$i.jpg","backdrop_path":"/b$i.jpg"}"""

private fun scenery(i: Int, w: Int, h: Int, name: String?): ByteArray {
    val hue = i * 47f % 360
    fun tone(shift: Float, s: Float, v: Float) = Color.HSVToColor(floatArrayOf((hue + shift) % 360, s, v))
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), tone(0f, 0.7f, 0.35f), tone(40f, 0.6f, 0.95f), Shader.TileMode.CLAMP)
    canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
    paint.shader = null
    paint.color = tone(50f, 0.25f, 1f)
    canvas.drawCircle(w * 0.7f, h * 0.42f, h * 0.09f, paint)
    for (layer in 0..2) {
        paint.color = tone(20f - layer * 10, 0.65f, 0.5f - layer * 0.16f)
        val path = Path().apply {
            moveTo(0f, h.toFloat())
            for (x in 0..w step 4) lineTo(x.toFloat(), h * (0.55f + layer * 0.13f) + h * 0.06f * sin(x * 9f / w + i + layer * 2) + h * 0.02f * sin(x * 31f / w + i))
            lineTo(w.toFloat(), h.toFloat())
        }
        canvas.drawPath(path, paint)
    }
    if (name != null) {
        paint.color = Color.WHITE
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        paint.textSize = w / 7f
        name.split(" ").forEachIndexed { n, word -> canvas.drawText(word.uppercase(), w / 2f, h * 0.12f + n * w / 6f, paint) }
    }
    return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
}

internal fun pretendTmdb(address: String): ByteArray? {
    val path = address.substringAfter("//").substringAfter('/').substringBefore('?')
    val number = Regex("\\d+(?=\\D*$)").find(path)?.value?.toInt()
    return when {
        "/w185/p" in path -> scenery(number!!, 185, 278, FILMS[number])
        "/w1280/b" in path -> scenery(number!!, 1280, 720, null)
        "trending" in path || "discover" in path || "search" in path -> """{"results":[${FILMS.indices.joinToString(",", transform = ::item)}]}""".toByteArray()
        else -> """{${if ("/tv/" in path) "\"number_of_seasons\":2,\"next_episode_to_air\":{\"air_date\":\"${java.time.LocalDate.now().plusDays(if (number == 4) 0L else 9L)}\"}" else "\"runtime\":108"},"watch/providers":{"results":{"US":{"flatrate":[{"provider_id":8,"provider_name":"Netflix"},{"provider_id":2303,"provider_name":"Paramount Plus"}]}}},
            "videos":{"results":[{"key":"abc","site":"YouTube","type":"Trailer","official":true}]}}""".toByteArray()
    }
}

/** A home server that has "Signal Hill", and another show of the same name to be fooled by. */
class PretendPlex {
    val calls = java.util.Collections.synchronizedList(mutableListOf<Call>())
    @Volatile var approved = false

    fun answer(call: Call): ByteArray? {
        calls += call
        val at = call.address
        return when {
            at.endsWith("/pins") && call.post -> """{"id":7,"code":"K4TV","authToken":null}"""
            at.endsWith("/pins/7") -> """{"id":7,"code":"K4TV","authToken":${if (approved) "\"account\"" else "null"}}"""
            "/resources" in at -> """[
                {"clientIdentifier":"friend","provides":"server","owned":false,"accessToken":"f","connections":[{"uri":"https://friend.plex.direct:32400"}]},
                {"clientIdentifier":"phone","provides":"player","owned":true},
                {"clientIdentifier":"home1","provides":"server","owned":true,"accessToken":"home","connections":[
                    {"uri":"https://relay.plex.direct:8443","relay":true},{"uri":"https://away.plex.direct:32400"},
                    {"uri":"http://10.0.0.9:32400","local":true},{"uri":"https://near.plex.direct:32400","local":true}]}]"""
            at == "https://near.plex.direct:32400/identity" -> null // e.g. a router that blocks the name
            at.endsWith("/identity") -> "{}"
            at.startsWith("https://away.plex.direct:32400/hubs/search") -> """{"MediaContainer":{"size":2,"Hub":[
                {"type":"movie","Metadata":[{"ratingKey":"9","title":"Signal Hill","Guid":[{"id":"tmdb://1"}]}]},
                {"type":"show","Metadata":[${if ("Signal" in at) """{"ratingKey":"41","title":"Signal Hill","year":2026,"Guid":[{"id":"tmdb://555"}]},
                    {"ratingKey":"42","title":"Signal Hill","year":2026,"Guid":[{"id":"imdb://tt1"},{"id":"tmdb://1"}]}""" else ""}]}]}}"""
            else -> null
        }?.toByteArray()
    }
}

class DiscoverApp : DemoApp() {
    @Volatile var online = true
    val server = PretendPlex()
    override val extras = mapOf(
        "com.netflix.ninja" to ("Netflix" to 0xFFB0060F),
        "com.cbs.ott" to ("Paramount+" to 0xFF0064FF),
        PLEZY to ("Plezy" to 0xFFE8743B),
        YOUTUBE to ("YouTube" to 0xFFCC2020),
    )
    val asked: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf())
    override val titles by lazy { Titles(this, "test") { asked += it; if (online) pretendTmdb(it) else null } }
    override val plex by lazy { Plex(this, server::answer) }
}

@Config(application = DiscoverApp::class)
abstract class DiscoverLauncherTest : LauncherTest() {
    protected val server get() = (app as DiscoverApp).server
    protected val focusHere get() = ui.focusOf(ui.overlays.last()).last
    protected fun awaitTitles() = waitFor("trending titles") { app.titles.trending.size == FILMS.size }.also { settle() }
    protected fun opened() = shadowOf(activity.application).nextStartedActivity

    protected fun connectPlex() {
        ui.open(Overlay.PlexLink)
        waitFor("the code") { server.calls.any { it.post } }
        settle(160)
        assertEquals("waits for the code to be entered", Overlay.PlexLink, ui.overlays.last())
        server.approved = true
        waitFor("the sign-in") { app.plex.connected }
        settle()
        assertTrue("closes by itself", ui.overlays.isEmpty())
    }

    protected fun showSlide(i: Int) {
        pressUntil({ ui.slide % FILMS.size == i }) { right }
    }
}

class SlideshowTest : DiscoverLauncherTest() {
    @Test fun slidesTurnAndOpen() {
        awaitTitles()
        assertEquals("focus is not disturbed when it loads", favorites.first(), ui.title)
        shoot("12-home-with-movies")
        press(right, right)
        val favorite = ui.homeFocus.last
        press(up)
        assertEquals(SLIDES, ui.homeFocus.last)
        showSlide(1)
        assertEquals(FILMS[1], ui.title)
        shoot("13-slideshow")
        settle(700)
        assertEquals("stays put while it has focus", FILMS[1], ui.title)
        press(left, left)
        assertEquals("goes around", FILMS.last(), ui.title)
        press(down)
        assertEquals("back to the same favorite", favorite, ui.homeFocus.last)
        val before = ui.slide
        settle(560)
        assertEquals("moves on by itself", (before + 1) % FILMS.size, ui.slide)
        settle(9_000)
        val rest = ui.slide
        settle(1_200)
        assertEquals("comes to rest when nobody is there", rest, ui.slide)

        press(up)
        showSlide(1)
        press(ok)
        waitFor("details") { focusHere == "Open Netflix" }
        assertEquals("the home screen never took focus", SLIDES, ui.homeFocus.last)
        shoot("14-title")
        press(ok)
        assertEquals("com.netflix.ninja", opened().component!!.packageName)
        press(right, right, ok)
        assertEquals("https://www.youtube.com/watch?v=abc", opened().dataString)
        press(right, ok)
        assertEquals("${FILMS[1]} 2026", opened().data!!.getQueryParameter("search_query"))
        press(right)
        assertEquals("save", focusHere)
        press(right, ok)
        assertEquals("offers to connect Plex", Overlay.PlexLink, ui.overlays.last())
        press(back)
        settle()
        press(back)
        settle()
        assertEquals("back on the slideshow", SLIDES, ui.homeFocus.last)
        press(up)
        assertTrue(ui.homeFocus.last!!.startsWith("top:"))
        shoot("13b-top-button")
        press(down, down, down)
        assertTrue(ui.homeFocus.last!!.startsWith("app:"))
        press(right)
        shoot("26-more-apps")
        app.store.update { it.copy(prefs = it.prefs.copy(discover = false)) }
        settle()
        press(up, up)
        assertTrue("gone when switched off", ui.homeFocus.last!!.startsWith("top:"))
    }
}

class PlexTest : DiscoverLauncherTest() {
    @Test fun titlesInTheLibraryOpenInPlezyThenPlex() {
        awaitTitles()
        connectPlex()
        press(up)
        showSlide(1)
        waitFor("the library") { app.titles.inPlex == setOf("tv/1") }
        settle()
        assertEquals("the slide stays when others move ahead", "tv/1", ui.slideKey)
        shoot("18-in-plex")
        press(ok)
        waitFor("details") { focusHere == "Play in Plezy" }
        shoot("19-title-in-plex")
        press(ok)
        opened().let {
            assertEquals("the right one of two with that name", "plezy://play?server=home1&id=42", it.dataString)
            assertEquals(PLEZY, it.`package`)
        }
        press(back)
        pressUntil({ ui.slideKey == "movie/2" }) { right }
        press(ok)
        waitFor("details") { focusHere == "Open Netflix" }
        press(back)

        val calls = server.calls.toList()
        assertTrue("sign-ins stay out of addresses", calls.none { "oken" in it.address })
        assertTrue("and are never sent unencrypted", calls.all { it.address.startsWith("https://") })
        assertTrue("other people's servers are left alone", calls.none { "friend" in it.address })
        assertTrue(calls.filter { "plex.direct" in it.address }.all { it.headers["X-Plex-Token"] == "home" })

        // Without Plezy, the Plex app gets it.
        shadowOf(app).checkActivities(true)
        assertFalse("neither is installed", app.device.plex(PlexItem("home1", "42")))
        val plex = android.content.ComponentName(PLEX, "Main")
        shadowOf(app.packageManager).addActivityIfNotPresent(plex)
        shadowOf(app.packageManager).addIntentFilterForActivity(plex, android.content.IntentFilter(android.content.Intent.ACTION_VIEW).apply {
            addCategory(android.content.Intent.CATEGORY_DEFAULT); addDataScheme("plex")
        })
        assertTrue(app.device.plex(PlexItem("home1", "42")))
        assertEquals(PLEX, opened().`package`)
        shadowOf(app).checkActivities(false)

        // A new start remembers the sign-in; disconnecting forgets it.
        val again = Plex(app, server::answer).also { it.start(app.scope) }
        waitFor("the saved sign-in") { again.connected }
        ui.open(Overlay.PlexMenu)
        settle()
        press(down, ok)
        waitFor("signing out") { !app.plex.connected && app.titles.inPlex.isEmpty() }
        assertFalse(java.io.File(app.noBackupFilesDir, "plex.json").readText().contains("account"))
    }
}

/** Movies that arrive after the home screen is up must not move anything. */
class SlowApp : DemoApp() {
    val go = java.util.concurrent.CountDownLatch(1)
    override val titles by lazy { Titles(this, "test") { go.await(); pretendTmdb(it) } }
}

@Config(application = SlowApp::class)
class LateTitlesTest : LauncherTest() {
    @Test fun theRemoteFindsTheSlideshowBeforeAndAfterItLoads() {
        assertTrue(app.titles.trending.isEmpty())
        press(up)
        assertEquals(SLIDES, ui.homeFocus.last)
        press(right, ok)
        assertTrue("nothing to open yet", ui.overlays.isEmpty())
        (app as SlowApp).go.countDown()
        waitFor("trending titles") { app.titles.trending.isNotEmpty().also { Thread.sleep(8) } }
        settle()
        assertEquals(FILMS[0], ui.title)
        press(down)
        assertEquals("fav:${app.store.home.favorites[0].key}", ui.homeFocus.last)
        for (shown in listOf(false, true)) {
            app.store.update { it.copy(prefs = it.prefs.copy(discover = shown)) }
            settle()
            press(up)
            assertEquals(shown, ui.homeFocus.last == SLIDES)
            press(down)
        }
    }
}

/** The remote has to follow tiles that others have pushed aside. */
class ShiftTest : LauncherTest() {
    private fun walk(prefix: String, keys: List<String>) = keys.forEachIndexed { i, key ->
        if (i > 0) press(right)
        assertEquals("step $i", prefix + key, ui.homeFocus.last)
    }

    @Test fun focusFollowsTilesThatMoved() {
        app.store.update { it.toggleFavorite(it.favorites[1]).let { l -> l.toggleFavorite(l.favorites[1]) }.let { l -> l.toggleFavorite(l.favorites[1]) } }
        settle()
        walk("fav:", app.store.home.favorites.map { it.key })
        app.store.update { it.toggleFavorite(it.favorites[0]) }
        settle()
        press(left, left)
        walk("fav:", app.store.home.favorites.map { it.key })
        press(down)
        val inRow = app.store.home.apps.take(6).map { "app:${it.key}" }
        assertTrue(ui.homeFocus.last in inRow)
        press(left, left, left, left, left)
        walk("app:", app.store.home.apps.take(6).map { it.key })
        app.store.update { it.toggleFavorite(app.store.home.apps[0].key) }
        settle()
        press(left, left, left, left, left)
        walk("app:", app.store.home.apps.take(6).map { it.key })
        press(down)
        assertEquals("app:${app.store.home.apps[11].key}", ui.homeFocus.last)
    }
}

class PickTest : DiscoverLauncherTest() {
    @Test fun aMoodAndALengthGiveOneSuggestion() {
        awaitTitles()
        press(up, up)
        pressUntil({ ui.homeFocus.last == "top:scene" }) { left }
        press(right)
        assertEquals("top:pick", ui.homeFocus.last)
        press(ok)
        assertEquals(Overlay.Pick, ui.overlays.last())
        press(right, ok)
        assertEquals("Funny", com.shieldlauncher.tv.model.MOODS[ui.mood].name)
        shoot("15-pick")
        press(down, down)
        press(ok)
        waitFor("a suggestion") { ui.overlays.last() == Overlay.Found && focusHere == "Open Netflix" }
        shoot("16-found")
        press(right, right, right, right, right)
        assertEquals("all on one line", "Something else", focusHere)
        press(ok)
        settle()
        assertEquals("ready to press again", "Something else", focusHere)
        assertEquals("the home screen never took focus", "top:pick", ui.homeFocus.last)
        press(back)
        assertEquals("the choices are kept", 1, ui.mood)
        (app as DiscoverApp).online = false
        press(down, down)
        press(ok)
        settle(80)
        assertEquals("no answer, no crash", Overlay.Pick, ui.overlays.last())
        press(back)
        settle()
        assertEquals("top:pick", ui.homeFocus.last)
    }
}

class SavedTest : DiscoverLauncherTest() {
    private fun slide() = ui.slideKey

    @Test fun savedTitlesComeBackWithTheirNews() {
        awaitTitles()
        waitFor("where to watch") { app.titles.known.size == FILMS.size }
        press(up)
        showSlide(4) // a show with an episode today
        hold(ok)
        assertEquals("tv/4", app.store.layout.saved.single().title.key)
        assertEquals("stays where it was", "tv/4", slide())
        assertTrue("and nothing opened", ui.overlays.isEmpty())
        settle()
        shoot("22-saved-news")
        press(right)
        assertEquals("news comes first, then this week", "movie/0", slide())
        press(left, left)
        press(right)
        assertEquals("tv/4", slide())
        press(ok)
        waitFor("details") { focusHere == "Open Netflix" }
        shoot("23-title-show")
        press(right, right, right, right)
        assertEquals("save", focusHere)
        press(ok)
        assertTrue("saving works both ways", app.store.layout.saved.isEmpty())
        assertEquals("keeps focus", "save", focusHere)
        press(ok)
        press(back)
        settle()

        // Everything saved is in the empty search screen.
        app.store.update { it.toggleSaved(app.titles.trending[2], setOf("com.netflix.ninja")) }
        settle()
        assertNotNull("it wasn't on Paramount+ before", ui.slideKey)
        ui.search(speaking = false)
        settleDrawn(80)
        shoot("24-saved-in-search")
        press(right, right, right, right, right, right)
        assertEquals("title:movie/2", focusHere)
        hold(ok)
        assertEquals("taken off the list", listOf("tv/4"), app.store.layout.saved.map { it.title.key })
        assertEquals("but not from under the remote", "title:movie/2", focusHere)
        press(right, ok)
        waitFor("details") { focusHere == "Open Netflix" }
        press(back, back)
        settle()

        ui.open(Overlay.Pick)
        settle()
        press(up, right, right)
        assertEquals("Pick from my saved", focusHere)
        press(ok)
        waitFor("the saved one") { ui.overlays.last() == Overlay.Found && focusHere == "Open Netflix" }
        assertEquals(listOf("tv/4"), ui.picks.map { it.key })

        // The list survives a restart, with everything needed to show it at once.
        app.store.flush()
        // Windows can't rename over an existing file, as Android does, so the new one stays beside it here.
        waitFor("saving") { app.filesDir.listFiles()!!.any { it.name.startsWith("layout.json") && FILMS[4] in it.readText() } }
        val again = Titles(app, "test") { null }.also { it.start(app.scope) }
        waitFor("the last copy") { again.trending.isNotEmpty() }
        assertEquals(app.titles.known, again.known)
    }
}

class TogetherTest : DiscoverLauncherTest() {
    @Test fun twoMoodsGiveOneSuggestion() {
        awaitTitles()
        ui.open(Overlay.Pick)
        settle()
        press(up, right, ok)
        assertTrue(ui.together)
        settleDrawn(20)
        press(down)
        pressUntil({ focusHere == "Funny" }) { if (focusHere == "Anything") right else left }
        press(ok, down)
        pressUntil({ focusHere == "other:Spooky" }) { right }
        press(ok)
        assertEquals("Spooky", com.shieldlauncher.tv.model.MOODS[ui.otherMood].name)
        shoot("25-two-of-us")
        val asked = (app as DiscoverApp).asked
        asked.clear()
        press(down, down)
        pressUntil({ focusHere == "Pick something" }) { down }
        press(ok)
        waitFor("a suggestion") { ui.overlays.last() == Overlay.Found && focusHere == "Open Netflix" }
        assertTrue("both at once", asked.any { "with_genres=35%2C27" in it })
        assertTrue("never just one of them", asked.filter { "discover" in it }.none { "with_genres=35&" in it })
    }
}

/** It is evening when this one starts. */
class EveningApp : DemoApp() {
    init { hour = 23 }
}

@Config(application = EveningApp::class)
class ScenesByTimeTest : LauncherTest() {
    private fun reopen(at: Int) {
        (app as DemoApp).hour = at
        controller.pause().stop()
        settle(4)
        controller.start().resume()
        settle()
    }

    @Test fun scenesFollowTheDayUntilTheUserChooses() {
        assertEquals("the first start only collects the apps", "everyday", app.store.layout.scene)
        val everyday = app.store.layout.favorites
        reopen(23)
        assertEquals("movies", app.store.layout.scene)
        assertTrue("focus is on a favorite", ui.homeFocus.last!!.startsWith("fav:"))
        reopen(7)
        assertEquals("morning", app.store.layout.scene)
        reopen(12)
        assertEquals("everyday", app.store.layout.scene)
        assertEquals("favorites are as they were", everyday, app.store.layout.favorites)
        press(up)
        pressUntil({ ui.homeFocus.last == "top:scene" }) { left }
        press(ok, ok)
        assertEquals("gaming", app.store.layout.scene)
        reopen(23)
        assertEquals("the user's choice wins today", "gaming", app.store.layout.scene)
        app.store.update { it.copy(prefs = it.prefs.copy(sceneDay = it.prefs.sceneDay - 1)) }
        reopen(23)
        assertEquals("but not tomorrow", "movies", app.store.layout.scene)
        app.store.update { it.copy(prefs = it.prefs.copy(autoScenes = false)) }
        reopen(12)
        assertEquals("off is off", "movies", app.store.layout.scene)
    }
}

class VoiceTest : DiscoverLauncherTest() {
    private val voice get() = (app as DemoApp).says

    private fun speak(words: String?) {
        voice.words = words
        press(ok)
    }

    @Test fun spokenWordsFindAppsAndMovies() {
        awaitTitles()
        press(up, up)
        pressUntil({ ui.homeFocus.last == "top:scene" }) { left }
        press(right, right)
        assertEquals("top:voice", ui.homeFocus.last)

        voice.words = "watch signal hill"
        voice.takes = 12_000
        press(ok)
        assertTrue("listens right away", voice.active)
        shoot("20-listening")
        assertTrue(voice.active)
        settleDrawn(1_100)
        voice.takes = 2_000
        assertFalse(voice.active)
        assertEquals("signal hill", ui.query)
        waitFor("results") { ui.found.size == FILMS.size && focusHere == "title:movie/0" }
        settle(80)
        shoot("21-voice-results")
        press(right)
        assertEquals("focus is really there", "title:tv/1", focusHere)
        press(ok)
        waitFor("details") { focusHere == "Open Netflix" }
        press(back)
        settle()
        assertEquals("the results are still there", "title:tv/1", focusHere)
        assertFalse("and it does not listen again", voice.active)
        assertEquals("signal hill", ui.query)

        pressUntil({ focusHere == "speak" }) { if (focusHere!!.startsWith("title")) left else up }
        speak("")
        settleDrawn(300)
        assertEquals("stays ready after silence", "speak", focusHere)
        speak("cinema")
        settleDrawn(300)
        assertEquals("apps come first", "result:demo.app0", focusHere)

        pressUntil({ focusHere == "speak" }) { if (focusHere!!.startsWith("result")) left else up }
        speak("dune")
        press(ok)
        settle()
        assertFalse("OK stops it", voice.active)
        speak("dune")
        press(back)
        settle()
        assertFalse("so does leaving", voice.active)
        assertTrue(ui.overlays.isEmpty())

        press(ok)
        voice.words = "Open Netflix"
        settleDrawn(300)
        assertEquals("com.netflix.ninja", opened().component!!.packageName)
        assertTrue(ui.overlays.isEmpty())

        press(ok)
        voice.words = null
        settleDrawn(300)
        assertEquals("falls back to Android's own dialog", "android.speech.action.RECOGNIZE_SPEECH", opened().action)
    }
}

class PlexLinkTest : DiscoverLauncherTest() {
    @Test fun settingsLeadToTheCode() {
        awaitTitles()
        ui.open(Overlay.Settings)
        settle()
        pressUntil({ focusHere == "Plex library" }) { down }
        press(ok)
        waitFor("the code") { server.calls.any { it.post } }
        settle()
        shoot("17-plex-code")
        assertEquals("Cancel", focusHere)
        press(ok)
        assertEquals(Overlay.Settings, ui.overlays.last())
        val asked = server.calls.size
        settle(400)
        assertEquals("stops asking", asked, server.calls.size)
    }
}

class LocationTest : LauncherTest() {
    @Test fun weatherCanFollowTheShield() {
        assertFalse(app.weather.mayLocate)
        shadowOf(app).grantPermissions(android.Manifest.permission.ACCESS_COARSE_LOCATION)
        val manager = shadowOf(app.getSystemService(LocationManager::class.java))
        manager.setProviderEnabled(LocationManager.NETWORK_PROVIDER, true)
        ui.open(Overlay.CityPicker)
        settle()
        press(right, right, right, right, right, right)
        assertEquals("Use my location", ui.focusOf(Overlay.CityPicker).last)
        press(ok)
        manager.simulateLocation(Location(LocationManager.NETWORK_PROVIDER).apply {
            latitude = 47.6062; longitude = -122.3321; accuracy = 1000f
            time = System.currentTimeMillis(); elapsedRealtimeNanos = android.os.SystemClock.elapsedRealtimeNanos()
        })
        waitFor("the position") { app.store.layout.prefs.city != null }
        val city = app.store.layout.prefs.city!!
        assertEquals("rounded to about ten kilometers", 47.6 to -122.3, city.latitude to city.longitude)
        assertTrue(app.store.layout.prefs.autoWeather)
        settle()
        assertTrue("the picker closes", ui.overlays.isEmpty())
    }
}

/** Not a check: records the frames of a short tour when the build is run with -Pclip. */
class ClipTest : DiscoverLauncherTest() {
    @Test fun tour() {
        assumeTrue(System.getProperty("clip") == "true")
        awaitTitles()
        record(30)
        recordPress(up, after = 30)
        repeat(3) { recordPress(right, after = 40) }
        recordPress(ok, after = 50)
        recordPress(back, after = 20)
        recordPress(down, after = 20)
        repeat(2) { recordPress(right, after = 14) }
        record(20)
    }
}
