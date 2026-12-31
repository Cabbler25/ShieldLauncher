package com.shieldlauncher.tv.ui

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shieldlauncher.tv.LauncherApp
import com.shieldlauncher.tv.model.AppEntry
import com.shieldlauncher.tv.model.DEFAULT_ACCENT
import com.shieldlauncher.tv.model.Heavens
import com.shieldlauncher.tv.model.Layout
import com.shieldlauncher.tv.model.Scenery
import com.shieldlauncher.tv.model.SpecialDay
import com.shieldlauncher.tv.model.Title

val Ink = Color(0xFFF2F5FA)
val Dim = Color(0xFFA6B0BF)
/** Secondary text on top of pictures. */
val Soft = Color(0xFFC9D1DC)
val Night = Color(0xFF07090D)
val Panel = Color(0xFF11161F)
val Raised = Color(0xFF1C2430)

/** Keeps content clear of TV overscan. */
val EdgeX = 48.dp
val EdgeY = 27.dp

val LocalLauncher = staticCompositionLocalOf<LauncherApp> { error("LauncherApp not provided") }

@Composable
fun Label(
    text: String,
    modifier: Modifier = Modifier,
    size: TextUnit = 15.sp,
    color: Color = Ink,
    weight: FontWeight = FontWeight.Normal,
    maxLines: Int = 1,
) = BasicText(
    text = text,
    modifier = modifier,
    style = TextStyle(color = color, fontSize = size, fontWeight = weight),
    maxLines = maxLines,
    overflow = TextOverflow.Ellipsis,
)

/** Remembers which item of a screen had focus and can give it back. */
class FocusMemory {
    private val requesters = HashMap<String, FocusRequester>()
    /** The tile last used in the favorites row. */
    var favorite: String? = null
        private set
    var last: String? = null
        set(value) {
            field = value
            if (value?.startsWith("fav:") == true) favorite = value
        }

    /** An item that takes focus as soon as it appears, unless focus moves first. */
    var wanted: String? = null

    fun want(id: String) {
        wanted = id
        request(id)
    }

    fun requester(id: String) = requesters.getOrPut(id) { FocusRequester() }

    fun request(id: String): Boolean = try {
        requesters[id]?.requestFocus() ?: false
    } catch (_: IllegalStateException) {
        false // the item is not on screen
    }

    /** Lazy lists compose their items a frame or two late, hence the retries. */
    suspend fun restore(vararg fallbacks: String?) {
        repeat(6) {
            withFrameNanos { }
            if (listOf(last, *fallbacks).any { id -> id != null && request(id) }) return
        }
    }
}

sealed interface Overlay {
    data class AppMenu(val app: AppEntry) : Overlay
    data class FolderPicker(val app: AppEntry) : Overlay
    data class FolderView(val id: String) : Overlay
    data class FolderMenu(val id: String) : Overlay
    data class RenameFolder(val id: String) : Overlay
    data object Search : Overlay
    data object Settings : Overlay
    data object HiddenApps : Overlay
    data object Photos : Overlay
    data object Inputs : Overlay
    data object CityPicker : Overlay
    data class TitleView(val title: Title) : Overlay
    data object Pick : Overlay
    data object Found : Overlay
    data object PlexLink : Overlay
    data object PlexMenu : Overlay
    data object Holidays : Overlay
    data object AddDay : Overlay
    data class DayMenu(val day: SpecialDay) : Overlay
}

/** An app being rearranged; [before] is what Back returns to. */
class Moving(val id: String, val app: AppEntry, val favorite: Boolean, val before: Layout)

class UiState {
    val overlays = mutableStateListOf<Overlay>()
    var moving by mutableStateOf<Moving?>(null)
    var idle by mutableStateOf(false)
    var title by mutableStateOf("")
    var subtitle by mutableStateOf("")
    /** Which slide is showing, or a multiple of the number of slides further. */
    var slide by mutableIntStateOf(0)
    /** The title on it, to find it again when the slides around it change. */
    var slideKey: String? = null
    /** What the search screen last looked for, kept while a result is open. */
    var query by mutableStateOf("")
    var found by mutableStateOf(emptyList<Title>())
    var foundFor by mutableStateOf("")
    /** Set to have the search screen start listening when it opens. */
    var listen = false
    var mood by mutableIntStateOf(0)
    var length by mutableIntStateOf(1)
    /** Choosing with someone else, whose mood is [otherMood]. */
    var together by mutableStateOf(false)
    var otherMood by mutableIntStateOf(0)
    var picks = emptyList<Title>()
    var accent by mutableStateOf(Color(DEFAULT_ACCENT))
    /** Bumped when Home is pressed while the launcher is already showing. */
    var homePresses by mutableIntStateOf(0)
    /** How far across the screen focus is, 0 to 1; the background leans with it. */
    var look by mutableFloatStateOf(0f)
    var keyPresses by mutableIntStateOf(0)
    /** 0 by day, 1 at night. */
    var warmth: State<Float> by mutableStateOf(mutableFloatStateOf(0f))
    val motion = Motion()
    /** [look], smoothed. */
    var lean: State<Float> by mutableStateOf(mutableFloatStateOf(0.5f))
    var scenery by mutableStateOf(Scenery())
    var heavens by mutableStateOf(Heavens(30f, 0f))
    var october by mutableStateOf(false)
    /** Which of the previews is showing instead of today, until the launcher is left. */
    var preview by mutableStateOf<Int?>(null)
    var party by mutableStateOf<Party?>(null)
    /** The New Year that has been counted down to, or waved away. */
    var partyOver = 0L
        private set

    fun endParty() {
        partyOver = party?.at ?: return
        party = null
    }

    var wallpaperVersion by mutableIntStateOf(0)
    /** True for a menu opened from the favorites row, so Move acts on that row. */
    var menuFromFavorites = false
    val homeFocus = FocusMemory()
    private val overlayFocus = HashMap<Overlay, FocusMemory>()

    fun focusOf(overlay: Overlay) = overlayFocus.getOrPut(overlay) { FocusMemory() }

    /** Where focus was when the first overlay opened, whatever happens to it meanwhile. */
    var returnTo: String? = null

    fun open(overlay: Overlay) {
        if (overlays.isEmpty()) returnTo = homeFocus.last
        overlays += overlay
    }

    fun search(speaking: Boolean) {
        query = ""
        listen = speaking
        open(Overlay.Search)
        if (speaking) focusOf(Overlay.Search).last = SPEAK
    }

    fun back() {
        overlays.removeLastOrNullCompat()?.let(overlayFocus::remove)
    }

    fun closeAll() {
        overlays.clear()
        overlayFocus.clear()
    }

    fun describe(title: String, subtitle: String) {
        this.title = title
        this.subtitle = subtitle
    }

    // List.removeLast resolves to a Java 21 method that Android 11 does not have.
    private fun MutableList<Overlay>.removeLastOrNullCompat() = if (isEmpty()) null else removeAt(lastIndex)
}
