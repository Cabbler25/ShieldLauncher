package com.shieldlauncher.tv.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shieldlauncher.tv.BuildConfig
import com.shieldlauncher.tv.model.AppEntry
import com.shieldlauncher.tv.model.City
import com.shieldlauncher.tv.model.Prefs
import com.shieldlauncher.tv.model.SpecialDay
import com.shieldlauncher.tv.model.addFolder
import com.shieldlauncher.tv.model.daysIn
import com.shieldlauncher.tv.model.deleteFolder
import com.shieldlauncher.tv.model.moveToFolder
import com.shieldlauncher.tv.model.nextNewYear
import com.shieldlauncher.tv.model.previews
import com.shieldlauncher.tv.model.renameFolder
import com.shieldlauncher.tv.model.setHidden
import com.shieldlauncher.tv.model.toggleFavorite
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.Month
import java.time.ZoneId
import java.util.Locale

@Composable
fun OverlayHost(overlay: Overlay, ui: UiState) {
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, tween(140)) }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = shown.value }
            .background(Color(0xB3000000))
            // The D-pad must not wander into the home screen underneath.
            .focusProperties { onExit = { cancelFocusChange() } }
            .focusGroup(),
    ) {
        val focus = ui.focusOf(overlay)
        when (overlay) {
            is Overlay.AppMenu -> AppMenu(overlay.app, ui, focus)
            is Overlay.FolderPicker -> FolderPicker(overlay.app, ui, focus)
            is Overlay.FolderView -> FolderView(overlay.id, ui, focus)
            is Overlay.FolderMenu -> FolderMenu(overlay.id, ui, focus)
            is Overlay.RenameFolder -> RenameFolder(overlay.id, ui, focus)
            Overlay.Search -> SearchScreen(ui, focus)
            Overlay.Settings -> SettingsPanel(ui, focus)
            Overlay.HiddenApps -> HiddenApps(ui, focus)
            Overlay.Photos -> PhotoPicker(ui, focus)
            Overlay.Inputs -> InputsPanel(ui, focus)
            Overlay.CityPicker -> CityPicker(ui, focus)
            is Overlay.TitleView -> TitleScreen(overlay.title, ui, focus)
            Overlay.Pick -> PickScreen(ui, focus)
            Overlay.Found -> FoundScreen(ui, focus)
            Overlay.PlexLink -> PlexLink(ui, focus)
            Overlay.PlexMenu -> PlexMenu(ui, focus)
            Overlay.Holidays -> HolidaysPanel(ui, focus)
            Overlay.AddDay -> AddDay(ui, focus)
            is Overlay.DayMenu -> DayMenu(overlay.day, ui, focus)
        }
    }
}

private val PanelShape = RoundedCornerShape(20.dp)

private class Entry(val label: String, val value: String? = null, val onClick: () -> Unit)

@Composable
private fun BoxScope.SidePanel(title: String, focus: FocusMemory, entries: List<Entry>, empty: String = "") {
    Column(
        Modifier.align(Alignment.CenterEnd).padding(16.dp).fillMaxHeight().width(348.dp)
            .background(Panel, RoundedCornerShape(24.dp)).clip(RoundedCornerShape(24.dp))
            .padding(start = 16.dp, end = 16.dp, top = 22.dp),
    ) {
        Label(title, Modifier.padding(start = 12.dp, bottom = 14.dp), 22.sp, weight = FontWeight.SemiBold, maxLines = 2)
        if (entries.isEmpty()) Label(empty, Modifier.padding(start = 12.dp), color = Dim, maxLines = 3)
        LazyColumn(contentPadding = PaddingValues(bottom = EdgeY), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(entries.distinctBy { it.label }, key = { it.label }) { entry ->
                TvSurface(
                    id = entry.label, focus = focus, onClick = entry.onClick,
                    focusedFill = Ink, modifier = Modifier.fillMaxWidth().height(44.dp),
                ) { focused ->
                    Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Label(entry.label, Modifier.weight(1f), 16.sp, if (focused) Night else Ink)
                        entry.value?.let { Label(it, size = 14.sp, color = if (focused) Color(0xFF3B4656) else Dim) }
                    }
                }
            }
        }
    }
    val first = entries.firstOrNull()?.label
    LaunchedEffect(first) { focus.restore(first) }
}

