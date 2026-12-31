package com.shieldlauncher.tv.ui

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Shader
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withRotation
import com.shieldlauncher.tv.model.Falling
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** The same "random" number from 0 to 1 for the same [n], so nothing has to be remembered between frames. */
internal fun noise(n: Long): Float {
    var x = (n + 1) * -0x61c8864680b583ebL
    x = (x xor (x ushr 30)) * -0x40a7b892e31b1a47L
    x = (x xor (x ushr 27)) * -0x6b2fb644ecceee15L
    return ((x xor (x ushr 31)) ushr 40) / 16_777_216f
}

private const val MANY = 90
private val seeds = Array(6) { s -> FloatArray(MANY) { noise(s * 1_000L + it) } }

/** Small white pictures, drawn once and then only tinted, turned and stretched. */
internal object Sprites {
    private const val S = 48f

    private fun shape(draw: (Canvas, Paint) -> Unit): Bitmap {
        val bitmap = createBitmap(S.toInt(), S.toInt())
        draw(Canvas(bitmap), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE })
        return bitmap
    }

    val leaf by lazy {
        shape { canvas, paint ->
            val path = Path().apply {
                moveTo(24f, 2f)
                cubicTo(44f, 12f, 40f, 34f, 24f, 42f)
                cubicTo(8f, 34f, 4f, 12f, 24f, 2f)
            }
            canvas.drawPath(path, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2.5f
            canvas.drawLine(24f, 40f, 24f, 47f, paint)
            paint.color = 0x55000000
            paint.strokeWidth = 1.5f
            canvas.drawLine(24f, 8f, 24f, 42f, paint)
            for (y in listOf(16f, 24f, 32f)) {
                canvas.drawLine(24f, y + 5, 33f, y - 1, paint)
                canvas.drawLine(24f, y + 5, 15f, y - 1, paint)
            }
        }
    }
    val petal by lazy {
        shape { canvas, paint ->
            canvas.drawPath(Path().apply {
                moveTo(24f, 45f)
                cubicTo(4f, 32f, 8f, 8f, 20f, 4f)
                quadTo(23f, 10f, 25f, 10f)
                quadTo(27f, 9f, 30f, 4f)
                cubicTo(42f, 10f, 42f, 34f, 24f, 45f)
            }, paint)
        }
    }
    val heart by lazy { shape { canvas, paint -> canvas.drawPath(heart(24f, 24f, 1f), paint) } }
    val clover by lazy {
        shape { canvas, paint ->
            repeat(4) {
                canvas.withRotation(it * 90f + 45f, 24f, 24f) { drawPath(heart(24f, 13.5f, 0.5f), paint) }
            }
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2.5f
            canvas.drawPath(Path().apply { moveTo(24f, 24f); quadTo(25f, 38f, 31f, 46f) }, paint)
        }
    }
    val slip by lazy { shape { canvas, paint -> canvas.drawRoundRect(10f, 14f, 38f, 34f, 3f, 3f, paint) } }
    val bat by lazy {
        shape { canvas, paint ->
            canvas.drawPath(Path().apply {
                moveTo(24f, 20f)
                lineTo(21f, 14f); lineTo(20f, 19f)
                cubicTo(15f, 12f, 7f, 11f, 0f, 14f)
                cubicTo(5f, 18f, 5f, 23f, 4f, 28f)
                quadTo(9f, 23f, 13f, 28f)
                quadTo(17f, 25f, 24f, 34f)
                quadTo(31f, 25f, 35f, 28f)
                quadTo(39f, 23f, 44f, 28f)
                cubicTo(43f, 23f, 43f, 18f, 48f, 14f)
                cubicTo(41f, 11f, 33f, 12f, 28f, 19f)
                lineTo(27f, 14f); close()
            }, paint)
        }
    }
    val glow by lazy {
        shape { canvas, paint ->
            paint.maskFilter = BlurMaskFilter(10f, BlurMaskFilter.Blur.NORMAL)
            canvas.drawCircle(24f, 24f, 9f, paint)
            paint.maskFilter = BlurMaskFilter(3f, BlurMaskFilter.Blur.NORMAL)
            canvas.drawCircle(24f, 24f, 4f, paint)
        }
    }
    /** Soft all the way out; clouds and fog are a few of these, stretched. */
    val puff: ImageBitmap by lazy {
        val bitmap = createBitmap(128, 64)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xB0FFFFFF.toInt()
            maskFilter = BlurMaskFilter(11f, BlurMaskFilter.Blur.NORMAL)
        }
        val canvas = Canvas(bitmap)
        for ((x, y, r) in listOf(Triple(40f, 38f, 11f), Triple(60f, 30f, 14f), Triple(82f, 35f, 12f), Triple(97f, 40f, 8f), Triple(28f, 42f, 7f))) {
            canvas.drawCircle(x, y, r, paint)
        }
        bitmap.asImageBitmap()
    }

    private fun heart(x: Float, y: Float, size: Float) = Path().apply {
        moveTo(x, y + 19 * size)
        cubicTo(x - 32 * size, y - 2 * size, x - 14 * size, y - 27 * size, x, y - 9 * size)
        cubicTo(x + 14 * size, y - 27 * size, x + 32 * size, y - 2 * size, x, y + 19 * size)
    }

    /** A drift of snow with bumps, [width] pixels long. */
    private fun drift(width: Int): ImageBitmap {
        val bitmap = createBitmap(width, 40)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, 0f, 40f, 0xFFFFFFFF.toInt(), 0xFFC4D6EC.toInt(), Shader.TileMode.CLAMP)
        val from = 14f
        val to = width - 14f
        val path = Path().apply {
            moveTo(from, 34f)
            var x = from
            while (x < to) {
                val edge = minOf(1f, (x - from) / 40f, (to - x) / 40f).coerceAtLeast(0f)
                lineTo(x, 34f - edge.pow(0.6f) * (20f + 5f * sin(x * 0.045f) + 4f * sin(x * 0.11f + 1f)))
                x += 4f
            }
            lineTo(to, 34f)
            // The lower edge hangs over a little here and there.
            while (x > from) {
                lineTo(x, 35f + 3f * sin(x * 0.07f))
                x -= 6f
            }
            close()
        }
        Canvas(bitmap).drawPath(path, paint)
        return bitmap.asImageBitmap()
    }

    val snow by lazy { drift(392) }
    val wideSnow by lazy { drift(1_500) }

    fun prepare() {
        leaf; petal; heart; clover; slip; bat; glow; puff; snow; wideSnow
    }
}

