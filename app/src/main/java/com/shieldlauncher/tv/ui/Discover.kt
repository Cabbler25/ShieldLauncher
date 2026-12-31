package com.shieldlauncher.tv.ui

import android.text.format.DateFormat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shieldlauncher.tv.data.PLEX
import com.shieldlauncher.tv.data.PLEZY
import com.shieldlauncher.tv.data.PlexItem
import com.shieldlauncher.tv.data.YOUTUBE
import com.shieldlauncher.tv.model.Detail
import com.shieldlauncher.tv.model.LENGTHS
import com.shieldlauncher.tv.model.MOODS
import com.shieldlauncher.tv.model.Title
import com.shieldlauncher.tv.model.day
import com.shieldlauncher.tv.model.isSaved
import com.shieldlauncher.tv.model.sawApps
import com.shieldlauncher.tv.model.shorten
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Date
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.exp

/** Artwork behind the screen: [current] fades in over [previous]. */
class Still {
    var previous by mutableStateOf<ImageBitmap?>(null)
    var current by mutableStateOf<ImageBitmap?>(null)
    val shown = Animatable(0f)
    /** When [current] and [previous] appeared, by the clock given to [rememberStill]. */
    var since = 0L
    var before = 0L
}

@Composable
fun rememberStill(path: String?, wait: Long, fade: Int = 450, clock: () -> Long = { 0 }): Still {
    val titles = LocalLauncher.current.titles
    val still = remember { Still() }
    LaunchedEffect(path) {
        if (path != null) delay(wait) // turning quickly should not load every picture
        val next = path?.let { titles.backdrop(it) }
        if (next == null && still.current == null) return@LaunchedEffect
        still.previous = still.current
        still.before = still.since
        still.since = clock()
        still.current = next
        still.shown.snapTo(0f)
        still.shown.animateTo(1f, tween(fade))
        still.previous = null
    }
    return still
}

/** Read only while drawing. Fades to the background color where text goes. */
private fun DrawScope.drawStill(still: Still) {
    val strength = when {
        still.current == null && still.previous == null -> return
        still.current == null -> 1f - still.shown.value
        still.previous == null -> still.shown.value
        else -> 1f
    }
    drawPictures(still)
    drawRect(Brush.horizontalGradient(0f to Night.copy(alpha = 0.95f), 0.4f to Night.copy(alpha = 0.82f), 0.62f to Night.copy(alpha = 0.45f), 1f to Night.copy(alpha = 0.08f)), alpha = strength)
    drawRect(Brush.verticalGradient(0.3f to Color.Transparent, 1f to Night.copy(alpha = 0.85f)), alpha = strength)
}

/**
 * Fills everything right of [left]. A new picture settles from [zoom] larger. With a time [now]
 * it also creeps closer for as long as it shows, and is moved aside by [shift].
 */
internal fun DrawScope.drawPictures(still: Still, left: Float = 0f, zoom: Float = 0f, now: Long? = null, shift: Float = 0f) {
    fun closer(since: Long) = if (now == null) 1f else 1.06f + 0.12f * (1 - exp((since - now) / 16_000f))
    val amount = still.shown.value
    val current = still.current
    still.previous?.let { picture(it, if (current == null) 1f - amount else 1f, left, closer(still.before), shift) }
    if (current != null) picture(current, amount, left, closer(still.since) + zoom * (1f - amount), shift)
}

private fun DrawScope.picture(image: ImageBitmap, alpha: Float, left: Float, zoom: Float, shift: Float) {
    if (alpha <= 0f) return
    val width = size.width - left
    val times = maxOf(width / image.width, size.height / image.height) * zoom
    clipRect(left = left) {
        // Drawn at its exact place and size. Rounded to whole pixels, a slow zoom trembles.
        withTransform({
            translate(
                left + (width - image.width * times) / 2 + shift,
                // Faces tend to be in the upper half, so that is what stays when the height doesn't fit.
                (size.height - image.height * times) * 0.3f,
            )
            scale(times, times, Offset.Zero)
        }) {
            drawImage(image, dstSize = IntSize(image.width, image.height), alpha = alpha, filterQuality = FilterQuality.Low)
        }
    }
}

private class Choice(val label: String, val id: String = label, val act: () -> Unit)

private class Looked(val detail: Detail?, val plex: PlexItem?)