@Composable
private fun BoxScope.AppMenu(app: AppEntry, ui: UiState, focus: FocusMemory) {
    val launcher = LocalLauncher.current
    val store = launcher.store
    val layout = store.layout
    val favorite = app.key in layout.favorites
    val inFolder = layout.folders.any { app.key in it.apps }
    val entries = buildList {
        add(Entry("Open") { ui.closeAll(); launcher.device.open(app) })
        add(Entry(if (favorite) "Remove from favorites" else "Add to favorites") {
            store.update { it.toggleFavorite(app.key) }
            ui.back()
        })
        // Folders keep the order apps were added in, so moving applies elsewhere.
        if (ui.overlays.none { it is Overlay.FolderView } && (ui.menuFromFavorites || !inFolder)) {
            add(Entry("Move") {
                val id = (if (ui.menuFromFavorites) "fav:" else "app:") + app.key
                ui.moving = Moving(id, app, ui.menuFromFavorites, store.layout)
                ui.closeAll()
            })
        }
        add(Entry("Put in folder") { ui.open(Overlay.FolderPicker(app)) })
        if (inFolder) {
            add(Entry("Take out of folder") {
                store.update { it.moveToFolder(app.key, null) }
                ui.back()
            })
        }
        add(Entry("Hide") {
            store.update { it.setHidden(app.key, true) }
            ui.back()
        })
        add(Entry("App info") { ui.closeAll(); launcher.device.appInfo(app) })
        add(Entry("Uninstall") { ui.closeAll(); launcher.device.uninstall(app) })
    }
    SidePanel(app.label, focus, entries)
}

@Composable
private fun BoxScope.FolderPicker(app: AppEntry, ui: UiState, focus: FocusMemory) {
    val store = LocalLauncher.current.store
    fun finish() {
        ui.back()
        ui.back() // the app menu this came from
    }
    val folders = store.layout.folders.map { folder ->
        // Two folders can share a name, but list entries need distinct labels.
        val twin = store.layout.folders.count { it.name == folder.name } > 1
        Entry(if (twin) "${folder.name} (${folder.id})" else folder.name, "${folder.apps.size}") {
            store.update { it.moveToFolder(app.key, folder.id) }
            finish()
        }
    }
    SidePanel("Put in folder", focus, folders + Entry("+ New folder") {
        store.update { it.addFolder(app.key) }
        finish()
    })
}

@Composable
private fun BoxScope.FolderView(id: String, ui: UiState, focus: FocusMemory) {
    val launcher = LocalLauncher.current
    val home = launcher.store.home
    val hidden = launcher.store.layout.hidden
    val folder = home.folders.firstOrNull { it.id == id }
    val apps = folder?.apps.orEmpty().filter { it !in hidden }.mapNotNull(home.byKey::get)
    Column(Modifier.align(Alignment.Center).width(720.dp).heightIn(max = 440.dp).background(Panel, PanelShape).padding(28.dp)) {
        Label(folder?.name.orEmpty(), Modifier.padding(bottom = 16.dp), 24.sp, weight = FontWeight.SemiBold)
        if (apps.isEmpty()) Label("Nothing here yet. Hold OK on an app to put it in this folder.", color = Dim)
        LazyVerticalGrid(
            GridCells.Fixed(4),
            contentPadding = PaddingValues(18.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(apps, key = { it.key }) { app ->
                AppTile(app.key, app, ui, focus, onOpen = { launcher.device.open(app, it) }, onLongClick = {
                    ui.menuFromFavorites = false
                    ui.open(Overlay.AppMenu(app))
                })
            }
        }
    }
    LaunchedEffect(apps) { focus.restore(apps.firstOrNull()?.key) }
}

@Composable
private fun BoxScope.FolderMenu(id: String, ui: UiState, focus: FocusMemory) {
    val store = LocalLauncher.current.store
    val folder = store.layout.folders.firstOrNull { it.id == id } ?: return
    SidePanel(
        folder.name, focus,
        listOf(
            Entry("Rename") { ui.open(Overlay.RenameFolder(id)) },
            Entry("Remove folder", "Apps are kept") {
                store.update { it.deleteFolder(id) }
                ui.back()
            },
        ),
    )
}

@Composable
private fun BoxScope.RenameFolder(id: String, ui: UiState, focus: FocusMemory) {
    val store = LocalLauncher.current.store
    var text by remember { mutableStateOf("") }
    Column(
        Modifier.align(Alignment.Center).background(Panel, PanelShape).padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val current = store.layout.folders.firstOrNull { it.id == id }?.name.orEmpty()
        Label(text.ifEmpty { current }, Modifier.width(KEYBOARD), 24.sp, if (text.isEmpty()) Dim else Ink, FontWeight.SemiBold)
        Keyboard(text, focus, action = "Save", onAction = {
            store.update { it.renameFolder(id, text) }
            ui.back()
        }) { text = titleCase(it) }
    }
}

private fun titleCase(text: String) =
    text.split(' ').joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }

