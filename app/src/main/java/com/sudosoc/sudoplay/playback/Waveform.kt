package com.sudosoc.sudoplay.playback

import android.content.Context
import android.net.Uri
import kotlin.math.abs

/** The detailed picture of a song for the editor: the loudest value of many short slices (0..32767). */
object WaveDetail {
    /** About one slice per 25 ms, within limits that keep long recordings light. */
    fun bins(durationMs: Long): Int = (durationMs / 25).coerceIn(600, 12_000).toInt()

    /** [update] receives the growing picture a few times while the song is read. */
    fun read(ctx: Context, uri: Uri, durationMs: Long, cancelled: () -> Boolean, update: (IntArray, Float) -> Unit): IntArray {
        val out = IntArray(bins(durationMs))
        val total = durationMs.coerceAtLeast(1) * 1000
        var shown = 0L
        AudioRender.decode(ctx, uri, 0, Long.MAX_VALUE / 1000, cancelled) { pcm, rate, ch, atUs ->
            val frames = pcm.size / ch
            for (f in 0 until frames) {
                val us = atUs + f * 1_000_000L / rate
                val b = (us * out.size / total).toInt().coerceIn(0, out.size - 1)
                for (c in 0 until ch) { val v = abs(pcm[f * ch + c].toInt()); if (v > out[b]) out[b] = v }
            }
            if (atUs - shown > total / 12) { shown = atUs; update(out.copyOf(), (atUs.toFloat() / total).coerceIn(0f, 1f)) }
        }
        update(out.copyOf(), 1f)
        return out
    }

    /** The part of the song between the first and the last moment that is not silence; null when there is nothing to cut. */
    fun soundRange(peaks: IntArray, durationMs: Long): Pair<Long, Long>? {
        val loudest = peaks.maxOrNull() ?: return null
        if (loudest <= 0) return null
        // 2% of the loudest moment, and never below the noise of a quiet recording
        val floor = maxOf(loudest / 50, 120)
        val first = peaks.indexOfFirst { it > floor }
        val last = peaks.indexOfLast { it > floor }
        if (first < 0) return null
        val start = (first * durationMs / peaks.size - 100).coerceAtLeast(0)
        val end = ((last + 1) * durationMs / peaks.size + 200).coerceAtMost(durationMs)
        return if (start <= 150 && end >= durationMs - 300) null else start to end
    }
}
