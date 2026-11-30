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

// Online songs: finding, resolving, playing and downloading them. (Part of [PlayerViewModel].)
internal fun PlayerViewModel.normTitle(s: String) = com.sudosoc.sudoplay.online.TitleKey.of(s)

fun PlayerViewModel.localMatch(item: com.sudosoc.sudoplay.online.OnlineItem, extra: Long? = null): Song? {
    listOfNotNull(extra, item.url.takeIf { it.isNotBlank() }?.let { com.sudosoc.sudoplay.online.Online.idFor(it) }).forEach { id ->
        olib.localFor(id)?.let { l -> byId[l] }?.let { return it }
    }
    if (rawSongs !== matchSrc) {
        matchIdx.clear(); rawSongs.forEach { matchIdx.getOrPut(normTitle(it.title)) { ArrayList() }.add(it) }; matchSrc = rawSongs
    }
    val artist = lyricArtist(item.subtitle.substringBefore(" • "))
    val key = normTitle(lyricTitle(item.title, artist))
    if (key.length < 3) return null
    val at = com.sudosoc.sudoplay.online.OnlineMatch.tokens(artist)
    val dur = item.durationSec
    val hit = matchIdx[key]?.firstOrNull { c ->
        val ca = com.sudosoc.sudoplay.online.OnlineMatch.tokens(c.artist)
        val artistOk = at.isEmpty() || c.artist.isBlank() || c.artist.equals("<unknown>", true) || ca.any { it in at }
        val durOk = dur <= 0 || c.durationMs <= 0 || kotlin.math.abs(c.durationMs / 1000 - dur) <= 6
        artistOk && durOk
    } ?: return null
    // remember the link, so rows show "on this phone" and it keeps working even if the library is rescanned
    if (item.url.isNotBlank()) olib.mapLocal(com.sudosoc.sudoplay.online.Online.idFor(item.url), hit.id)
    if (extra != null && extra < 0) olib.mapLocal(extra, hit.id)
    return hit
}

/** Add to a playlist; an online song that is already on the phone is added as the phone's file. Returns (playlist name, was already in it). */
fun PlayerViewModel.addToPlaylist(pid: String, song: Song): Pair<String, Boolean> {
    val p = store.get(pid) ?: return "" to false
    val id = if (song.online) localMatch(itemOf(song), song.id)?.id ?: song.id else song.id
    val already = id in p.songIds || song.id in p.songIds
    if (!already) store.addSong(pid, id)
    return p.name to already
}

// ---- online songs inside playlists ----
/** A playlist / favorites id → something we can show: the phone's file, the downloaded copy of an online song, or the online song itself. */
fun PlayerViewModel.entrySong(id: Long): Song? {
    byId[id]?.let { return it }
    olib.localFor(id)?.let { l -> byId[l]?.let { return it } }
    return olib.get(id)?.let { olib.stub(it) }
}

fun PlayerViewModel.playlistSongs(id: String): List<Song> = (store.get(id)?.songIds ?: emptyList()).mapNotNull(::entrySong).distinctBy { it.id }

internal fun PlayerViewModel.entryItem(e: com.sudosoc.sudoplay.data.OnlineEntry) = com.sudosoc.sudoplay.online.OnlineItem(
    runCatching { com.sudosoc.sudoplay.online.OnlineKind.valueOf(e.kind) }.getOrDefault(com.sudosoc.sudoplay.online.OnlineKind.Link),
    e.title, e.artist, e.thumb, e.durationSec, e.url)

/** Called when an online song is added to a playlist / favorites: keeps what is needed to list and replay it. */
internal fun PlayerViewModel.rememberOnline(sid: Long) {
    if (sid >= 0 || com.sudosoc.sudoplay.data.ExternalIds.matches(sid) || olib.get(sid) != null) return
    val s = onlineSongs[sid] ?: queue.firstOrNull { it.id == sid } ?: current?.takeIf { it.id == sid } ?: return
    val origin = onlineOrigin[sid]
    olib.put(com.sudosoc.sudoplay.data.OnlineEntry(
        sid, origin?.kind?.name ?: "Link", s.title, s.artist, s.artUrl, s.durationMs / 1000,
        origin?.url ?: s.uri.toString(),
    ))
}