internal val KEYBOARD = 292.dp

/** A letter grid is quicker with a remote than the system keyboard, and opens instantly. */
@Composable
internal fun Keyboard(
    text: String,
    focus: FocusMemory,
    action: String? = null,
    onAction: () -> Unit = {},
    onChange: (String) -> Unit,
) {
    Column(
        // A connected keyboard types too.
        Modifier.width(KEYBOARD).onKeyEvent { event ->
            val typed = event.utf16CodePoint
            when {
                event.type != KeyEventType.KeyDown -> false
                event.key == Key.Backspace -> true.also { onChange(text.dropLast(1)) }
                typed == ' '.code || Character.isLetterOrDigit(typed) -> true.also { onChange(text + String(Character.toChars(typed))) }
                else -> false
            }
        },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ("abcdefghijklmnopqrstuvwxyz0123456789").chunked(6).forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                line.forEach { c -> KeyCap(c.toString(), focus, Modifier.weight(1f)) { onChange(text + c) } }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            KeyCap("Space", focus, Modifier.weight(1f)) { onChange("$text ") }
            KeyCap("Delete", focus, Modifier.weight(1f)) { onChange(text.dropLast(1)) }
            if (action != null) KeyCap(action, focus, Modifier.weight(1f), onAction)
            else KeyCap("Clear", focus, Modifier.weight(1f)) { onChange("") }
        }
    }
    LaunchedEffect(Unit) { focus.restore("key:a") }
}

@Composable
private fun KeyCap(label: String, focus: FocusMemory, modifier: Modifier, onClick: () -> Unit) {
    TvSurface(
        id = "key:$label", focus = focus, onClick = onClick,
        fill = Raised, focusedFill = Ink, corner = 6.dp, modifier = modifier.height(40.dp),
    ) { focused ->
        Label(label, Modifier.align(Alignment.Center), if (label.length == 1) 18.sp else 14.sp, if (focused) Night else Ink)
    }
}

@Composable
private fun CityPicker(ui: UiState, focus: FocusMemory) {
    val launcher = LocalLauncher.current
    var name by remember { mutableStateOf("") }
    val chosen = launcher.store.layout.prefs.city
    // Null while there is nothing to show, for whichever reason [message] gives.
    var message by remember { mutableStateOf("") }
    val cities by produceState(emptyList<City>(), name) {
        value = emptyList()
        message = ""
        if (name.trim().length < 2) return@produceState
        delay(450) // wait until typing pauses
        val found = launcher.weather.findCities(name.trim())
        value = found.orEmpty()
        message = if (found == null) "Could not reach the weather service." else if (found.isEmpty()) "No city found." else ""
    }
    fun choose(city: City?, auto: Boolean = false) {
        launcher.store.update { it.copy(prefs = it.prefs.copy(city = city, autoWeather = auto)) }
        ui.back()
    }
    val scope = rememberCoroutineScope()
    fun locate() {
        message = "Finding your location…"
        scope.launch {
            val here = launcher.weather.locate()
            if (here != null) choose(here, auto = true)
            else message = "Android could not find a location. Check Location in System settings, or choose a city."
        }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) locate() else message = "Without location access, choose a city instead."
    }
    Row(
        Modifier.fillMaxSize().background(Night).padding(horizontal = EdgeX, vertical = EdgeY),
        horizontalArrangement = Arrangement.spacedBy(32.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Label(name.ifEmpty { "City for the weather" }, Modifier.width(KEYBOARD), 28.sp, if (name.isEmpty()) Dim else Ink, FontWeight.SemiBold)
            Keyboard(name, focus) { name = titleCase(it) }
        }
        Column(Modifier.padding(top = 50.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            cities.forEach { city -> CityRow(city.name, focus) { choose(city) } }
            if (name.isEmpty()) {
                CityRow("Use my location", focus) {
                    if (launcher.weather.mayLocate) locate() else ask.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                }
            }
            if (message.isNotEmpty()) Label(message, color = Dim, maxLines = 3)
            if (chosen != null && name.isEmpty()) CityRow("Turn weather off", focus) { choose(null) }
        }
    }
}

