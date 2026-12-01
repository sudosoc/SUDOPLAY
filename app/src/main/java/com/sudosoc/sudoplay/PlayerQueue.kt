package com.sudosoc.sudoplay

import com.sudosoc.sudoplay.PlayerViewModel.*
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.database.ContentObserver
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.os.bundleOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import com.sudosoc.sudoplay.data.AppSettings
import com.sudosoc.sudoplay.data.CoverStore
import com.sudosoc.sudoplay.data.EqPresets
import com.sudosoc.sudoplay.data.FxScene
import com.sudosoc.sudoplay.data.FxScenes
import com.sudosoc.sudoplay.data.FxSection
import com.sudosoc.sudoplay.data.FxSections
import com.sudosoc.sudoplay.data.FxState
import com.sudosoc.sudoplay.data.Haptics
import com.sudosoc.sudoplay.data.Lyrics
import com.sudosoc.sudoplay.data.LyricsFetcher
import com.sudosoc.sudoplay.data.LyricsLoader
import com.sudosoc.sudoplay.data.MusicRepository
import com.sudosoc.sudoplay.data.PlaylistStore
import com.sudosoc.sudoplay.data.Smart
import com.sudosoc.sudoplay.data.Song
import com.sudosoc.sudoplay.playback.Analyzer
import com.sudosoc.sudoplay.playback.FxBus
import com.sudosoc.sudoplay.playback.PlaybackService
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import com.sudosoc.sudoplay.data.OnlineRef
import com.sudosoc.sudoplay.data.SavedQueueItem
import com.sudosoc.sudoplay.playback.QueueItems
import com.sudosoc.sudoplay.playback.QueueStore
import kotlinx.coroutines.withContext
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.random.Random

// The queue and the playback controls. (Part of [PlayerViewModel].)
// ---- the queue ----
fun PlayerViewModel.moveInQueue(from: Int, to: Int) { controller?.let { if (from in 0 until it.mediaItemCount && to in 0 until it.mediaItemCount && from != to) it.moveMediaItem(from, to) } }

/** Make queue item [i] the next one to play. */
fun PlayerViewModel.queueItemNext(i: Int) {
    val c = controller ?: return
    val cur = c.currentMediaItemIndex
    if (i == cur) return
    moveInQueue(i, if (i > cur) cur + 1 else cur)
}

fun PlayerViewModel.clearQueueKeepCurrent() {
    val c = controller ?: return
    val keep = c.currentMediaItemIndex
    val before = queue.take(keep)
    val after = queue.drop(keep + 1)
    for (i in c.mediaItemCount - 1 downTo 0) if (i != keep) c.removeMediaItem(i)
    if (before.size + after.size > 0) undo.show("Queue cleared") {
        controller?.let { now ->
            now.addMediaItems(0, before.map { toItem(it) })
            now.addMediaItems(after.map { toItem(it) })
        }
    }
}

/** Returns the new playlist's name. */
fun PlayerViewModel.saveQueueAsPlaylist(): String {
    val pl = store.create(current?.title?.let { "Queue • $it" } ?: "Queue")
    queue.filterNot { com.sudosoc.sudoplay.data.ExternalIds.matches(it.id) }.forEach { addToPlaylist(pl.id, it) }
    return pl.name
}

fun PlayerViewModel.shuffleAll() { val l = songs; if (l.isNotEmpty()) play(l, l.indices.random(), true) }

fun PlayerViewModel.playSearch(query: String) {
    val q = com.sudosoc.sudoplay.ui.foldForSearch(query)
    val hits = if (q.isBlank()) emptyList() else songs.filter {
        com.sudosoc.sudoplay.ui.foldForSearch(it.title).contains(q) || com.sudosoc.sudoplay.ui.foldForSearch(it.artist).contains(q)
    }
    if (hits.isEmpty()) shuffleAll() else play(hits, 0)
}

fun PlayerViewModel.resumeNow() { controller?.let { if (it.mediaItemCount > 0) it.play() else shuffleAll() } }

// ---- lecture mode (long audio remembers position + speed) ----
internal fun PlayerViewModel.lectureSong(s: Song?) = s != null && settings.lectureMode.value && s.durationMs >= settings.lectureMinutes.value * 60_000L

internal fun PlayerViewModel.saveLecture() {
    if (com.sudosoc.sudoplay.data.Backup.replaced) return   // restored data waits for the restart
    val c = controller ?: return
    val s = current ?: return
    if (!lectureSong(s) || !c.isPlaying) return
    val pos = c.currentPosition
    val e = prefs.edit()
    if (pos < 5_000 || pos > s.durationMs - 8_000) e.remove("lec_${s.id}") else e.putLong("lec_${s.id}", pos)
    e.putFloat("lecs_${s.id}", c.playbackParameters.speed).apply()
}

