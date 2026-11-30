@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.sudosoc.sudoplay.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Takes a steady background noise (fan, air conditioner, hiss, hum) out of a recording.
 *
 * The sound is cut into short overlapping frames. For every frequency the quietest level of the last couple of seconds is taken
 * to be the noise, and each frequency is turned down by how little it rises above that. A voice comes and goes, so it stays;
 * what never stops is lowered. Meant for speech: a long unchanging musical note looks like noise to it.
 *
 * One instance handles one stream. [process] hands back sound slightly later than it was given; [flush] returns the rest, so
 * that in total exactly as much comes out as went in, in step with it.
 */
class Denoiser(sampleRate: Int, private val channels: Int, level: Int) {
    private val n = if (sampleRate > 24_000) 1024 else 512
    private val hop = n / 4
    private val bins = n / 2 + 1
    private val window = FloatArray(n) { sqrt(0.5 - 0.5 * cos(2.0 * PI * it / n)).toFloat() }
    private val cosT = FloatArray(n / 2) { cos(-2.0 * PI * it / n).toFloat() }
    private val sinT = FloatArray(n / 2) { sin(-2.0 * PI * it / n).toFloat() }

    /** 1 light, 2 medium, 3 strong. May be changed while running. */
    @Volatile var level = level

    private val input = Array(channels) { FloatArray(n) }
    private val overlap = Array(channels) { FloatArray(n) }
    private val re = Array(channels) { FloatArray(n) }
    private val im = Array(channels) { FloatArray(n) }
    private var filled = n - hop
    private var skip = n - hop          // the silence put in front of the first frame is not handed out
    private var owed = 0L               // frames taken in and not yet handed out

    // the noise estimate: the minimum of the smoothed level over a few short stretches
    private val smooth = FloatArray(bins)
    private val current = FloatArray(bins) { Float.MAX_VALUE }
    private val stretches = Array(STRETCHES) { FloatArray(bins) { Float.MAX_VALUE } }
    private val past = FloatArray(bins) { Float.MAX_VALUE }
    private var inStretch = 0
    private var nextStretch = 0
    private var heard = false
    private var frames = 0              // since the start or the last jump
    private val stretchFrames = maxOf(1, (WINDOW_SECONDS * sampleRate / hop / STRETCHES).toInt())
    private val clean = FloatArray(bins)
    private val gain = FloatArray(bins) { 1f }

    private var out = ShortArray(0)
    private var size = 0

    /** Interleaved 16-bit sound in, cleaned sound out (possibly shorter or longer than this block). */
    fun process(samples: ShortArray, count: Int = samples.size): ShortArray {
        size = 0
        val frames = count / channels
        owed += frames
        for (f in 0 until frames) {
            for (c in 0 until channels) input[c][filled] = samples[f * channels + c].toFloat()
            if (++filled == n) frame()
        }
        return out.copyOf(size)
    }

    /** Whatever is still inside. */
    fun flush(): ShortArray {
        size = 0
        while (owed > 0) {
            for (c in 0 until channels) input[c][filled] = 0f
            if (++filled == n) frame()
        }
        return out.copyOf(size)
    }

    /** Starts a new stretch of sound (after a jump) while keeping what was learnt about the noise. */
    fun restart() {
        for (c in 0 until channels) { input[c].fill(0f); overlap[c].fill(0f) }
        clean.fill(0f); gain.fill(1f)
        filled = n - hop; skip = n - hop; owed = 0; frames = 0
    }

    private fun frame() {
        for (c in 0 until channels) {
            for (i in 0 until n) { re[c][i] = input[c][i] * window[i]; im[c][i] = 0f }
            fft(re[c], im[c], false)
        }
        gains()
        for (c in 0 until channels) {
            val r = re[c]; val m = im[c]
            for (k in 0 until bins) {
                r[k] *= gain[k]; m[k] *= gain[k]
                if (k in 1 until n / 2) { r[n - k] = r[k]; m[n - k] = -m[k] }
            }
            fft(r, m, true)
            // windows overlapping four times add up to two
            for (i in 0 until n) overlap[c][i] += r[i] * window[i] * 0.5f
        }
        val dropped = minOf(skip, hop)
        skip -= dropped
        val give = minOf((hop - dropped).toLong(), owed).toInt()
        if (give > 0) {
            val need = size + give * channels
            if (out.size < need) out = out.copyOf(maxOf(need, out.size * 2))
            for (i in dropped until dropped + give) for (c in 0 until channels) out[size++] = overlap[c][i].roundToInt().coerceIn(-32768, 32767).toShort()
            owed -= give
        }
        for (c in 0 until channels) {
            System.arraycopy(overlap[c], hop, overlap[c], 0, n - hop); overlap[c].fill(0f, n - hop, n)
            System.arraycopy(input[c], hop, input[c], 0, n - hop)
        }
        filled = n - hop
    }