internal fun PlayerViewModel.onlineSources(): List<com.sudosoc.sudoplay.online.OnlineKind> {
    val on = (prefs.getString("online_src", null) ?: "").split(",").toSet()
    val l = listOf(com.sudosoc.sudoplay.online.OnlineKind.YouTube, com.sudosoc.sudoplay.online.OnlineKind.SoundCloud, com.sudosoc.sudoplay.online.OnlineKind.Audius)
    return if (on.size <= 1) l else l.filter { it.name in on }.ifEmpty { l }
}

/** The playable online item for a stored entry (searching by name when the entry has no link yet, and remembering the find). */
internal suspend fun PlayerViewModel.itemFor(e: com.sudosoc.sudoplay.data.OnlineEntry): com.sudosoc.sudoplay.online.OnlineItem? {
    if (!e.needsSearch) return entryItem(e)
    val found = com.sudosoc.sudoplay.online.Online.findFor(e.title, e.artist, e.durationSec, onlineSources()) ?: return null
    olib.put(com.sudosoc.sudoplay.data.OnlineEntry(e.id, found.kind.name, e.title, e.artist, e.thumb ?: found.thumb, if (e.durationSec > 0) e.durationSec else found.durationSec, found.url))
    return found
}

/** Resolve one online item to a playable Song, trying another source when YouTube refuses. */
internal suspend fun PlayerViewModel.resolveOnline(item: com.sudosoc.sudoplay.online.OnlineItem, allowAlt: Boolean = true): Song {
    val on = com.sudosoc.sudoplay.online.Online
    val s = try { on.resolve(item) } catch (e: CancellationException) { throw e } catch (e: Throwable) {
        val alt = if (item.kind == com.sudosoc.sudoplay.online.OnlineKind.YouTube && allowAlt) on.alternative(item) else null
        if (alt == null) throw e
        onlineNote = "YouTube would not give the audio, so this is the ${alt.kind.label} version"
        onlineOrigin[on.idFor(alt.url)] = alt
        on.resolve(alt)
    }
    onlineSongs[s.id] = s
    onlineOrigin.putIfAbsent(s.id, item)
    return s
}

/** A playable copy of any song: local ones as they are, online "stubs" resolved fresh (stream links expire). */
internal suspend fun PlayerViewModel.materialize(song: Song): Song? {
    if (!song.online) return song
    val e = olib.get(song.id) ?: return song
    olib.localFor(song.id)?.let { l -> byId[l]?.let { return it } }
    val item = itemFor(e) ?: return null
    return runCatching { resolveOnline(item) }.getOrNull()?.also { if (it.id != song.id) stubOf[it.id] = song.id }
}

fun PlayerViewModel.playList(list: List<Song>, index: Int, shuffleOn: Boolean = false) {
    if (list.isEmpty()) return
    if (offline && list.any { it.online }) {
        val playable = list.filter { !it.online }
        if (playable.isEmpty()) { android.widget.Toast.makeText(ctx, com.sudosoc.sudoplay.ui.Tr.t("Nothing here is available offline"), android.widget.Toast.LENGTH_SHORT).show(); return }
        val cur = list.getOrNull(index)
        playList(playable, playable.indexOfFirst { it.id == cur?.id }.coerceAtLeast(0), shuffleOn)
        return
    }
    if (list.none { it.online }) { play(list, index, if (shuffleOn) true else null); return }
    val at = index.coerceIn(0, list.lastIndex)
    val order = if (shuffleOn) list.shuffled() else list.drop(at) + list.take(at)
    mixJob?.cancel()
    mixJob = viewModelScope.launch {
        var started = false
        var failed = 0
        for (s in order) {
            val m = withContext(Dispatchers.IO) { materialize(s) }
            if (m == null) { failed++; continue }
            val c = controller ?: continue
            if (!started) { playInternal(listOf(m), 0, null); started = true }
            else c.addMediaItem(toItem(m))
        }
        if (!started) onlineError = "None of these songs could be played right now (the sources may be blocking this network)"
        else if (failed > 0) onlineNote = "$failed song${if (failed == 1) "" else "s"} could not be found and were skipped"
    }
}

