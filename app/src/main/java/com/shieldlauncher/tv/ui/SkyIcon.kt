package com.shieldlauncher.tv.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import com.shieldlauncher.tv.model.Sky
import kotlin.math.cos
import kotlin.math.sin

private val Sun = Color(0xFFFFC94D)
private val Moon = Color(0xFFDDE5F6)
private val Cloud = Color(0xFFC3CCD9)
private val Water = Color(0xFF6DB6F5)

/** The weather as a small colored drawing, on a grid of 24 by 24. */
@Composable
fun SkyIcon(sky: Sky, day: Boolean, modifier: Modifier = Modifier) = Canvas(modifier) {
    withTransform({ scale(size.width / 24f, size.height / 24f, Offset.Zero) }) {
        when (sky) {
            Sky.Clear -> if (day) sun(12f, 12f, 4.6f) else moon(12f, 12f, 8f)
            Sky.Partly -> {
                if (day) sun(9f, 8.5f, 3.6f) else moon(9f, 8f, 5.6f)
                cloud(3f, 4f, 0.86f)
            }
            Sky.Cloudy -> cloud(0f, 0f, 1f)
            Sky.Fog -> {
                cloud(0f, -3.5f, 1f)
                line(5f, 18.5f, 19f, 18.5f, Cloud)
                line(7.5f, 22f, 16.5f, 22f, Cloud)
            }
            Sky.Drizzle -> {
                cloud(0f, -3f, 1f)
                line(9f, 18.5f, 8.4f, 20.5f, Water)
                line(15f, 18.5f, 14.4f, 20.5f, Water)
            }
            Sky.Rain -> {
                cloud(0f, -3.5f, 1f)
                for (x in listOf(8f, 12.5f, 17f)) line(x, 18f, x - 1.4f, 22f, Water)
            }
            Sky.Snow -> {
                cloud(0f, -3.5f, 1f)
                for ((x, y) in listOf(7.5f to 18.5f, 12f to 21.5f, 16.5f to 18.5f)) drawCircle(Color.White, 1.3f, Offset(x, y))
            }
            Sky.Storms -> {
                cloud(0f, -3.5f, 1f)
                drawPath(Path().apply {
                    moveTo(13.4f, 14.5f); lineTo(9.2f, 19.4f); lineTo(11.8f, 19.4f)
                    lineTo(10.6f, 23.4f); lineTo(15f, 18f); lineTo(12.4f, 18f); close()
                }, Sun)
            }
        }
    }
}

private fun DrawScope.line(x1: Float, y1: Float, x2: Float, y2: Float, color: Color) =
    drawLine(color, Offset(x1, y1), Offset(x2, y2), 1.8f, StrokeCap.Round)

private fun DrawScope.sun(x: Float, y: Float, radius: Float) {
    drawCircle(Sun, radius, Offset(x, y))
    for (i in 0 until 8) {
        val angle = i * Math.PI.toFloat() / 4
        val from = radius + 2.1f
        val to = radius + 3.9f
        line(x + cos(angle) * from, y + sin(angle) * from, x + cos(angle) * to, y + sin(angle) * to, Sun)
    }
}

private fun DrawScope.moon(x: Float, y: Float, radius: Float) {
    fun disc(cx: Float, cy: Float, r: Float) = Path().apply { addOval(Rect(Offset(cx, cy), r)) }
    drawPath(Path.combine(PathOperation.Difference, disc(x, y, radius), disc(x + radius * 0.5f, y - radius * 0.35f, radius * 0.82f)), Moon)
}

private fun DrawScope.cloud(x: Float, y: Float, scale: Float) = withTransform({
    translate(x, y)
    scale(scale, scale, Offset.Zero)
}) {
    drawCircle(Cloud, 4f, Offset(6.8f, 14f))
    drawCircle(Cloud, 5.4f, Offset(12.2f, 11.2f))
    drawCircle(Cloud, 3.8f, Offset(17.6f, 14.2f))
    drawRoundRect(Cloud, Offset(4f, 12.6f), Size(16f, 5.4f), CornerRadius(2.7f))
}
