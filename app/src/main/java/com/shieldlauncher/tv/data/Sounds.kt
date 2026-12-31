package com.shieldlauncher.tv.data

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.SystemClock
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** Quiet clicks, made here rather than shipped as files. Nothing is loaded while they are off. */
class Sounds(private val context: Context) {
    private var pool: SoundPool? = null
    private var move = 0
    private var select = 0
    private var back = 0

    /** Set on each key press, so focus that moves by itself stays silent. */
    var lastKey = 0L

    fun enable(on: Boolean) {
        if (on == (pool != null)) return
        if (!on) {
            pool?.release()
            pool = null
            return
        }
        val fresh = SoundPool.Builder().setMaxStreams(3).setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        ).build()
        try {
            move = fresh.load(tone("move", 880.0, 0.035), 1)
            select = fresh.load(tone("select", 587.0, 0.09), 1)
            back = fresh.load(tone("back", 392.0, 0.08), 1)
            pool = fresh
        } catch (_: IOException) {
            fresh.release() // no space for a few kilobytes; stay silent
        }
    }

    fun move() {
        if (SystemClock.uptimeMillis() - lastKey < 300) play(move, 0.22f)
    }

    fun select() = play(select, 0.35f)
    fun back() = play(back, 0.3f)

    private fun play(sound: Int, volume: Float) {
        pool?.play(sound, volume, volume, 1, 0, 1f)
    }

    /** A soft, quickly fading note as a WAV file. */
    private fun tone(name: String, pitch: Double, seconds: Double): String {
        val rate = 44_100
        val count = (rate * seconds).toInt()
        val out = ByteArrayOutputStream()
        fun int(value: Int, bytes: Int) = repeat(bytes) { out.write(value shr (8 * it) and 255) }
        out.write("RIFF".toByteArray()); int(36 + count * 2, 4)
        out.write("WAVEfmt ".toByteArray()); int(16, 4); int(1, 2); int(1, 2); int(rate, 4); int(rate * 2, 4); int(2, 2); int(16, 2)
        out.write("data".toByteArray()); int(count * 2, 4)
        for (i in 0 until count) {
            val t = i / rate.toDouble()
            val attack = minOf(1.0, t / 0.003)
            val value = sin(2 * PI * pitch * t) + 0.25 * sin(4 * PI * pitch * t)
            int((value * attack * exp(-t * 5 / seconds) * 12_000).toInt(), 2)
        }
        val file = File(context.cacheDir, "sound-$name.wav")
        file.writeBytes(out.toByteArray())
        return file.path
    }
}
