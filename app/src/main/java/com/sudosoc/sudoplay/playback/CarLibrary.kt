@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.sudosoc.sudoplay.playback

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.sudosoc.sudoplay.data.FAV_ID
import com.sudosoc.sudoplay.data.MusicRepository
import com.sudosoc.sudoplay.data.OnlineLibrary
import com.sudosoc.sudoplay.data.PlaylistStore
import com.sudosoc.sudoplay.data.Song
import com.sudosoc.sudoplay.online.Online
import com.sudosoc.sudoplay.online.OnlineItem
import com.sudosoc.sudoplay.online.OnlineKind

/**
 * The library as the car (Android Auto) and the system see it: a few folders of phone songs.
 * A song's address in the tree is "folder|songId", so choosing one queues the whole folder from there.
 */
class CarLibrary(private val ctx: Context) {
    private val prefs get() = ctx.getSharedPreferences("sudoplay", Context.MODE_PRIVATE)

    private fun songs(): List<Song> = runCatching {
        val hidden = (prefs.getString("lib_hidden", "") ?: "").split("\n").toSet()
        MusicRepository(ctx).loadSongs(prefs.getInt("lib_min_dur", 20)).filter { it.folder !in hidden }
    }.getOrDefault(emptyList())

    fun root(): MediaItem = folder(ROOT, "SUDOPLAY")

    /** The app's own folder names in the app's language; the user's playlist names are left as they are. */
    private fun word(en: String): String {
        com.sudosoc.sudoplay.ui.Tr.ar = com.sudosoc.sudoplay.ui.Tr.isArabic(prefs.getString("lang", "auto") ?: "auto")
        return com.sudosoc.sudoplay.ui.Tr.t(en)
    }

    private fun folder(id: String, title: String, type: Int = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED) = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setIsBrowsable(true).setIsPlayable(false).setMediaType(type).build())
        .build()

    /** The songs inside one folder, or null when [id] is not a song folder. */
    private fun content(id: String): List<Song>? {
        val all = songs()
        return when {
            id == SONGS -> all
            id == RECENT -> all.sortedByDescending { it.dateAdded }.take(100)
            id.startsWith(LIST) -> {
                val byId = all.associateBy { it.id }
                val local = OnlineLibrary.shared(ctx)
                PlaylistStore(ctx).get(id.removePrefix(LIST))?.songIds?.mapNotNull { byId[it] ?: local.localFor(it)?.let { l -> byId[l] } }
            }
            else -> null
        }
    }

    fun children(id: String): List<MediaItem> = when (id) {
        ROOT -> listOf(folder(SONGS, word("Songs")), folder(RECENT, word("Recently added")), folder(PLAYLISTS, word("Playlists")))
        PLAYLISTS -> PlaylistStore(ctx).items.map { folder(LIST + it.id, if (it.id == FAV_ID) word("Favorites") else it.name, MediaMetadata.MEDIA_TYPE_PLAYLIST) }
        else -> content(id).orEmpty().map { s -> QueueItems.of(s).buildUpon().setMediaId("$id|${s.id}").build() }
    }

    fun item(id: String): MediaItem? {
        if (id == ROOT) return root()
        val folderId = id.substringBeforeLast('|', "")
        if (folderId.isEmpty()) return (children(ROOT) + children(PLAYLISTS)).firstOrNull { it.mediaId == id }
        return children(folderId).firstOrNull { it.mediaId == id }
    }

    /** What to put in the queue for a choice made in the car: the folder it was picked from, starting at that song. */
    fun expand(id: String): Pair<List<MediaItem>, Int>? {
        val folderId = id.substringBeforeLast('|', "")
        val songId = id.substringAfterLast('|').toLongOrNull() ?: return null
        val list = if (folderId.isEmpty()) songs() else content(folderId) ?: return null
        val at = list.indexOfFirst { it.id == songId }
        return if (at < 0) null else list.map { QueueItems.of(it) } to at
    }

    /** "Play something called …" from the voice button. */
    fun search(query: String): List<MediaItem> {
        val q = com.sudosoc.sudoplay.ui.foldForSearch(query)
        val all = songs()
        val hits = if (q.isBlank()) all else all.filter {
            com.sudosoc.sudoplay.ui.foldForSearch(it.title).contains(q) || com.sudosoc.sudoplay.ui.foldForSearch(it.artist).contains(q)
        }
        return hits.take(100).map { QueueItems.of(it) }
    }

    /** The queue saved from last time, ready to play; an online song that is about to play gets a fresh link. */
    suspend fun savedQueue(): Triple<List<MediaItem>, Int, Long>? {
        val saved = QueueStore.load(prefs) ?: return null
        // the saved queue may hold voice notes too, which the car's folders do not list
        val all = runCatching { MusicRepository(ctx).loadAudio(0).let { it.songs + it.voice } }.getOrDefault(emptyList())
        val byId = all.associateBy { it.id }
        val resolved = QueueStore.resolve(saved) { q ->
            val song = byId[q.id] ?: q.online?.song
            song?.let { it to q.online?.origin }
        } ?: return null
        val (entries, index, position) = resolved
        val items = entries.map { (song, origin) -> QueueItems.of(song, origin) }.toMutableList()
        val (song, origin) = entries[index]
        if (song.online && origin != null && origin.kind != OnlineKind.Link) fresh(origin, song)?.let { items[index] = QueueItems.of(it, origin) }
        return Triple(items, index, position)
    }

    private suspend fun fresh(origin: OnlineItem, old: Song): Song? = runCatching {
        Online.attach(ctx)
        kotlinx.coroutines.withTimeoutOrNull(12_000) { Online.resolve(origin) }?.copy(id = old.id)
    }.getOrNull()

    companion object {
        const val ROOT = "root"
        private const val SONGS = "songs"
        private const val RECENT = "recent"
        private const val PLAYLISTS = "playlists"
        private const val LIST = "list:"

        /** Who may read the library: this app, Android itself, the car, Bluetooth and the assistant — not any other app. */
        private val TRUSTED = setOf(
            "com.google.android.projection.gearhead", "com.android.bluetooth", "com.google.android.bluetooth", "com.android.systemui",
            "com.google.android.googlequicksearchbox", "com.google.android.apps.googleassistant", "com.google.android.wearable.app",
        )
        fun trusted(pkg: String, own: String) = pkg == own || pkg in TRUSTED
    }
}
