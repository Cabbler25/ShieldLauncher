package com.shieldlauncher.tv

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.shieldlauncher.tv.model.autoScene
import com.shieldlauncher.tv.model.sawApps
import com.shieldlauncher.tv.ui.Background
import com.shieldlauncher.tv.ui.EveningLight
import com.shieldlauncher.tv.ui.HomeScreen
import com.shieldlauncher.tv.ui.IdleScreen
import com.shieldlauncher.tv.ui.LocalLauncher
import com.shieldlauncher.tv.ui.OverlayHost
import com.shieldlauncher.tv.ui.UiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    internal val ui = UiState()
    private val launcher get() = application as LauncherApp
    private var lastInput = 0L
    private var wakeKey = KeyEvent.KEYCODE_UNKNOWN
    private var isHome by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        isHome = intent.hasCategory(Intent.CATEGORY_HOME)
        setContent {
            CompositionLocalProvider(LocalLauncher provides launcher) { Root() }
        }
    }

    @Composable
    private fun Root() {
        val prefs = launcher.store.layout.prefs
        Box(Modifier.fillMaxSize()) {
            Background(ui, prefs)
            HomeScreen(ui)
            ui.overlays.lastOrNull()?.let { overlay -> key(overlay) { OverlayHost(overlay, ui) } }
            EveningLight(ui, prefs.evening)
            if (ui.idle) IdleScreen()
        }
        LaunchedEffect(prefs.sounds) { launcher.sounds.enable(prefs.sounds) }
        // As the Home app, Back has nowhere to go; it returns to the top instead.
        BackHandler(enabled = isHome || ui.overlays.isNotEmpty() || ui.moving != null) {
            val moving = ui.moving
            launcher.sounds.back()
            when {
                moving != null -> {
                    launcher.store.update { moving.before }
                    ui.moving = null
                }
                ui.overlays.isNotEmpty() -> ui.back()
                else -> ui.homePresses++
            }
        }
        val owner = LocalLifecycleOwner.current
        LaunchedEffect(prefs.city, launcher.store.ready, owner) {
            if (!launcher.store.ready) return@LaunchedEffect
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) { launcher.weather.follow(prefs.city) }
        }
        LaunchedEffect(prefs.autoWeather, owner) {
            if (!prefs.autoWeather) return@LaunchedEffect
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launcher.weather.relocate()?.let { here -> launcher.store.update { it.copy(prefs = it.prefs.copy(city = here)) } }
            }
        }
        val saved = launcher.store.layout.saved
        val kept = remember(saved) { saved.map { it.title } }
        LaunchedEffect(prefs.discover, kept, launcher.store.ready, owner) {
            if (!prefs.discover || !launcher.store.ready) return@LaunchedEffect
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) { launcher.titles.follow(kept) }
        }
        LaunchedEffect(prefs.discover, kept, launcher.titles.trending, launcher.plex.connected, owner) {
            if (!prefs.discover || !launcher.plex.connected || launcher.titles.trending.isEmpty()) return@LaunchedEffect
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                withContext(Dispatchers.Main) { delay(1_500) } // after everything that is drawn first
                launcher.titles.checkPlex((launcher.titles.trending + kept).distinctBy { it.key }, launcher.plex::has)
            }
        }
        // Remember where a saved title streams the first time that is known; anything later is news.
        LaunchedEffect(saved, launcher.titles.known) {
            val installed = launcher.store.apps.mapTo(HashSet()) { it.key }
            if (installed.isEmpty()) return@LaunchedEffect
            for (item in saved) {
                val detail = launcher.titles.known[item.title.key]
                if (item.apps == null && detail != null) launcher.store.update { it.sawApps(item.title, detail.streaming(installed).mapTo(HashSet()) { s -> s.app }) }
            }
        }
        LaunchedEffect(launcher.plex.connected, owner) {
            if (!launcher.plex.connected) return@LaunchedEffect
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) { launcher.plex.follow() }
        }
        LaunchedEffect(prefs.idleMinutes, owner) {
            if (prefs.idleMinutes == 0) return@LaunchedEffect
            owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                lastInput = SystemClock.uptimeMillis()
                while (true) {
                    val left = lastInput + prefs.idleMinutes * 60_000L - SystemClock.uptimeMillis()
                    if (left <= 0) ui.idle = true
                    withContext(Dispatchers.Main) { delay(if (left <= 0) 60_000 else left) }
                }
            }
        }
    }

    @SuppressLint("RestrictedApi") // lint mistakes this public override for a library-only one
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        lastInput = SystemClock.uptimeMillis()
        if (event.action == KeyEvent.ACTION_DOWN) {
            launcher.sounds.lastKey = lastInput
            ui.keyPresses++
        }
        // The press that wakes the idle clock does nothing else, release included.
        if (ui.idle && event.action == KeyEvent.ACTION_DOWN) {
            ui.idle = false
            wakeKey = event.keyCode
            return true
        }
        if (wakeKey == event.keyCode) {
            if (event.action == KeyEvent.ACTION_UP) wakeKey = KeyEvent.KEYCODE_UNKNOWN
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        isHome = intent.hasCategory(Intent.CATEGORY_HOME)
        ui.idle = false
        ui.moving = null
        ui.closeAll()
        ui.homePresses++
    }

    override fun onStart() {
        super.onStart()
        if (ui.moving == null && ui.overlays.isEmpty()) launcher.store.update { it.autoScene(launcher.now(), launcher.store.apps) }
    }

    override fun onStop() {
        super.onStop()
        ui.idle = false
        launcher.store.flush()
    }
}
