package com.sudosoc.sudoplay

import androidx.media3.common.C
import androidx.media3.common.Player
import com.sudosoc.sudoplay.data.M3u
import com.sudosoc.sudoplay.data.SongIds
import com.sudosoc.sudoplay.data.SongIndex
import com.sudosoc.sudoplay.data.SongPrint
import com.sudosoc.sudoplay.data.TagWriter
import com.sudosoc.sudoplay.data.Tags
import com.sudosoc.sudoplay.data.Updates
import com.sudosoc.sudoplay.playback.CarLibrary
import com.sudosoc.sudoplay.playback.Crossfader
import com.sudosoc.sudoplay.playback.QueueStore
import com.sudosoc.sudoplay.data.SavedQueueItem
import org.junit.Assert.*
import org.junit.Test

class LibraryToolsTest {
    private fun p(file: String, title: String = file, ms: Long = 200_000) = SongPrint(title, "A", "$file.mp3", ms)

    @Test fun stableIdsAreLeftAlone() {
        val now = mapOf(1L to p("one"), 2L to p("two", ms = 100_000))
        assertTrue(SongIds.plan(now, now, setOf(1L, 2L)).isEmpty())
    }

    @Test fun renumberedSongsAreFollowedEvenWhenNumbersSwap() {
        val saved = mapOf(1L to p("one"), 2L to p("two", ms = 100_000))
        val now = mapOf(2L to p("one"), 1L to p("two", ms = 100_000))
        assertEquals(mapOf(1L to 2L, 2L to 1L), SongIds.plan(saved, now, setOf(1L, 2L)))
    }

    @Test fun aReusedNumberIsParkedThenFoundAgain() {
        val saved = mapOf(5L to p("gone"))
        val other = mapOf(5L to p("stranger", ms = 50_000))
        val parked = SongIds.plan(saved, other, setOf(5L)).getValue(5L)
        assertFalse(parked in other)
        // the file turns up later under a new number
        val later = other + (90L to p("gone"))
        assertEquals(90L, SongIds.plan(mapOf(parked to p("gone")), later, setOf(parked)).getValue(parked))
    }

    @Test fun renamedTitleIsStillTheSameFileAndUnknownIdsStay() {
        assertTrue(SongIds.plan(mapOf(1L to p("f", "Old")), mapOf(1L to p("f", "New")), setOf(1L)).isEmpty())
        assertTrue(SongIds.plan(emptyMap(), mapOf(1L to p("x")), setOf(1L, 9L)).isEmpty())
        assertTrue(SongIds.plan(mapOf(9L to p("missing")), mapOf(1L to p("x", ms = 1)), setOf(9L)).isEmpty())
    }

    @Test fun twoCopiesAreNotMergedIntoOne() {
        val saved = mapOf(1L to p("same"), 2L to p("same"))
        val now = mapOf(11L to p("same"), 12L to p("same"))
        assertEquals(setOf(11L, 12L), SongIds.plan(saved, now, setOf(1L, 2L)).values.toSet())
    }

    @Test fun indexSurvivesStorage() {
        val m = mapOf(3L to SongPrint("أغنية", "فنان", "a b.m4a", 1234))
        assertEquals(m, SongIndex.decode(SongIndex.encode(m)))
        assertTrue(SongIndex.decode("garbage").isEmpty())
    }

    @Test fun m3uListsSongs() {
        val text = M3u.write("My\nlist", listOf(M3u.Line("T", "A", 61_000, "/m/a.mp3"), M3u.Line("R", "Unknown artist", 0, "https://x/y"), M3u.Line("skip", "", 0, "")))
        assertEquals("#EXTM3U\n#PLAYLIST:My list\n#EXTINF:61,A - T\n/m/a.mp3\n#EXTINF:-1,R\nhttps://x/y\n", text)
    }

    @Test fun versions() {
        assertTrue(Updates.isNewer("0.19.1", "0.19.0")); assertTrue(Updates.isNewer("1.0", "0.99.9")); assertTrue(Updates.isNewer("0.10.0", "0.9.0"))
        assertFalse(Updates.isNewer("0.19.0", "0.19.0")); assertFalse(Updates.isNewer("0.18.0", "0.19.0"))
        assertEquals("0.19.0", Updates.versionOf("https://github.com/sudosoc/SUDOPLAY/releases/tag/v0.19.0"))
        assertNull(Updates.versionOf("https://github.com/sudosoc/SUDOPLAY/releases"))
    }