/** Download an online song (or every online song of a list): finds the source by name when needed. */
fun PlayerViewModel.downloadSongs(list: List<Song>) {
    val todo = list.filter { it.online && olib.localFor(it.id) == null }
    if (todo.isEmpty()) { android.widget.Toast.makeText(ctx, com.sudosoc.sudoplay.ui.Tr.t("Already on your phone"), android.widget.Toast.LENGTH_SHORT).show(); return }
    if (com.sudosoc.sudoplay.online.DownloadCenter.blockedByWifiOnly()) return
    android.widget.Toast.makeText(ctx, com.sudosoc.sudoplay.ui.Tr.t(if (todo.size == 1) "Looking for the best source…" else "Preparing ${todo.size} songs…"), android.widget.Toast.LENGTH_SHORT).show()
    viewModelScope.launch {
        val items = ArrayList<com.sudosoc.sudoplay.online.OnlineItem>(); val ids = ArrayList<Long?>()
        for (s in todo) {
            val e = olib.get(s.id)
            val item = withContext(Dispatchers.IO) {
                runCatching { if (e != null) itemFor(e) else itemOf(s) }.getOrNull()
            }
            if (item != null) { items += item; ids += s.id }
        }
        if (items.isEmpty()) android.widget.Toast.makeText(ctx, com.sudosoc.sudoplay.ui.Tr.t("Couldn't find a source for these songs"), android.widget.Toast.LENGTH_LONG).show()
        else com.sudosoc.sudoplay.online.DownloadCenter.downloadNow(items, null, ids)
    }
}

/** The song that is playing right now, as something to download (covers songs played from playlist entries too). */
fun PlayerViewModel.downloadCurrent() {
    val s = current ?: return
    if (!s.online) return
    if (com.sudosoc.sudoplay.online.DownloadCenter.blockedByWifiOnly()) return
    com.sudosoc.sudoplay.online.DownloadCenter.downloadNow(listOf(itemOf(s)), null, listOf(s.id, stubOf[s.id]))
}

/**
 * What to download for a song that is playing: the real title, artist, cover and length the player already knows
 * (the item it was found as can be a bare pasted link with no details), with the page link from where it came.
 */
internal fun PlayerViewModel.itemOf(s: Song): com.sudosoc.sudoplay.online.OnlineItem {
    val o = onlineOrigin[s.id]
    val artist = s.artist.takeIf { it.isNotBlank() && it != "Stream" && it != "Radio" && it != "Online" } ?: o?.subtitle.orEmpty()
    return com.sudosoc.sudoplay.online.OnlineItem(
        o?.kind ?: com.sudosoc.sudoplay.online.OnlineKind.Link, s.title.ifBlank { o?.title.orEmpty() }, artist,
        s.artUrl ?: o?.thumb, if (s.durationMs > 0) s.durationMs / 1000 else o?.durationSec ?: 0, o?.url ?: s.uri.toString(),
    )
}

/** Local copy of the playing online song, if it has been downloaded. */
fun PlayerViewModel.localCopyOf(s: Song?): Song? {
    s ?: return null
    if (!s.online) return null
    val ids = listOfNotNull(s.id, stubOf[s.id], onlineOrigin[s.id]?.let { com.sudosoc.sudoplay.online.Online.idFor(it.url) })
    return ids.firstNotNullOfOrNull { olib.localFor(it) }?.let { byId[it] }
}

