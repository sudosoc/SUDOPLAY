@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.sudosoc.sudoplay.playback

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import com.sudosoc.sudoplay.data.FxState
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/** What one [FxProcessor] should do to the sound. The player's lives in [FxBus]; the audio editor makes its own. */
open class FxParams {
    /** Extra linear gain applied before the limiter (the editor's volume and fade preview). */
    @Volatile var outGain = 1f
    @Volatile var enabled = false
    @Volatile var widthOn = false
    @Volatile var width = 1f
    @Volatile var reverbOn = false
    @Volatile var room = 0.5f
    @Volatile var damp = 0.4f
    @Volatile var reverbMix = 0.25f
    @Volatile var echoOn = false
    @Volatile var echoMs = 320
    @Volatile var echoFb = 0.35f
    @Volatile var echoMix = 0.3f
    @Volatile var balance = 0f
    @Volatile var swap = false
    @Volatile var compOn = false
    @Volatile var compAmt = 0.5f

    @Volatile var pOn = false
    @Volatile var pf = IntArray(FxState.BANDS) { FxState.DEFAULT_PF[it] }
    @Volatile var pg = IntArray(FxState.BANDS)
    @Volatile var pq = IntArray(FxState.BANDS) { 10 }
    @Volatile var pt = IntArray(FxState.BANDS)
    @Volatile var pe = BooleanArray(FxState.BANDS) { true }
    @Volatile var pPre = 1f            // linear "auto headroom" gain in front of the EQ
    @Volatile var limiter = true
    @Volatile var pVersion = 0

    /** Loudness-normalisation gain (linear) the processor glides towards. */
    @Volatile var targetGain = 1f

    fun set(s: FxState) {
        enabled = s.enabled
        widthOn = s.widthOn; width = s.width / 100f
        reverbOn = s.reverbOn; room = s.room / 100f; damp = s.damp / 100f; reverbMix = s.reverbMix / 100f
        echoOn = s.echoOn; echoMs = s.echoMs; echoFb = s.echoFb / 100f; echoMix = s.echoMix / 100f
        pOn = s.pOn; pf = s.pf.toIntArray(); pg = s.pg.toIntArray(); pq = s.pq.toIntArray(); pt = s.pt.toIntArray(); pe = s.pe.toBooleanArray()
        pPre = if (s.pAuto && s.pOn) 10.0.pow(-com.sudosoc.sudoplay.data.Biquad.peakBoostDb(s) / 20.0).toFloat() else 1f
        limiter = s.limiter; pVersion++
        balance = if (s.balOn) s.balance / 100f else 0f; swap = s.balOn && s.swapCh; compOn = s.compOn; compAmt = s.compAmt / 100f
    }
}

/** Parameters + analysis results shared between the audio thread and the UI (same process). */
object FxBus : FxParams() {
    const val BANDS = 32

    @Volatile var levels = FloatArray(BANDS)
    @Volatile var lastUpdate = 0L
    /** Per-song loudness gains found by the analyser (dB, by media id). */
    val gains = java.util.concurrent.ConcurrentHashMap<String, Float>()
    /** Last 256 mono samples, for the oscilloscope view. */
    @Volatile var scope = FloatArray(256)
}

/**
 * Pass-through PCM processor (16-bit, mono/stereo) that adds stereo width, a Schroeder-style reverb and a feedback echo,
 * and feeds a 1024-point FFT so the UI can show the live spectrum. No permissions needed.
 */