@Composable
private fun CityRow(label: String, focus: FocusMemory, onClick: () -> Unit) = TvSurface(
    id = label, focus = focus, onClick = onClick,
    fill = Raised, focusedFill = Ink, modifier = Modifier.fillMaxWidth().height(46.dp),
) { focused -> Label(label, Modifier.align(Alignment.CenterStart).padding(horizontal = 16.dp), 16.sp, if (focused) Night else Ink) }

private val Accents = linkedMapOf(
    0L to "Follows the app",
    0xFF7BE04B to "Green",
    0xFF4BA3FF to "Blue",
    0xFFB07BFF to "Purple",
    0xFFFF8A3D to "Orange",
    0xFFFF5470 to "Red",
)

private val Effects = linkedMapOf("full" to "Full", "subtle" to "Subtle", "off" to "Off")

private val Evenings = linkedMapOf("auto" to "After sunset", "always" to "Always", "off" to "Off")

private fun <T> next(options: Collection<T>, current: T): T {
    val list = options.toList()
    return list[(list.indexOf(current) + 1) % list.size]
}

@Composable
private fun BoxScope.SettingsPanel(ui: UiState, focus: FocusMemory) {
    val launcher = LocalLauncher.current
    val store = launcher.store
    val prefs = store.layout.prefs
    var asHome by remember { mutableStateOf(launcher.device.offeredAsHome) }
    val onlyHome = remember { launcher.device.isOnlyHome() }
    fun set(change: (Prefs) -> Prefs) = store.update { it.copy(prefs = change(it.prefs)) }
    val entries = buildList {
        add(Entry("System settings") { launcher.device.settings() })
        add(Entry("Background", prefs.wallpaper.replaceFirstChar { it.uppercase() }) {
            set { it.copy(wallpaper = next(Wallpapers.keys, it.wallpaper)) }
        })
        add(Entry("Use a photo") { ui.open(Overlay.Photos) })
        if (prefs.wallpaper == "photo") {
            add(Entry("Blur photo", if (prefs.blurPhoto) "On" else "Off") { set { it.copy(blurPhoto = !it.blurPhoto) } })
        }
        add(Entry("Accent color", Accents[prefs.accent] ?: "Custom") { set { it.copy(accent = next(Accents.keys, it.accent)) } })
        add(Entry("Apps per row", "${prefs.columns}") { set { it.copy(columns = next(listOf(5, 6, 7), it.columns)) } })
        add(Entry("Weather", if (prefs.autoWeather) "Automatic" else prefs.city?.name?.substringBefore(",") ?: "Off") { ui.open(Overlay.CityPicker) })
        if (launcher.titles.enabled) {
            add(Entry("Movies and shows", if (prefs.discover) "On" else "Off") { set { it.copy(discover = !it.discover) } })
            val connected = launcher.plex.connected
            add(Entry("Plex library", if (connected) "Connected" else "Not connected") { ui.open(if (connected) Overlay.PlexMenu else Overlay.PlexLink) })
        }
        add(Entry("Evening mode", Evenings[prefs.evening]) { set { it.copy(evening = next(Evenings.keys, it.evening)) } })
        add(Entry("Effects", Effects[prefs.effects]) { set { it.copy(effects = next(Effects.keys, it.effects)) } })
        add(Entry("Seasons and holidays", if (prefs.seasons) "On" else "Off") { ui.open(Overlay.Holidays) })
        add(Entry("Soft sounds", if (prefs.sounds) "On" else "Off") { set { it.copy(sounds = !it.sounds) } })
        add(Entry("Idle clock", if (prefs.idleMinutes == 0) "Off" else "After ${prefs.idleMinutes} min") {
            set { it.copy(idleMinutes = next(listOf(0, 2, 5, 10, 30), it.idleMinutes)) }
        })
        add(Entry("Hidden apps", "${store.layout.hidden.size}") { ui.open(Overlay.HiddenApps) })
        // Without another launcher, turning this off would leave the Home button with nothing to open.
        if (asHome && onlyHome) add(Entry("Home app", "Shield Launcher") {})
        else add(Entry("Offer as Home app", if (asHome) "On" else "Off") {
            launcher.device.offeredAsHome = !asHome
            asHome = !asHome
        })
        add(Entry("Version", BuildConfig.VERSION_NAME) {})
        if (launcher.titles.enabled) add(Entry("Movie information", "TMDB, JustWatch") {})
    }
    SidePanel("Settings", focus, entries)
}

