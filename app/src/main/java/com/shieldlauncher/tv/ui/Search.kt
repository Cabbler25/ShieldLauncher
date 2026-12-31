package com.shieldlauncher.tv.ui

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shieldlauncher.tv.R
import com.shieldlauncher.tv.data.Art
import com.shieldlauncher.tv.model.Title
import com.shieldlauncher.tv.model.appToOpen
import com.shieldlauncher.tv.model.isSaved
import com.shieldlauncher.tv.model.searchApps
import com.shieldlauncher.tv.model.withoutCommand
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal const val SPEAK = "speak"

/** Apps, movies and shows in one place, typed or spoken. */
@Composable
fun SearchScreen(ui: UiState, focus: FocusMemory) {
    val launcher = LocalLauncher.current
    val store = launcher.store
    val voice = launcher.voice
    val scope = rememberCoroutineScope()
    val hidden = store.layout.hidden
    val shownApps = remember(store.apps, hidden) { store.apps.filter { it.key !in hidden } }
    val query = ui.query
    val apps = remember(query, shownApps) { searchApps(shownApps, query) }
    val movies = launcher.titles.enabled && store.layout.prefs.discover

    // As it was on opening: one that is taken off the list stays until you leave, and keeps focus.
    val saved = remember { if (movies) store.layout.saved.map { it.title } else emptyList() }

    var searching by remember { mutableStateOf(false) }
    LaunchedEffect(query) {
        if (query == ui.foundFor) return@LaunchedEffect
        searching = false
        if (!movies || query.trim().length < 2) {
            ui.found = emptyList()
            ui.foundFor = query
            return@LaunchedEffect
        }
        searching = true
        delay(350) // wait until typing pauses
        ui.found = launcher.titles.search(query.trim()).orEmpty()
        ui.foundFor = query
        searching = false
    }

    var listening by remember { mutableStateOf<Job?>(null) }
    var message by remember { mutableStateOf("") }
    val level = remember { mutableFloatStateOf(0f) }
    // After speaking, the remote should already be on the best match.
    var jump by remember { mutableStateOf(false) }

    fun heard(said: String) {
        val app = appToOpen(said, shownApps)
        if (app != null) {
            ui.closeAll()
            launcher.device.open(app)
            return
        }
        ui.query = withoutCommand(said)
        jump = true
    }
    val dialog = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val said = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (result.resultCode == Activity.RESULT_OK && !said.isNullOrBlank()) heard(said)
    }
    fun openDialog() = try {
        dialog.launch(voice.request())
    } catch (_: ActivityNotFoundException) {
        message = "Voice search isn't available here."
    }
    fun listen() {
        message = ""
        listening = scope.launch {
            try {
                val said = voice.listen({ ui.query = it }) { level.floatValue = it }
                when {
                    said == null -> openDialog()
                    said.isEmpty() -> message = "I didn't catch that. Press OK to try again."
                    else -> heard(said)
                }
            } finally {
                level.floatValue = 0f
                listening = null
            }
        }
    }
    // Android's dialog brings its own microphone access.
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) listen() else openDialog() }
    fun speak() {
        val now = listening
        when {
            now != null -> now.cancel()
            voice.mayListen -> listen()
            else -> ask.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    LaunchedEffect(Unit) {
        if (ui.listen) {
            ui.listen = false
            speak()
        }
    }
    LaunchedEffect(jump, apps, ui.found, ui.foundFor) {
        if (!jump) return@LaunchedEffect
        val best = apps.firstOrNull()?.let { "result:${it.key}" }
            ?: ui.found.firstOrNull()?.takeIf { ui.foundFor == ui.query }?.let { "title:${it.key}" }
        if (best != null) focus.want(best)
        if (best != null || ui.foundFor == ui.query) jump = false
    }

    Row(
        Modifier.fillMaxSize().background(Night).padding(start = EdgeX, top = EdgeY, bottom = EdgeY),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Label(query.ifEmpty { "Search" }, Modifier.width(KEYBOARD), 28.sp, if (query.isEmpty()) Dim else Ink, FontWeight.SemiBold)
            if (voice.available) SpeakButton(listening != null, { level.floatValue }, focus) { speak() }
            Keyboard(query, focus) {
                listening?.cancel()
                ui.query = it
            }
        }
        Column(Modifier.weight(1f)) {
            val hint = when {
                message.isNotEmpty() -> message
                listening != null && query.isEmpty() -> "Say a movie, a show, or “open Netflix”."
                query.isBlank() -> "Find an app" + (if (movies) ", a movie or a show." else ".")
                apps.isEmpty() && ui.found.isEmpty() && !searching && ui.foundFor == query -> "Nothing found."
                else -> ""
            }
            // Nothing here moves when results come and go: the remote would look for it in the old place.
            Label(hint, Modifier.height(36.dp).padding(start = 18.dp, top = 6.dp), 16.sp, Dim)
            if (query.isNotBlank() && apps.isNotEmpty()) {
                Label("Apps", Modifier.padding(start = 18.dp), 15.sp, Dim, FontWeight.Medium)
                LazyRow(contentPadding = PaddingValues(18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(apps, key = { it.key }) { app ->
                        AppTile("result:${app.key}", app, ui, focus, modifier = Modifier.width(158.dp), onOpen = { launcher.device.open(app, it) })
                    }
                }
            }
            if (query.isBlank() && listening == null && saved.isNotEmpty()) {
                Label("Saved for later", Modifier.padding(start = 18.dp), 15.sp, Dim, FontWeight.Medium)
                LazyRow(contentPadding = PaddingValues(18.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    items(saved, key = { it.key }) { title -> Poster(title, focus) { ui.open(Overlay.TitleView(title)) } }
                }
            }
            if (query.isNotBlank() && ui.found.isNotEmpty()) key(apps.isEmpty()) {
                Label("Movies and shows", Modifier.padding(start = 18.dp), 15.sp, Dim, FontWeight.Medium)
                LazyRow(contentPadding = PaddingValues(18.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    items(ui.found, key = { it.key }) { title -> Poster(title, focus) { ui.open(Overlay.TitleView(title)) } }
                }
            }
            Spacer(Modifier.weight(1f))
            if (query.isNotBlank()) {
                TvSurface(
                    id = "store", focus = focus, onClick = { launcher.device.searchStore(query.trim()) },
                    fill = Raised, focusedFill = Ink, modifier = Modifier.padding(start = 18.dp, end = EdgeX, top = 6.dp).fillMaxWidth().height(42.dp),
                ) { focused ->
                    Label(
                        "Search the Play Store for “${query.trim()}”",
                        Modifier.align(Alignment.CenterStart).padding(horizontal = 14.dp), color = if (focused) Night else Ink,
                    )
                }
            }
        }
    }
}

@Composable
private fun SpeakButton(listening: Boolean, level: () -> Float, focus: FocusMemory, onClick: () -> Unit) {
    val loud = animateFloatAsState(if (listening) 0.12f + 0.88f * level() else 0f, label = "level")
    TvSurface(
        id = SPEAK, focus = focus, onClick = onClick, corner = 22.dp,
        fill = Raised, focusedFill = Ink, modifier = Modifier.width(KEYBOARD).height(44.dp),
    ) { focused ->
        val ink = if (focused) Night else Ink
        Row(
            // Grows with your voice, to show that you are heard.
            Modifier.fillMaxSize().drawBehind { drawRect(Color(0xFF6DB6F5), size = Size(size.width * loud.value, size.height), alpha = 0.55f) },
            Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
        ) {
            Image(painterResource(R.drawable.ic_mic), null, Modifier.size(20.dp), colorFilter = ColorFilter.tint(ink))
            Label(if (listening) "Listening…" else "Speak", size = 16.sp, color = ink, weight = FontWeight.Medium)
        }
    }
}

@Composable
private fun Poster(title: Title, focus: FocusMemory, onClick: () -> Unit) {
    val launcher = LocalLauncher.current
    val titles = launcher.titles
    var art by remember { mutableStateOf<Art?>(null) }
    LaunchedEffect(Unit) { art = titles.poster(title) }
    TvSurface(
        id = "title:${title.key}", focus = focus, onClick = onClick, onLongClick = { launcher.toggleSaved(title) }, description = "${title.name}, ${title.line()}",
        modifier = Modifier.size(104.dp, 156.dp), corner = 12.dp, scale = 1.08f, fill = Raised,
        glow = { art?.let { Color(it.accent) } ?: Dim },
    ) {
        val image = art?.image
        if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Label(title.name, Modifier.align(Alignment.Center).padding(8.dp), 13.sp, Dim, maxLines = 4)
        if (launcher.store.layout.isSaved(title)) Image(
            painterResource(R.drawable.ic_saved), "Saved",
            Modifier.align(Alignment.TopEnd).padding(6.dp).background(Color(0xB3000000), CircleShape).padding(5.dp).size(14.dp),
            colorFilter = ColorFilter.tint(Ink),
        )
    }
}
