package com.shieldlauncher.tv

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.shieldlauncher.tv.ui.Still
import com.shieldlauncher.tv.ui.drawPictures
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

class SmoothTest : LauncherTest() {
    /** A picture that is white from three quarters on shows where that edge is, to a fraction of a pixel. */
    @Test fun artworkCreepsWithoutTrembling() {
        val picture = ImageBitmap(1280, 720)
        Canvas(picture).drawRect(Rect(960f, 0f, 1280f, 720f), Paint().apply { color = Color.White })
        val still = Still().apply { current = picture }
        runBlocking { still.shown.snapTo(1f) }
        val out = ImageBitmap(1000, 400)
        val row = IntArray(1000)
        fun edge(now: Long): Float {
            CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(out), Size(1000f, 400f)) {
                drawRect(Color.Black)
                drawPictures(still, left = 280f, now = now)
            }
            out.readPixels(row, 0, 200, 1000, 1)
            return 1000 - row.sumOf { it and 0xFF } / 255f
        }
        val places = (0L..8_000L step 50).map(::edge)
        val steps = places.zipWithNext { a, b -> b - a }
        assertTrue("it does move: ${places.first()} to ${places.last()}", places.last() - places.first() > 4)
        assertTrue("it never steps back: ${steps.min()}", steps.min() > -0.02f)
        assertTrue("or jumps: ${steps.max()}", steps.max() < 0.3f)
    }
}