/** Everything about one title. [again] adds a button that swaps it for another. */
@Composable
fun TitleScreen(title: Title, ui: UiState, focus: FocusMemory, again: (() -> Unit)? = null) {
    val launcher = LocalLauncher.current
    val still = rememberStill(title.backdrop, 0)
    var looked by remember(title) { mutableStateOf<Looked?>(null) }
    // Someone going through suggestions wants to press the same button again.
    var skipping by remember { mutableStateOf(false) }
    LaunchedEffect(title) {
        coroutineScope {
            val plex = async { launcher.plex.find(title) }
            val detail = launcher.titles.detail(title)
            looked = Looked(detail, plex.await())
            if (detail != null) {
                val apps = detail.streaming(launcher.store.apps.mapTo(HashSet()) { it.key }).mapTo(HashSet()) { it.app }
                launcher.store.update { it.sawApps(title, apps) }
            }
        }
    }
    Box(Modifier.fillMaxSize().background(Night)) {
        Canvas(Modifier.fillMaxSize()) { drawStill(still) }
        Column(Modifier.align(Alignment.CenterStart).padding(horizontal = EdgeX)) {
            Label(title.name, Modifier.width(560.dp), size = 40.sp, weight = FontWeight.SemiBold, maxLines = 2)
            val detail = looked?.detail
            Label(title.line(detail?.length.orEmpty(), whenText(title, detail)), Modifier.padding(top = 6.dp), 16.sp, Soft)
            Label(remember(title) { shorten(title.overview, 290) }, Modifier.padding(top = 14.dp).width(500.dp), 16.sp, maxLines = 6)
            Spacer(Modifier.height(22.dp))
            val state = looked
            val installed = remember(launcher.store.apps) { launcher.store.apps.mapTo(HashSet()) { it.key } }
            val choices = buildList {
                if (state != null) {
                    val plex = state.plex
                    if (plex != null) add(Choice(if (PLEZY in installed) "Play in Plezy" else "Open in Plex") { launcher.device.plex(plex) })
                    // With your own copy there is less need for the rest.
                    state.detail?.services(installed - (if (plex != null) PLEX else ""))?.take(if (plex != null) 1 else 2)?.forEach { service ->
                        add(Choice("Open ${service.name}") { launcher.store.home.byKey[service.app]?.let { launcher.device.open(it) } })
                    }
                    val trailer = state.detail?.trailer
                    if (YOUTUBE in installed) {
                        if (trailer != null) add(Choice("Trailer") { launcher.device.trailer(trailer) })
                        add(Choice("Search YouTube") { launcher.device.searchYouTube("${title.name} ${title.year}".trim()) })
                    }
                }
                if (state != null) {
                    add(Choice(if (launcher.store.layout.isSaved(title)) "Saved" else "Save for later", "save") { launcher.toggleSaved(title) })
                }
                if (again == null && state != null && !launcher.plex.connected && (PLEZY in installed || PLEX in installed)) {
                    add(Choice("Connect Plex") { ui.open(Overlay.PlexLink) })
                }
                if (again != null) add(Choice(NEXT) { skipping = true; again() })
            }
            // Something here must hold focus at all times, or the home screen underneath takes it.
            // So the placeholder leaves only after focus has moved on from it.
            var handedOver by remember(title) { mutableStateOf(false) }
            FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Arrangement.spacedBy(10.dp)) {
                choices.forEach { key(it.id) { Pill(it.label, focus, selected = it.id == "save" && it.label == "Saved", id = it.id, onClick = it.act) } }
                if (again == null && !handedOver) key(CHECKING) { Pill(CHECKING, focus) {} }
            }
            LaunchedEffect(title, state != null) {
                focus.last = when {
                    state != null && !skipping -> choices.first().id
                    again != null -> NEXT
                    else -> CHECKING
                }
                focus.restore()
                if (state != null) handedOver = true
            }
        }
    }
}

/** When a movie started now would end, or when a show goes on. */
@Composable
private fun whenText(title: Title, detail: Detail?): String {
    val context = LocalContext.current
    val now by minute()
    val next = detail?.next?.day()
    return when {
        !title.show && (detail?.minutes ?: 0) > 0 -> "ends at " + DateFormat.getTimeFormat(context).format(Date(now + detail!!.minutes * 60_000L))
        title.show && next == LocalDate.now() -> "new episode today"
        title.show && next != null -> "next episode " + next.format(DateTimeFormatter.ofPattern("MMM d"))
        else -> ""
    }
}

private const val NEXT = "Something else"
private const val CHECKING = "Checking where to watch…"

