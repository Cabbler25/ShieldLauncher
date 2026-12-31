package com.shieldlauncher.tv

import com.shieldlauncher.tv.model.*
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.TimeZone

class ModelTest {
    private fun app(key: String, label: String = key) = AppEntry(key, label, "$key.Main")
    private val installed = listOf(app("a", "Alpha"), app("b", "beta"), app("c", "Gamma"), app("d", "Delta"))

    private fun Layout.shown() = buildHome(installed, this).apps.map { it.key }

    @Test fun unorderedAppsAreAlphabeticalIgnoringCase() =
        assertEquals(listOf("a", "b", "d", "c"), Layout().shown())

    @Test fun orderedAppsComeFirstAndNewAppsFollow() =
        assertEquals(listOf("c", "a", "b", "d"), Layout(order = listOf("c", "a")).shown())

    @Test fun favoritesAreNotRepeatedInTheGrid() {
        assertEquals(listOf("b", "c"), Layout(favorites = listOf("d", "a")).shown())
        assertEquals(listOf("a", "b", "c"), Layout(favorites = listOf("d", "a")).toggleFavorite("a").shown())
    }

    @Test fun hiddenAndFolderedAppsLeaveTheGrid() {
        val layout = Layout(favorites = listOf("a", "b")).setHidden("a", true).addFolder("c")
        assertEquals(listOf("d"), layout.shown())
        assertEquals(listOf("b"), buildHome(installed, layout).favorites.map { it.key })
        assertEquals(listOf("a", "b"), buildHome(installed, layout.setHidden("a", false)).favorites.map { it.key })
    }

    @Test fun missingFavoritesAreSkippedButRemembered() {
        val layout = Layout(favorites = listOf("gone", "a"))
        assertEquals(listOf("a"), buildHome(installed, layout).favorites.map { it.key })
        assertEquals(listOf("gone", "a", "b"), layout.toggleFavorite("b").favorites)
    }

    @Test fun moveSkipsInvisibleItems() {
        val list = listOf("a", "gone", "b", "c")
        val visible = setOf("a", "b", "c")
        assertEquals(listOf("gone", "b", "a", "c"), list.moveBy("a", 1, visible))
        assertEquals(listOf("b", "a", "gone", "c"), list.moveBy("b", -1, visible))
    }

    @Test fun moveClampsAtTheEdges() {
        val list = listOf("a", "b", "c")
        assertEquals(listOf("b", "c", "a"), list.moveBy("a", 6, list.toSet()))
        assertEquals(list, list.moveBy("a", -1, list.toSet()))
        assertEquals(list, list.moveBy("zzz", 1, list.toSet()))
    }

    @Test fun movingAnAppFixesTheGridOrder() {
        val layout = Layout()
        assertEquals(listOf("b", "a", "d", "c"), layout.moveApp("a", 1, layout.shown()).shown())
    }

    @Test fun movingKeepsTheRankOfAppsNotShown() {
        val layout = Layout(order = listOf("x", "a", "b"))
        assertEquals(listOf("b", "a", "x"), layout.moveApp("a", 1, listOf("a", "b")).order)
    }

    @Test fun anAppIsInOneFolderAtMost() {
        val layout = Layout().addFolder("a").addFolder("b").moveToFolder("a", "f2")
        assertEquals(listOf(emptyList(), listOf("b", "a")), layout.folders.map { it.apps })
        assertEquals(listOf("b"), layout.moveToFolder("a", null).folders[1].apps)
    }

    @Test fun folderIdsAreNeverReusedWhileTaken() {
        val layout = Layout().addFolder("a").addFolder("b").deleteFolder("f1").addFolder("c")
        assertEquals(setOf("f1", "f2"), layout.folders.map { it.id }.toSet())
        assertEquals("Films", layout.renameFolder("f2", " Films ").folders.first { it.id == "f2" }.name)
        assertEquals(layout, layout.renameFolder("f2", "  "))
    }

    @Test fun layoutSurvivesSavingAndUnknownFields() {
        val json = Json { ignoreUnknownKeys = true }
        val layout = Layout(favorites = listOf("a"), prefs = Prefs(columns = 7)).addFolder("b")
        assertEquals(layout, json.decodeFromString<Layout>(json.encodeToString(Layout.serializer(), layout)))
        assertEquals(Layout(hidden = setOf("a")), json.decodeFromString<Layout>("""{"hidden":["a"],"future":1}"""))
    }

