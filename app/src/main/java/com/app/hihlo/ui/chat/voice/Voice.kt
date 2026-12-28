package com.app.hihlo.ui.chat.voice

import com.app.hihlo.model.chat.Messages
import java.util.Locale
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.random.Random

/** Loudness and length of a voice message. A level is 0 (silence) to [MAX_LEVEL]. */
object Voice {
    const val MAX_LEVEL = 9
    /** Bars that go with a sent message; the other phone draws the same ones. */
    private const val SENT_LEVELS = 50
    private const val QUIET_DB = -42.0
    private const val LOUD_DB = -8.0

    /** From MediaRecorder.getMaxAmplitude. */
    fun level(amplitude: Int): Int {
        if (amplitude <= 0) return 0
        val db = 20 * log10(amplitude / 32767.0)
        return ((db - QUIET_DB) / (LOUD_DB - QUIET_DB) * MAX_LEVEL).toInt().coerceIn(0, MAX_LEVEL)
    }

    /** [levels] as exactly [count] bars: the middle of each part, or bars repeated when there are too few. */
    fun fit(levels: List<Int>, count: Int): List<Int> {
        if (levels.isEmpty()) return List(count) { 0 }
        return List(count) { i ->
            val from = i * levels.size / count
            val to = maxOf(from + 1, (i + 1) * levels.size / count)
            levels.subList(from, to).average().roundToInt()
        }
    }

    /** The "waveform" field of a message: one digit for each bar. */
    fun encode(levels: List<Int>) = fit(levels, minOf(SENT_LEVELS, levels.size)).joinToString("")

    /** Messages of older app versions have no waveform: they get bars that are always the same for a message. */
    fun levels(message: Messages): List<Int> {
        val sent = message.waveform.orEmpty()
        if (sent.isNotEmpty() && sent.all { it in '0'..'9' }) return sent.map { it - '0' }
        val random = Random(message.messageId.hashCode())
        return List(34) { if (it < 2 || it > 31) 1 else random.nextInt(4, MAX_LEVEL + 1) }
    }

    /** "0:08" */
    fun length(ms: Long): String = (ms / 1000).let { String.format(Locale.US, "%d:%02d", it / 60, it % 60) }

    /** The "duration" field, "00:08", which older app versions show as it is. */
    fun durationField(ms: Long): String = (ms / 1000).let { String.format(Locale.US, "%02d:%02d", it / 60, it % 60) }

    fun durationMs(message: Messages): Long =
        message.duration.orEmpty().split(":").fold(0L) { sum, part -> sum * 60 + (part.trim().toLongOrNull() ?: 0L) } * 1000
}