    @Test fun crossfadeKeepsPowerAndKnowsWhenNotToRun() {
        listOf(0f, 0.25f, 0.5f, 1f).forEach { val (up, down) = Crossfader.curves(it); assertEquals(1f, up * up + down * down, 0.001f) }
        fun ok(len: Long = 4000, dur: Long = 100_000, next: Boolean = true, repeat: Int = Player.REPEAT_MODE_OFF, stop: Boolean = false, live: Boolean = false) =
            Crossfader.eligible(len, dur, next, repeat, stop, live)
        assertTrue(ok())
        assertFalse(ok(len = 0)); assertFalse(ok(dur = C.TIME_UNSET)); assertFalse(ok(dur = 10_000)); assertFalse(ok(next = false))
        assertFalse(ok(repeat = Player.REPEAT_MODE_ONE)); assertFalse(ok(stop = true)); assertFalse(ok(live = true))
    }

    @Test fun savedQueuePositionFollowsDroppedSongs() {
        val saved = QueueStore.Saved(listOf(SavedQueueItem(1, null), SavedQueueItem(2, null), SavedQueueItem(3, null)), 2, 5000)
        assertEquals(Triple(listOf(2L, 3L), 1, 5000L), QueueStore.resolve(saved) { q -> q.id.takeIf { it != 1L } })
        assertEquals(Triple(listOf(1L, 2L), 0, 0L), QueueStore.resolve(saved) { q -> q.id.takeIf { it != 3L } })
        assertNull(QueueStore.resolve<Long>(saved) { null })
    }

    @Test fun strangersCannotBrowseTheLibrary() {
        assertTrue(CarLibrary.trusted("com.google.android.projection.gearhead", "com.sudosoc.sudoplay"))
        assertFalse(CarLibrary.trusted("com.example.spy", "com.sudosoc.sudoplay"))
    }

    // ---- editing tags keeps everything else ----
    private fun find(b: ByteArray, s: String): Int { val t = s.toByteArray(Charsets.ISO_8859_1); outer@ for (i in 0..b.size - t.size) { for (j in t.indices) if (b[i + j] != t[j]) continue@outer; return i }; return -1 }
    private val audio = byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x90.toByte(), 0x00) + ByteArray(50) { 9 }

    @Test fun editingMp3KeepsCoverAndLyrics() {
        val tagged = TagWriter.tagMp3(audio, Tags("Old", "Someone", "Disc", cover = ByteArray(40) { 3 }, lyrics = "words"))
        val out = TagWriter.editMp3(tagged, "New", "Other", "Album")!!
        assertTrue(find(out, "APIC") > 0 && find(out, "USLT") > 0)
        assertEquals(find(out, "TIT2"), out.indices.last { i -> i + 4 <= out.size && String(out, i, 4, Charsets.ISO_8859_1) == "TIT2" })
        assertArrayEquals(audio, out.copyOfRange(out.size - audio.size, out.size))
        assertTrue(find(out, "N\u0000e\u0000w\u0000") > 0)
        assertEquals(-1, find(out, "O\u0000l\u0000d\u0000"))
    }

    @Test fun mp3WithUnknownTagKindIsLeftAlone() {
        val v22 = "ID3".toByteArray() + byteArrayOf(2, 0, 0, 0, 0, 0, 0) + audio
        assertNull(TagWriter.editMp3(v22, "t", "a", "b"))
    }

    @Test fun editingM4aKeepsCover() {
        fun be32(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())
        fun box(t: String, b: ByteArray) = be32(b.size + 8) + t.toByteArray() + b
        val src = box("ftyp", "M4A ".toByteArray() + be32(0)) + box("mdat", ByteArray(32) { 5 }) + box("moov", box("mvhd", ByteArray(100)))
        val tagged = TagWriter.tagM4a(src, Tags("Old", "Someone", cover = ByteArray(40) { 3 }, lyrics = "words"))!!
        val out = TagWriter.editM4a(tagged, "New", "Other", "Album")!!
        assertTrue(find(out, "covr") > 0 && find(out, "words") > 0 && find(out, "New") > 0)
        assertEquals(-1, find(out, "Someone"))
    }
}
