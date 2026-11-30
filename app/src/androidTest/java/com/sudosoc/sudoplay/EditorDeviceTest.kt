package com.sudosoc.sudoplay

import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.sudosoc.sudoplay.data.EditSpec
import com.sudosoc.sudoplay.data.FxState
import com.sudosoc.sudoplay.data.TagWriter
import com.sudosoc.sudoplay.data.Tags
import com.sudosoc.sudoplay.playback.AacSink
import com.sudosoc.sudoplay.playback.AudioRender
import com.sudosoc.sudoplay.playback.WavSink
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.PI
import kotlin.math.sin

/** The editor with Android's real decoder and encoder. */
@RunWith(AndroidJUnit4::class)
class EditorDeviceTest {
    @Test fun editedSongIsAPlayableFileWithItsName() {
        val dir = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val src = File(dir, "tone.wav")
        WavSink(src).apply {
            start(44_100, 2)
            val s = ShortArray(44_100 * 2 * 4) { i -> (5000 * sin(2 * PI * 440 * (i / 2) / 44_100)).toInt().toShort() }
            write(s, s.size); finish()
        }
        val out = File(dir, "edited.m4a")
        val spec = EditSpec(1_000, 3_000, speed = 2f, fadeInMs = 100, fx = FxState(enabled = true, reverbOn = true))
        AudioRender.render(ctx, Uri.fromFile(src), spec, AacSink(out))
        TagWriter.tagM4a(out.readBytes(), Tags("My title", "Me", "", null))!!.let { out.writeBytes(it) }

        val ex = MediaExtractor().apply { setDataSource(out.absolutePath) }
        assertEquals("audio/mp4a-latm", ex.getTrackFormat(0).getString(MediaFormat.KEY_MIME))
        ex.release()
        MediaMetadataRetriever().apply {
            setDataSource(out.absolutePath)
            assertEquals("My title", extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE))
            val ms = extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
            assertTrue("length $ms", kotlin.math.abs(ms - spec.outputMs()) < 250)
            release()
        }
    }

    @Test fun cutOutReverseAndJoinKeepTheRightLength() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val src = File(ctx.cacheDir, "tone2.wav")
        WavSink(src).apply {
            start(44_100, 2)
            val s = ShortArray(44_100 * 2 * 4) { i -> (5000 * sin(2 * PI * 440 * (i / 2) / 44_100)).toInt().toShort() }
            write(s, s.size); finish()
        }
        val uri = Uri.fromFile(src)
        val cut = EditSpec(1_000, 2_000, cutOut = true, sourceMs = 4_000, reverse = true, normalize = true, vocalCut = true)
        val a = AudioRender.render(ctx, uri, cut, AacSink(File(ctx.cacheDir, "cut.m4a")))
        assertTrue("cut $a", kotlin.math.abs(a - 3_000) < 100)
        val joined = File(ctx.cacheDir, "joined.m4a")
        val b = AudioRender.join(ctx, listOf(uri, uri), 1_000, AacSink(joined))
        assertTrue("joined $b", kotlin.math.abs(b - 7_000) < 150)
        MediaMetadataRetriever().apply {
            setDataSource(joined.absolutePath)
            val ms = extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
            assertTrue("file $ms", kotlin.math.abs(ms - b) < 250)
            release()
        }
    }
}