internal fun PlayerViewModel.loadBookmarks(): Map<Long, List<Bookmark>> = runCatching {
    val o = org.json.JSONObject(prefs.getString("bookmarks", "{}") ?: "{}")
    o.keys().asSequence().associate { k ->
        val a = o.getJSONArray(k)
        k.toLong() to List(a.length()) { i -> a.getJSONArray(i).let { Bookmark(it.getLong(0), it.getString(1)) } }
    }
}.getOrDefault(emptyMap())

internal fun PlayerViewModel.saveBookmarks() {
    val o = org.json.JSONObject()
    bookmarks.forEach { (id, list) -> o.put(id.toString(), org.json.JSONArray(list.map { org.json.JSONArray().put(it.ms).put(it.note) })) }
    prefs.edit().putString("bookmarks", o.toString()).apply()
}

fun PlayerViewModel.addBookmark() {
    val s = current ?: return
    val ms = position
    val l = lyrics
    val line = if (l != null && l.synced) l.lines.lastOrNull { it.timeMs <= ms }?.text?.trim()?.take(48)?.takeIf { it.isNotEmpty() } else null
    val note = line ?: "Bookmark"
    bookmarks = bookmarks + (s.id to ((bookmarks[s.id] ?: emptyList()) + Bookmark(ms, note)).sortedBy { it.ms })
    saveBookmarks(); haptics.click()
}

fun PlayerViewModel.removeBookmark(songId: Long, ms: Long) {
    bookmarks = bookmarks + (songId to (bookmarks[songId] ?: emptyList()).filter { it.ms != ms })
    saveBookmarks()
}

internal fun PlayerViewModel.tryRestore() {
    val c = controller ?: return
    if (restored || !libraryLoaded) return
    if (c.mediaItemCount > 0) { restored = true; return }
    val saved = QueueStore.load(prefs) ?: run { restored = true; return }
    // without access to the files the phone songs cannot be found: wait, rather than restoring (and saving) half a queue
    if (!hasLibraryAccess && saved.items.any { it.online == null }) return
    restored = true
    val (items, index, position) = QueueStore.resolve(saved) { q ->
        val song = byId[q.id] ?: q.online?.let { ref ->
            onlineSongs[q.id] = ref.song
            ref.origin?.let { onlineOrigin.putIfAbsent(q.id, it) }
            ref.song
        }
        song?.let { toItem(it) }
    } ?: return
    c.setMediaItems(items, index, position)
    // an online link may have expired since last time: it is refreshed when the player reports it (see onPlayerError)
    c.prepare()
    if (settings.autoPlayLaunch.value) c.play()
}

/** Same song + same quality = same key, even though the signed link changes every time it is resolved. */
/** Lengths of the songs still to come, in the order the player will take them. */
internal fun PlayerViewModel.upcomingLengths(): List<Long> {
    val after = queue.drop(queueIndex + 1).map { it.durationMs }
    val c = controller ?: return after
    val line = c.currentTimeline
    if (!c.shuffleModeEnabled || line.windowCount != queue.size) return after
    val out = ArrayList<Long>()
    var i = c.currentMediaItemIndex
    while (out.size < line.windowCount) {
        i = line.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, true)
        if (i == androidx.media3.common.C.INDEX_UNSET) break
        out += queue.getOrNull(i)?.durationMs ?: 0
    }
    return out
}

internal fun PlayerViewModel.toItem(s: Song): MediaItem = QueueItems.of(s, onlineOrigin[s.id])

/** The song behind a queue item: from the library, from this session, or rebuilt from what the item itself carries. */
internal fun PlayerViewModel.songOf(m: MediaItem): Song? {
    val id = m.mediaId.toLongOrNull() ?: return null
    byId[id]?.let { return it }
    onlineSongs[id]?.let { return it }
    if (com.sudosoc.sudoplay.data.ExternalIds.matches(id)) {
        val md = m.mediaMetadata
        val uri = md.artworkUri ?: m.localConfiguration?.uri ?: return null
        return Song(id, md.title?.toString().orEmpty(), md.artist?.toString().orEmpty(), md.albumTitle?.toString().orEmpty(), -1, 0, uri, 0, 0)
            .also { onlineSongs[id] = it }
    }
    val ref = OnlineRef.fromBundle(id, m.mediaMetadata.extras) ?: return null
    onlineSongs[id] = ref.song
    ref.origin?.let { onlineOrigin.putIfAbsent(id, it) }
    return ref.song
}