    @Test fun scenesKeepTheirOwnFavoritesAndColors() {
        val apps = listOf(app("n", "Netflix"), app("g", "GeForce NOW"), app("s", "Plex Media Server"), app("m", "YouTube Music"), app("x", "Tool"))
        val home = Layout(favorites = listOf("x"), prefs = Prefs(wallpaper = "ocean", accent = 5, columns = 7))
        val movies = home.switchScene("movies", apps)
        assertEquals(listOf("n"), movies.favorites)
        assertEquals("ember" to 0L, movies.prefs.wallpaper to movies.prefs.accent)
        assertEquals("everything else is shared", 7, movies.prefs.columns)
        val edited = movies.toggleFavorite("x").switchScene("gaming", apps)
        assertEquals(listOf("g"), edited.favorites)
        assertEquals(listOf("n", "x"), edited.switchScene("movies", apps).favorites)
        val back = edited.switchScene("everyday", apps)
        assertEquals(home.favorites to home.prefs, back.favorites to back.prefs)
        assertEquals("everyday", generateSequence("everyday") { sceneAfter(it).id }.elementAt(Scenes.size))
    }

    @Test fun aSceneWithNothingToSuggestKeepsTheFavorites() =
        assertEquals(listOf("a"), Layout(favorites = listOf("a")).switchScene("gaming", installed).favorites)

    @Test fun eveningFollowsTheSeasons() {
        fun at(hour: Int, day: Int, latitude: Double = 42.0, summer: Boolean = false) = eveningWarmth(hour * 60, day, latitude, summer)
        assertEquals(0f, at(12, 355), 0f)
        assertEquals("winter evenings are dark", 1f, at(18, 355), 0f)
        assertEquals("summer ones are not", 0f, at(18, 172, summer = true), 0f)
        assertEquals(1f, at(23, 172, summer = true), 0f)
        assertEquals(1f, at(2, 172, summer = true), 0f)
        assertEquals("seasons are reversed in the south", 0f, at(18, 355, -36.0, true), 0f)
        assertTrue(guessLatitude(TimeZone.getTimeZone("Australia/Sydney")) < 0)
        assertTrue(guessLatitude(TimeZone.getTimeZone("America/Los_Angeles")) > 0)
        assertEquals(0f, warmthAt(0, "off"), 0f)
    }

    @Test fun weatherAnswersAreUnderstood() {
        val json = Json { ignoreUnknownKeys = true }
        val reply = json.decodeFromString<ForecastReply>("""{"latitude":1.0,"current":{"time":"x","temperature_2m":-0.4,"weather_code":3,"is_day":0}}""")
        assertEquals(0, reply.current.day)
        assertEquals("0°  Cloudy", Forecast("X", reply.current.temperature, false, reply.current.code, 0).text)
        val cities = json.decodeFromString<CityReply>(
            """{"results":[{"name":"Springfield","latitude":39.80172,"longitude":-89.64371,"admin1":"Illinois","country_code":"US"},{"name":"Paris","latitude":48.85341,"longitude":2.3488}]}""",
        ).cities()
        assertEquals(City("Springfield, Illinois, US", 39.8, -89.64), cities[0])
        assertEquals("Paris", cities[1].name)
        assertEquals(emptyList<City>(), json.decodeFromString<CityReply>("{}").cities())
    }

    @Test fun movieAnswersAreUnderstood() {
        val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
        val list = json.decodeFromString<TitlesReply>(
            """{"page":1,"results":[
            {"id":1,"media_type":"movie","title":"A","release_date":"2026-12-16","overview":"o","vote_average":7.44,"genre_ids":[18,28,12],"poster_path":"/a.jpg","backdrop_path":"/b.jpg"},
            {"id":1,"media_type":"tv","name":"B","first_air_date":null,"vote_average":0,"poster_path":"/c.jpg","backdrop_path":"/d.jpg"},
            {"id":2,"media_type":"person","name":"Someone","poster_path":"/c.jpg","backdrop_path":"/d.jpg"},
            {"id":3,"media_type":"movie","title":"No picture","poster_path":null,"backdrop_path":"/d.jpg"}]}""",
        ).titles()
        assertEquals(listOf("movie/1", "tv/1"), list.map { it.key })
        assertEquals("Movie  ·  2026  ·  1h 40m  ·  ★ 7.4  ·  Drama, Action", list[0].line("1h 40m"))
        assertEquals("Show", list[1].line())
    }

