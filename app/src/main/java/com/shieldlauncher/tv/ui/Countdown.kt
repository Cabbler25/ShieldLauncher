package com.shieldlauncher.tv.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shieldlauncher.tv.model.nextNewYear
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId

private const val PARTY = 60_000L
private val PartyColors = listOf(0xFFF2C14E, 0xFFFF6B8B, 0xFF6FD3FF, 0xFFB693FF, 0xFF8BE0A4, 0xFFFFFFFF)

/** A celebration that starts at [at], for the year [year]. */
class Party(val at: Long, val year: Int)

/** Starts the countdown a minute before the New Year, if the launcher is showing then. */
@Composable
fun NewYearWatch(ui: UiState, on: Boolean) {
    val launcher = LocalLauncher.current
    val view = LocalView.current
    val now by minute()
    val midnight = nextNewYear(now)
    // The Shield must not fall asleep over it.
    val close = on && (midnight - now < 15 * 60_000 || ui.party != null)
    DisposableEffect(close) {
        view.keepScreenOn = close
        onDispose { view.keepScreenOn = false }
    }
    LaunchedEffect(now, on) {
        if (on && ui.party == null && ui.partyOver != midnight && midnight - launcher.now() <= 60_500) {
            ui.idle = false
            ui.party = Party(midnight, Instant.ofEpochMilli(midnight).atZone(ZoneId.systemDefault()).year)
        }
    }
}

@Composable
fun Countdown(ui: UiState, party: Party) {
    val launcher = LocalLauncher.current
    var left by remember { mutableIntStateOf(((party.at - launcher.now() + 999) / 1000).toInt()) }
    val shown = remember { Animatable(0f) }
    val beat = remember { Animatable(0f) }
    var millis by remember { mutableLongStateOf(0L) }
    LaunchedEffect(party) { shown.animateTo(1f, tween(700)) }
    LaunchedEffect(party) {
        while (true) {
            val until = party.at - launcher.now()
            left = ((until + 999) / 1000).toInt()
            if (until <= 0) break
            withContext(Dispatchers.Main) { delay((until - 1) % 1000 + 1) }
        }
        withContext(Dispatchers.Main) { delay(PARTY - (launcher.now() - party.at).coerceIn(0, PARTY)) }
        shown.animateTo(0f, tween(1_500))
        ui.endParty()
    }
    LaunchedEffect(left > 0) {
        if (left > 0) return@LaunchedEffect
        val start = withFrameMillis { it }
        while (true) withFrameMillis { millis = it - start }
    }
    LaunchedEffect(left) {
        beat.snapTo(1f)
        beat.animateTo(0f, tween(if (left > 0) 700 else 1_400))
    }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = shown.value }) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Color.Black, alpha = if (left > 10) 0.72f else 0.85f)
            if (left <= 0) drawFireworks(millis / 1000.0, 1f, PartyColors, 6, reach = 1.35f)
        }
        Column(
            Modifier.align(Alignment.Center).graphicsLayer {
                val size = 1f + (if (left in 1..10) 0.22f else 0.05f) * beat.value
                scaleX = size
                scaleY = size
            },
            verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (left > 0) {
                if (left > 10) Label("${party.year} starts in", size = 26.sp, color = Soft)
                Label("$left", size = if (left > 10) 150.sp else 230.sp, weight = FontWeight.Bold)
            } else {
                Label("Happy New Year", size = 56.sp, weight = FontWeight.SemiBold)
                Label("${party.year}", size = 150.sp, color = Color(0xFFF7D98A), weight = FontWeight.Bold)
            }
        }
    }
}
