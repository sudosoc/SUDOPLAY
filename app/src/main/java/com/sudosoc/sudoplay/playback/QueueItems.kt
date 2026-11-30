@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.sudosoc.sudoplay.playback

import android.content.SharedPreferences
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import com.sudosoc.sudoplay.data.OnlineRef
import com.sudosoc.sudoplay.data.SavedQueueItem
import com.sudosoc.sudoplay.data.Song
import com.sudosoc.sudoplay.online.OnlineItem

/** How a [Song] becomes something the player can play; used by the app and by the service (resume, car browsing). */
object QueueItems {
    /** Streamed songs get a stable key, so a replay with a fresh link still comes from the cache. */
    fun cacheKey(s: Song): String {
        val u = s.uri
        val yt = u.host?.contains("googlevideo") == true
        return if (yt) "yt-${u.getQueryParameter("id") ?: s.id}-${u.getQueryParameter("itag") ?: ""}-${u.getQueryParameter("clen") ?: ""}"
        else "sp-${s.id}-${(u.host + u.path).hashCode()}"
    }

    fun of(s: Song, origin: OnlineItem? = null): MediaItem = MediaItem.Builder()
        .setMediaId(s.id.toString())
        .setUri(s.uri)
        // only songs with a known length (not radio, not playlists) are worth caching
        .apply { if (s.online && s.durationMs > 0 && s.uri.scheme?.startsWith("http") == true && !s.uri.toString().contains(".m3u8")) setCustomCacheKey(cacheKey(s)) }
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(s.title).setArtist(s.artist).setAlbumTitle(s.album)
                .setArtworkUri(s.artUrl?.let { android.net.Uri.parse(it) } ?: s.uri)
                .setIsPlayable(true).setIsBrowsable(false)
                .setExtras(if (s.online) OnlineRef(s, origin).toBundle() else null)
                .build()
        ).build()
}

/** The queue as it was, saved by the playback service so it is right even when the screen is closed. */
object QueueStore {
    class Saved(val items: List<SavedQueueItem>, val index: Int, val positionMs: Long)

    fun save(prefs: SharedPreferences, p: Player) {
        if (p.mediaItemCount == 0) return          // an empty player (just created) must not erase what was saved
        val items = (0 until p.mediaItemCount).mapNotNull { i ->
            val m = p.getMediaItemAt(i)
            val id = m.mediaId.toLongOrNull() ?: return@mapNotNull null
            SavedQueueItem(id, OnlineRef.fromBundle(id, m.mediaMetadata.extras))
        }
        prefs.edit().putString("q_json", SavedQueueItem.encode(items)).remove("q_ids")
            .putInt("q_idx", p.currentMediaItemIndex).putLong("q_pos", p.currentPosition.coerceAtLeast(0)).apply()
    }

    fun load(prefs: SharedPreferences): Saved? {
        val items = prefs.getString("q_json", null)?.let { SavedQueueItem.decode(it) }
            ?: (prefs.getString("q_ids", "") ?: "").split(",").mapNotNull { it.toLongOrNull() }.map { SavedQueueItem(it, null) }
        if (items.isEmpty()) return null
        return Saved(items, prefs.getInt("q_idx", 0), prefs.getLong("q_pos", 0L))
    }

    /** The saved queue with [find] turning each entry into a song; unknown entries are dropped and the position follows. */
    fun <T> resolve(saved: Saved, find: (SavedQueueItem) -> T?): Triple<List<T>, Int, Long>? {
        val out = ArrayList<T>()
        var index = 0
        var found = false
        saved.items.forEachIndexed { i, q ->
            val t = find(q) ?: return@forEachIndexed
            if (i == saved.index) { index = out.size; found = true }
            out += t
        }
        return if (out.isEmpty()) null else Triple(out, index, if (found) saved.positionMs else 0L)
    }
}
