package com.shieldlauncher.tv.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

/**
 * The one clock behind everything that moves by itself. Read it only while drawing.
 * It runs for a while after each key press, slows down and stops, so that an
 * untouched screen draws nothing.
 */
class Motion {
    /** Time spent moving, in milliseconds. */
    var millis by mutableLongStateOf(0L)
    /** The same in seconds, but slowing down instead of stopping dead. */
    var drift by mutableFloatStateOf(0f)
    /** 0 at rest, when whatever falls or flies is gone. */
    var strength by mutableFloatStateOf(0f)
    /** Grows while it snows. Whole steps, so tiles redraw now and then, not in every frame. */
    var snow by mutableIntStateOf(0)
    private var exact = 0.0
    private var snowfall = 0f
    fun step(seconds: Float, speed: Float, snowing: Boolean) {
        exact += seconds * 1000.0
        millis = exact.toLong()
        drift += seconds * speed
        strength = speed
        snowfall = if (snowing) snowfall + seconds * speed else 0f
        val steps = (snowfall / SNOW_STEP).toInt()
        if (steps != snow) snow = steps
    }

    private companion object {
        const val SNOW_STEP = 1.8f
    }
}

@Composable
fun RunMotion(ui: UiState, on: Boolean, snowing: Boolean) {
    val motion = ui.motion
    val lasts = LocalLauncher.current.effectSeconds
    val snow by rememberUpdatedState(snowing)
    LaunchedEffect(on) {
        if (!on) {
            motion.step(0f, 0f, false)
            return@LaunchedEffect
        }
        var speed = 0f
        snapshotFlow { ui.keyPresses to ui.idle }.collectLatest { (presses, idle) ->
            if (idle) {
                speed = 0f
                motion.strength = 0f
                return@collectLatest
            }
            if (presses == 0) withContext(Dispatchers.Main) { delay(2_500) } // startup has better things to do
            var start = -1L
            var last = 0L
            var moving = true
            while (moving) {
                withFrameNanos { now ->
                    if (start < 0) {
                        start = now
                        last = now
                    }
                    val step = ((now - last) / 1e9f).coerceAtMost(0.1f)
                    val age = (now - start) / 1e9f
                    last = now
                    speed += ((if (age < lasts) 1f else 0f) - speed) * minOf(1f, step * 1.3f)
                    if (age > lasts && speed < 0.02f) {
                        moving = false
                        speed = 0f
                    }
                    motion.step(step, speed, snow)
                }
            }
        }
    }
}
