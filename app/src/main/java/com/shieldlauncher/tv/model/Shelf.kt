package com.shieldlauncher.tv.model

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.format.DateTimeParseException
import kotlin.random.Random

/** A title kept for later. [apps] had it when the user last looked; null if that isn't known yet. */
@Serializable
data class SavedTitle(val title: Title, val apps: Set<String>? = null)

fun Layout.isSaved(title: Title) = saved.any { it.title.key == title.key }

fun Layout.toggleSaved(title: Title, apps: Set<String>?): Layout =
    if (isSaved(title)) copy(saved = saved.filter { it.title.key != title.key })
    else copy(saved = listOf(SavedTitle(title, apps)) + saved)

/** The user has now seen where [title] is streaming, so that is no longer news. */
fun Layout.sawApps(title: Title, apps: Set<String>): Layout =
    copy(saved = saved.map { if (it.title.key == title.key) it.copy(apps = apps) else it })

/** What changed for a saved title, if anything. */
fun SavedTitle.news(detail: Detail?, installed: Set<String>, today: LocalDate): String? {
    if (detail == null) return null
    val next = detail.next?.day()
    val last = detail.last?.day()
    val added = if (apps == null) null else detail.streaming(installed).firstOrNull { it.app !in apps }
    return when {
        next == today || last == today -> "New episode today"
        added != null -> "Now on ${added.name}"
        last != null && last < today && last >= today.minusDays(2) -> "New episode out"
        next == today.plusDays(1) -> "New episode tomorrow"
        else -> null
    }
}

fun String.day(): LocalDate? = try {
    LocalDate.parse(this)
} catch (_: DateTimeParseException) {
    null
}

/** One turn of the slideshow. */
data class Slide(val title: Title, val label: String, val badge: String? = null, val inPlex: Boolean = false)

/**
 * Saved titles with news come first. After that, of this week's titles the ones that can be
 * watched right away lead, with a saved one after every second of them.
 */
fun slides(
    trending: List<Title>, saved: List<SavedTitle>, known: Map<String, Detail>, inPlex: Set<String>,
    installed: Set<String>, today: LocalDate, count: Int = 12, festive: List<Title> = emptyList(), occasion: String = "",
): List<Slide> {
    fun slide(title: Title, label: String): Slide {
        if (title.key in inPlex) return Slide(title, label, "In your Plex", true)
        return Slide(title, label, known[title.key]?.streaming(installed)?.firstOrNull()?.let { "On ${it.name}" })
    }
    val (news, quiet) = saved.map { it to it.news(known[it.title.key], installed, today) }.partition { it.second != null }
    val kept = quiet.take(4).map { slide(it.first.title, "Saved for later") }
    val keys = saved.mapTo(HashSet()) { it.title.key }
    // Around a holiday its movies take turns with the rest: the user's own first, others every day.
    val fitting = festive.filter { it.key !in keys }.shuffled(Random(today.toEpochDay())).map { slide(it, occasion) }
        .sortedBy { if (it.inPlex) 0 else if (it.badge != null) 1 else 2 }.take(4)
    fitting.mapTo(keys) { it.title.key }
    val week = trending.filter { it.key !in keys }.map { slide(it, "Trending this week") }.sortedBy { it.badge == null }
    val extra = (0 until maxOf(fitting.size, kept.size)).flatMapTo(mutableListOf()) { listOfNotNull(fitting.getOrNull(it), kept.getOrNull(it)) }
    return buildList {
        news.forEach { (item, text) -> add(slide(item.title, text!!)) }
        if (fitting.isNotEmpty()) add(extra.removeAt(0))
        week.chunked(2).forEach { pair ->
            addAll(pair)
            if (extra.isNotEmpty()) add(extra.removeAt(0))
        }
        addAll(extra)
    }.take(count)
}

/** Ends at a sentence if a good part fits, or else after a whole word. */
fun shorten(text: String, max: Int): String {
    if (text.length <= max) return text
    val cut = text.take(max)
    val sentence = listOf(". ", "! ", "? ").maxOf { cut.lastIndexOf(it) }
    if (sentence > max / 2) return cut.take(sentence + 1)
    return cut.substringBeforeLast(' ').trimEnd(',', ';', ':', ' ', '-', '–', '—') + "…"
}
