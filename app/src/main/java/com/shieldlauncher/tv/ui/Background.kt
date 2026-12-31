package com.shieldlauncher.tv.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.shieldlauncher.tv.model.Falling
import com.shieldlauncher.tv.model.Prefs
import com.shieldlauncher.tv.model.guessLatitude
import com.shieldlauncher.tv.model.heavensAt
import com.shieldlauncher.tv.model.previews
import com.shieldlauncher.tv.model.sceneryOf
import com.shieldlauncher.tv.model.skyOf
import com.shieldlauncher.tv.model.warmthAt
import java.time.Instant
import java.time.ZoneId
import java.util.TimeZone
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

/** The time of day in colors, muted so that text stays readable: height of the sun, top, bottom. */
private val SkyTones = listOf(
    Triple(-14f, Color(0xFF05070F), Color(0xFF0B1228)),
    Triple(-5f, Color(0xFF10163A), Color(0xFF47284A)),
    Triple(2f, Color(0xFF1A2A58), Color(0xFF6E3B2C)),
    Triple(12f, Color(0xFF153A66), Color(0xFF4A4F63)),
    Triple(30f, Color(0xFF104068), Color(0xFF205478)),
)
private val Overcast = Color(0xFF232A34)

private fun skyAt(sun: Float, clouds: Float, share: Float): Pair<Color, Color> {
    val after = SkyTones.indexOfFirst { it.first >= sun }
    val (top, bottom) = when (after) {
        0 -> SkyTones.first().let { it.second to it.third }
        -1 -> SkyTones.last().let { it.second to it.third }
        else -> {
            val a = SkyTones[after - 1]
            val b = SkyTones[after]
            val part = (sun - a.first) / (b.first - a.first)
            lerp(a.second, b.second, part) to lerp(a.third, b.third, part)
        }
    }
    // Clouds take the color out, but don't light up the night.
    val gray = lerp(Night, Overcast, ((sun + 10) / 25).coerceIn(0f, 1f))
    return lerp(Night, lerp(top, gray, clouds * 0.75f), share) to lerp(Night, lerp(bottom, gray, clouds * 0.75f), share)
}

/** Works out once a minute what should be going on behind the tiles. */
@Composable
private fun WatchTheWorld(ui: UiState, prefs: Prefs) {
    val launcher = LocalLauncher.current
    val now by minute()
    val weather = launcher.weather.current
    val country = LocalConfiguration.current.locales[0].country
    val at = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
    val shown = ui.preview?.let { previews(at.year, country).getOrNull(it) }
    val real = heavensAt(now, prefs.city)
    val heavens = when (shown?.dark) {
        true -> real.copy(sun = -20f)
        else -> if (shown?.date != null) real.copy(sun = 30f) else real
    }
    val scenery = sceneryOf(
        shown?.date ?: at, shown?.sky ?: weather?.let { skyOf(it.code) }, heavens.sun < -4,
        guessLatitude(TimeZone.getDefault()) < 0, country, if (shown == null) prefs.days else emptyList(), prefs.seasons || shown != null,
    )
    SideEffect {
        ui.scenery = scenery
        ui.heavens = heavens
        ui.october = (shown?.date ?: at).monthValue == 10 && prefs.seasons
    }
}