private class Style(
    val sprite: () -> Bitmap, val far: Int, val near: Int, val size: Float,
    /** Heights in dp per second; negative rises. */
    val fall: Float, val sway: Float, val spin: Float, val flutter: Float, vararg val colors: Long,
)

private val STYLES = mapOf(
    Falling.Leaves to Style({ Sprites.leaf }, 22, 5, 17f, 34f, 46f, 40f, 1.4f, 0xFFD9792B, 0xFFB8431F, 0xFFE0A93B, 0xFF8F5A2A),
    Falling.Petals to Style({ Sprites.petal }, 24, 5, 11f, 26f, 38f, 50f, 1.8f, 0xFFF7B7CE, 0xFFFFD9E6, 0xFFEE93B6),
    Falling.Hearts to Style({ Sprites.heart }, 18, 4, 15f, -26f, 20f, 10f, 0f, 0xFFFF5C8A, 0xFFE0315F, 0xFFFFA3BE),
    Falling.Clovers to Style({ Sprites.clover }, 18, 4, 17f, 28f, 28f, 45f, 0.8f, 0xFF3DBB6A, 0xFF2A9150, 0xFF8BE0A4),
    Falling.Confetti to Style({ Sprites.slip }, 34, 7, 11f, 44f, 24f, 120f, 4.5f, 0xFFF2C14E, 0xFFFFF0C2, 0xFFE8E9F0, 0xFFC9972B),
)

private val filters = HashMap<Long, PorterDuffColorFilter>()
private fun tint(color: Long) = filters.getOrPut(color) { PorterDuffColorFilter(color.toInt(), PorterDuff.Mode.SRC_IN) }

private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE }
private val matrix = Matrix()
private val spots = FloatArray(MANY * 4)

private fun DrawScope.stamp(sprite: Bitmap, x: Float, y: Float, size: Float, color: Long, alpha: Float, turn: Float = 0f, wide: Float = 1f, high: Float = 1f) {
    val scale = size.dp.toPx() / sprite.width
    matrix.setTranslate(-sprite.width / 2f, -sprite.height / 2f)
    matrix.postScale(scale * wide, scale * high)
    matrix.postRotate(turn)
    matrix.postTranslate(x, y)
    paint.colorFilter = tint(color)
    paint.alpha = (alpha.coerceIn(0f, 1f) * 255).toInt()
    drawContext.canvas.nativeCanvas.drawBitmap(sprite, matrix, paint)
}

