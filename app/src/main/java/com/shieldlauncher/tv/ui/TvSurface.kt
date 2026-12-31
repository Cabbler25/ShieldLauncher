package com.shieldlauncher.tv.ui

import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex

/** The snow on one tile: how much had fallen when it was last knocked off, and what is falling off now. */
private class Snow {
    var swept = 0
    var falling = 0f
}

/** Steps of snowfall until a tile is covered. */
private const val COVERED = 12f

private class Press {
    var armed = false
}

private fun Key.isSelect() =
    this == Key.DirectionCenter || this == Key.Enter || this == Key.NumPadEnter || this == Key.ButtonA

private val captionPaint by lazy {
    TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
}

/** Drawn, not composed, so moving from tile to tile costs nothing extra. */
private fun DrawScope.drawCaption(text: String, strength: Float) {
    val paint = captionPaint
    paint.textSize = 14.sp.toPx()
    paint.color = Ink.copy(alpha = strength).toArgb()
    paint.setShadowLayer(4.dp.toPx(), 0f, 0f, Color.Black.copy(alpha = 0.9f * strength).toArgb())
    val line = TextUtils.ellipsize(text, paint, size.width, TextUtils.TruncateAt.END)
    drawContext.canvas.nativeCanvas.drawText(line, 0, line.length, size.width / 2, size.height + 18.dp.toPx(), paint)
}

/**
 * The one focusable element everything is built from. It acts on key release and
 * only if the press began here, so a held button can't leak into the next screen.
 *
 * With a [rim] color the focused element lifts and gets a thin edge in it.
 */
@Composable
fun TvSurface(
    id: String,
    focus: FocusMemory,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    description: String? = null,
    /** Written under the element while it has focus. */
    caption: String? = null,
    corner: Dp = 14.dp,
    scale: Float = 1f,
    rim: (() -> Color)? = null,
    /** How much snow has fallen; it stays on the top edge until the element gets focus. */
    snow: (() -> Int)? = null,
    fill: Color = Color.Transparent,
    focusedFill: Color = fill,
    onFocus: () -> Unit = {},
    onKey: ((KeyEvent) -> Boolean)? = null,
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    val sounds = LocalLauncher.current.sounds
    var focused by remember { mutableStateOf(false) }
    val press = remember { Press() }
    val cap = remember { Snow() }
    val lift = animateFloatAsState(
        if (focused) 1f else 0f,
        // Settles with a small bounce on the way in, and simply fades on the way out.
        if (focused) spring(dampingRatio = 0.62f, stiffness = 520f) else spring(dampingRatio = 1f, stiffness = 700f),
        label = "lift",
    )
    if (focus.wanted == id) LaunchedEffect(Unit) { focus.request(id) }
    val shape = remember(corner) { RoundedCornerShape(corner) }
    val click = {
        sounds.select()
        onClick()
    }
    Box(
        modifier
            .zIndex(if (focused) 1f else 0f)
            .graphicsLayer {
                val size = 1f + (scale - 1f) * lift.value
                scaleX = size
                scaleY = size
            }
            .then(
                if (rim == null) Modifier else Modifier.drawBehind {
                    val strength = lift.value.coerceIn(0f, 1f)
                    if (strength > 0.01f) {
                        if (caption != null) drawCaption(caption, strength)
                    }
                },
            )
            .then(
                if (snow == null) Modifier else Modifier.drawWithContent {
                    drawContent()
                    val steps = snow()
                    if (steps < cap.swept) cap.swept = 0
                    if (focused) drawSnowCap(cap.falling, lift.value.coerceIn(0f, 1f))
                    else drawSnowCap(((steps - cap.swept) / COVERED).coerceIn(0f, 1f), 0f)
                },
            )
            .focusRequester(focus.requester(id))
            .onFocusChanged {
                if (it.isFocused != focused) {
                    focused = it.isFocused
                    press.armed = false
                    if (snow != null) {
                        val steps = snow()
                        cap.falling = if (focused) ((steps - cap.swept) / COVERED).coerceIn(0f, 1f) else 0f
                        cap.swept = steps
                    }
                    if (it.isFocused) {
                        focus.last = id
                        focus.wanted = null
                        sounds.move()
                        onFocus()
                    }
                }
            }
            .onPreviewKeyEvent { event ->
                when {
                    onKey?.invoke(event) == true -> true
                    event.key == Key.Menu && onLongClick != null -> {
                        if (event.type == KeyEventType.KeyUp) onLongClick()
                        true
                    }
                    event.key.isSelect() -> {
                        val native = event.nativeKeyEvent
                        if (event.type == KeyEventType.KeyDown) {
                            if (native.repeatCount == 0) {
                                press.armed = true
                            } else if (press.armed && onLongClick != null &&
                                (native.isLongPress || native.eventTime - native.downTime >= LONG_PRESS_MS)
                            ) {
                                press.armed = false
                                sounds.select()
                                onLongClick()
                            }
                        } else if (event.type == KeyEventType.KeyUp && press.armed) {
                            press.armed = false
                            if (!native.isCanceled) click()
                        }
                        true
                    }
                    else -> false
                }
            }
            .combinedClickable(
                interactionSource = null,
                indication = null,
                onLongClick = onLongClick,
                onClick = click,
            )
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)
            .clip(shape)
            .background(if (focused) focusedFill else fill)
            // Lightened, so that the edge is clear on any artwork.
            .then(if (focused && rim != null) Modifier.border(2.dp, lerp(rim(), Color.White, 0.5f), shape) else Modifier),
    ) { content(focused) }
}

private const val LONG_PRESS_MS = 450L
