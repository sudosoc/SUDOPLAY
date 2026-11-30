@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.sudosoc.sudoplay.playback

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * A real crossfade: when a song reaches its last seconds, a second player takes over that ending and fades it out while the
 * main player (which owns the queue, the notification and the controls) already plays the next song and fades it in.
 */
class Crossfader(private val main: ExoPlayer, private val newTail: () -> ExoPlayer, private val gainFor: (String) -> Float, private val tailGain: (Float) -> Unit) {
    private var tail: ExoPlayer? = null
    private var readyFor: String? = null
    private var mixStart = 0L
    private var mixLen = 0L
    private var switching = false
    var mixing = false; private set
    /** Volume factors (0..1) for the main and the second player. */
    var mainMul = 1f; private set
    var tailMul = 0f; private set
    val tailPlayer: ExoPlayer? get() = tail

    /** Call often while playing. [lengthMs] 0 = crossfade is off. */
    fun tick(lengthMs: Long) {
        if (mixing) {
            val f = ((SystemClock.elapsedRealtime() - mixStart).toFloat() / mixLen).coerceIn(0f, 1f)
            val (up, down) = curves(f)
            mainMul = up; tailMul = down
            if (f >= 1f) cancel()
            return
        }
        val item = main.currentMediaItem
        if (item == null || !main.isPlaying || !eligible(lengthMs, main.duration, main.hasNextMediaItem(), main.repeatMode, main.pauseAtEndOfMediaItems, main.isCurrentMediaItemLive)) {
            if (readyFor != null) cancel()
            return
        }
        val remain = main.duration - main.currentPosition
        val id = item.mediaId
        if (remain > lengthMs && remain <= lengthMs + PREPARE_MS && readyFor != id) {
            val t = tail ?: newTail().also { tail = it }
            tailGain(gainFor(id))
            t.volume = 0f
            t.setMediaItem(item, main.duration - lengthMs)
            t.playbackParameters = main.playbackParameters
            t.skipSilenceEnabled = main.skipSilenceEnabled
            t.playWhenReady = false
            t.prepare()
            readyFor = id
        } else if (remain <= lengthMs && readyFor == id) {
            val t = tail ?: return
            if (t.playbackState != Player.STATE_READY) return          // not buffered in time: the songs simply follow each other
            mixing = true; mixLen = remain.coerceAtLeast(500); mixStart = SystemClock.elapsedRealtime()
            mainMul = 0f; tailMul = 1f
            t.play()
            switching = true
            main.seekToNextMediaItem()
            switching = false
        }
    }

    /** Something else moved the main player (skip, seek, pause, new queue): stop the second one at once. */
    fun cancel() {
        if (switching) return
        mixing = false; readyFor = null; mainMul = 1f; tailMul = 0f
        tail?.let { it.stop(); it.clearMediaItems() }
    }

    fun release() { tail?.release(); tail = null; readyFor = null; mixing = false }

    companion object {
        private const val PREPARE_MS = 5_000L

        /** Equal-power curves at progress [f]: (the incoming song, the outgoing one). */
        fun curves(f: Float): Pair<Float, Float> {
            val a = f.coerceIn(0f, 1f) * PI.toFloat() / 2f
            return sin(a) to cos(a)
        }

        fun eligible(lengthMs: Long, durationMs: Long, hasNext: Boolean, repeatMode: Int, stopsAtEnd: Boolean, live: Boolean): Boolean =
            lengthMs > 0 && durationMs != C.TIME_UNSET && durationMs > lengthMs * 3 && hasNext && repeatMode != Player.REPEAT_MODE_ONE && !stopsAtEnd && !live
    }
}