fun PlayerViewModel.openPreview(title: String, thumb: String?, url: String) {
    val st = PlaylistPreview(title, thumb, url); preview = st
    viewModelScope.launch {
        try {
            val imp = withContext(Dispatchers.IO) { com.sudosoc.sudoplay.online.PlaylistImport.fromLink(url) }
            st.tracks = imp.tracks; if (st.title.isBlank()) st.title = imp.name
        }
        catch (e: Throwable) { st.error = com.sudosoc.sudoplay.online.Friendly.of(e) }
        finally { st.loading = false }
    }
}

fun PlayerViewModel.closePreview() { preview = null }

internal fun PlayerViewModel.entryOf(t: com.sudosoc.sudoplay.online.ImpTrack): com.sudosoc.sudoplay.data.OnlineEntry {
    val key = if (t.url.isNotBlank()) t.url else "search:" + (t.artist + "|" + t.title).lowercase().replace(Regex("\\s+"), " ").trim()
    return com.sudosoc.sudoplay.data.OnlineEntry(com.sudosoc.sudoplay.online.Online.idFor(key), t.kind?.name ?: "Link", t.title, t.artist, t.thumb, t.durationSec, t.url)
}

fun PlayerViewModel.previewId(t: com.sudosoc.sudoplay.online.ImpTrack): Long = entryOf(t).id

/** An online search result as a song that can be ticked, queued, favourited or put in a playlist. Folders / blank links give null. */
fun PlayerViewModel.songForOnline(item: com.sudosoc.sudoplay.online.OnlineItem): Song? {
    if (item.url.isBlank() || item.collection != null) return null
    val e = com.sudosoc.sudoplay.data.OnlineEntry(com.sudosoc.sudoplay.online.Online.idFor(item.url), item.kind.name, item.title, item.subtitle, item.thumb, item.durationSec, item.url)
    if (olib.get(e.id) == null) olib.put(e)
    return entrySong(e.id)
}

/** The previewed songs as playable entries (only now are they remembered by the app; no playlist is created). */
fun PlayerViewModel.previewSongs(p: PlaylistPreview): List<Song> {
    val es = p.tracks.map(::entryOf); olib.putAll(es)
    return es.mapNotNull { entrySong(it.id) }.distinctBy { it.id }
}

/** "Add to my playlists": only when the user asks for it. */
fun PlayerViewModel.previewAdd(p: PlaylistPreview) {
    if (p.added) return
    val es = p.tracks.map(::entryOf); olib.putAll(es)
    val pl = store.create(p.title.ifBlank { "Playlist" })
    store.addSongs(pl.id, es.map { it.id })
    p.added = true
    android.widget.Toast.makeText(ctx, com.sudosoc.sudoplay.ui.Tr.t("Added “${pl.name}” to your playlists"), android.widget.Toast.LENGTH_SHORT).show()
}

/** Turns suggested songs (Discovery charts) into a playlist of "name only" entries. */
fun PlayerViewModel.saveTracksAsPlaylist(name: String, tracks: List<com.sudosoc.sudoplay.online.DTrack>): String {
    val entries = tracks.map { t ->
        val key = "search:" + (t.artist + "|" + t.title).lowercase().replace(Regex("\\s+"), " ").trim()
        com.sudosoc.sudoplay.data.OnlineEntry(com.sudosoc.sudoplay.online.Online.idFor(key), "Link", t.title, t.artist, t.thumb, t.durationSec, "")
    }
    olib.putAll(entries)
    val p = store.create(name)
    store.addSongs(p.id, entries.map { it.id })
    return p.name
}

internal fun PlayerViewModel.lyricArtist(a: String) = a.replace(Regex("""\s*-\s*Topic$""", RegexOption.IGNORE_CASE), "").replace(Regex("""VEVO$""", RegexOption.IGNORE_CASE), "").trim()

/** "Artist - Song (Official Video)" → "Song" when the left part is the artist. */
internal fun PlayerViewModel.lyricTitle(title: String, artist: String): String {
    val m = Regex("""\s[-–—]\s""").find(title) ?: return title
    val l = title.substring(0, m.range.first); val r = title.substring(m.range.last + 1)
    val at = com.sudosoc.sudoplay.online.OnlineMatch.tokens(artist)
    return when {
        com.sudosoc.sudoplay.online.OnlineMatch.tokens(l).any { it in at } -> r
        com.sudosoc.sudoplay.online.OnlineMatch.tokens(r).any { it in at } -> l
        else -> title
    }
}