    @Test fun whereToWatchPrefersAppsThatAreInstalled() {
        val json = Json { ignoreUnknownKeys = true }
        val detail = json.decodeFromString<DetailReply>(
            """{"runtime":125,"watch/providers":{"results":{"US":{
            "flatrate":[{"provider_id":1899,"provider_name":"HBO Max"},{"provider_id":1825,"provider_name":"HBO Max Amazon Channel"},{"provider_id":1796,"provider_name":"Netflix Standard with Ads"},{"provider_id":8,"provider_name":"Netflix"}],
            "buy":[{"provider_id":7,"provider_name":"Fandango At Home"}]}}},
            "videos":{"results":[{"key":"x","site":"YouTube","type":"Featurette","official":true},{"key":"y","site":"YouTube","type":"Teaser","official":true},{"key":"z","site":"YouTube","type":"Trailer","official":false}]}}""",
        )
        val here = detail.detail("US")
        assertEquals("2h 5m", here.length)
        assertEquals("z", here.trailer)
        assertEquals("no need to rent it", listOf("Netflix"), here.services(setOf("com.netflix.ninja", "air.com.vudu.air.DownloaderTablet")).map { it.name })
        assertEquals(listOf("Fandango at Home"), here.services(setOf("air.com.vudu.air.DownloaderTablet")).map { it.name })
        assertTrue("another country", detail.detail("GB").services(setOf("com.netflix.ninja")).isEmpty())
    }

    @Test fun pickingAsksForWhatFits() {
        val netflix = SERVICES.first { it.name == "Netflix" }
        val (path, query) = pickQuery(MOODS[1], LENGTHS[1], "US", listOf(netflix), 2)
        assertEquals("discover/movie", path)
        assertEquals("35", query["with_genres"])
        assertEquals("105", query["with_runtime.lte"])
        assertEquals("8|1796", query["with_watch_providers"])
        val (shows, all) = pickQuery(MOODS[0], LENGTHS[3], "US", emptyList(), 1)
        assertEquals("discover/tv", shows)
        assertTrue("with_genres" !in all && "with_watch_providers" !in all)
    }

    @Test fun onlyMostlyWhiteArtIsGlaring() {
        assertTrue(isGlaring(IntArray(100) { if (it < 60) -1 else 0xFFCC0000.toInt() }))
        assertFalse(isGlaring(IntArray(100) { if (it < 30) -1 else 0xFFCC0000.toInt() }))
    }

    @Test fun searchRanksPrefixThenWordThenInitials() {
        val apps = listOf(app("1", "Zen Player"), app("2", "Plex"), app("3", "Game Play Live"), app("4", "Display"))
        assertEquals(listOf("2", "3", "1", "4"), searchApps(apps, "pl").map { it.key })
        assertEquals(listOf("3"), searchApps(apps, "gpl").map { it.key })
    }

    @Test fun searchIgnoresAccentsAndRejectsNonMatches() {
        assertEquals(0, matchScore("Pokémon", "poke"))
        assertNull(matchScore("Plex", "xq"))
        assertNull(matchScore("Plex", " "))
    }

    @Test fun accentFollowsTheVividColor() {
        val pixels = IntArray(100) { if (it < 70) 0xFFFFFFFF.toInt() else 0xFFCC1010.toInt() }
        val accent = accentOf(pixels)
        val r = accent shr 16 and 255
        assertTrue(r > 200 && (accent shr 8 and 255) < 60 && (accent and 255) < 60)
    }

    @Test fun grayAndTransparentArtFallBackToNeutral() {
        val gray = accentOf(IntArray(50) { 0xFF808080.toInt() })
        assertEquals(gray, accentOf(IntArray(50) { 0x00FF0000 }))
        assertEquals(gray, accentOf(IntArray(0)))
    }

    @Test fun suggestionsLeaveOutStores() {
        fun ids(vararg apps: String) = pickQuery(MOODS[0], LENGTHS[1], "US", SERVICES.filter { it.app in apps }, 1).second["with_watch_providers"]
        assertEquals("8|1796|332", ids("com.netflix.ninja", "air.com.vudu.air.DownloaderTablet"))
        assertNull("nothing left to narrow by", ids("com.plexapp.android"))
    }

    @Test fun spokenCommandsAreUnderstood() {
        val apps = listOf(AppEntry("n", "Netflix", ""), AppEntry("p", "Prime Video", ""), AppEntry("t", "Pluto TV", ""))
        assertEquals("n", appToOpen("Open Netflix", apps)?.key)
        assertEquals("p", appToOpen("launch primevideo", apps)?.key)
        assertEquals("t", appToOpen("go to Pluto T.V.", apps)?.key)
        assertNull("a movie", appToOpen("Open Season", apps))
        assertNull("no command", appToOpen("Netflix", apps))
        assertEquals("Dune", withoutCommand("watch Dune"))
        assertEquals("Open Season", withoutCommand("Open Season"))
        assertEquals("Watchmen", withoutCommand("Watchmen"))
    }

    private fun title(id: Int, show: Boolean = false) = Title(id, show, "T$id")
    private val today = LocalDate.of(2026, 12, 30)
    private val netflix = setOf("com.netflix.ninja")

