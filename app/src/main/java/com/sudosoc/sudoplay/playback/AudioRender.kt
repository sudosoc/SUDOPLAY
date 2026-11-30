@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.sudosoc.sudoplay.playback

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import com.sudosoc.sudoplay.data.EditSpec
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

/** Where finished 16-bit PCM goes: an AAC file, a WAV file, or a test. */
interface PcmSink {
    fun start(sampleRate: Int, channels: Int)
    fun write(samples: ShortArray, count: Int)
    fun finish()
    /** Release everything without caring whether the file is complete. */
    fun abort() {}
}

/**
 * The editor's sound chain, the same order the player uses for its preview: effects first, then speed / pitch, then the fades.
 * Feed it the selected part of a song as 16-bit PCM and it writes the finished sound, so every effect ends up inside the file.
 */
class EditChain(private val spec: EditSpec, sampleRate: Int, private val channels: Int, private val sink: PcmSink) {
    private val fx = FxProcessor(analyse = false, params = FxParams().also { p -> p.set(spec.fx); p.outGain = spec.gain(); p.targetGain = 1f })
        .also { it.fixedGain = 1f }
    private val sonic: SonicAudioProcessor?
    private val outRate: Int
    private val inRate = sampleRate
    /** Frames the finished file should have (the echo / reverb tail included), used to place the fade-out. */
    private var expected = 0L
    private var written = 0L

    init {
        val format = AudioProcessor.AudioFormat(sampleRate, channels, C.ENCODING_PCM_16BIT)
        check(fx.configure(format) != AudioProcessor.AudioFormat.NOT_SET) { "Unsupported audio format" }
        fx.flush()
        // AAC encoders stop at 48 kHz: higher-resolution songs are converted down
        outRate = if (sampleRate > 48_000) 48_000 else sampleRate
        sonic = if (spec.speed != 1f || spec.pitchSemi != 0 || outRate != sampleRate) SonicAudioProcessor().also {
            it.setSpeed(spec.speed); it.setPitch(spec.pitchRatio()); it.setOutputSampleRateHz(outRate); it.configure(format); it.flush()
        } else null
        expected = spec.outputMs() * outRate / 1000
        sink.start(outRate, channels)
    }

    fun feed(samples: ShortArray, count: Int) {
        if (count <= 0) return
        val buf = ByteBuffer.allocateDirect(count * 2).order(ByteOrder.nativeOrder())
        buf.asShortBuffer().put(samples, 0, count)
        fx.queueInput(buf)
        afterFx(fx.output)
    }

    private fun afterFx(b: ByteBuffer) {
        val s = sonic ?: return emit(b)
        // the processor may take the input in pieces
        while (b.hasRemaining()) { val before = b.remaining(); s.queueInput(b); emit(s.output); if (b.remaining() == before) break }
        emit(s.output)
    }

    private fun emit(b: ByteBuffer) {
        if (!b.hasRemaining()) return
        val sb = b.order(ByteOrder.nativeOrder()).asShortBuffer()
        val out = ShortArray(sb.remaining())
        sb.get(out)
        b.position(b.limit())
        val frames = out.size / channels
        if (spec.fadeInMs > 0 || spec.fadeOutMs > 0) for (f in 0 until frames) {
            val g = spec.fade((written + f) * 1000 / outRate)
            if (g != 1f) for (c in 0 until channels) out[f * channels + c] = (out[f * channels + c] * g).roundToInt().toShort()
        }
        written += frames
        sink.write(out, out.size)
    }

    fun finish() {
        // let the echo and the reverb die away instead of cutting them
        var left = spec.tailMs() * inRate / 1000 * channels
        val silence = ShortArray(4096 * channels)
        while (left > 0) { val n = minOf(left, silence.size.toLong()).toInt(); feed(silence, n); left -= n }
        sonic?.let { s -> s.queueEndOfStream(); var guard = 0; while (!s.isEnded && guard++ < 10_000) emit(s.output) }
        sink.finish()
    }

    val progressFrames: Long get() = written
    /** Length of what was written. */
    val outputMs: Long get() = written * 1000 / outRate
}

/** Plain, lossless WAV. */
class WavSink(private val file: File) : PcmSink {
    private var out: RandomAccessFile? = null
    private var rate = 0
    private var ch = 0
    private var bytes = 0L