// ---- playback actions ----
fun PlayerViewModel.play(list: List<Song>, index: Int, shuffleOn: Boolean? = null) { mixJob?.cancel(); playInternal(list, index, shuffleOn) }

internal fun PlayerViewModel.playInternal(list: List<Song>, index: Int, shuffleOn: Boolean?) {
    val c = controller ?: return
    if (list.isEmpty()) return
    shuffleOn?.let { c.shuffleModeEnabled = it }
    val idx = index.coerceIn(0, list.lastIndex)
    val chosen = list[idx]
    val lecture = lectureSong(chosen)
    c.setMediaItems(list.map(::toItem), idx, if (lecture) prefs.getLong("lec_${chosen.id}", 0L) else 0L)
    if (lecture) prefs.getFloat("lecs_${chosen.id}", 0f).takeIf { it > 0f }?.let { c.setPlaybackSpeed(it) }
    c.prepare(); c.play()
}

fun PlayerViewModel.shufflePlay(list: List<Song>) {
    if (list.isNotEmpty()) play(list, Random.nextInt(list.size), true)
}

fun PlayerViewModel.togglePlay() {
    val c = controller ?: return
    if (c.isPlaying) c.pause() else { if (c.playbackState == Player.STATE_IDLE) c.prepare(); c.play() }
}

fun PlayerViewModel.next() { controller?.seekToNext() }

fun PlayerViewModel.previous() { controller?.seekToPrevious() }

fun PlayerViewModel.seekTo(ms: Long) { controller?.seekTo(ms); position = ms }

fun PlayerViewModel.toggleShuffle() { controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }

fun PlayerViewModel.cycleRepeat() {
    controller?.let {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }
}

fun PlayerViewModel.playNext(song: Song) {
    if (song.online && olib.get(song.id) != null) { viewModelScope.launch { materialize(song)?.let { playNext(it) } }; return }
    val c = controller ?: return
    if (c.mediaItemCount == 0) play(listOf(song), 0)
    else c.addMediaItem(c.currentMediaItemIndex + 1, toItem(song))
}

fun PlayerViewModel.addToQueue(song: Song) {
    if (song.online && olib.get(song.id) != null) { viewModelScope.launch { materialize(song)?.let { addToQueue(it) } }; return }
    val c = controller ?: return
    if (c.mediaItemCount == 0) play(listOf(song), 0) else c.addMediaItem(toItem(song))
}

internal suspend fun PlayerViewModel.resolvedForQueue(s: Song): Song? = if (s.online && olib.get(s.id) != null) materialize(s) else s

/** Insert [list] right after the current song, keeping the order shown on screen. */
fun PlayerViewModel.playNextAll(list: List<Song>) {
    viewModelScope.launch {
        var k = 0
        for (s in list) {
            val r = resolvedForQueue(s) ?: continue
            val c = controller ?: return@launch
            if (c.mediaItemCount == 0) { play(listOf(r), 0); k = 1 }
            else { c.addMediaItem((c.currentMediaItemIndex + 1 + k).coerceAtMost(c.mediaItemCount), toItem(r)); k++ }
        }
    }
}

fun PlayerViewModel.addToQueueAll(list: List<Song>) {
    viewModelScope.launch {
        for (s in list) {
            val r = resolvedForQueue(s) ?: continue
            val c = controller ?: return@launch
            if (c.mediaItemCount == 0) play(listOf(r), 0) else c.addMediaItem(toItem(r))
        }
    }
}

/** Returns how many were newly added. */
fun PlayerViewModel.favoriteAll(list: List<Song>): Int {
    var n = 0
    list.forEach { s -> if (!store.isFav(s.id)) { store.addSong(com.sudosoc.sudoplay.data.FAV_ID, s.id); n++ } }
    return n
}

fun PlayerViewModel.removeFromQueue(index: Int) {
    val c = controller ?: return
    if (index !in 0 until c.mediaItemCount) return
    val song = queue.getOrNull(index)
    c.removeMediaItem(index)
    if (song != null) undo.show("Removed from queue") { controller?.let { it.addMediaItem(index.coerceAtMost(it.mediaItemCount), toItem(song)) } }
}

fun PlayerViewModel.jumpTo(index: Int) { controller?.let { it.seekToDefaultPosition(index); it.play() } }