@Composable
private fun BoxScope.PlexMenu(ui: UiState, focus: FocusMemory) {
    val launcher = LocalLauncher.current
    SidePanel("Plex library", focus, listOf(
        Entry("Done") { ui.back() },
        Entry("Disconnect") { launcher.scope.launch { launcher.plex.disconnect(); launcher.titles.forgetPlex() }; ui.back() },
    ))
}

@Composable
private fun BoxScope.HolidaysPanel(ui: UiState, focus: FocusMemory) {
    val launcher = LocalLauncher.current
    val store = launcher.store
    val prefs = store.layout.prefs
    val country = LocalConfiguration.current.locales[0].country
    val looks = remember { previews(Instant.ofEpochMilli(launcher.now()).atZone(ZoneId.systemDefault()).year, country) }
    SidePanel("Seasons and holidays", focus, buildList {
        add(Entry("Show them", if (prefs.seasons) "On" else "Off") { store.update { it.copy(prefs = it.prefs.copy(seasons = !it.prefs.seasons)) } })
        add(Entry("Try a look", ui.preview?.let { looks.getOrNull(it)?.name } ?: "Today") {
            ui.preview = ((ui.preview ?: -1) + 1).takeIf { it < looks.size }
        })
        add(Entry("Play the countdown", "10 seconds") {
            ui.closeAll()
            ui.party = Party(launcher.now() + 10_000, Instant.ofEpochMilli(nextNewYear(launcher.now())).atZone(ZoneId.systemDefault()).year)
        })
        add(Entry("Add a special day", "Birthday…") { ui.open(Overlay.AddDay) })
        for (day in prefs.days) add(Entry(day.name, dayName(day.month, day.day)) { ui.open(Overlay.DayMenu(day)) })
    })
}

private fun dayName(month: Int, day: Int) = "${monthName(month)} $day"

private fun monthName(month: Int) = Month.of(month).getDisplayName(java.time.format.TextStyle.SHORT, Locale.getDefault())

@Composable
private fun BoxScope.DayMenu(day: SpecialDay, ui: UiState, focus: FocusMemory) {
    val store = LocalLauncher.current.store
    SidePanel(day.name, focus, listOf(
        Entry("Done", dayName(day.month, day.day)) { ui.back() },
        Entry("Remove") {
            store.update { it.copy(prefs = it.prefs.copy(days = it.prefs.days - day)) }
            ui.back()
        },
    ))
}

@Composable
private fun AddDay(ui: UiState, focus: FocusMemory) {
    val launcher = LocalLauncher.current
    val today = remember { Instant.ofEpochMilli(launcher.now()).atZone(ZoneId.systemDefault()).toLocalDate() }
    var name by remember { mutableStateOf("") }
    var month by remember { mutableIntStateOf(today.monthValue) }
    var day by remember { mutableIntStateOf(today.dayOfMonth) }
    Row(
        Modifier.fillMaxSize().background(Night).padding(horizontal = EdgeX, vertical = EdgeY),
        horizontalArrangement = Arrangement.spacedBy(32.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Label(name.ifEmpty { "What day is it?" }, Modifier.width(KEYBOARD), 28.sp, if (name.isEmpty()) Dim else Ink, FontWeight.SemiBold)
            Keyboard(name, focus) { name = titleCase(it).take(24) }
        }
        Column(Modifier.padding(top = 50.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Wheel("month", monthName(month), focus) {
                    month = (month - 1 + it + 12) % 12 + 1
                    day = day.coerceAtMost(daysIn(month))
                }
                Wheel("day", "$day", focus) { day = (day - 1 + it + daysIn(month)) % daysIn(month) + 1 }
                TvSurface(
                    id = "save", focus = focus, fill = Raised, focusedFill = Ink, modifier = Modifier.width(120.dp).height(WHEEL),
                    onClick = {
                        val named = name.trim()
                        if (named.isNotEmpty()) {
                            launcher.store.update { layout ->
                                val others = layout.prefs.days.filter { !it.name.equals(named, ignoreCase = true) }
                                layout.copy(prefs = layout.prefs.copy(days = others + SpecialDay(named, month, day)))
                            }
                            ui.back()
                        }
                    },
                ) { focused -> Label("Save", Modifier.align(Alignment.Center), 18.sp, if (focused) Night else if (name.isBlank()) Dim else Ink, FontWeight.Medium) }
            }
            Label("Type a name on the left, such as “Sam's Birthday”. Up and Down change the date. Every year on that day the launcher celebrates.", Modifier.width(420.dp), 14.sp, Dim, maxLines = 4)
        }
    }
}