@Composable
fun Background(ui: UiState, prefs: Prefs) {
    val app = LocalLauncher.current
    val scenery = ui.scenery
    val heavens = ui.heavens
    val effects = prefs.effects != "off"
    WatchTheWorld(ui, prefs)
    RunMotion(ui, effects, Falling.Snow in scenery.falling)
    val plain = prefs.wallpaper == "black"
    val target = if (prefs.accent != 0L) Color(prefs.accent.toInt()) else ui.accent
    // All of these are read only while drawing, so they never recompose anything.
    val accent = animateColorAsState(scenery.colors.getOrNull(1)?.let { lerp(target, Color(it), 0.5f) } ?: target, tween(500), label = "accent")
    val own = Wallpapers[prefs.wallpaper] ?: Color.Black
    val glow = animateColorAsState(if (own == Color.Black) own else scenery.colors.firstOrNull()?.let { lerp(own, Color(it), 0.75f) } ?: own, tween(900), label = "glow")
    val look = animateFloatAsState(ui.look, spring(dampingRatio = 1f, stiffness = 60f), label = "look")
    ui.lean = look
    val motion = ui.motion
    val dark = heavens.sun < -4
    val photo by produceState<ImageBitmap?>(null, prefs.wallpaper, prefs.blurPhoto, ui.wallpaperVersion) {
        value = if (prefs.wallpaper == "photo") app.wallpapers.load(prefs.blurPhoto) else null
    }
    // The furthest layer only slides, so it is recorded once and not drawn again in every frame.
    Canvas(
        Modifier.fillMaxSize().graphicsLayer {
            translationX = (0.5f - look.value) * size.width * 0.03f
            scaleX = 1.035f
            scaleY = 1.035f
        },
    ) {
        val image = photo
        when {
            image != null -> {
                drawImage(image, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Low)
                drawRect(Brush.verticalGradient(listOf(Color(0x59000000), Color(0xB3000000))))
            }
            plain || !effects -> drawRect(Night)
            else -> {
                val (top, bottom) = skyAt(heavens.sun, scenery.clouds, if (prefs.effects == "full") 1f else 0.5f)
                drawRect(Brush.verticalGradient(0f to top, 1f to bottom))
                val clear = ((-heavens.sun - 3) / 8).coerceIn(0f, 1f) * (1 - scenery.clouds)
                if (clear > 0.02f) drawNight(clear, heavens.moon)
            }
        }
    }
    // Its own layer, so the tiles above are not re-recorded while this moves.
    Canvas(Modifier.fillMaxSize().graphicsLayer { }) {
        val t = motion.drift
        // The scene leans a little away from where you are looking.
        val lean = (0.5f - look.value) * size.width
        val image = photo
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
        if (!plain) {
            light(
                accent.value.copy(alpha = if (image != null) 0.22f else 0.36f),
                Offset(
                    size.width * (0.80f + 0.07f * cos(t * 0.27f)) + lean * 0.09f,
                    size.height * (0.02f + 0.10f * sin(t * 0.37f)),
                ),
                size.width * 0.66f,
            )
        }
        if (!effects) return@Canvas
        val seconds = motion.millis / 1000.0
        val strength = motion.strength
        val amount = if (prefs.effects == "full") 1f else 0.45f
        drawClouds(scenery.clouds, t, lean, -0.12f, 0.3f, if (dark) 0.10f else 0.17f)
        if (scenery.fog) drawClouds(1f, t * 1.6f + 40, lean, 0.35f, 0.8f, 0.26f)
        if (scenery.lightning) drawLightning(seconds, strength * amount)
        if (scenery.fireworks) drawFireworks(seconds, strength, scenery.colors + 0xFFFFFFFF, if (amount < 1) 1 else 3)
        for ((kind, much) in scenery.falling) drawFalling(kind, much * amount, seconds, strength, lean, dark, near = false, scenery.colors)
        if (scenery.lights) drawLights(seconds)
    }
}

/** The few things that pass in front of the tiles. */
@Composable
fun Foreground(ui: UiState, prefs: Prefs) {
    if (prefs.effects == "off") return
    val scenery = ui.scenery
    val dark = ui.heavens.sun < -4
    val motion = ui.motion
    val full = prefs.effects == "full"
    Canvas(Modifier.fillMaxSize().graphicsLayer { }) {
        val strength = motion.strength
        if (strength < 0.01f) return@Canvas
        val seconds = motion.millis / 1000.0
        val lean = (0.5f - ui.lean.value) * size.width
        if (full) for ((kind, much) in scenery.falling) drawFalling(kind, much, seconds, strength, lean, dark, near = true, scenery.colors)
        if (scenery.bats) drawBats(seconds, strength, if (full) 5 else 2)
        drawSurprise(seconds, strength, dark, ui.october)
    }
}

private fun DrawScope.light(color: Color, center: Offset, radius: Float) =
    drawRect(Brush.radialGradient(listOf(color, Color.Transparent), center, radius))

/** Stars, and the moon in the gap between the clock and the buttons, lit as it is tonight. */
private fun DrawScope.drawNight(clear: Float, phase: Float) {
    val dp = 1.dp.toPx()
    for (i in 0 until 130L) {
        val y = noise(500 + i)
        drawCircle(
            Color.White, radius = dp * (0.5f + 0.8f * noise(900 + i) * noise(1300 + i)),
            center = Offset(size.width * noise(100 + i), size.height * y), alpha = clear * (0.25f + 0.6f * noise(1700 + i)) * (1 - 0.5f * y),
        )
    }
    val center = Offset(size.width * 0.488f, size.height * 0.088f)
    val r = 13 * dp
    light(Color(0xFFDCE4FF).copy(alpha = 0.22f * clear), center, r * 4)
    drawCircle(Color(0xFF2A3350), r, center, alpha = 0.8f * clear)
    // The lit half, closed by an ellipse that is as wide as the phase says.
    val waxing = phase < 0.5f
    val bulge = cos(phase * 2 * Math.PI).toFloat()
    val lit = Path().apply {
        arcTo(Rect(center, r), if (waxing) -90f else 90f, 180f, true)
        val wide = kotlin.math.abs(bulge) * r
        arcTo(Rect(center.x - wide, center.y - r, center.x + wide, center.y + r), if (waxing) 90f else -90f, if ((bulge > 0)) -180f else 180f, false)
        close()
    }
    drawPath(lit, Color(0xFFF3F1E4), alpha = clear)
    clipPath(lit) {
        for ((x, y, size) in listOf(Triple(-0.3f, -0.25f, 0.24f), Triple(0.28f, 0.1f, 0.3f), Triple(-0.1f, 0.45f, 0.18f))) {
            drawCircle(Color(0xFFD9D6C6), r * size, center + Offset(r * x, r * y), alpha = 0.7f * clear)
        }
    }
}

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