    override fun start(sampleRate: Int, channels: Int) {
        rate = sampleRate; ch = channels
        out = RandomAccessFile(file, "rw").also { it.setLength(0); it.write(ByteArray(44)) }
    }

    override fun write(samples: ShortArray, count: Int) {
        val b = ByteBuffer.allocate(count * 2).order(ByteOrder.LITTLE_ENDIAN)
        b.asShortBuffer().put(samples, 0, count)
        out!!.write(b.array()); bytes += count * 2L
        check(bytes < 0xFFFF0000L) { "Too long for a WAV file" }
    }

    override fun finish() {
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()).putInt((bytes + 36).toInt()).put("WAVE".toByteArray())
        h.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(ch.toShort()).putInt(rate).putInt(rate * ch * 2).putShort((ch * 2).toShort()).putShort(16)
        h.put("data".toByteArray()).putInt(bytes.toInt())
        out!!.seek(0); out!!.write(h.array()); abort()
    }

    override fun abort() { runCatching { out?.close() }; out = null }
}

/** AAC in an .m4a file: plays in every music player. */
class AacSink(private val file: File, private val bitrate: Int = 256_000) : PcmSink {
    private var codec: MediaCodec? = null
    private var muxer: MediaMuxer? = null
    private var track = -1
    private var muxing = false
    private var rate = 0
    private var ch = 2
    private var framesIn = 0L
    private val info = MediaCodec.BufferInfo()

    override fun start(sampleRate: Int, channels: Int) {
        rate = sampleRate; ch = channels
        val f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            // low sample rates cannot carry a high bit rate
            setInteger(MediaFormat.KEY_BIT_RATE, minOf(bitrate, sampleRate * channels * 4).coerceAtLeast(32_000))
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
        }
        codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).also { it.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); it.start() }
        muxer = MediaMuxer(file.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    }

    override fun write(samples: ShortArray, count: Int) {
        val c = codec!!
        var off = 0
        var stuck = 0
        while (off < count) {
            val i = c.dequeueInputBuffer(10_000)
            if (i >= 0) {
                val buf = c.getInputBuffer(i)!!
                buf.clear()
                buf.order(ByteOrder.nativeOrder())
                val n = minOf(count - off, buf.remaining() / 2 / ch * ch)
                buf.asShortBuffer().put(samples, off, n)
                c.queueInputBuffer(i, 0, n * 2, framesIn * 1_000_000L / rate, 0)
                framesIn += n / ch; off += n; stuck = 0
            } else check(stuck++ < 1000) { "The audio encoder stopped responding" }
            drain(false)
        }
    }

    private fun drain(end: Boolean) {
        val c = codec!!
        val m = muxer!!
        var stuck = 0
        while (true) {
            val i = c.dequeueOutputBuffer(info, if (end) 10_000 else 0)
            when {
                i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> { track = m.addTrack(c.outputFormat); m.start(); muxing = true }
                i >= 0 -> {
                    val out = c.getOutputBuffer(i)!!
                    if (info.size > 0 && muxing && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) m.writeSampleData(track, out, info)
                    c.releaseOutputBuffer(i, false)
                    stuck = 0
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
                else -> { if (!end) return; check(stuck++ < 1000) { "The audio encoder stopped responding" } }
            }
        }
    }

    override fun finish() {
        val c = codec!!
        var i = c.dequeueInputBuffer(10_000); var tries = 0
        while (i < 0) { drain(false); check(tries++ < 1000) { "The audio encoder stopped responding" }; i = c.dequeueInputBuffer(10_000) }
        c.queueInputBuffer(i, 0, 0, framesIn * 1_000_000L / rate, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        drain(true)
        muxer!!.stop()
        abort()
    }

    override fun abort() {
        runCatching { codec?.stop() }; runCatching { codec?.release() }; codec = null
        runCatching { muxer?.release() }; muxer = null
    }
}

/**
 * Lowers what both stereo channels share (usually the lead voice) and keeps what differs between them,
 * giving the bass and the very top back so the music does not turn thin. Mono sound is left alone.
 */
class VocalCut(sampleRate: Int) {
    private val lowK = (1.0 - exp(-2.0 * PI * 160.0 / sampleRate)).toFloat()
    private val highK = (1.0 - exp(-2.0 * PI * 8000.0 / sampleRate)).toFloat()
    private var low1 = 0f
    private var low2 = 0f
    private var high = 0f

    /** Interleaved stereo, changed in place. */
    fun process(s: ShortArray, count: Int) {
        var i = 0
        while (i + 1 < count) {
            val m = (s[i] + s[i + 1]) / 2f
            val side = (s[i] - s[i + 1]) / 2f
            low1 += lowK * (m - low1); low2 += lowK * (low1 - low2)
            high += highK * (m - high)
            val keep = low2 + (m - high) * 0.5f
            s[i] = (keep + side).roundToInt().coerceIn(-32768, 32767).toShort()
            s[i + 1] = (keep - side).roundToInt().coerceIn(-32768, 32767).toShort()
            i += 2
        }
    }
}

/** The same voice removal inside the preview player. */
class VocalCutProcessor(private val on: () -> Boolean) : BaseAudioProcessor() {
    private var cut: VocalCut? = null
    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount != 2) return AudioProcessor.AudioFormat.NOT_SET
        cut = VocalCut(inputAudioFormat.sampleRate)
        return inputAudioFormat
    }
    override fun queueInput(inputBuffer: ByteBuffer) {
        val n = inputBuffer.remaining()
        if (n == 0) return
        val sb = inputBuffer.order(ByteOrder.nativeOrder()).asShortBuffer()
        val data = ShortArray(sb.remaining())
        sb.get(data)
        inputBuffer.position(inputBuffer.limit())
        if (on()) cut?.process(data, data.size)
        val out = replaceOutputBuffer(n)
        out.asShortBuffer().put(data)
        out.position(0); out.limit(data.size * 2)
    }
}