class FxProcessor(
    /** False for the crossfade's second player: it must not drive the visualisers. */
    private val analyse: Boolean = true,
    private val params: FxParams = FxBus,
) : BaseAudioProcessor() {
    /** The second player keeps the loudness gain of the song it is finishing. */
    @Volatile var fixedGain: Float? = null
    private class Comb(len: Int) { val buf = FloatArray(len.coerceAtLeast(8)); var idx = 0; var store = 0f }
    private class Allpass(len: Int) { val buf = FloatArray(len.coerceAtLeast(8)); var idx = 0 }

    private var sr = 44100
    private var ch = 2
    private var echoL = FloatArray(1)
    private var echoR = FloatArray(1)
    private var wp = 0
    private var combL = emptyArray<Comb>()
    private var combR = emptyArray<Comb>()
    private var apL = emptyArray<Allpass>()
    private var apR = emptyArray<Allpass>()

    // parametric EQ: 10 biquads (RBJ cookbook), transposed direct form II in double precision, per channel
    private val nb = FxState.BANDS
    private val bq = Array(nb) { DoubleArray(5) }              // b0 b1 b2 a1 a2
    private val bz = Array(2) { Array(nb) { DoubleArray(2) } } // z1 z2
    private var live = IntArray(0)                              // indices of bands that actually do something
    private var bqVersion = -1
    private fun updateBiquads() {
        val f = params.pf; val g = params.pg; val q = params.pq; val t = params.pt; val e = params.pe
        val on = ArrayList<Int>()
        for (i in 0 until nb) {
            if (!com.sudosoc.sudoplay.data.Biquad.active(t[i], e[i], g[i])) continue
            val c = com.sudosoc.sudoplay.data.Biquad.coefs(t[i], f[i].toDouble(), g[i] / 10.0, q[i] / 10.0, sr.toDouble())
            for (k in 0 until 5) bq[i][k] = c[k]
            on.add(i)
        }
        live = on.toIntArray()
        bqVersion = params.pVersion
    }
    private fun biquad(c: Int, x0: Float): Float {
        var x = x0.toDouble()
        for (i in live) {
            val k = bq[i]; val z = bz[c][i]
            val y = k[0] * x + z[0]
            z[0] = k[1] * x - k[3] * y + z[1]
            z[1] = k[2] * x - k[4] * y
            x = y
        }
        return x.toFloat()
    }

    private var curGain = 1f
    private var env = 0f
    private val scopeBuf = FloatArray(256)
    private var scopeIdx = 0
    private val ring = FloatArray(N)
    private var rp = 0
    private val re = FloatArray(N)
    private val im = FloatArray(N)
    private val win = FloatArray(N) { (0.5 - 0.5 * cos(2.0 * PI * it / (N - 1))).toFloat() }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount !in 1..2) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        sr = inputAudioFormat.sampleRate
        ch = inputAudioFormat.channelCount
        val sc = sr / 44100f
        echoL = FloatArray(sr + 1); echoR = FloatArray(sr + 1); wp = 0
        val combLens = intArrayOf(1116, 1188, 1277, 1356)
        val apLens = intArrayOf(556, 441)
        combL = Array(4) { Comb((combLens[it] * sc).toInt()) }
        combR = Array(4) { Comb(((combLens[it] + 23) * sc).toInt()) }
        apL = Array(2) { Allpass((apLens[it] * sc).toInt()) }
        apR = Array(2) { Allpass(((apLens[it] + 23) * sc).toInt()) }
        return inputAudioFormat
    }

    override fun onFlush() {
        echoL.fill(0f); echoR.fill(0f); wp = 0
        combL.forEach { it.buf.fill(0f); it.idx = 0; it.store = 0f }
        combR.forEach { it.buf.fill(0f); it.idx = 0; it.store = 0f }
        apL.forEach { it.buf.fill(0f); it.idx = 0 }
        apR.forEach { it.buf.fill(0f); it.idx = 0 }
        rp = 0
        env = 0f
        fixedGain?.let { curGain = it }
        bz.forEach { ch2 -> ch2.forEach { it.fill(0.0) } }
        bqVersion = -1
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val n = inputBuffer.remaining()
        if (n == 0) return
        val inB = inputBuffer.duplicate().order(ByteOrder.nativeOrder())
        val out = replaceOutputBuffer(n)
        val frames = n / (2 * ch)

        val on = params.enabled
        val wOn = on && params.widthOn && ch == 2
        val width = params.width
        val rOn = on && params.reverbOn
        val fb = 0.70f + 0.26f * params.room
        val damp = 0.05f + 0.6f * params.damp
        val rm = params.reverbMix
        val eOn = on && params.echoOn
        val delay = (params.echoMs * sr / 1000).coerceIn(1, echoL.size - 1)
        val efb = params.echoFb
        val emix = params.echoMix
        val bal = params.balance
        val lGain = if (on && bal > 0f) 1f - bal else 1f
        val rGain = if (on && bal < 0f) 1f + bal else 1f
        val swap = on && params.swap && ch == 2
        val cOn = on && params.compOn
        val camt = params.compAmt
        val thr = 0.55f - 0.45f * camt
        val ratio = 2f + 8f * camt
        val makeup = 1f / (thr + (1f - thr) / ratio)
        val tgt = fixedGain ?: params.targetGain
        val gainOut = params.outGain
        val pEq = on && params.pOn
        val pre = params.pPre
        val lim = params.limiter
        if (pEq && bqVersion != params.pVersion) updateBiquads()

        var pos = inB.position()
        for (f in 0 until frames) {
            var l = inB.getShort(pos) / 32768f; pos += 2
            var r = l
            if (ch == 2) { r = inB.getShort(pos) / 32768f; pos += 2 }

            // loudness normalisation glides to its target so a late analysis result never clicks
            curGain += (tgt - curGain) * 0.0008f
            l *= curGain; r *= curGain

            if (pEq) { l *= pre; r *= pre; l = biquad(0, l); r = if (ch == 2) biquad(1, r) else l }

            if (swap) { val tmp = l; l = r; r = tmp }
            if (ch == 2) { l *= lGain; r *= rGain }

            if (cOn) {
                val lvl = maxOf(abs(l), abs(r))
                env += (lvl - env) * (if (lvl > env) 0.02f else 0.0004f)
                val g = if (env > thr) (thr + (env - thr) / ratio) / env else 1f
                val k = g * (if (env > thr) makeup else 1f + (makeup - 1f) * 0.6f)
                l *= k; r *= k
            }

            if (wOn) {
                val m = (l + r) * 0.5f
                val s = (l - r) * 0.5f * width
                l = m + s; r = m - s
            }

            // echo (the delay line always runs so toggling it never plays stale audio)
            val rpos = (wp - delay + echoL.size) % echoL.size
            val dl = echoL[rpos]
            val dr = echoR[rpos]
            echoL[wp] = l + (if (eOn) efb * dl else 0f)
            echoR[wp] = r + (if (eOn) efb * dr else 0f)
            if (++wp >= echoL.size) wp = 0
            if (eOn) { l += emix * dl; r += emix * dr }

            if (rOn) {
                val inp = (l + r) * 0.5f * 0.07f
                var wl = 0f
                var wr = 0f
                for (c in combL) {
                    val o = c.buf[c.idx]; c.store = o * (1f - damp) + c.store * damp
                    c.buf[c.idx] = inp + c.store * fb; if (++c.idx >= c.buf.size) c.idx = 0; wl += o
                }
                for (c in combR) {
                    val o = c.buf[c.idx]; c.store = o * (1f - damp) + c.store * damp
                    c.buf[c.idx] = inp + c.store * fb; if (++c.idx >= c.buf.size) c.idx = 0; wr += o
                }
                for (a in apL) { val b = a.buf[a.idx]; val o = -wl + b; a.buf[a.idx] = wl + b * 0.5f; if (++a.idx >= a.buf.size) a.idx = 0; wl = o }
                for (a in apR) { val b = a.buf[a.idx]; val o = -wr + b; a.buf[a.idx] = wr + b * 0.5f; if (++a.idx >= a.buf.size) a.idx = 0; wr = o }
                l = l * (1f - 0.25f * rm) + wl * rm
                r = r * (1f - 0.25f * rm) + wr * rm
            }

            if (gainOut != 1f) { l *= gainOut; r *= gainOut }
            if (lim) { l = softClip(l); r = softClip(r) }
            ring[rp] = (l + r) * 0.5f
            if (analyse && (rp and 7) == 0) { scopeBuf[scopeIdx] = ring[rp]; if (++scopeIdx >= scopeBuf.size) { scopeIdx = 0; FxBus.scope = scopeBuf.copyOf() } }
            if (++rp >= N) { rp = 0; analyze() }

            out.putShort((l * 32767f).toInt().coerceIn(-32768, 32767).toShort())
            if (ch == 2) out.putShort((r * 32767f).toInt().coerceIn(-32768, 32767).toShort())
        }
        inputBuffer.position(inputBuffer.limit())
        out.flip()
    }

    private fun softClip(x: Float): Float = when {
        x > 0.92f -> 0.92f + 0.08f * tanh((x - 0.92f) / 0.08f)
        x < -0.92f -> -0.92f - 0.08f * tanh((-x - 0.92f) / 0.08f)
        else -> x
    }

    private fun analyze() {
        if (!analyse) return
        for (i in 0 until N) { re[i] = ring[i] * win[i]; im[i] = 0f }
        fft()
        val bands = FxBus.BANDS
        val res = FloatArray(bands)
        val binHz = sr / N.toFloat()
        for (b in 0 until bands) {
            val f0 = 40f * (16000f / 40f).pow(b / bands.toFloat())
            val f1 = 40f * (16000f / 40f).pow((b + 1) / bands.toFloat())
            val i0 = (f0 / binHz).toInt().coerceIn(1, N / 2 - 1)
            val i1 = (f1 / binHz).toInt().coerceIn(i0, N / 2 - 1)
            var m = 0f
            for (i in i0..i1) { val mag = sqrt(re[i] * re[i] + im[i] * im[i]); if (mag > m) m = mag }
            val db = 20f * log10(m / 256f + 1e-6f) + b * 0.55f
            res[b] = ((db + 72f) / 60f).coerceIn(0f, 1f)
        }
        FxBus.levels = res
        FxBus.lastUpdate = SystemClock.elapsedRealtime()
    }

    private fun fft() {
        var j = 0
        for (i in 1 until N) {
            var bit = N shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { val tr = re[i]; re[i] = re[j]; re[j] = tr; val ti = im[i]; im[i] = im[j]; im[j] = ti }
        }
        var len = 2
        while (len <= N) {
            val ang = (-2.0 * PI / len)
            val wlr = cos(ang).toFloat(); val wli = sin(ang).toFloat()
            var i = 0
            while (i < N) {
                var wr = 1f; var wi = 0f
                val half = len / 2
                for (k in 0 until half) {
                    val a = i + k; val b = a + half
                    val vr = re[b] * wr - im[b] * wi
                    val vi = re[b] * wi + im[b] * wr
                    re[b] = re[a] - vr; im[b] = im[a] - vi
                    re[a] += vr; im[a] += vi
                    val nwr = wr * wlr - wi * wli
                    wi = wr * wli + wi * wlr
                    wr = nwr
                }
                i += len
            }
            len = len shl 1
        }
    }

    private companion object { const val N = 1024 }
}