private fun wrap(value: Double, size: Float): Float = (value - floor(value / size) * size).toFloat()

/**
 * [near] draws the few large, faint ones that pass in front of the tiles. [lean] is how far
 * the scene is shifted to the side; what is closer moves more.
 */
internal fun DrawScope.drawFalling(kind: Falling, amount: Float, seconds: Double, strength: Float, lean: Float, dark: Boolean, near: Boolean, colors: List<Long>) {
    if (strength < 0.01f) return
    when (kind) {
        Falling.Snow -> drawSnow(amount, seconds, strength, lean, near)
        Falling.Rain -> drawRain(amount, seconds, strength, lean, near)
        Falling.Motes -> if (!near) drawMotes(amount, seconds, strength, lean, dark)
        else -> {
            val style = STYLES.getValue(kind)
            val palette = if (kind == Falling.Confetti && colors.isNotEmpty()) colors else null
            val count = ((if (near) style.near else style.far) * amount).roundToInt().coerceAtMost(MANY - 40)
            val margin = 40.dp.toPx()
            val height = size.height + 2 * margin
            val width = size.width + 2 * margin
            for (n in 0 until count) {
                val i = if (near) n + 40 else n
                val depth = if (near) 1.9f else 0.55f + 0.6f * seeds[0][i]
                val y = wrap(seeds[1][i] * height + seconds * style.fall.dp.toPx() * depth, height) - margin
                val sway = sin(seconds * (0.5 + 0.6 * seeds[2][i]) + seeds[3][i] * 6.28).toFloat()
                val x = wrap((seeds[4][i] * width + sway * style.sway.dp.toPx() + lean * 0.05f * depth).toDouble(), width) - margin
                val turn = seeds[5][i] * 360f + (seconds * style.spin * (seeds[3][i] - 0.5) * 2 % 360).toFloat()
                val flutter = if (style.flutter == 0f) 1f else cos(seconds * style.flutter * (0.6 + seeds[2][i]) + i).toFloat().let { if (abs(it) < 0.15f) 0.15f else it }
                val color = palette?.let { it[i % it.size] } ?: style.colors[i % style.colors.size]
                stamp(style.sprite(), x, y, style.size * depth, color, strength * if (near) 0.4f else 0.35f + 0.4f * depth, turn, wide = flutter)
            }
        }
    }
}

private fun DrawScope.drawSnow(amount: Float, seconds: Double, strength: Float, lean: Float, near: Boolean) {
    val canvas = drawContext.canvas.nativeCanvas
    val margin = 12.dp.toPx()
    val height = size.height + 2 * margin
    val width = size.width + 2 * margin
    stroke.color = android.graphics.Color.WHITE
    // One call per layer, however many flakes there are.
    for (layer in if (near) 3..3 else 0..2) {
        val count = ((if (near) 14 else 46 - layer * 10) * amount).roundToInt().coerceAtMost(MANY)
        val speed = (18f + layer * 13f).dp.toPx()
        for (i in 0 until count) {
            val s = (i + layer * 23) % MANY
            val sway = sin(seconds * (0.4 + 0.5 * seeds[2][s]) + seeds[3][s] * 6.28) * (10 + layer * 6).dp.toPx()
            spots[2 * i] = wrap(seeds[0][s] * width + sway + lean * 0.015f * (layer + 1), width) - margin
            spots[2 * i + 1] = wrap(seeds[1][s] * height + seconds * speed * (0.8 + 0.4 * seeds[4][s]), height) - margin
        }
        stroke.strokeWidth = floatArrayOf(2f, 3f, 4.4f, 7.5f)[layer].dp.toPx()
        stroke.alpha = (255 * strength * floatArrayOf(0.45f, 0.6f, 0.75f, 0.4f)[layer]).toInt()
        canvas.drawPoints(spots, 0, 2 * count, stroke)
    }
}