@Composable
private fun Pill(label: String, focus: FocusMemory, selected: Boolean = false, id: String = label, onClick: () -> Unit) = TvSurface(
    id = id, focus = focus, onClick = onClick, corner = 20.dp, scale = 1.04f,
    fill = if (selected) Color(0xFF4A5A73) else Color(0x33FFFFFF), focusedFill = Ink, modifier = Modifier.height(40.dp),
) { focused ->
    Row(Modifier.align(Alignment.Center).padding(horizontal = 18.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        // A mark as well as a color, so the choice still shows while focused.
        if (selected) Box(Modifier.size(7.dp).background(if (focused) Night else Ink, CircleShape))
        Label(label, size = 15.sp, color = if (focused) Night else Ink, weight = FontWeight.Medium)
    }
}

@Composable
fun PickScreen(ui: UiState, focus: FocusMemory) {
    val launcher = LocalLauncher.current
    val scope = rememberCoroutineScope()
    val saved = launcher.store.layout.saved
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    fun pick() {
        if (busy) return
        busy = true
        message = "Looking…"
        scope.launch {
            val installed = launcher.store.apps.mapTo(HashSet()) { it.key }
            val found = launcher.titles.pick(MOODS[ui.mood], LENGTHS[ui.length], installed, if (ui.together) MOODS[ui.otherMood] else null)
            busy = false
            message = when {
                found == null -> "Could not reach TMDB. Check the internet connection."
                found.isEmpty() -> if (ui.together) "Nothing fits you both. Try another mood or length." else "Nothing fits that. Try another mood or length."
                else -> ""
            }
            if (!found.isNullOrEmpty()) {
                ui.picks = found
                ui.open(Overlay.Found)
            }
        }
    }
    Box(Modifier.fillMaxSize().background(Night)) {
        Column(Modifier.align(Alignment.CenterStart).padding(horizontal = EdgeX), Arrangement.spacedBy(14.dp)) {
            Row(Modifier.padding(bottom = 8.dp), Arrangement.spacedBy(10.dp)) {
                Pill("Just me", focus, !ui.together) { ui.together = false }
                Pill("Two of us", focus, ui.together) { ui.together = true }
                if (saved.isNotEmpty()) Pill("Pick from my saved", focus) {
                    ui.picks = saved.map { it.title }.shuffled()
                    ui.open(Overlay.Found)
                }
            }
            Label(if (ui.together) "What is the first of you in the mood for?" else "What are you in the mood for?", size = 26.sp, weight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MOODS.forEachIndexed { i, mood -> Pill(mood.name, focus, ui.mood == i) { ui.mood = i } }
            }
            // Made anew when a row is added, or the remote would look for these in their old places.
            key(ui.together) {
                if (ui.together) {
                    Label("And the other?", Modifier.padding(top = 12.dp), 26.sp, weight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MOODS.forEachIndexed { i, mood -> Pill(mood.name, focus, ui.otherMood == i, "other:${mood.name}") { ui.otherMood = i } }
                    }
                }
                Label("How much time do you have?", Modifier.padding(top = 12.dp), 26.sp, weight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LENGTHS.forEachIndexed { i, length -> Pill(length.name, focus, ui.length == i) { ui.length = i } }
                }
                Row(Modifier.padding(top = 14.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                    Pill("Pick something", focus) { pick() }
                    Label(message, color = Dim)
                }
            }
        }
    }
    LaunchedEffect(Unit) { focus.restore(MOODS[ui.mood].name) }
}

@Composable
fun FoundScreen(ui: UiState, focus: FocusMemory) {
    var at by remember { mutableStateOf(0) }
    val picks = ui.picks
    if (picks.isEmpty()) return
    TitleScreen(picks[at % picks.size], ui, focus) { at++ }
}

/** Signs in to Plex with a code that is entered on a phone or computer. */
@Composable
fun BoxScope.PlexLink(ui: UiState, focus: FocusMemory) {
    val plex = LocalLauncher.current.plex
    var code by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(attempt) {
        failed = false
        code = null
        if (plex.link { code = it }) ui.back() else failed = true
    }
    Column(
        Modifier.align(Alignment.Center).width(520.dp).background(Panel, RoundedCornerShape(24.dp)).padding(36.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally,
    ) {
        Label("Connect your Plex", size = 26.sp, weight = FontWeight.SemiBold)
        Label(if (failed) "That didn't work, or the code ran out." else "On your phone or computer, open plex.tv/link and enter:", color = Dim)
        Label(if (failed) "" else code ?: "…", Modifier.padding(vertical = 10.dp), 60.sp, weight = FontWeight.Bold)
        Label("Used only to see which movies and shows you have.", size = 13.sp, color = Dim)
        Pill(if (failed) "New code" else "Cancel", focus) { if (failed) attempt++ else ui.back() }
    }
    LaunchedEffect(failed) { focus.restore("Cancel", "New code") }
}
