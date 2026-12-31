package com.shieldlauncher.tv.model

import java.text.Normalizer

private val marks = Regex("\\p{Mn}+")

private fun normalize(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD).replace(marks, "").lowercase()

/** Lower is better; null means no match. */
internal fun matchScore(label: String, query: String): Int? {
    val name = normalize(label)
    val q = normalize(query).trim()
    if (q.isEmpty()) return null
    val words = name.split(' ', '-', ':', '.', '_').filter { it.isNotEmpty() }
    return when {
        name.startsWith(q) -> 0
        words.any { it.startsWith(q) } -> 1
        words.joinToString("") { it.take(1) }.startsWith(q) -> 2
        name.contains(q) -> 3
        q.length > 1 && isSubsequence(q.replace(" ", ""), name) -> 4
        else -> null
    }
}

private fun isSubsequence(q: String, name: String): Boolean {
    var i = 0
    for (c in name) if (i < q.length && q[i] == c) i++
    return i == q.length
}

fun searchApps(apps: Collection<AppEntry>, query: String): List<AppEntry> =
    apps.mapNotNull { app -> matchScore(app.label, query)?.let { it to app } }
        .sortedWith(compareBy({ it.first }, { it.second.label.lowercase() }))
        .map { it.second }

private val OPENING = Regex("(?:open|launch|start|go to)\\s+(.+)", RegexOption.IGNORE_CASE)
private val ASKING = Regex("(?:play|watch|find|show me|search for|look for)\\s+(.+)", RegexOption.IGNORE_CASE)

/** "Open Netflix" means the app and nothing else; a movie called "Open Season" is not one. */
fun appToOpen(said: String, apps: Collection<AppEntry>): AppEntry? {
    fun plain(text: String) = text.lowercase().filter(Char::isLetterOrDigit)
    val name = plain(OPENING.matchEntire(said.trim())?.groupValues?.get(1) ?: return null)
    return apps.firstOrNull { plain(it.label) == name }
}

/** "Watch Dune" is a search for "Dune". */
fun withoutCommand(said: String): String = ASKING.matchEntire(said.trim())?.groupValues?.get(1) ?: said.trim()
