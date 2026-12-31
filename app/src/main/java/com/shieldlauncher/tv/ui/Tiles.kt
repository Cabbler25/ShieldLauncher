package com.shieldlauncher.tv.ui

import android.app.ActivityOptions
import android.os.Bundle
import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shieldlauncher.tv.R
import com.shieldlauncher.tv.model.AppEntry
import com.shieldlauncher.tv.model.Folder

private class Place {
    var at: LayoutCoordinates? = null

    /** An opening animation that starts from this tile. */
    fun growFrom(view: View): Bundle? {
        val tile = at?.takeIf { it.isAttached }?.boundsInRoot() ?: return null
        return ActivityOptions.makeScaleUpAnimation(
            view, tile.left.toInt(), tile.top.toInt(), tile.width.toInt(), tile.height.toInt(),
        ).toBundle()
    }
}

@Composable
fun AppTile(
    id: String,
    app: AppEntry,
    ui: UiState,
    focus: FocusMemory,
    onOpen: (Bundle?) -> Unit,
    modifier: Modifier = Modifier,
    look: Float = 0.5f,
    onLongClick: (() -> Unit)? = null,
    moving: Boolean = false,
    named: Boolean = false,
    onKey: ((KeyEvent) -> Boolean)? = null,
) = key(app) {
    val loader = LocalLauncher.current.art
    var art by remember { mutableStateOf(loader.cached(app)) }
    LaunchedEffect(Unit) {
        if (art == null) {
            art = loader.load(app)
            if (focus.last == id) art?.let { ui.accent = Color(it.accent) }
        }
    }
    val view = LocalView.current
    val place = remember { Place() }
    TvSurface(
        id = id,
        focus = focus,
        onClick = { onOpen(place.growFrom(view)) },
        onLongClick = onLongClick,
        description = app.label,
        caption = if (named && !moving && art?.named != true) app.label else null,
        modifier = modifier.aspectRatio(16f / 9f).onPlaced { place.at = it },
        scale = if (moving) 1.14f else 1.1f,
        corner = 16.dp,
        rim = { art?.let { Color(it.accent) } ?: ui.accent },
        snow = { ui.motion.snow },
        fill = Raised,
        onFocus = {
            ui.describe(app.label, "")
            ui.look = look
            art?.let { ui.accent = Color(it.accent) }
        },
        onKey = onKey,
    ) {
        val image = art?.image
        if (image != null) {
            Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (art?.glaring == true) {
                // White banners glare in a dark room; take them down further than the rest.
                Canvas(Modifier.fillMaxSize()) {
                    val night = ui.warmth.value
                    if (night > 0f) drawRect(Color.Black, alpha = 0.3f * night)
                }
            }
        } else {
            Label(app.label, Modifier.align(Alignment.Center).padding(10.dp), 13.sp, Dim)
        }
        if (moving) {
            Box(Modifier.align(Alignment.BottomCenter).padding(6.dp).background(Color(0xD9000000), RoundedCornerShape(6.dp))) {
                Label("◀  Move  ▶", Modifier.padding(horizontal = 8.dp, vertical = 3.dp), 11.sp, weight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun FolderTile(
    folder: Folder, count: Int, ui: UiState, focus: FocusMemory, modifier: Modifier = Modifier, look: Float = 0.5f,
) {
    val subtitle = if (count == 1) "Folder, 1 app" else "Folder, $count apps"
    TvSurface(
        id = "folder:${folder.id}",
        focus = focus,
        onClick = { ui.open(Overlay.FolderView(folder.id)) },
        onLongClick = { ui.open(Overlay.FolderMenu(folder.id)) },
        description = "${folder.name}, $subtitle",
        modifier = modifier.aspectRatio(16f / 9f),
        scale = 1.1f,
        corner = 16.dp,
        rim = { Dim },
        snow = { ui.motion.snow },
        fill = Raised,
        onFocus = {
            ui.describe(folder.name, subtitle)
            ui.look = look
        },
    ) {
        Column(Modifier.align(Alignment.Center).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Image(painterResource(R.drawable.ic_folder), null, Modifier.size(28.dp), colorFilter = ColorFilter.tint(Dim))
            Label(folder.name, size = 13.sp, weight = FontWeight.Medium)
        }
    }
}
