package com.shieldlauncher.tv.model

import kotlinx.serialization.Serializable

/** What version 0.6.0 and earlier kept for every scene, such as Movie Night. */
@Serializable
data class Look(val favorites: List<String>, val wallpaper: String, val accent: Long)

private const val EVERYDAY = "everyday"

/** There is one home screen now: the one that used to be Everyday. */
fun Layout.withoutScenes(): Layout {
    val everyday = if (scene == EVERYDAY) null else looks[EVERYDAY]
    val plain = copy(scene = EVERYDAY, looks = emptyMap())
    return if (everyday == null) plain
    else plain.copy(favorites = everyday.favorites, prefs = prefs.copy(wallpaper = everyday.wallpaper, accent = everyday.accent))
}
