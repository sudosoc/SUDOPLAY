package com.sudosoc.sudoplay

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.sudosoc.sudoplay.data.EditSpec
import com.sudosoc.sudoplay.data.EditStyle
import com.sudosoc.sudoplay.data.Song
import com.sudosoc.sudoplay.data.Storage
import com.sudosoc.sudoplay.playback.QueueClock
import com.sudosoc.sudoplay.ui.Tr
import com.sudosoc.sudoplay.ui.searchAll
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NewFeaturesTest {
    private fun song(id: Long, title: String, artist: String = "Someone") = Song(id, title, artist, "Album $id", id, 200_000, Uri.parse("content://media/$id"), 0, 0)

    @Test fun searchFindsAcrossKindsAndPutsTitlesFirst() {
        val songs = listOf(song(1, "Night drive", "Blue"), song(2, "Morning", "Night Birds"), song(3, "A long night"), song(4, "أنا وأنت"))
        val found = searchAll("night", songs, listOf("p" to "Night mix", "q" to "Gym"))
        assertEquals(listOf(1L, 3L, 2L), found.songs.map { it.id })
        assertEquals(listOf("p" to "Night mix"), found.playlists)
        assertEquals("Night Birds", found.artists.single().first)
        // hamza forms count as the same letter
        assertEquals(4L, searchAll("انا وانت", songs, emptyList()).songs.single().id)
        assertTrue(searchAll("storage", songs, emptyList()).settings.any { it.second == "storage" })
        assertTrue(searchAll("  ", songs, emptyList()).isEmpty)
    }

    @Test fun queueClockCountsSpeedAndUnknownLengths() {
        val known = QueueClock.left(100_000, 40_000, listOf(60_000, 120_000), 2f)
        assertEquals(120_000, known.ms); assertEquals(2, known.songs); assertTrue(known.exact)
        assertFalse(QueueClock.left(100_000, 0, listOf(0), 1f).exact)
        assertEquals(0, QueueClock.left(100_000, 200_000, emptyList(), 1f).ms)
    }

    @Test fun clearingTheCacheLeavesOtherThingsAlone() {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        ctx.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
        File(ctx.cacheDir, "clip").mkdirs(); File(ctx.cacheDir, "clip/a.bin").writeBytes(ByteArray(3000))
        val lyrics = File(ctx.filesDir, "lyrics").apply { mkdirs() }.resolve("1.lrc").apply { writeText("la") }
        val mine = File(ctx.filesDir, "playlists.json").apply { writeText("[]") }
        assertEquals(3000, Storage.temporaryBytes(ctx))
        Storage.clearTemporary(ctx)
        assertEquals(0, Storage.temporaryBytes(ctx))
        assertTrue(lyrics.exists() && mine.exists())
        assertEquals("2.0 MB", Storage.label(2L shl 20))
        assertEquals("2 KB", Storage.label(2048))
    }

    @Test fun clearVoiceRemovesNoiseAndResetTurnsItOff() {
        val voice = EditStyle.ClearVoice.apply(EditSpec(0, 5_000))
        assertEquals(2, voice.denoise)
        assertEquals(0, voice.plainSound().denoise)
        assertFalse(EditSpec(0, 5_000, denoise = 1).unchangedSound())
    }

    @Test fun newLinesReadInArabic() {
        Tr.ar = true
        try {
            for (s in listOf("Noise removal", "3 songs after this", "1 h 5 min left", "12 min or more", "ends 10:45", "Checked 5 minutes ago", "3 new", "1 new song",
                "4 files • 2.0 MB • choose exactly what to delete", "Clear all cache (2 KB)", "Delete 2 (1.0 MB)", "Show all 9 songs", "No gaps", "Got it"))
                assertTrue(s, Tr.t(s) != s)
        } finally {
            Tr.ar = false
            // hand the change over now: left pending, it keeps the next screen test from ever settling
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        }
    }
}