    /** How much of each frequency to keep. */
    private fun gains() {
        val power = FloatArray(bins)
        var total = 0f
        for (k in 0 until bins) {
            var r = 0f; var m = 0f
            for (c in 0 until channels) { r += re[c][k]; m += im[c][k] }
            r /= channels; m /= channels
            power[k] = r * r + m * m
            total += power[k]
        }
        // The first frames are partly the silence put in front, and silence before any sound says nothing about the room.
        // Silence later on does: a recording that goes completely quiet between words has no noise to take out.
        if (++frames >= n / hop && (heard || total / bins > SILENCE)) {
            for (k in 0 until bins) {
                smooth[k] = if (heard) 0.8f * smooth[k] + 0.2f * power[k] else power[k]
                if (smooth[k] < current[k]) current[k] = smooth[k]
            }
            heard = true
            if (++inStretch >= stretchFrames) {
                current.copyInto(stretches[nextStretch])
                nextStretch = (nextStretch + 1) % STRETCHES
                for (k in 0 until bins) { var least = Float.MAX_VALUE; for (s in stretches) if (s[k] < least) least = s[k]; past[k] = least }
                smooth.copyInto(current)
                inStretch = 0
            }
        }
        if (!heard) return
        val i = (level - 1).coerceIn(0, 2)
        val over = OVER[i]; val floor = FLOOR[i]
        val raw = FloatArray(bins)
        for (k in 0 until bins) {
            val noise = maxOf(minOf(current[k], past[k]) * over, 1f)
            val after = power[k] / noise
            // leaning on the previous frame keeps the leftover noise from turning into chirps
            val before = 0.96f * clean[k] / noise + 0.04f * maxOf(after - 1f, 0f)
            val g = maxOf(before / (1f + before), floor)
            raw[k] = g
            clean[k] = g * g * power[k]
        }
        for (k in 0 until bins) {
            val near = (raw[maxOf(k - 1, 0)] + raw[k] * 2 + raw[minOf(k + 1, bins - 1)]) / 4
            gain[k] = maxOf(near, floor)
        }
    }

    private fun fft(r: FloatArray, m: FloatArray, inverse: Boolean) {
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j or bit
            if (i < j) { val a = r[i]; r[i] = r[j]; r[j] = a; val b = m[i]; m[i] = m[j]; m[j] = b }
        }
        var len = 2
        while (len <= n) {
            val step = n / len
            var start = 0
            while (start < n) {
                for (k in 0 until len / 2) {
                    val wr = cosT[k * step]; val wi = if (inverse) -sinT[k * step] else sinT[k * step]
                    val a = start + k; val b = a + len / 2
                    val tr = r[b] * wr - m[b] * wi; val ti = r[b] * wi + m[b] * wr
                    r[b] = r[a] - tr; m[b] = m[a] - ti; r[a] += tr; m[a] += ti
                }
                start += len
            }
            len = len shl 1
        }
        if (inverse) for (i in 0 until n) { r[i] /= n; m[i] /= n }
    }

    companion object {
        val LEVELS = listOf("Off", "Light", "Medium", "Strong")
        private const val STRETCHES = 8
        private const val WINDOW_SECONDS = 2.0f
        private const val SILENCE = 4f
        /** The minimum sits under the average noise level; these make up for it, harder at higher levels. */
        private val OVER = floatArrayOf(1.8f, 2.6f, 3.6f)
        /** The most a frequency is turned down: about 10, 18 and 28 dB. */
        private val FLOOR = floatArrayOf(0.32f, 0.125f, 0.04f)
    }
}

/** The same noise removal inside the preview player. [level] 0 passes the sound through untouched. */
class DenoiseProcessor(private val level: () -> Int) : BaseAudioProcessor() {
    private var denoiser: Denoiser? = null
    private var active = false

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount !in 1..2) return AudioProcessor.AudioFormat.NOT_SET
        denoiser = Denoiser(inputAudioFormat.sampleRate, inputAudioFormat.channelCount, 2)
        active = false
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytes = inputBuffer.remaining()
        if (bytes == 0) return
        val sb = inputBuffer.order(ByteOrder.nativeOrder()).asShortBuffer()
        val data = ShortArray(sb.remaining())
        sb.get(data)
        inputBuffer.position(inputBuffer.limit())
        val wanted = level()
        val d = denoiser
        if (wanted <= 0 || d == null) { active = false; emit(data); return }
        if (!active) { d.restart(); active = true }
        d.level = wanted
        emit(d.process(data))
    }

    override fun onQueueEndOfStream() { if (active) denoiser?.let { emit(it.flush()); active = false } }
    override fun onFlush() { active = false }
    override fun onReset() { denoiser = null; active = false }

    private fun emit(samples: ShortArray) {
        if (samples.isEmpty()) return
        val out = replaceOutputBuffer(samples.size * 2)
        out.asShortBuffer().put(samples)
        out.position(0); out.limit(samples.size * 2)
    }
}
