package com.shieldlauncher.tv.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shieldlauncher.tv.R
import com.shieldlauncher.tv.data.Link
import com.shieldlauncher.tv.model.AppEntry
import com.shieldlauncher.tv.model.moveApp
import com.shieldlauncher.tv.model.moveFavorite
import com.shieldlauncher.tv.model.sceneAfter
import com.shieldlauncher.tv.model.sceneDay
import com.shieldlauncher.tv.model.sceneOf
import com.shieldlauncher.tv.model.slides
import com.shieldlauncher.tv.model.switchScene
import java.time.Instant
import java.time.ZoneId

/**
 * Keeps the focused item centered, but anything taller than [tall] at the bottom: the
 * slideshow and the favorites under it fit on one screen together, and stay there.
 */
@OptIn(ExperimentalFoundationApi::class)
private class TvScroll(private val tall: Float, private val edge: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        if (size > tall) offset + size + edge - containerSize else offset + size / 2 - containerSize / 2
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(ui: UiState) {
    val launcher = LocalLauncher.current
    val store = launcher.store
    val home = store.home
    val columns = store.layout.prefs.columns
    val grid = rememberLazyGridState()
    val scrolling = with(LocalDensity.current) { remember(this) { TvScroll(100.dp.toPx(), EdgeY.toPx() / 2) } }
    // The slideshow keeps its place while its titles load, so nothing below it jumps.
    val discover = launcher.titles.enabled && store.layout.prefs.discover
    val clock = minute()
    val today by remember { derivedStateOf { clock.value.let { Instant.ofEpochMilli(launcher.now()).atZone(ZoneId.systemDefault()).toLocalDate() } } }
    val shelf = launcher.titles
    val titles = remember(discover, store.ready, shelf.trending, shelf.known, shelf.inPlex, store.layout.saved, store.apps, today) {
        if (!discover || !store.ready) emptyList()
        else slides(shelf.trending, store.layout.saved, shelf.known, shelf.inPlex, store.apps.mapTo(HashSet()) { it.key }, today)
    }
    val row = rememberLazyListState()
    var hasFocus by remember { mutableStateOf(false) }
    val focus = ui.homeFocus
    val first = home.favorites.firstOrNull()?.let { "fav:${it.key}" }
        ?: home.folders.firstOrNull()?.let { "folder:${it.id}" }
        ?: home.apps.firstOrNull()?.let { "app:${it.key}" }

    // When a menu closes or an app disappears, Android hands focus to the first
    // button it finds. Note where focus was before that, and put it back: on the
    // same item, or on whatever took its place.
    val ids = remember(home, discover) {
        (if (discover) listOf(SLIDES) else emptyList()) + home.favorites.map { "fav:${it.key}" } + home.folders.map { "folder:${it.id}" } + home.apps.map { "app:${it.key}" }
    }
    val previousIds = remember { mutableListOf<String>() }
    val menuClosed = ui.overlays.isEmpty()
    val target = remember(menuClosed, ids) {
        val last = ui.returnTo ?: focus.last
        val gone = last !in ids && last?.startsWith("top:") != true
        if (gone) ids.getOrNull(previousIds.indexOf(last)) ?: first else last
    }
    var placed by remember { mutableStateOf(false) }
    LaunchedEffect(menuClosed, ids, store.ready) {
        if (!store.ready || !menuClosed) return@LaunchedEffect
        previousIds.clear()
        previousIds += ids
        if (!placed && first == null) return@LaunchedEffect // apps are still loading
        val wanted = if (placed) target else first
        placed = true
        ui.returnTo = null
        if (hasFocus && focus.last == wanted) return@LaunchedEffect
        focus.last = wanted
        focus.restore(first, "top:settings")
    }
    // Compose goes on searching for focus where tiles were before others pushed them aside,
    // until something scrolls. One pixel there and back, within a frame, is enough.
    LaunchedEffect(ids) {
        repeat(2) { withFrameNanos { } }
        if (ui.moving != null) return@LaunchedEffect
        for (list in listOf(grid, row)) {
            if (list.isScrollInProgress) continue
            val by = if (list.canScrollForward) 1f else -1f
            list.scroll { scrollBy(by); scrollBy(-by) }
        }
    }
    LaunchedEffect(store.layout.scene) { row.scrollToItem(0) }
    LaunchedEffect(ui.homePresses) {
        if (ui.homePresses > 0) {
            row.scrollToItem(0)
            grid.scrollToItem(0)
            focus.last = null
            focus.restore(first, "top:settings")
        }
    }

    fun openMenu(app: AppEntry, favorite: Boolean) {
        ui.menuFromFavorites = favorite
        ui.open(Overlay.AppMenu(app))
    }

    fun moveKeys(event: KeyEvent): Boolean {
        val moving = ui.moving ?: return false
        val delta = when (event.key) {
            Key.DirectionLeft -> -1
            Key.DirectionRight -> 1
            Key.DirectionUp -> if (moving.favorite) 0 else -columns
            Key.DirectionDown -> if (moving.favorite) 0 else columns
            else -> return false
        }
        if (event.type == KeyEventType.KeyDown && delta != 0) {
            store.update { layout ->
                if (moving.favorite) {
                    layout.moveFavorite(moving.app.key, delta, store.home.favorites.mapTo(HashSet()) { it.key })
                } else {
                    layout.moveApp(moving.app.key, delta, store.home.apps.map { it.key })
                }
            }
        }
        return true
    }

    // Keep an app that is being moved on screen, also when it goes back; focus alone doesn't scroll here.
    val lastMoved = remember { arrayOfNulls<Moving>(1) }
    LaunchedEffect(home, ui.moving) {
        val moving = ui.moving ?: lastMoved[0] ?: return@LaunchedEffect
        lastMoved[0] = ui.moving
        if (moving.favorite) {
            val index = home.favorites.indexOfFirst { it.key == moving.app.key }
            if (index >= 0) row.animateScrollToItem(maxOf(0, index - 1))
        } else {
            val index = home.apps.indexOfFirst { it.key == moving.app.key }
            if (index >= 0) {
                grid.animateScrollToItem(HEADER_ITEMS + home.folders.size + index, -grid.layoutInfo.viewportSize.height / 3)
            }
        }
    }

    // Tiles make way for the one being moved. Everything else, like a new scene, is instant.
    val sliding = ui.moving != null
    val gridSize = home.folders.size + home.apps.size
    fun lookAt(i: Int) = i % columns / (columns - 1f)
    fun gridEnds(i: Int) = Modifier.rowEnds(i % columns == 0, i % columns == columns - 1 || i == gridSize - 1)
        // Room for the name under the selected tile.
        .padding(bottom = if (discover) 14.dp else 0.dp)

    CompositionLocalProvider(LocalBringIntoViewSpec provides scrolling) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = grid,
            modifier = Modifier.fillMaxSize().onFocusChanged { hasFocus = it.hasFocus }
                // While one overlay replaces another nothing has focus, and Android would hand it to a tile down here.
                .focusProperties { onEnter = { if (ui.overlays.isNotEmpty()) cancelFocusChange() } }
                .focusGroup(),
            contentPadding = PaddingValues(horizontal = EdgeX, vertical = EdgeY),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item("header", span = { GridItemSpan(maxLineSpan) }) { TopBar(ui, discover) }
            item("hero", span = { GridItemSpan(maxLineSpan) }) { if (discover) Slideshow(titles, ui, focus) else Hero(ui) }
            item("favorites", span = { GridItemSpan(maxLineSpan) }) {
                LazyRow(
                    state = row,
                    modifier = Modifier.bleed(EdgeX),
                    contentPadding = PaddingValues(horizontal = EdgeX, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    itemsIndexed(home.favorites, key = { _, app -> app.key }) { i, app ->
                        val id = "fav:${app.key}"
                        val moving = ui.moving?.id == id
                        AppTile(
                            id = id, app = app, ui = ui, focus = focus,
                            modifier = Modifier.rowEnds(i == 0, i == home.favorites.lastIndex).width(196.dp).then(if (sliding && !moving) Modifier.animateItem() else Modifier),
                            moving = moving,
                            named = discover,
                            look = i / 5f,
                            onOpen = { if (ui.moving != null) ui.moving = null else launcher.device.open(app, it) },
                            onLongClick = { if (ui.moving == null) openMenu(app, true) },
                            onKey = ::moveKeys,
                        )
                    }
                }
            }
            item("apps-title", span = { GridItemSpan(maxLineSpan) }) {
                Label(if (gridSize > 0) "More apps" else "", Modifier.padding(top = if (discover) 14.dp else 4.dp), 16.sp, Dim, FontWeight.Medium)
            }
            itemsIndexed(home.folders, key = { _, folder -> "folder:${folder.id}" }) { i, folder ->
                FolderTile(folder, folder.apps.count { it in home.byKey }, ui, focus, gridEnds(i), lookAt(i))
            }
            itemsIndexed(home.apps, key = { _, app -> "app:${app.key}" }) { i, app ->
                val id = "app:${app.key}"
                val moving = ui.moving?.id == id
                AppTile(
                    id = id, app = app, ui = ui, focus = focus,
                    modifier = gridEnds(home.folders.size + i).then(if (sliding && !moving) Modifier.animateItem() else Modifier),
                    moving = moving,
                    named = discover,
                    look = lookAt(home.folders.size + i),
                    onOpen = { if (ui.moving != null) ui.moving = null else launcher.device.open(app, it) },
                    onLongClick = { if (ui.moving == null) openMenu(app, false) },
                    onKey = ::moveKeys,
                )
            }
        }
    }
}

