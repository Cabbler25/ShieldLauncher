package com.shieldlauncher.tv.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.shieldlauncher.tv.model.Prefs
import com.shieldlauncher.tv.model.warmthAt
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.cos
import kotlin.math.sin

/** Built-in backgrounds: a fixed glow that the accent color is mixed with. */
val Wallpapers = linkedMapOf(
    "aurora" to Color(0xFF4B3FB5),
    "ocean" to Color(0xFF0F5C8C),
    "ember" to Color(0xFF8A2F1B),
    "forest" to Color(0xFF1B6B45),
    "neon" to Color(0xFF8A1FB8),
    "dawn" to Color(0xFFB8663A),
    "black" to Color.Black,
)

/**
 * Seconds of drift so far. It moves for a while after each key press, slows down
 * and stops, so an untouched screen draws nothing.
 */
@Composable
private fun drift(ui: UiState, living: Boolean): () -> Float {
    val phase = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(living) {
        if (!living) return@LaunchedEffect
        var speed = 0f
        snapshotFlow { ui.keyPresses }.collectLatest { presses ->
            if (presses == 0) return@collectLatest // startup has better things to do
            var start = -1L
            var last = 0L
            var moving = true
            while (moving) {
                withFrameNanos { now ->
                    if (start < 0) {
                        start = now
                        last = now
                    }
                    val step = (now - last) / 1e9f
                    val age = (now - start) / 1e9f
                    last = now
                    speed += ((if (age < 3.5f) 1f else 0f) - speed) * minOf(1f, step * 1.3f)
                    phase.floatValue += speed * step
                    if (age > 3.5f && speed < 0.02f) moving = false
                }
            }
            speed = 0f
        }
    }
    return { phase.floatValue }
}

@Composable
fun Background(ui: UiState, prefs: Prefs) {
    val app = LocalLauncher.current
    val target = if (prefs.accent != 0L) Color(prefs.accent.toInt()) else ui.accent
    // All of these are read only while drawing, so they never recompose anything.
    val accent = animateColorAsState(target, tween(500), label = "accent")
    val glow = animateColorAsState(Wallpapers[prefs.wallpaper] ?: Color.Black, tween(900), label = "glow")
    val look = animateFloatAsState(ui.look, spring(dampingRatio = 1f, stiffness = 60f), label = "look")
    val phase = drift(ui, prefs.living && prefs.wallpaper != "black")
    val photo by produceState<ImageBitmap?>(null, prefs.wallpaper, prefs.blurPhoto, ui.wallpaperVersion) {
        value = if (prefs.wallpaper == "photo") app.wallpapers.load(prefs.blurPhoto) else null
    }
    // Its own layer, so the tiles above are not re-recorded while this moves.
    Canvas(Modifier.fillMaxSize().graphicsLayer { }) {
        drawRect(Night)
        val t = phase()
        // The scene leans a little away from where you are looking.
        val lean = (0.5f - look.value) * size.width
        val image = photo
        if (image != null) {
            val spare = size.width * 0.02f
            drawImage(
                image,
                dstOffset = IntOffset((-spare + lean * 0.03f).toInt(), (-spare * 0.56f).toInt()),
                dstSize = IntSize((size.width + 2 * spare).toInt(), (size.height + 1.12f * spare).toInt()),
                filterQuality = FilterQuality.Low,
            )
            drawRect(Brush.verticalGradient(listOf(Color(0x59000000), Color(0xB3000000))))
        }
        if (glow.value != Color.Black && image == null) {
            light(
                glow.value.copy(alpha = 0.5f),
                Offset(
                    size.width * (0.10f + 0.07f * sin(t * 0.31f)) + lean * 0.05f,
                    size.height * (1.04f - 0.10f * sin(t * 0.23f)),
                ),
                size.width * 0.62f,
            )
        }
        if (prefs.wallpaper != "black") {
            light(
                accent.value.copy(alpha = if (image != null) 0.22f else 0.36f),
                Offset(
                    size.width * (0.80f + 0.07f * cos(t * 0.27f)) + lean * 0.09f,
                    size.height * (0.02f + 0.10f * sin(t * 0.37f)),
                ),
                size.width * 0.66f,
            )
        }
    }
}

private fun DrawScope.light(color: Color, center: Offset, radius: Float) =
    drawRect(Brush.radialGradient(listOf(color, Color.Transparent), center, radius))

/** What white turns into at night. */
private val Candle = Color(0xFFEDCDA6)

/** Warms and dims everything under it. One plain multiply, so it is nearly free. */
@Composable
fun EveningLight(ui: UiState, mode: String) {
    val now by minute()
    val warmth = animateFloatAsState(warmthAt(now, mode), tween(1200), label = "warmth")
    ui.warmth = warmth
    Canvas(Modifier.fillMaxSize()) {
        if (warmth.value > 0f) drawRect(lerp(Color.White, Candle, warmth.value), blendMode = BlendMode.Modulate)
    }
}