fun PlayerViewModel.findOnline(song: Song) { onlineQuery = (song.title + " " + song.artist.takeIf { !it.equals("<unknown>", true) }.orEmpty()).trim(); wantTab = 5 }

fun PlayerViewModel.toggleSheikh(name: String, key: String) {
    favSheikhs = if (favSheikhs.any { it.second == key }) favSheikhs.filter { it.second != key } else favSheikhs + (name to key)
    prefs.edit().putString("fav_sheikhs", favSheikhs.joinToString("\n") { it.first + "\t" + it.second }).apply()
}

fun PlayerViewModel.cancelOnline() { playJob?.cancel(); playJob = null; onlineBusy = null }

/** Runs a "play this now" lookup, replacing whatever was still loading. */
internal fun PlayerViewModel.loadNow(key: String, block: suspend () -> Unit) {
    playJob?.cancel()
    mixJob?.cancel()
    onlineBusy = key; onlineError = null; onlineNote = null
    val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
        try { block() }
        catch (e: CancellationException) { throw e }
        catch (e: Throwable) { onlineError = com.sudosoc.sudoplay.online.Friendly.of(e) }
        finally { if (playJob === coroutineContext[Job]) { playJob = null; onlineBusy = null } }
    }
    playJob = job
    job.start()
}

/** mode 0 = play now, 1 = play next, 2 = add to queue. Tapping the song that is loading cancels it. */
fun PlayerViewModel.playOnline(item: com.sudosoc.sudoplay.online.OnlineItem, mode: Int = 0, fallbackTried: Boolean = false) {
    if (mode == 0 && onlineBusy == item.url) { cancelOnline(); return }
    // already downloaded? play the file on the phone
    localMatch(item)?.let { loc ->
        when (mode) { 0 -> { cancelOnline(); play(listOf(loc), 0) }; 1 -> playNext(loc); else -> addToQueue(loc) }
        return
    }
    if (offline) { onlineError = "You're offline — only songs saved on this phone can play"; return }
    suspend fun place() {
        val s = resolveOnline(item, !fallbackTried)
        val c = controller
        if (mode == 0 || c == null || c.mediaItemCount == 0) play(listOf(s), 0)
        else if (mode == 1) c.addMediaItem(c.currentMediaItemIndex + 1, toItem(s))
        else c.addMediaItem(toItem(s))
    }
    if (mode == 0) loadNow(item.url) { place() }
    else viewModelScope.launch {
        try { place() }
        catch (e: CancellationException) { throw e }
        catch (e: Throwable) { onlineError = com.sudosoc.sudoplay.online.Friendly.of(e) }
    }
}

/** Play something by name only (Discovery charts, imported "Artist - Title" lines). */
fun PlayerViewModel.playByName(title: String, artist: String, durationSec: Long = 0, thumb: String? = null) {
    val key = "name:$title"
    if (onlineBusy == key) { cancelOnline(); return }
    loadNow(key) {
        val found = com.sudosoc.sudoplay.online.Online.findFor(title, artist, durationSec, onlineSources())
            ?: throw java.io.IOException("Could not find “$title” on your search sources")
        val item = if (thumb != null && found.thumb == null) com.sudosoc.sudoplay.online.OnlineItem(found.kind, found.title, found.subtitle, thumb, found.durationSec, found.url) else found
        localMatch(item)?.let { play(listOf(it), 0); return@loadNow }
        play(listOf(resolveOnline(item)), 0)
    }
}

