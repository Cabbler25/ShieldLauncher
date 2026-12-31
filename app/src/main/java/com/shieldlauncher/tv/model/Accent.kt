package com.shieldlauncher.tv.model

const val DEFAULT_ACCENT: Int = 0xFF7BE04B.toInt()

/** Picks the dominant vivid hue of [pixels] (ARGB) and returns it at a readable brightness. */
fun accentOf(pixels: IntArray): Int {
    val weight = FloatArray(BINS)
    val red = FloatArray(BINS)
    val green = FloatArray(BINS)
    val blue = FloatArray(BINS)
    for (p in pixels) {
        if ((p ushr 24) < 128) continue
        val r = (p shr 16 and 255) / 255f
        val g = (p shr 8 and 255) / 255f
        val b = (p and 255) / 255f
        val max = maxOf(r, g, b)
        val chroma = max - minOf(r, g, b)
        if (max < 0.15f || chroma / max < 0.2f) continue
        val bin = (hue(r, g, b, max, chroma) * BINS).toInt().coerceIn(0, BINS - 1)
        weight[bin] += chroma
        red[bin] += r * chroma
        green[bin] += g * chroma
        blue[bin] += b * chroma
    }
    val best = weight.indices.maxByOrNull { weight[it] } ?: return NEUTRAL
    val w = weight[best]
    if (w <= pixels.size * 0.01f) return NEUTRAL
    val r = red[best] / w
    val g = green[best] / w
    val b = blue[best] / w
    val scale = 0.88f / maxOf(r, g, b)
    fun channel(v: Float) = (v * scale * 255).toInt().coerceIn(0, 255)
    return (255 shl 24) or (channel(r) shl 16) or (channel(g) shl 8) or channel(b)
}

/** Whether the picture is mostly white, like many TV banners. */
fun isGlaring(pixels: IntArray): Boolean = pixels.isNotEmpty() && pixels.count { p ->
    (p ushr 24) > 128 && (p shr 16 and 255) > 215 && (p shr 8 and 255) > 215 && (p and 255) > 215
} > pixels.size * 0.45f

private fun hue(r: Float, g: Float, b: Float, max: Float, chroma: Float): Float {
    val h = when (max) {
        r -> (g - b) / chroma
        g -> 2 + (b - r) / chroma
        else -> 4 + (r - g) / chroma
    } / 6f
    return if (h < 0) h + 1 else h
}

private const val BINS = 18
private const val NEUTRAL = 0xFF8FA3BF.toInt()