private fun DrawScope.drawRain(amount: Float, seconds: Double, strength: Float, lean: Float, near: Boolean) {
    val canvas = drawContext.canvas.nativeCanvas
    val length = (if (near) 44 else 20).dp.toPx()
    val slant = length * 0.16f
    val height = size.height + 2 * length
    val width = size.width + 2 * length
    val count = ((if (near) 12 else 62) * amount).roundToInt().coerceAtMost(MANY)
    val speed = (if (near) 900 else 560).dp.toPx()
    for (i in 0 until count) {
        val y = wrap(seeds[1][i] * height + seconds * speed * (0.8 + 0.4 * seeds[4][i]), height) - length
        val x = wrap((seeds[0][i] * width + lean * 0.04f - (y + length) * 0.16f).toDouble(), width) - length
        spots[4 * i] = x
        spots[4 * i + 1] = y
        spots[4 * i + 2] = x - slant
        spots[4 * i + 3] = y + length
    }
    stroke.color = 0xFFB9D4F2.toInt()
    stroke.strokeWidth = (if (near) 1.8f else 1.2f).dp.toPx()
    stroke.alpha = (255 * strength * if (near) 0.2f else 0.38f).toInt()
    canvas.drawLines(spots, 0, 4 * count, stroke)
}

/** Fireflies at night, and by day the seeds that float in summer air. */
private fun DrawScope.drawMotes(amount: Float, seconds: Double, strength: Float, lean: Float, dark: Boolean) {
    val count = (34 * amount).roundToInt()
    for (i in 0 until count) {
        val x = size.width * (seeds[0][i] + 0.06f * sin(seconds * (0.17 + 0.2 * seeds[2][i]) + i).toFloat()) + lean * 0.04f * seeds[4][i]
        val y = size.height * (seeds[1][i] + 0.07f * sin(seconds * (0.21 + 0.2 * seeds[3][i]) + i * 2).toFloat())
        val blink = if (dark) sin(seconds * (0.7 + 0.6 * seeds[5][i]) + i * 1.7).toFloat().coerceAtLeast(0f).pow(1.5f) else 0.4f
        stamp(Sprites.glow, x, y, if (dark) 26f else 12f, if (dark) 0xFFFFE27A else 0xFFFFF6DC, strength * blink)
    }
}

/** A few at a time, on their way across. */
internal fun DrawScope.drawBats(seconds: Double, strength: Float, count: Int = 5) {
    if (strength < 0.01f) return
    for (i in 0 until count) {
        val way = if (i % 2 == 0) 1 else -1
        val at = wrap(seconds / (13 + 7 * seeds[2][i]) + seeds[0][i], 1f) * 1.3f - 0.15f
        val x = size.width * if (way > 0) at else 1 - at
        val y = size.height * (0.08f + 0.5f * seeds[1][i] + 0.05f * sin(seconds * 1.3 + i * 2).toFloat())
        val flap = 0.7f + 0.3f * sin(seconds * 11 + i * 3).toFloat()
        stamp(Sprites.bat, x, y, 26f + 16f * seeds[3][i], 0xFF9A86B8, strength * 0.75f, way * -8f, high = flap)
    }
}

/** A string of colored bulbs along the top edge. At rest they simply stay lit. */
internal fun DrawScope.drawLights(seconds: Double) {
    val canvas = drawContext.canvas.nativeCanvas
    val count = 30
    var at = 0
    var lastX = 0f
    var lastY = 0f
    fun y(x: Float): Float {
        val part = x / size.width * 5 % 1f
        return (3f + 40f * part * (1 - part)).dp.toPx()
    }
    for (i in 0..60) {
        val x = size.width * i / 60
        if (i > 0) {
            spots[at++] = lastX; spots[at++] = lastY; spots[at++] = x; spots[at++] = y(x)
        }
        lastX = x
        lastY = y(x)
    }
    stroke.color = 0xFF1F3B2C.toInt()
    stroke.strokeWidth = 1.5f.dp.toPx()
    canvas.drawLines(spots, 0, at, stroke)
    val colors = longArrayOf(0xFFFF5147, 0xFFFFC94D, 0xFF45C96B, 0xFF4DA3FF, 0xFFE86BD0)
    for (i in 0 until count) {
        val x = size.width * (i + 0.5f) / count
        val shine = 0.72f + 0.28f * sin(seconds * 1.8 + i * 2.4).toFloat()
        val color = colors[i % colors.size]
        stamp(Sprites.glow, x, y(x) + 4.dp.toPx(), 34f, color, 0.75f * shine)
        stamp(Sprites.petal, x, y(x) + 5.dp.toPx(), 9f, color, shine, turn = 180f)
    }
}

/**
 * Rockets and bursts. Each of the [channels] fires every few seconds; where and how is
 * worked out from the time alone.
 */