/** Plays a list of direct-file items (a reciter's surahs, an archive.org item…) as a queue, starting at [start]. */
fun PlayerViewModel.playOnlineAll(items: List<com.sudosoc.sudoplay.online.OnlineItem>, start: com.sudosoc.sudoplay.online.OnlineItem) {
    val playable = items.filter { it.kind.direct && it.collection == null && it.url.isNotBlank() }
    if (playable.isEmpty()) return
    loadNow(start.url) {
        val songs = playable.map { item -> com.sudosoc.sudoplay.online.Online.resolve(item).also { onlineSongs[it.id] = it; onlineOrigin[it.id] = item } }
        play(songs, playable.indexOf(start).coerceAtLeast(0))
    }
}

fun PlayerViewModel.playOnlineLink(link: String) {
    viewModelScope.launch {
        try { playOnline(com.sudosoc.sudoplay.online.Online.fromLink(link)) }
        catch (e: CancellationException) { throw e }
        catch (e: Throwable) { onlineError = com.sudosoc.sudoplay.online.Friendly.of(e) }
    }
}

/** A song that cannot be played does not stop the music: jump to the next one in the queue and say so. */
internal fun PlayerViewModel.skipBroken(): Boolean {
    val c = controller ?: return false
    // with repeat-all a queue where everything fails would otherwise skip forever
    if (!c.hasNextMediaItem() || ++errorStreak >= c.mediaItemCount) return false
    c.seekToNextMediaItem(); c.prepare(); c.play()
    onlineNote = "Skipped — couldn't play that song"
    return true
}

/** A file on the phone that was removed, moved or is damaged: say so, go on with the next one and rescan. */
internal fun PlayerViewModel.brokenFile(cur: Song) {
    refreshLibrary()
    // the queue restored at launch, nobody pressed play: stay quiet
    if (controller?.playWhenReady == false) return
    android.widget.Toast.makeText(ctx, com.sudosoc.sudoplay.ui.Tr.t("Couldn't play “${cur.title}” — the file is missing or damaged"), android.widget.Toast.LENGTH_LONG).show()
    skipBroken()
}

/** Stream links expire after a few hours: fetch a new one and carry on from the same position. */
internal fun PlayerViewModel.refreshLink(cur: Song, origin: com.sudosoc.sudoplay.online.OnlineItem, error: androidx.media3.common.PlaybackException) {
    val c = controller ?: return
    val position = c.currentPosition
    viewModelScope.launch {
        val fresh = runCatching { com.sudosoc.sudoplay.online.Online.resolve(origin) }.getOrNull()
        val index = c.currentMediaItemIndex
        if (c.currentMediaItem?.mediaId != cur.id.toString()) return@launch       // the user moved on meanwhile
        if (fresh == null) { giveUp(cur, error); return@launch }
        val song = fresh.copy(id = cur.id)
        onlineSongs[cur.id] = song
        c.replaceMediaItem(index, toItem(song))
        c.seekTo(index, position)
        c.prepare()
    }
}

internal fun PlayerViewModel.giveUp(cur: Song, error: androidx.media3.common.PlaybackException) {
    // nobody pressed play (the queue restored at launch): do not start another song by itself
    if (controller?.playWhenReady == false) return
    val code = (error.cause as? androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException)?.responseCode
    val origin = onlineOrigin[cur.id]
    if (origin != null && origin.kind == com.sudosoc.sudoplay.online.OnlineKind.YouTube && onlineBusy == null) {
        // the stream URL resolved but the server refused it: try the same song elsewhere
        viewModelScope.launch {
            val alt = com.sudosoc.sudoplay.online.Online.alternative(origin)
            if (alt != null) { onlineNote = "YouTube refused the stream — playing the ${alt.kind.label} version"; playOnline(alt, 0, true) }
            else if (!skipBroken()) onlineError = "YouTube refused this stream (HTTP ${code ?: "error"}) and no other source has it."
        }
        return
    }
    if (skipBroken()) return
    onlineError = when (code) {
        403, 410 -> "The source refused this stream (HTTP $code). YouTube does this often — try SoundCloud or radio, or search again later."
        else -> "Playback failed: ${error.errorCodeName}"
    }
}