/** Joins pieces of sound end to end, each one fading into the next over [crossfadeMs]. */
class Joiner(private val sink: PcmSink, private val rate: Int, private val channels: Int, crossfadeMs: Long) {
    private val overlap = (crossfadeMs * rate / 1000).toInt() * channels
    private var held = ShortArray(0)       // the end of what came so far, not yet written
    private var size = 0
    private var mixing = ShortArray(0)     // the end of the previous song while the next one fades in over it
    private var mixed = 0
    var written = 0L; private set

    init { sink.start(rate, channels) }

    /** Call before the first block of every song. */
    fun next() { flushMix(); mixing = held.copyOf(size); mixed = 0; size = 0 }

    fun feed(samples: ShortArray, count: Int) {
        if (count <= 0) return
        val data = samples.copyOf(count)
        var i = 0
        // blend the beginning of this song with the end of the last one
        while (i < count && mixed < mixing.size) {
            val t = mixed.toFloat() / mixing.size
            data[i] = (mixing[mixed] * (1 - t) + data[i] * t).roundToInt().coerceIn(-32768, 32767).toShort()
            i++; mixed++
        }
        append(data)
    }

    private fun append(data: ShortArray) {
        if (held.size < size + data.size) held = held.copyOf(maxOf(size + data.size, held.size * 2))
        System.arraycopy(data, 0, held, size, data.size); size += data.size
        val spare = size - overlap
        if (spare <= 0) return
        sink.write(held.copyOf(spare), spare); written += spare / channels
        System.arraycopy(held, spare, held, 0, size - spare); size -= spare
    }

    // a song shorter than the crossfade: what is left of the previous ending still has to be heard
    private fun flushMix() {
        if (mixed < mixing.size) {
            val rest = ShortArray(mixing.size - mixed) { val t = (mixed + it).toFloat() / mixing.size; (mixing[mixed + it] * (1 - t)).roundToInt().toShort() }
            mixing = ShortArray(0); mixed = 0
            append(rest)
        }
    }

    fun finish() {
        flushMix()
        if (size > 0) { sink.write(held.copyOf(size), size); written += size / channels; size = 0 }
        sink.finish()
    }
}

/** Reads songs and writes new files. Blocking: call it off the main thread. */
object AudioRender {
    class Cancelled : RuntimeException()

