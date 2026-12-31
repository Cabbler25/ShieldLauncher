package com.shieldlauncher.tv.ui

import android.content.Context
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.shieldlauncher.tv.model.greeting
import com.shieldlauncher.tv.model.skyOf
import com.shieldlauncher.tv.model.untilNewYear
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Date

/** The current minute. Sleeps between minutes and while the launcher is hidden. */
@Composable
internal fun minute(): State<Long> {
    val owner = LocalLifecycleOwner.current
    val launcher = LocalLauncher.current
    return produceState(launcher.now(), owner) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = launcher.now()
                withContext(Dispatchers.Main) { delay(60_000 - value % 60_000 + 20) }
            }
        }
    }
}

@Composable
fun ClockBar(modifier: Modifier = Modifier, title: String? = null, detail: String = "", occasion: String? = null) {
    val now by minute()
    val context = LocalContext.current
    Row(modifier, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Label(DateFormat.getTimeFormat(context).format(Date(now)), size = 22.sp, weight = FontWeight.Medium)
        if (title != null) {
            Column {
                Label(title, size = 17.sp, weight = FontWeight.SemiBold)
                if (detail.isNotEmpty()) Label(detail, size = 14.sp, color = Dim)
            }
            return@Row
        }
        val hour = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
        Label(untilNewYear(now) ?: occasion ?: greeting(hour), size = 16.sp)
        Label(longDate(context, now, DateUtils.FORMAT_ABBREV_ALL), size = 14.sp, color = Dim)
        LocalLauncher.current.weather.current?.let { weather ->
            val sky = skyOf(weather.code)
            Row(Modifier.semantics(mergeDescendants = true) { contentDescription = weather.text }, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                if (sky != null) SkyIcon(sky, weather.day, Modifier.size(22.dp))
                Label(weather.degrees, size = 15.sp, color = Dim)
            }
        }
    }
}

/** A dim clock that changes place every minute, to protect OLED screens. */
@Composable
fun IdleScreen() {
    val now by minute()
    val context = LocalContext.current
    val step = (now / 60_000).toInt()
    val x = ((step * 37) % 100) / 100f * 1.4f - 0.7f
    val y = ((step * 61) % 100) / 100f * 1.4f - 0.7f
    val shown = animateFloatAsState(1f, tween(900), label = "idle")
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = shown.value }.background(Color.Black)) {
        Column(Modifier.align(BiasAlignment(x, y)), horizontalAlignment = Alignment.CenterHorizontally) {
            Label(
                DateFormat.getTimeFormat(context).format(Date(now)),
                size = 84.sp, color = Color(0xFFB9C2CF), weight = FontWeight.Light,
            )
            Label(longDate(context, now), size = 20.sp, color = Color(0xFF6C7685))
        }
    }
}

private fun longDate(context: Context, time: Long, extra: Int = 0): String =
    DateUtils.formatDateTime(
        context, time,
        DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NO_YEAR or extra,
    )