private const val HEADER_ITEMS = 4

/** Stops Left and Right at the ends of a row; by default focus would jump to another row. */
private fun Modifier.rowEnds(start: Boolean, end: Boolean) = focusProperties {
    if (start) left = FocusRequester.Cancel
    if (end) right = FocusRequester.Cancel
}

/** Lets a row scroll to the screen edges from inside a padded parent. */
private fun Modifier.bleed(by: Dp) = layout { measurable, constraints ->
    val extra = by.roundToPx()
    val width = constraints.maxWidth + 2 * extra
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra, 0) }
}

@Composable
private fun Hero(ui: UiState) {
    Column(Modifier.fillMaxWidth().height(84.dp), verticalArrangement = Arrangement.Bottom) {
        Label(ui.title, size = 38.sp, weight = FontWeight.SemiBold)
        Label(if (ui.moving != null) MOVING else ui.subtitle, size = 15.sp, color = Dim)
    }
}

private const val MOVING = "Arrows move it, OK keeps it, Back cancels"

/** With the slideshow in the place of [Hero], what is selected is explained here. */
@Composable
private fun TopBar(ui: UiState, compact: Boolean) = Box(Modifier.fillMaxWidth().height(40.dp)) {
    val launcher = LocalLauncher.current
    val store = launcher.store
    val device = launcher.device
    var active by remember { mutableStateOf(false) }
    // Stays out of the way until you go up there.
    val shown = animateFloatAsState(if (active) 1f else 0.45f, tween(250), label = "buttons")
    val link by device.link.collectAsStateWithLifecycle(Link.Wifi)
    val hasInputs = remember { device.inputs().isNotEmpty() }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        // What a button does is said large, where the greeting was.
        val explain = compact && (active || ui.moving != null)
        ClockBar(
            Modifier.weight(1f).padding(end = 16.dp),
            when { !explain -> null; else -> ui.moving?.app?.label ?: ui.title },
            if (ui.moving != null) MOVING else ui.subtitle,
        )
        Row(
            Modifier.onFocusChanged { active = it.hasFocus }.graphicsLayer { alpha = shown.value },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val scene = store.layout.scene
            fun describeScene(id: String) = ui.describe(sceneOf(id).name, "Press OK for ${sceneAfter(id).name}")
            TvSurface(
                id = "top:scene", focus = ui.homeFocus, description = "Scene, ${sceneOf(scene).name}",
                corner = 20.dp, fill = Color(0x1FFFFFFF), focusedFill = Ink,
                modifier = Modifier.rowEnds(start = true, end = false).height(40.dp),
                onFocus = { describeScene(store.layout.scene) },
                onClick = {
                    val day = sceneDay(launcher.now())
                    store.update { it.switchScene(sceneAfter(it.scene).id, store.apps).let { l -> l.copy(prefs = l.prefs.copy(sceneDay = day)) } }
                    describeScene(store.layout.scene)
                },
            ) { focused ->
                val tint = if (focused) Night else Ink
                Row(
                    Modifier.align(Alignment.Center).padding(horizontal = 14.dp),
                    Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
                ) {
                    Image(painterResource(R.drawable.ic_scene), null, Modifier.size(18.dp), colorFilter = ColorFilter.tint(tint))
                    Label(sceneOf(scene).name, size = 14.sp, color = tint, weight = FontWeight.Medium)
                }
            }
            if (compact) TopButton("pick", R.drawable.ic_dice, "Pick something for me", { "Choose a mood and how much time you have" }, ui) { ui.open(Overlay.Pick) }
            if (LocalLauncher.current.voice.available) {
                TopButton("voice", R.drawable.ic_mic, "Voice search", { "Say a movie, a show, or “open Netflix”" }, ui) { ui.search(speaking = true) }
            }
            TopButton("search", R.drawable.ic_search, "Search", { "Find an app, a movie or a show" }, ui) { ui.search(speaking = false) }
            if (hasInputs) {
                TopButton("inputs", R.drawable.ic_input, "Inputs", { "HDMI and other sources" }, ui) { ui.open(Overlay.Inputs) }
            }
            val (icon, state) = when (link) {
                Link.Offline -> R.drawable.ic_offline to "Not connected"
                Link.Wifi -> R.drawable.ic_wifi to "Connected over Wi-Fi"
                Link.Ethernet -> R.drawable.ic_ethernet to "Connected by cable"
            }
            TopButton("network", icon, "Network", { state }, ui) { device.network() }
            TopButton("storage", R.drawable.ic_storage, "Storage", { device.freeSpace() }, ui) { device.storage() }
            TopButton("settings", R.drawable.ic_settings, "Settings", { "Launcher and system settings" }, ui) {
                ui.open(Overlay.Settings)
            }
        }
    }
}

@Composable
private fun TopButton(name: String, icon: Int, title: String, detail: () -> String, ui: UiState, onClick: () -> Unit) {
    TvSurface(
        id = "top:$name",
        focus = ui.homeFocus,
        onClick = onClick,
        description = title,
        corner = 20.dp,
        fill = Color(0x1FFFFFFF),
        focusedFill = Ink,
        onFocus = { ui.describe(title, detail()) },
        modifier = Modifier.rowEnds(start = false, end = name == "settings").size(40.dp),
    ) { focused ->
        Image(
            painterResource(icon), null,
            Modifier.align(Alignment.Center).size(20.dp),
            colorFilter = ColorFilter.tint(if (focused) Night else Ink),
        )
    }
}
