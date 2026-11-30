@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.sudosoc.sudoplay

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.sudosoc.sudoplay.data.*
import com.sudosoc.sudoplay.playback.AudioRender
import com.sudosoc.sudoplay.playback.EditChain
import com.sudosoc.sudoplay.playback.Joiner
import com.sudosoc.sudoplay.playback.VocalCut
import com.sudosoc.sudoplay.playback.WaveDetail
import com.sudosoc.sudoplay.playback.PcmSink
import com.sudosoc.sudoplay.playback.WavSink
import com.sudosoc.sudoplay.ui.Detail
import com.sudosoc.sudoplay.ui.editorPreset
import com.sudosoc.sudoplay.ui.indexLetter
import com.sudosoc.sudoplay.ui.mergeOrder
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EditorTest {
    private class Memory : PcmSink {
        var rate = 0; var ch = 0; var done = false
        val out = ArrayList<Short>()
        override fun start(sampleRate: Int, channels: Int) { rate = sampleRate; ch = channels }
        override fun write(samples: ShortArray, count: Int) { for (i in 0 until count) out += samples[i] }
        override fun finish() { done = true }
        val frames get() = out.size / ch
        /** Loudness of the left channel between two moments. */
        fun rms(fromMs: Int, toMs: Int): Double {
            var sum = 0.0; var n = 0
            for (f in fromMs * rate / 1000 until minOf(toMs * rate / 1000, frames)) { val v = out[f * ch].toDouble(); sum += v * v; n++ }
            return sqrt(sum / n.coerceAtLeast(1))
        }
    }

    private fun render(spec: EditSpec, ms: Int = 2000, rate: Int = 44_100, channels: Int = 2, amp: Int = 6000, hz: Int = 1000): Memory {
        val sink = Memory()
        val chain = EditChain(spec, rate, channels, sink)
        val total = rate * ms / 1000
        var f = 0
        while (f < total) {
            val n = minOf(1024, total - f)
            val block = ShortArray(n * channels) { i -> (amp * sin(2 * PI * hz * (f + i / channels) / rate)).toInt().toShort() }
            chain.feed(block, block.size)
            f += n
        }
        chain.finish()
        return sink
    }

    private val plain = EditSpec(0, 2000)
    private fun near(expected: Double, actual: Double, tolerance: Double = 0.05) =
        assertTrue("expected about $expected, got $actual", abs(actual - expected) <= abs(expected) * tolerance)

    @Test fun anUnchangedEditKeepsLengthAndLoudness() {
        val r = render(plain)
        assertTrue(r.done)
        assertEquals(88_200, r.frames)
        near(6000 / sqrt(2.0), r.rms(500, 1500))
    }

    @Test fun doubleSpeedHalvesTheLength() = near(44_100.0, render(plain.copy(speed = 2f)).frames.toDouble(), 0.02)

    @Test fun halfSpeedDoublesTheLength() = near(176_400.0, render(plain.copy(speed = 0.5f)).frames.toDouble(), 0.02)

    @Test fun changingThePitchKeepsTheLength() = near(88_200.0, render(plain.copy(pitchSemi = 4)).frames.toDouble(), 0.02)

    @Test fun volumeIsWrittenIntoTheSound() {
        near(render(plain).rms(500, 1500) * 0.501, render(plain.copy(volumeDb = -6f)).rms(500, 1500))
    }

    @Test fun fadesStartAndEndQuietly() {
        val r = render(plain.copy(fadeInMs = 500, fadeOutMs = 500))
        val middle = r.rms(900, 1100)
        assertTrue(r.rms(0, 50) < middle * 0.15)
        assertTrue(r.rms(1950, 2000) < middle * 0.15)
    }

    @Test fun theEqualizerIsWrittenIntoTheSound() {
        val fx = FxState(enabled = true, pAuto = false, pOn = true, pg = FxState.DEFAULT_PG.toMutableList().also { it[5] = -120 })
        assertTrue(render(plain.copy(fx = fx)).rms(500, 1500) < render(plain).rms(500, 1500) * 0.4)
    }

    @Test fun echoRingsOnAfterTheLastNote() {
        val r = render(plain.copy(fx = FxState(enabled = true, echoOn = true)))
        assertTrue(r.frames > 88_200 + 4_410)
        assertTrue(r.rms(2050, 2300) > 100)
    }

    @Test fun monoStaysMono() { val r = render(plain, channels = 1); assertEquals(1, r.ch); assertEquals(88_200, r.frames) }

    @Test fun highResolutionIsBroughtDownTo48k() {
        val r = render(plain, rate = 96_000)
        assertEquals(48_000, r.rate)
        near(96_000.0, r.frames.toDouble(), 0.02)
    }

    @Test fun presetsFillTheTenBands() {
        val fx = editorPreset(FxState(enabled = true), "Flat")
        assertEquals(10, fx.pg.size); assertFalse(fx.pOn)
        EqPresets.curves.keys.forEach { assertEquals(10, editorPreset(fx, it).pg.size) }
    }

    @Test fun wavFileHasAValidHeader() {
        val f = File.createTempFile("tone", ".wav")
        WavSink(f).apply { start(44_100, 2); write(ShortArray(8) { it.toShort() }, 8); finish() }
        val b = f.readBytes()
        assertEquals(44 + 16, b.size)
        assertEquals("RIFF", String(b, 0, 4)); assertEquals("data", String(b, 36, 4))
        assertEquals(16, ByteBuffer.wrap(b, 40, 4).order(ByteOrder.LITTLE_ENDIAN).int)
        f.delete()
    }

    @Test fun onlyTheSelectedFramesAreTaken() {
        assertEquals(0 to 1000, AudioRender.slice(0, 1000, 1000, 0, 5_000_000))
        assertEquals(250 to 750, AudioRender.slice(1_000_000, 1000, 1000, 1_250_000, 1_750_000))
        val (a, b) = AudioRender.slice(0, 1000, 1000, 3_000_000, 4_000_000); assertEquals(a, b)
        // "to the end of the song", as joining and the waveform ask for it
        assertEquals(0 to 4096, AudioRender.slice(0, 4096, 44_100, 0, Long.MAX_VALUE / 2))
        assertEquals(0 to 4096, AudioRender.slice(200_000_000, 4096, 48_000, 0, Long.MAX_VALUE / 2))
    }

    @Test fun selectionStaysSensible() {
        assertEquals(0L to 500L, EditSpec.clamp(-100, 10, 10_000))
        assertEquals(9_500L to 10_000L, EditSpec.clamp(20_000, 30_000, 10_000))
        val tone = AudioEdit(song(1, "/m/a.mp3", 200_000), true)
        assertEquals(30_000, tone.spec.endMs)
        tone.select(50_000, 40_000)
        assertTrue(tone.spec.endMs > tone.spec.startMs)
    }

    @Test fun fileNamesAndFoldersAreSafe() {
        assertEquals("a b c", AudioFiles.safeName("a/b:c"))
        assertEquals("audio", AudioFiles.safeName("..."))
        assertEquals("أغنية (معدّلة)", AudioFiles.safeName("أغنية (معدّلة)"))
        assertEquals("Music/Rock", AudioFiles.musicFolder("Music/Rock/"))
        assertEquals("Music/SUDOPLAY", AudioFiles.musicFolder("Download"))
        assertEquals("Music/SUDOPLAY", AudioFiles.musicFolder("/storage/emulated/0/Music"))
    }

    @Test fun reorderingKeepsMissingSongsWhereTheyWere() {
        assertEquals(listOf(3, 99, 1, 2), mergeOrder(listOf(1, 99, 2, 3), listOf(3, 1, 2)))
        assertEquals(listOf(1, 2), mergeOrder(listOf(1, 2), listOf(5)))
    }

    @Test fun openPageSurvivesBeingSaved() {
        listOf(Detail.Album(7, "A | b"), Detail.Artist("x"), Detail.Pl("fav"), Detail.Folder("Music/x"), Detail.SmartList(Smart.Mix))
            .forEach { assertEquals(it, Detail.decode(it.encode())) }
        assertNull(Detail.decode(""))
    }

    @Test fun indexLetters() { assertEquals("A", indexLetter("  abc")); assertEquals("\u0627", indexLetter("أنا")); assertEquals("#", indexLetter("99")) }

    @Test fun aFileFromAnotherAppIsNotAFavorite() {
        val id = ExternalIds.of("content://x/y")
        assertTrue(ExternalIds.matches(id))
        assertFalse(ExternalIds.matches(com.sudosoc.sudoplay.online.Online.idFor("https://example.com/a")))
        assertFalse(ExternalIds.matches(5))
        val store = PlaylistStore(ApplicationProvider.getApplicationContext())
        store.toggleFav(id); assertFalse(store.isFav(id))
    }

    @Test fun openedFileIsMatchedWithTheLibrary() {
        val songs = listOf(song(1, "/m/a.mp3", 100_000), song(2, "/m/b.mp3", 90_000))
        assertEquals(2L, matchLibrary(songs, "media", "2", null, 0)?.id)
        assertEquals(1L, matchLibrary(songs, "files", "x", "a.mp3", 100_500)?.id)
        assertNull(matchLibrary(songs, "files", "x", "a.mp3", 30_000))
    }

    @Test fun updatingMovesToTheLibraryTabOnce() {
        val prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("nav", Context.MODE_PRIVATE)
        prefs.edit().clear().putBoolean("n_songs", true).putInt("last_tab", 3).commit()
        val s = AppSettings(prefs)
        assertTrue(s.navLibrary.value); assertFalse(s.navSongs.value); assertFalse(s.navPlaylists.value)
        assertEquals(8, s.lastTab.value); assertEquals(4, s.libSection.value)
        // switched back on by the user: stays on
        s.navSongs.set(true)
        assertTrue(AppSettings(prefs).navSongs.value)
    }

    @Test fun cuttingOutKeepsWhatIsAround() {
        val s = EditSpec(2_000, 5_000, cutOut = true, sourceMs = 10_000)
        assertEquals(listOf(0L to 2_000L, 5_000L to 10_000L), s.segments())
        assertEquals(7_000, s.outputMs())
        // removing the beginning leaves one part, removing everything leaves nothing
        assertEquals(listOf(5_000L to 10_000L), s.copy(startMs = 0).segments())
        assertTrue(s.copy(startMs = 0, endMs = 10_000).segments().isEmpty())
    }

    @Test fun stylesKeepTheCutAndDoNotPileUp() {
        val cut = EditSpec(1_000, 8_000, volumeDb = 4f, cutOut = true, sourceMs = 10_000)
        EditStyle.entries.forEach { style ->
            val made = style.apply(cut)
            assertEquals(1_000, made.startMs); assertEquals(8_000, made.endMs); assertTrue(made.cutOut)
            assertEquals(made, style.apply(EditStyle.Nightcore.apply(made)))
            assertEquals(style == EditStyle.Original, made.unchangedSound())
            assertEquals(10, made.fx.pg.size)
        }
    }

    @Test fun pitchCanFollowTheSpeed() {
        assertEquals(1f, EditSpec(0, 1000, speed = 1.25f).pitchRatio(), 0.001f)
        assertEquals(1.25f, EditSpec(0, 1000, speed = 1.25f, vinyl = true).pitchRatio(), 0.001f)
    }

    @Test fun removingVocalsDropsTheMiddleAndKeepsTheSides() {
        fun left(rightSign: Int): Double {
            val n = 44_100
            val data = ShortArray(n * 2) { i -> ((if (i % 2 == 1) rightSign else 1) * 8000 * sin(2 * PI * 1000 * (i / 2) / 44_100)).toInt().toShort() }
            VocalCut(44_100).process(data, data.size)
            return sqrt((n / 2 until n).sumOf { val v = data[it * 2].toDouble(); v * v } / (n / 2))
        }
        assertTrue("middle ${left(1)}", left(1) < 8000 * 0.15)
        near(8000 / sqrt(2.0), left(-1))
    }

    @Test fun joiningAddsUpTheLengthsMinusTheCrossfades() {
        fun join(crossfade: Long, vararg ms: Int): Memory {
            val sink = Memory()
            val j = Joiner(sink, 1000, 2, crossfade)
            ms.forEach { length -> j.next(); var left = length * 2; while (left > 0) { val n = minOf(left, 300); j.feed(ShortArray(n) { 1000 }, n); left -= n } }
            j.finish()
            assertEquals(sink.frames.toLong(), j.written)
            return sink
        }
        assertEquals(9_000, join(0, 4000, 5000).frames)
        val faded = join(1000, 4000, 5000, 3000)
        assertEquals(10_000, faded.frames)
        assertTrue(faded.done)
        // the same level on both sides stays that level through the blend
        assertTrue(faded.out.all { it in 999..1001 })
        // a song shorter than the crossfade does not break anything
        assertTrue(join(1000, 3000, 200, 3000).frames in 4_800..5_400)
    }

    @Test fun reversingReadsFramesFromTheEnd() {
        val f = File.createTempFile("back", ".pcm")
        val frames = 20_000
        val b = ByteBuffer.allocate(frames * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frames) { b.putShort(i.toShort()); b.putShort((-i).toShort()) }
        f.writeBytes(b.array())
        val out = ArrayList<Short>()
        AudioRender.readBackwards(f, 2) { s, _ -> s.forEach { out += it } }
        assertEquals(frames * 2, out.size)
        assertEquals((frames - 1).toShort(), out[0]); assertEquals((-(frames - 1)).toShort(), out[1])
        assertEquals(0.toShort(), out[out.size - 2])
        f.delete()
    }

    @Test fun normalizingReachesAlmostFullScaleWithoutPassingIt() {
        assertTrue(AudioRender.normalizeGain(8000) * 8000 in 28_000f..32_767f)
        assertEquals(1f, AudioRender.normalizeGain(0), 0f)
        assertEquals(8f, AudioRender.normalizeGain(10), 0f)
        assertTrue(AudioRender.normalizeGain(32_767) < 1f)
    }

    @Test fun silenceAtTheEdgesIsFound() {
        val peaks = IntArray(1000) { if (it in 100 until 800) 9000 else 20 }
        val r = WaveDetail.soundRange(peaks, 100_000)!!
        assertEquals(9_900L to 80_200L, r)
        assertNull(WaveDetail.soundRange(IntArray(100) { 9000 }, 10_000))
        assertNull(WaveDetail.soundRange(IntArray(100), 10_000))
    }

    @Test fun aFileWithTheWrongLengthIsRefused() {
        assertTrue(lengthMatches(60_000, 60_400))
        assertTrue(lengthMatches(1_000, 2_200))
        assertFalse(lengthMatches(60_000, 5_400_000))
        assertFalse(lengthMatches(60_000, 30_000))
    }

    @Test fun undoAndRedoStepThroughChanges() {
        val e = AudioEdit(song(1, "/m/a.mp3", 200_000), false)
        assertFalse(e.canUndo)
        e.spec = e.spec.copy(speed = 1.5f); e.commit()
        e.spec = e.spec.copy(volumeDb = 3f); e.commit()
        e.undo(); assertEquals(0f, e.spec.volumeDb); assertEquals(1.5f, e.spec.speed); assertTrue(e.canRedo)
        e.undo(); assertEquals(e.initial, e.spec); assertFalse(e.canUndo)
        e.redo(); e.redo(); assertEquals(3f, e.spec.volumeDb); assertFalse(e.canRedo)
        // a change that was not yet remembered can still be taken back
        e.spec = e.spec.copy(pitchSemi = 2); e.undo(); assertEquals(0, e.spec.pitchSemi)
        e.spec = e.spec.copy(reverse = true); e.commit(); assertFalse(e.canRedo)
    }

    private fun song(id: Long, path: String, ms: Long) = Song(id, "t$id", "a", "al", 1, ms, Uri.parse("content://media/$id"), 0, 0, "Music", path)
}