    /**
     * Decodes the sound of [uri] between two moments and hands it over in blocks of 16-bit samples (one or two channels).
     * [onBlock] also gets the time of the block's first sample.
     */
    fun decode(ctx: Context, uri: Uri, startMs: Long, endMs: Long, cancelled: () -> Boolean = { false }, onBlock: (pcm: ShortArray, rate: Int, channels: Int, atUs: Long) -> Unit) {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            ex.setDataSource(ctx, uri, null)
            val track = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                ?: error("No sound in this file")
            ex.selectTrack(track)
            val fmt = ex.getTrackFormat(track)
            val startUs = startMs * 1000
            val endUs = if (endMs >= Long.MAX_VALUE / 2000) Long.MAX_VALUE / 2 else endMs * 1000
            ex.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
            codec.configure(fmt, null, null, 0)
            codec.start()

            val info = MediaCodec.BufferInfo()
            var sr = fmt.int(MediaFormat.KEY_SAMPLE_RATE, 44_100)
            var ch = fmt.int(MediaFormat.KEY_CHANNEL_COUNT, 2)
            var float = false
            var inDone = false
            var outDone = false
            var idle = 0
            while (!outDone) {
                if (cancelled()) throw Cancelled()
                if (!inDone) {
                    val i = codec.dequeueInputBuffer(5_000)
                    if (i >= 0) {
                        val n = ex.readSampleData(codec.getInputBuffer(i)!!, 0)
                        if (n < 0 || ex.sampleTime > endUs + 500_000) { codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true }
                        else { codec.queueInputBuffer(i, 0, n, ex.sampleTime, 0); ex.advance() }
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 5_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val f = codec.outputFormat
                    sr = f.int(MediaFormat.KEY_SAMPLE_RATE, sr); ch = f.int(MediaFormat.KEY_CHANNEL_COUNT, ch)
                    float = f.int(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT) == AudioFormat.ENCODING_PCM_FLOAT
                } else if (o >= 0) {
                    idle = 0
                    val buf = codec.getOutputBuffer(o)
                    if (buf != null && info.size > 0) {
                        buf.position(info.offset); buf.limit(info.offset + info.size); buf.order(ByteOrder.nativeOrder())
                        val pcm = toPcm16(buf, ch, float)
                        val outCh = minOf(ch.coerceAtLeast(1), 2)
                        val frames = pcm.size / outCh
                        val (from, to) = slice(info.presentationTimeUs, frames, sr, startUs, endUs)
                        if (to > from) onBlock(pcm.copyOfRange(from * outCh, to * outCh), sr, outCh, info.presentationTimeUs + from * 1_000_000L / sr)
                        if (info.presentationTimeUs >= endUs) outDone = true
                    }
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outDone = true
                } else check(idle++ < 2_000) { "The audio decoder stopped responding" }
            }
        } finally {
            runCatching { codec?.stop() }; runCatching { codec?.release() }; runCatching { ex.release() }
        }
    }