    @Test fun newsIsOnlyWhatChanged() {
        val saved = SavedTitle(title(1), emptySet())
        fun news(detail: Detail?, item: SavedTitle = saved) = item.news(detail, netflix, today)
        assertNull(news(null))
        assertNull(news(Detail()))
        assertEquals("Now on Netflix", news(Detail(stream = listOf(8))))
        assertNull("it already was", news(Detail(stream = listOf(8)), saved.copy(apps = netflix)))
        assertNull("not known yet", news(Detail(stream = listOf(8)), saved.copy(apps = null)))
        assertNull("not installed", news(Detail(stream = listOf(337))))
        assertEquals("New episode today", news(Detail(next = "2026-12-30")))
        assertEquals("New episode today", news(Detail(last = "2026-12-30", next = "2027-01-06")))
        assertEquals("New episode tomorrow", news(Detail(next = "2026-12-31")))
        assertEquals("New episode out", news(Detail(last = "2026-12-28")))
        assertNull(news(Detail(last = "2026-12-27", next = "2027-01-03")))
        assertNull(news(Detail(next = "", last = "soon")))
    }

    @Test fun slidesLeadWithNewsAndWhatCanBeWatched() {
        val week = (1..6).map { title(it) }
        val saved = listOf(SavedTitle(title(20), emptySet()), SavedTitle(title(21, show = true), emptySet()), SavedTitle(title(2), netflix))
        val known = mapOf("movie/4" to Detail(stream = listOf(8)), "movie/5" to Detail(rent = listOf(8)), "tv/21" to Detail(next = "2026-12-30"))
        val list = slides(week, saved, known, setOf("movie/6"), netflix, today)
        assertEquals(listOf("tv/21", "movie/4", "movie/6", "movie/20", "movie/1", "movie/3", "movie/2", "movie/5"), list.map { it.title.key })
        assertEquals(listOf(null, "On Netflix", "In your Plex", null), list.take(4).map { it.badge })
        assertEquals(listOf("New episode today", "Trending this week", "Trending this week", "Saved for later"), list.take(4).map { it.label })
        assertEquals("nothing twice", list.size, list.distinctBy { it.title.key }.size)
        assertEquals("Plex as a service would read like the user's library", null, slides(week.take(1), emptyList(), mapOf("movie/1" to Detail(stream = listOf(538))), emptySet(), setOf("com.plexapp.android"), today)[0].badge)
    }

    @Test fun savingTogglesAndSurvivesARestart() {
        val layout = Layout().toggleSaved(title(1), null).toggleSaved(title(2), netflix)
        assertEquals(listOf(2, 1), layout.saved.map { it.title.id })
        assertEquals(layout, Json.decodeFromString<Layout>(Json.encodeToString(Layout.serializer(), layout)))
        assertEquals(netflix, layout.sawApps(title(1), netflix).saved[1].apps)
        assertEquals(listOf(1), layout.toggleSaved(title(2), null).saved.map { it.title.id })
    }

    @Test fun twoMoodsMeet() {
        assertEquals(listOf("35"), bothGenres("35", ""))
        assertEquals(listOf("35"), bothGenres("35", "35"))
        assertEquals(listOf("35,27"), bothGenres("35", "27"))
        assertEquals("a shared genre is enough", listOf("35", "10751,35"), bothGenres("10751|35", "35"))
        assertEquals("order doesn't matter", 1, bothGenres("1|2", "2|1").count { "," in it })
    }

    @Test fun textEndsWhereASentenceDoes() {
        assertEquals("Short.", shorten("Short.", 10))
        assertEquals("One two three. Four five.", shorten("One two three. Four five. Six seven", 30))
        assertEquals("One. Two three four…", shorten("One. Two three four, five six", 23))
    }

    @Test fun scenesHaveTheirHours() {
        val zone = TimeZone.getTimeZone("America/Los_Angeles")
        fun at(month: Int, day: Int, hour: Int) = java.time.ZonedDateTime.of(2026, month, day, hour, 0, 0, 0, zone.toZoneId()).toInstant().toEpochMilli()
        assertEquals("morning", sceneAt(at(12, 30, 9), zone))
        assertEquals("everyday", sceneAt(at(12, 30, 10), zone))
        assertEquals("dark early in winter", "movies", sceneAt(at(12, 30, 18), zone))
        assertEquals("and late in summer", "everyday", sceneAt(at(6, 21, 19), zone))
        assertEquals("movies", sceneAt(at(6, 22, 1), zone))
        assertEquals("a night belongs to the day before", sceneDay(at(12, 30, 20), zone), sceneDay(at(12, 31, 2), zone))
        assertEquals(sceneDay(at(12, 30, 20), zone) + 1, sceneDay(at(12, 31, 8), zone))
        val evening = Layout(favorites = listOf("a")).autoScene(at(12, 30, 20), listOf(app("a")), zone)
        assertEquals("movies", evening.scene)
        assertEquals("nothing to choose favorites from yet", "everyday", Layout().autoScene(at(12, 30, 20), emptyList(), zone).scene)
    }
}