internal fun DrawScope.drawFireworks(seconds: Double, strength: Float, colors: List<Long>, channels: Int, reach: Float = 1f) {
    if (strength < 0.01f) return
    val canvas = drawContext.canvas.nativeCanvas
    for (channel in 0 until channels) {
        val period = 2.9 + 0.37 * channel
        val turn = floor(seconds / period + channel * 0.31)
        val age = ((seconds / period + channel * 0.31 - turn) * period).toFloat()
        val id = turn.toLong() * 97 + channel * 13
        val x = size.width * (0.08f + 0.84f * noise(id))
        val y = size.height * (0.12f + 0.36f * noise(id + 1))
        val color = colors[(noise(id + 2) * colors.size).toInt().coerceAtMost(colors.lastIndex)]
        val rise = 0.75f
        if (age < rise) {
            val up = 1 - (1 - age / rise).pow(2)
            val top = size.height + (y - size.height) * up
            stroke.color = 0xFFFFE9B8.toInt()
            stroke.alpha = (200 * strength * (1 - age / rise * 0.6f)).toInt()
            stroke.strokeWidth = 2.dp.toPx()
            canvas.drawLine(x, top, x, top + 26.dp.toPx() * (1 - up) + 3.dp.toPx(), stroke)
            continue
        }
        val since = age - rise
        val life = (period - rise).toFloat()
        if (since < 0.35f) stamp(Sprites.glow, x, y, 300f * reach, color, strength * 0.55f * (1 - since / 0.35f))
        val sparks = 44
        val size = (105 + 75 * noise(id + 3)).dp.toPx() * reach
        val fade = max(0f, 1 - (since / life).pow(2))
        fun spread(at: Float) = size * (1 - exp(-3.1f * at))
        fun drop(at: Float) = 24.dp.toPx() * at * at
        // Each spark is a short streak from where it was a moment ago.
        val then = max(0f, since - 0.13f)
        for (i in 0 until sparks) {
            val angle = (i + 0.7 * noise(id + 40 + i)) / sparks * 2 * PI
            val far = if (i % 3 == 0) 0.55f else 0.85f + 0.2f * noise(id + 100 + i)
            val dx = far * cos(angle).toFloat()
            val dy = far * sin(angle).toFloat()
            spots[4 * i] = x + dx * spread(then)
            spots[4 * i + 1] = y + dy * spread(then) + drop(then)
            spots[4 * i + 2] = x + dx * spread(since)
            spots[4 * i + 3] = y + dy * spread(since) + drop(since)
        }
        stroke.color = color.toInt()
        stroke.alpha = (170 * strength * fade).toInt()
        stroke.strokeWidth = 2.2f.dp.toPx()
        canvas.drawLines(spots, 0, 4 * sparks, stroke)
        for (i in 0 until sparks) {
            spots[2 * i] = spots[4 * i + 2]
            spots[2 * i + 1] = spots[4 * i + 3]
        }
        stroke.color = (if (since < 0.5f) 0xFFFFF7E0 else color).toInt()
        stroke.alpha = (255 * strength * fade).toInt()
        stroke.strokeWidth = 3.4f.dp.toPx()
        canvas.drawPoints(spots, 0, 2 * sparks, stroke)
    }
}

/** Something that crosses the screen now and then: a shooting star by night, birds by day, a bat in October. */
internal fun DrawScope.drawSurprise(seconds: Double, strength: Float, dark: Boolean, october: Boolean) {
    val every = 34.0
    val turn = floor(seconds / every)
    val id = 7_000_000L + turn.toLong() * 31
    if (strength < 0.01f || noise(id) > 0.6f) return
    val age = (seconds - turn * every - 4 - 22 * noise(id + 1)).toFloat()
    if (age < 0) return
    val canvas = drawContext.canvas.nativeCanvas
    if (october) {
        val at = age / 5
        if (at < 1) stamp(Sprites.bat, size.width * (1.1f - 1.2f * at), size.height * (0.2f + 0.3f * noise(id + 2) + 0.06f * sin(age * 3)), 44f, 0xFFB09CCB, strength * 0.8f, 8f, high = 0.7f + 0.3f * sin(age * 12))
    } else if (dark) {
        val at = age / 0.9f
        if (at >= 1) return
        val x = size.width * (0.25f + 0.65f * noise(id + 2) - 0.28f * at)
        val y = size.height * (0.04f + 0.2f * noise(id + 3) + 0.2f * at)
        val tail = 90.dp.toPx() * sin(at * PI.toFloat())
        stroke.color = android.graphics.Color.WHITE
        for (part in 0..3) {
            stroke.alpha = (230 * strength * sin(at * PI.toFloat()) / (part + 1)).toInt()
            stroke.strokeWidth = (2.6f - part * 0.5f).dp.toPx()
            canvas.drawLine(x, y, x + tail * (part + 1) / 4 * 0.86f, y - tail * (part + 1) / 4 * 0.42f, stroke)
        }
    } else {
        val at = age / 9
        if (at >= 1) return
        stroke.color = 0xFFDCE6F2.toInt()
        stroke.alpha = (150 * strength).toInt()
        stroke.strokeWidth = 1.6f.dp.toPx()
        for (i in 0..5) {
            val side = if (i % 2 == 0) 1 else -1
            val x = size.width * (-0.08f + 1.16f * at) - (i + 1) / 2 * 22.dp.toPx()
            val y = size.height * (0.13f + 0.1f * noise(id + 2)) + side * ((i + 1) / 2) * 11.dp.toPx()
            val wing = 7.dp.toPx()
            val flap = wing * 0.7f * sin(age * 7 + i)
            canvas.drawLine(x - wing, y - flap, x, y, stroke)
            canvas.drawLine(x, y, x + wing, y - flap, stroke)
        }
    }
}

