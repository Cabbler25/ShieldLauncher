package com.shieldlauncher.tv

import android.app.Application
import com.shieldlauncher.tv.data.ArtLoader
import com.shieldlauncher.tv.data.Device
import com.shieldlauncher.tv.data.Plex
import com.shieldlauncher.tv.data.Sounds
import com.shieldlauncher.tv.data.Store
import com.shieldlauncher.tv.data.Titles
import com.shieldlauncher.tv.data.Voice
import com.shieldlauncher.tv.data.Wallpapers
import com.shieldlauncher.tv.data.Weather
import com.shieldlauncher.tv.data.http
import com.shieldlauncher.tv.data.httpGet
import com.shieldlauncher.tv.model.Title
import com.shieldlauncher.tv.model.autoScene
import com.shieldlauncher.tv.model.toggleSaved
import com.shieldlauncher.tv.ui.GlowImage
import com.shieldlauncher.tv.ui.WideGlowImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

open class LauncherApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val store by lazy { Store(this, scope) { layout, apps -> layout.autoScene(now(), apps) } }
    val art by lazy { ArtLoader(this) }
    val wallpapers by lazy { Wallpapers(this) }
    val device by lazy { Device(this) }
    open val titles by lazy { Titles(this, BuildConfig.TMDB_KEY, ::httpGet) }
    open val plex by lazy { Plex(this, ::http) }
    open val voice by lazy { Voice(this) }
    val weather by lazy { Weather(this) }
    val sounds by lazy { Sounds(this) }

    fun toggleSaved(title: Title) {
        val installed = store.apps.mapTo(HashSet()) { it.key }
        val apps = titles.known[title.key]?.streaming(installed)?.mapTo(HashSet()) { it.app }
        store.update { it.toggleSaved(title, apps) }
    }

    open fun now() = System.currentTimeMillis()

    override fun onCreate() {
        super.onCreate()
        store.start()
        titles.start(scope)
        plex.start(scope)
        // Ready before the first tile is selected, and drawn away from the main thread.
        scope.launch(Dispatchers.Default) {
            GlowImage
            WideGlowImage
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_BACKGROUND) {
            art.trim()
            titles.trim()
        }
    }
}