private val WHEEL = 150.dp

/** Up and Down turn it. */
@Composable
private fun Wheel(id: String, value: String, focus: FocusMemory, turn: (Int) -> Unit) = TvSurface(
    id = id, focus = focus, onClick = { turn(1) }, fill = Raised, focusedFill = Ink, description = "$id $value",
    modifier = Modifier.width(120.dp).height(WHEEL),
    onKey = { event ->
        val by = when (event.key) { Key.DirectionUp -> 1; Key.DirectionDown -> -1; else -> 0 }
        if (by != 0 && event.type == KeyEventType.KeyDown) turn(by)
        by != 0
    },
) { focused ->
    val color = if (focused) Night else Ink
    Label("▲", Modifier.align(Alignment.TopCenter).padding(top = 14.dp), 14.sp, color)
    Label(value, Modifier.align(Alignment.Center), 28.sp, color, FontWeight.SemiBold)
    Label("▼", Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp), 14.sp, color)
}

@Composable
private fun BoxScope.HiddenApps(ui: UiState, focus: FocusMemory) {
    val store = LocalLauncher.current.store
    val hidden = store.apps.filter { it.key in store.layout.hidden }
    val entries = hidden.map { app ->
        val twin = hidden.count { it.label == app.label } > 1
        Entry(if (twin) "${app.label} (${app.key})" else app.label, "Show") {
            focus.last = null
            store.update { it.setHidden(app.key, false) }
            if (hidden.size == 1) ui.back()
        }
    }
    SidePanel("Hidden apps", focus, entries, "No hidden apps. Hold OK on an app to hide it.")
}

@Composable
private fun BoxScope.InputsPanel(ui: UiState, focus: FocusMemory) {
    val device = LocalLauncher.current.device
    val inputs = remember { device.inputs() }
    SidePanel("Inputs", focus, inputs.distinctBy { it.label }.map { Entry(it.label) { ui.closeAll(); device.open(it) } })
}

@Composable
private fun PhotoPicker(ui: UiState, focus: FocusMemory) {
    val launcher = LocalLauncher.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val permission =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
    var allowed by remember {
        mutableStateOf(context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED)
    }
    var message by remember { mutableStateOf("") }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed = it
        if (!it) message = "The launcher needs access to photos to show them here."
    }
    LaunchedEffect(Unit) { if (!allowed) ask.launch(permission) }
    val photos by produceState(emptyList<android.net.Uri>(), allowed) {
        if (!allowed) return@produceState
        value = launcher.wallpapers.photos()
        message = if (value.isEmpty()) "No photos found. Copy some into the Shield's Pictures folder." else ""
    }
    Column(Modifier.fillMaxSize().background(Night).padding(horizontal = EdgeX, vertical = EdgeY)) {
        Label("Choose a photo", Modifier.padding(bottom = 14.dp), 24.sp, weight = FontWeight.SemiBold)
        if (message.isNotEmpty()) Label(message, color = Dim)
        LazyVerticalGrid(
            GridCells.Fixed(5),
            contentPadding = PaddingValues(18.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(photos, key = { it.toString() }) { uri ->
                val thumb by produceState<ImageBitmap?>(null, uri) { value = launcher.wallpapers.thumbnail(uri) }
                TvSurface(
                    id = uri.toString(), focus = focus, scale = 1.08f, rim = { Dim }, fill = Raised, description = "Photo",
                    modifier = Modifier.aspectRatio(16f / 9f),
                    onClick = {
                        scope.launch {
                            if (launcher.wallpapers.import(uri)) {
                                launcher.store.update { it.copy(prefs = it.prefs.copy(wallpaper = "photo")) }
                                ui.wallpaperVersion++
                                ui.back()
                            } else {
                                message = "That photo could not be opened."
                            }
                        }
                    },
                ) { thumb?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
            }
        }
    }
    LaunchedEffect(photos) { focus.restore(photos.firstOrNull()?.toString()) }
}