/** A soft flash far away every now and then, never a series of them. */
internal fun DrawScope.drawLightning(seconds: Double, strength: Float) {
    val every = 11.0
    val turn = floor(seconds / every)
    val id = 9_000_000L + turn.toLong() * 17
    val age = (seconds - turn * every - 1.5 - 7 * noise(id)).toFloat()
    if (age !in 0f..0.9f || strength < 0.01f) return
    val canvas = drawContext.canvas.nativeCanvas
    val light = strength * exp(-4.5f * age) * minOf(1f, age / 0.06f)
    drawRect(androidx.compose.ui.graphics.Color(0xFFBFD0FF), alpha = 0.26f * light)
    var x = size.width * (0.06f + 0.88f * noise(id + 1))
    var y = 0f
    stroke.color = 0xFFE6ECFF.toInt()
    stroke.strokeWidth = 2.4f.dp.toPx()
    stroke.alpha = (230 * light).toInt()
    for (i in 0..8) {
        val toX = x + (noise(id + 10 + i) - 0.5f) * 70.dp.toPx()
        val toY = y + size.height * (0.05f + 0.05f * noise(id + 30 + i))
        canvas.drawLine(x, y, toX, toY, stroke)
        x = toX
        y = toY
    }
}

/** Drifts slowly; at rest it just hangs there. */
internal fun DrawScope.drawClouds(amount: Float, drift: Float, lean: Float, top: Float, bottom: Float, alpha: Float) {
    if (amount <= 0f) return
    val puffs = 4
    for (i in 0 until puffs) {
        val wide = size.width * (0.55f + 0.3f * seeds[1][i])
        val span = size.width + wide
        val x = wrap((seeds[0][i] + i.toDouble() / puffs) * span + drift * (5 + 5 * seeds[2][i]).dp.toPx(), span) - wide + lean * 0.03f
        val y = size.height * (top + (bottom - top) * seeds[3][i])
        translate(x, y) {
            drawImage(Sprites.puff, dstSize = IntSize(wide.toInt(), (wide * 0.42f).toInt()), alpha = alpha * amount)
        }
    }
}

/** Snow on the top edge of a tile, [amount] from 0 to 1. Focus breaks it in two, and it [fall]s off. */
internal fun DrawScope.drawSnowCap(amount: Float, fall: Float) {
    if (amount <= 0f || fall >= 0.98f) return
    val sprite = if (size.width > size.height * 3) Sprites.wideSnow else Sprites.snow
    val side = 5.dp.toPx()
    val height = 15.dp.toPx() * (0.25f + 0.75f * amount)
    val top = 4.dp.toPx() - height * 0.85f
    val half = IntSize(sprite.width / 2, sprite.height)
    val shown = IntSize(((size.width - 2 * side) / 2).roundToInt(), height.roundToInt())
    for (i in 0..1) {
        val away = fall * (if (i == 0) -14 else 14).dp.toPx()
        translate(side + shown.width * i + away, top + size.height * 0.75f * fall * fall) {
            drawImage(sprite, srcOffset = IntOffset(half.width * i, 0), srcSize = half, dstSize = shown, alpha = minOf(1f, amount * 2) * (1 - fall))
        }
    }
}
