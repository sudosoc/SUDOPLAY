package com.sudosoc.sudoplay

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.sudosoc.sudoplay.data.AsyncFile
import com.sudosoc.sudoplay.data.OnlineLibrary
import com.sudosoc.sudoplay.data.PlaylistStore
import com.sudosoc.sudoplay.data.SavedQueueItem
import com.sudosoc.sudoplay.data.Song
import com.sudosoc.sudoplay.data.SubStore
import com.sudosoc.sudoplay.online.ImpList
import com.sudosoc.sudoplay.online.ImpTrack
import com.sudosoc.sudoplay.online.LibraryMatch
import com.sudosoc.sudoplay.online.PlaylistImport
import com.sudosoc.sudoplay.online.PlaylistSync
import com.sudosoc.sudoplay.online.ShareText
import com.sudosoc.sudoplay.online.entryOf
import com.sudosoc.sudoplay.playback.QueueStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class ShareSyncTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()

    @Test fun sharedTextBecomesALink() {
        ShareText.parse("Listen to this! https://youtu.be/dQw4w9WgXcQ?si=abc.").let { assertEquals("https://youtu.be/dQw4w9WgXcQ?si=abc", it.single); assertNull(it.playlist) }
        // a video opened from a playlist offers both
        ShareText.parse("https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PLabc123").let {
            assertNotNull(it.single); assertEquals("https://www.youtube.com/playlist?list=PLabc123", it.playlist)
        }
        // an endless mix is not a playlist
        assertNull(ShareText.parse("https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=RDdQw4w9WgXcQ").playlist)
        ShareText.parse("https://open.spotify.com/playlist/37i9dQZF1DX?si=1").let { assertNull(it.single); assertNotNull(it.playlist) }
        ShareText.parse("Song name by Someone https://open.spotify.com/track/abc").let { assertNull(it.single); assertEquals("Song name by Someone", it.words) }
        // the app's own advert link comes second
        assertEquals("https://soundcloud.com/a/b", ShareText.parse("get it http://ads.example/x https://soundcloud.com/a/b").single)
        assertEquals("عمرو دياب تملي معاك", ShareText.parse("عمرو دياب\nتملي معاك").words)
        assertTrue(PlaylistImport.isPlaylistLink("https://www.youtube.com/playlist?list=PL1"))
    }

    @Test fun phoneFilesAreRecognised() {
        fun song(id: Long, title: String, artist: String, sec: Long) = Song(id, title, artist, "", 0, sec * 1000, android.net.Uri.EMPTY, 0, 0)
        val m = LibraryMatch(listOf(song(1, "Tamally Maak", "Amr Diab", 267), song(2, "Hello", "Adele", 295)))
        assertEquals(1L, m.find("Amr Diab - Tamally Maak (Official Video)", "Amr Diab - Topic", 266)?.id)
        assertNull(m.find("Hello", "Lionel Richie", 295))
        assertNull(m.find("Hello", "Adele", 100))
    }

    @Test fun queueAppendKeepsTheCurrentSong() {
        val p = ctx.getSharedPreferences("q", Context.MODE_PRIVATE)
        p.edit().putString("q_json", SavedQueueItem.encode(listOf(SavedQueueItem(1, null), SavedQueueItem(2, null), SavedQueueItem(3, null)))).putInt("q_idx", 1).apply()
        QueueStore.append(p, SavedQueueItem(9, null), next = true)
        QueueStore.append(p, SavedQueueItem(8, null), next = false)
        val s = QueueStore.load(p)!!
        assertEquals(listOf(1L, 2L, 9L, 3L, 8L), s.items.map { it.id }); assertEquals(1, s.index)
    }

    private fun <T> onWorker(block: suspend () -> T): T {
        var result: Result<T>? = null
        CoroutineScope(Dispatchers.IO).launch { result = runCatching { block() } }
        val end = System.currentTimeMillis() + 10_000
        while (result == null && System.currentTimeMillis() < end) { shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(10) }
        return result!!.getOrThrow()
    }

    @Test fun followedPlaylistTakesOnlyNewSongs() {
        SubStore.forget(); OnlineLibrary.forget()
        val store = PlaylistStore.shared(ctx)
        val a = ImpTrack("A", "x"); val b = ImpTrack("B", "x"); val c = ImpTrack("C", "x")
        var source = listOf(a, b)
        PlaylistSync.read = { ImpList("L", source) }
        val p = store.create("Mine")
        store.addSongs(p.id, source.map { entryOf(it).id })
        PlaylistSync.link(ctx, p.id, "https://www.youtube.com/playlist?list=PL1", source.map { entryOf(it).id }.toSet(), download = false)
        assertEquals(0, onWorker { PlaylistSync.check(ctx, p.id) }!!.added)
        // the user removes one; the source gains one
        store.removeSong(p.id, entryOf(a).id)
        source = listOf(a, b, c)
        assertEquals(1, onWorker { PlaylistSync.check(ctx, p.id) }!!.added)
        assertEquals(listOf(entryOf(b).id, entryOf(c).id), store.get(p.id)!!.songIds)
        assertEquals("C", OnlineLibrary.shared(ctx).get(entryOf(c).id)?.title)
        // a source that cannot be read changes nothing and says why
        PlaylistSync.read = { throw java.io.IOException("offline") }
        assertNotNull(onWorker { PlaylistSync.check(ctx, p.id) }!!.error)
        assertEquals(2, store.get(p.id)!!.songIds.size)
        assertTrue(SubStore.shared(ctx).get(p.id)!!.error.isNotBlank())
        // it survives a restart
        AsyncFile.flush(); SubStore.forget()
        assertEquals(3, SubStore.shared(ctx).get(p.id)!!.known.size)
        // a deleted playlist stops being followed
        store.delete(p.id)
        assertNull(onWorker { PlaylistSync.check(ctx, p.id) })
        assertNull(SubStore.shared(ctx).get(p.id))
        PlaylistSync.read = { PlaylistImport.fromLink(it) }
    }
}
