package com.shieldlauncher.tv.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.shieldlauncher.tv.R
import com.shieldlauncher.tv.model.Slide
import com.shieldlauncher.tv.model.isSaved
import com.shieldlauncher.tv.model.shorten
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs

const val SLIDES = "slides"
private val Card = Color(0xFF0B0E14)
private const val SHOW_FOR = 8_000L

/** After this many slides without a key press it stops, so an untouched screen comes to rest. */
private const val UNTOUCHED = 15

/**
 * This week's movies and shows, one at a time. It moves on by itself unless it has focus;
 * then Left and Right turn the slides, OK opens one and holding OK saves it.
 */
@Composable
fun Slideshow(slides: List<Slide>, ui: UiState, focus: FocusMemory) {
    val launcher = LocalLauncher.current
    val count = slides.size
    // Badges and saved titles arrive later; what is showing stays.
    remember(slides) { slides.indexOfFirst { it.title.key == ui.slideKey }.also { if (it >= 0) ui.slide = it } }
    val at = if (count == 0) 0 else ui.slide % count
    val slide = slides.getOrNull(at)
    val title = slide?.title
    SideEffect { if (title != null) ui.slideKey = title.key }
    var focused by remember { mutableStateOf(false) }
    var color by remember { mutableStateOf(ui.accent) }
    val tint = animateColorAsState(lerp(Card, color, 0.24f), tween(800), label = "slide")
    val still = rememberStill(title?.backdrop, 100, 800) { ui.motion.millis }
    val alive = launcher.store.layout.prefs.effects != "off"
    val enter = remember { Animatable(1f) }
    val from = remember { arrayOf(title?.key) }
    val mark = animateFloatAsState(at.toFloat(), tween(450), label = "mark")

    fun turn(by: Int) {
        if (count > 1) ui.slide = (at + by + count) % count
    }

    LaunchedEffect(title?.key) {
        if (title == null) return@LaunchedEffect
        if (focused) ui.describe(title.name, title.line())
        launcher.titles.poster(title)?.let { color = Color(it.accent) }
    }
    LaunchedEffect(focused, color) { if (focused) ui.accent = color }
    LaunchedEffect(title?.key) {
        if (from[0] == title?.key) return@LaunchedEffect
        from[0] = title?.key
        enter.snapTo(0f)
        enter.animateTo(1f, tween(550))
    }
    LaunchedEffect(at, count) {
        delay(1_200)
        slides.getOrNull((at + 1) % maxOf(1, count))?.title?.backdrop?.let { launcher.titles.backdrop(it) }
    }
    val owner = LocalLifecycleOwner.current
    val paused = focused || ui.idle || ui.overlays.isNotEmpty() || ui.moving != null || count < 2
    LaunchedEffect(paused, count, ui.keyPresses, owner) {
        if (paused) return@LaunchedEffect
        owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            repeat(UNTOUCHED) {
                withContext(Dispatchers.Main) { delay(SHOW_FOR) }
                ui.slide = (ui.slide + 1) % count
            }
        }
    }

    TvSurface(
        id = SLIDES, focus = focus,
        onClick = { if (title != null) ui.open(Overlay.TitleView(title)) },
        onLongClick = { if (title != null) launcher.toggleSaved(title) },
        description = title?.name ?: "Trending this week",
        modifier = Modifier.fillMaxWidth().height(232.dp).onFocusChanged { focused = it.hasFocus },
        corner = 24.dp, scale = 1.015f, fill = Card,
        rim = { color },
        snow = { ui.motion.snow },
        onFocus = {
            ui.look = 0.5f
            if (title != null) ui.describe(title.name, title.line())
        },
        onKey = { event ->
            val press = event.type == KeyEventType.KeyDown
            when (event.key) {
                Key.DirectionLeft, Key.DirectionRight -> {
                    // A held button turns a few slides a second, not twenty.
                    if (press && event.nativeKeyEvent.repeatCount % 6 == 0) turn(if (event.key == Key.DirectionLeft) -1 else 1)
                    true
                }
                // The card is as wide as the row below; go back to where you were in it.
                Key.DirectionDown -> press && focus.favorite?.let(focus::request) == true
                else -> false
            }
        },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val base = tint.value
            drawRect(base)
            // The picture moves against the text as you go from side to side, which gives it depth.
            if (alive) drawPictures(still, left = size.width * 0.28f, zoom = 0.07f, now = ui.motion.millis, shift = (0.5f - ui.lean.value) * size.width * 0.036f)
            else drawPictures(still, left = size.width * 0.28f, zoom = 0.07f)
            drawRect(Brush.horizontalGradient(0f to base, 0.12f to base.copy(alpha = 0.86f), 1f to base.copy(alpha = 0f), startX = size.width * 0.28f, endX = size.width * 0.74f))
            drawRect(Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color(0x99000000)))
        }
        Column(
            Modifier.align(Alignment.CenterStart).padding(start = 34.dp).width(450.dp).graphicsLayer {
                alpha = enter.value
                translationX = (1f - enter.value) * 28.dp.toPx() - if (alive) (0.5f - ui.lean.value) * 14.dp.toPx() else 0f
            },
        ) {
            Row(Modifier.height(24.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                if (title != null && launcher.store.layout.isSaved(title)) {
                    Image(painterResource(R.drawable.ic_saved), "Saved", Modifier.size(16.dp), colorFilter = ColorFilter.tint(Ink))
                }
                Label(slide?.label ?: "Trending this week", size = 14.sp, color = Soft, weight = FontWeight.Medium)
                if (slide?.badge != null) Label(
                    slide.badge,
                    Modifier.background(if (slide.inPlex) Color(0xFFE5A00D) else Ink, CircleShape).padding(horizontal = 10.dp, vertical = 3.dp), 12.sp, Night, FontWeight.SemiBold,
                )
            }
            // Long names get a second line instead of losing their end.
            val name = title?.name.orEmpty()
            Label(name, Modifier.padding(top = 4.dp), if (name.length > 24) 26.sp else 34.sp, weight = FontWeight.Bold, maxLines = 2)
            Label(title?.line().orEmpty(), Modifier.padding(top = 4.dp), 14.sp, Soft)
            Label(remember(title) { shorten(title?.overview.orEmpty(), 165) }, Modifier.padding(top = 10.dp).width(420.dp), 14.sp, maxLines = 3)
        }
        Canvas(Modifier.align(Alignment.BottomEnd).padding(end = 28.dp, bottom = 20.dp).size((count * 12 + 12).dp, 6.dp)) {
            val dot = size.height
            var x = 0f
            repeat(count) { i ->
                val near = (1f - abs(i - mark.value)).coerceIn(0f, 1f)
                val width = dot * (1f + 3f * near)
                drawRoundRect(Ink, Offset(x, 0f), Size(width, dot), CornerRadius(dot / 2), alpha = 0.4f + 0.6f * near)
                x += width + dot
            }
        }
    }
}