    /** Writes the song as [spec] describes it. Returns the length of what was written, in milliseconds. */
    fun render(ctx: Context, uri: Uri, spec: EditSpec, sink: PcmSink, cancelled: () -> Boolean = { false }, progress: (Float) -> Unit = {}): Long {
        val parts = spec.segments()
        val total = spec.usedMs.coerceAtLeast(1)
        // passes over the source: one to find the loudest moment (only for normalising), one to write
        val share = if (spec.normalize) 0.4f else 0f
        var gain = 1f
        var done = false
        var raw: File? = null
        try {
            if (spec.normalize) {
                var peak = 0
                var before = 0L
                for ((a, b) in parts) {
                    decode(ctx, uri, a, b, cancelled) { pcm, _, _, at ->
                        for (v in pcm) { val x = abs(v.toInt()); if (x > peak) peak = x }
                        progress((before + (at / 1000 - a)).toFloat() / total * share)
                    }
                    before += b - a
                }
                gain = normalizeGain(peak)
            }
            var chain: EditChain? = null
            var rate = 0
            var channels = 0
            var vocal: VocalCut? = null
            var denoiser: Denoiser? = null
            var rawOut: java.io.BufferedOutputStream? = null
            fun toChain(pcm: ShortArray) {
                val c = chain ?: EditChain(spec, rate, channels, sink).also { chain = it }
                c.feed(pcm, pcm.size)
            }
            /** Where the cleaned-up sound of the selection goes next. */
            fun onward(pcm: ShortArray) {
                if (pcm.isEmpty()) return
                if (!spec.reverse) return toChain(pcm)
                // backwards needs the whole selection first: it is parked in a temporary file
                val out = rawOut ?: File.createTempFile("reverse", ".pcm", ctx.cacheDir).also { raw = it }.outputStream().buffered().also { rawOut = it }
                val bytes = ByteBuffer.allocate(pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
                bytes.asShortBuffer().put(pcm)
                out.write(bytes.array())
            }
            var before = 0L
            parts.forEachIndexed { index, (a, b) ->
                val partFrames = { (b - a) * rate / 1000 }
                var frame = 0L
                decode(ctx, uri, a, b, cancelled) { pcm, sr, ch, at ->
                    if (rate == 0) {
                        rate = sr; channels = ch
                        if (spec.vocalCut && ch == 2) vocal = VocalCut(sr)
                        if (spec.denoise > 0) denoiser = Denoiser(sr, ch, spec.denoise)
                    }
                    if (sr != rate || ch != channels) return@decode
                    if (gain != 1f) for (i in pcm.indices) pcm[i] = (pcm[i] * gain).roundToInt().coerceIn(-32768, 32767).toShort()
                    vocal?.process(pcm, pcm.size)
                    // a few milliseconds of fade where two parts meet, so the joint does not click
                    if (parts.size > 1) {
                        val edge = rate / 125
                        val frames = pcm.size / channels
                        for (f in 0 until frames) {
                            var g = 1f
                            if (index > 0 && frame + f < edge) g = (frame + f).toFloat() / edge
                            if (index < parts.lastIndex && partFrames() - (frame + f) < edge) g = minOf(g, ((partFrames() - (frame + f)).toFloat() / edge).coerceAtLeast(0f))
                            if (g < 1f) for (c in 0 until channels) pcm[f * channels + c] = (pcm[f * channels + c] * g).toInt().toShort()
                        }
                    }
                    frame += pcm.size / channels
                    onward(denoiser?.process(pcm) ?: pcm)
                    val half = if (spec.reverse) 0.5f else 1f
                    progress(share + (before + (at / 1000 - a)).coerceIn(0, total).toFloat() / total * (0.98f - share) * half)
                }
                before += b - a
            }
            denoiser?.let { onward(it.flush()) }
            rawOut?.close()
            raw?.let { f -> readBackwards(f, channels, cancelled) { block, p -> toChain(block); progress(share + (0.98f - share) * (0.5f + p / 2)) } }
            val c = chain ?: error("The selected part has no sound")
            c.finish()
            progress(1f)
            done = true
            return c.outputMs
        } finally {
            if (!done) sink.abort()
            raw?.delete()
        }
    }

    /** The gain that brings [peak] (a 16-bit value) to just under full scale; never more than 8 times. */
    fun normalizeGain(peak: Int): Float = if (peak <= 0) 1f else (32767f * 0.89f / peak).coerceIn(0.1f, 8f)

    /** Reads raw 16-bit samples from the end of [file] to its start, frame by frame. */
    fun readBackwards(file: File, channels: Int, cancelled: () -> Boolean = { false }, onBlock: (ShortArray, Float) -> Unit) {
        RandomAccessFile(file, "r").use { f ->
            val frame = channels * 2
            val all = f.length() / frame * frame
            var left = all
            val buf = ByteArray(8192 * frame)
            while (left > 0) {
                if (cancelled()) throw Cancelled()
                val n = minOf(left, buf.size.toLong()).toInt()
                f.seek(left - n); f.readFully(buf, 0, n)
                val sb = ByteBuffer.wrap(buf, 0, n).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                val samples = ShortArray(n / 2); sb.get(samples)
                val frames = samples.size / channels
                val out = ShortArray(samples.size) { i -> samples[(frames - 1 - i / channels) * channels + i % channels] }
                left -= n
                onBlock(out, 1f - left.toFloat() / all)
            }
        }
    }

    /** Several songs, one after the other, in one file. Returns the written length in milliseconds. */
    fun join(ctx: Context, uris: List<Uri>, crossfadeMs: Long, sink: PcmSink, cancelled: () -> Boolean = { false }, progress: (Float) -> Unit = {}): Long {
        require(uris.isNotEmpty())
        val rate = 44_100
        var done = false
        try {
            val joiner = Joiner(sink, rate, 2, crossfadeMs)
            uris.forEachIndexed { i, uri ->
                joiner.next()
                var convert: Converter? = null
                val length = MediaMetadataRetriever().let { r -> try { r.setDataSource(ctx, uri); r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L } catch (_: Throwable) { 0L } finally { runCatching { r.release() } } }
                decode(ctx, uri, 0, Long.MAX_VALUE / 1000, cancelled) { pcm, sr, ch, at ->
                    val c = convert ?: Converter(sr, ch, rate) { block -> joiner.feed(block, block.size) }.also { convert = it }
                    c.feed(pcm)
                    progress((i + if (length > 0) (at / 1000f / length).coerceIn(0f, 1f) else 0f) / uris.size * 0.98f)
                }
                (convert ?: error("One of the songs has no sound")).finish()
            }
            joiner.finish()
            progress(1f)
            done = true
            return joiner.written * 1000 / rate
        } finally {
            if (!done) sink.abort()
        }
    }

    /** Which frames [from, to) of a decoded block (starting at [ptsUs]) fall inside the selection. */
    fun slice(ptsUs: Long, frames: Int, sampleRate: Int, startUs: Long, endUs: Long): Pair<Int, Int> {
        // "to the very end" is a huge number: it is capped before multiplying, which would otherwise overflow
        val blockUs = (frames + 1L) * 1_000_000L / sampleRate.coerceAtLeast(1)
        fun frameAt(us: Long) = ((us - ptsUs).coerceIn(0L, blockUs) * sampleRate / 1_000_000L).coerceIn(0L, frames.toLong()).toInt()
        return frameAt(startUs) to frameAt(endUs)
    }

    /** Whatever the decoder hands out, as 16-bit with at most two channels (extra channels are dropped). */
    fun toPcm16(buf: ByteBuffer, channels: Int, float: Boolean): ShortArray {
        val ch = channels.coerceAtLeast(1)
        val keep = minOf(ch, 2)
        return if (float) {
            val fb = buf.asFloatBuffer()
            val frames = fb.remaining() / ch
            ShortArray(frames * keep).also { out ->
                for (f in 0 until frames) for (c in 0 until keep) out[f * keep + c] = (fb.get(f * ch + c) * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
            }
        } else {
            val sb = buf.asShortBuffer()
            val frames = sb.remaining() / ch
            ShortArray(frames * keep).also { out -> for (f in 0 until frames) for (c in 0 until keep) out[f * keep + c] = sb.get(f * ch + c) }
        }
    }

    private fun MediaFormat.int(key: String, def: Int) = if (containsKey(key)) getInteger(key) else def
}

/** Brings sound of any rate, mono or stereo, to stereo at [outRate]. */
class Converter(inRate: Int, private val inChannels: Int, outRate: Int, private val out: (ShortArray) -> Unit) {
    private val sonic: SonicAudioProcessor? = if (inRate == outRate) null else SonicAudioProcessor().also {
        it.setOutputSampleRateHz(outRate); it.configure(AudioProcessor.AudioFormat(inRate, 2, C.ENCODING_PCM_16BIT)); it.flush()
    }

    fun feed(pcm: ShortArray) {
        val stereo = if (inChannels == 2) pcm else ShortArray(pcm.size * 2) { pcm[it / 2] }
        val s = sonic ?: return out(stereo)
        val buf = ByteBuffer.allocateDirect(stereo.size * 2).order(ByteOrder.nativeOrder())
        buf.asShortBuffer().put(stereo)
        s.queueInput(buf); drain()
    }

    private fun drain() {
        val b = sonic!!.output
        if (!b.hasRemaining()) return
        val sb = b.order(ByteOrder.nativeOrder()).asShortBuffer()
        val data = ShortArray(sb.remaining()); sb.get(data)
        b.position(b.limit())
        out(data)
    }

    fun finish() { sonic?.let { it.queueEndOfStream(); var guard = 0; while (!it.isEnded && guard++ < 10_000) drain() } }
}
