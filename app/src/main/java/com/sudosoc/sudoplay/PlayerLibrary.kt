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

// The library and its files: filters, edits, deletes, imports, backups and updates. (Part of [PlayerViewModel].)
// ---- cover + lyrics saved next to a download ----
internal fun PlayerViewModel.saveExtras(job: com.sudosoc.sudoplay.online.DlJob) {
    if (!settings.dlExtras.value) return
    val id = job.songId
    viewModelScope.launch(Dispatchers.IO) {
        var coverJpeg: ByteArray? = null
        runCatching {
            job.thumb?.let { u ->
                com.sudosoc.sudoplay.online.Online.fetchBytes(u)?.let { b ->
                    android.graphics.BitmapFactory.decodeByteArray(b, 0, b.size)?.let { bmp ->
                        val side = minOf(bmp.width, bmp.height)
                        val sq = if (bmp.width == bmp.height) bmp else android.graphics.Bitmap.createBitmap(bmp, (bmp.width - side) / 2, (bmp.height - side) / 2, side, side)
                        CoverStore.saveForId(ctx, id, sq)
                        coverJpeg = java.io.ByteArrayOutputStream().also { o -> sq.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, o) }.toByteArray()
                    }
                }
            }
        }
        runCatching {
            var artist = lyricArtist(job.artist)
            var title = job.title
            if (artist.isBlank()) Regex("""\s[-–—]\s""").find(title)?.let { m -> artist = title.substring(0, m.range.first).trim(); title = title.substring(m.range.last + 1) }
            val tmp = Song(id, lyricTitle(title, artist), artist, "", 0, job.durSec * 1000, android.net.Uri.EMPTY, 0, 0)
            LyricsFetcher.fetch(ctx, tmp)
        }
        // finally put the name, cover and lyrics inside the file itself, so they travel with it
        runCatching {
            if (id > 0) {
                val uri = android.content.ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                com.sudosoc.sudoplay.data.TagWriter.write(ctx, uri, null, com.sudosoc.sudoplay.data.Tags(job.title, job.artist, cover = coverJpeg, lyrics = LyricsFetcher.raw(ctx, id)))
            }
        }
    }
}

/** Downloaded songs: everything in Music/SUDOPLAY plus whatever a playlist entry was mapped to. */
fun PlayerViewModel.downloadedSongs(): List<Song> {
    val mapped = olib.localIds()
    return rawSongs.filter { it.folder.contains("SUDOPLAY", true) || it.id in mapped }.sortedByDescending { it.dateAdded }
}

fun PlayerViewModel.isDownloadedSong(s: Song) = s.folder.endsWith("SUDOPLAY") || olib.isDownloaded(s.id)

/** Saves new details into the file (when its format allows) and the library; optionally fetches cover and lyrics by the new name. */
fun PlayerViewModel.editDetails(song: Song, title: String, artist: String, album: String, lookUp: Boolean, done: (String) -> Unit) {
    viewModelScope.launch {
        // first make sure we may change the file at all, asking Android's question if needed
        val barrier = withContext(Dispatchers.IO) {
            try { ctx.contentResolver.openFileDescriptor(song.uri, "rw")?.close(); null }
            catch (e: SecurityException) { e }
            catch (e: Exception) { null }
        }
        if (barrier != null) {
            val sender = when {
                android.os.Build.VERSION.SDK_INT >= 30 -> MediaStore.createWriteRequest(ctx.contentResolver, listOf(song.uri)).intentSender
                android.os.Build.VERSION.SDK_INT == 29 && barrier is android.app.RecoverableSecurityException -> barrier.userAction.actionIntent.intentSender
                else -> null
            }
            if (sender == null) { done(DENIED); return@launch }
            askSystem(sender) { ok -> if (ok) writeDetails(song, title, artist, album, lookUp, done) else done(DENIED) }
        } else writeDetails(song, title, artist, album, lookUp, done)
    }
}

internal fun PlayerViewModel.writeDetails(song: Song, title: String, artist: String, album: String, lookUp: Boolean, done: (String) -> Unit) {
    viewModelScope.launch {
        val msg = withContext(Dispatchers.IO) {
            val inFile = com.sudosoc.sudoplay.data.TagWriter.edit(ctx, song.uri, title, artist, album)
            val inLibrary = runCatching {
                ctx.contentResolver.update(song.uri, android.content.ContentValues().apply {
                    put(MediaStore.Audio.Media.TITLE, title)
                    put(MediaStore.Audio.Media.ARTIST, artist)
                    put(MediaStore.Audio.Media.ALBUM, album)
                }, null, null) > 0
            }.getOrDefault(false)
            if (!inFile && !inLibrary) return@withContext DENIED
            // make Android read the file again, so the library shows what is really inside it
            if (inFile && song.path.isNotBlank()) android.media.MediaScannerConnection.scanFile(ctx, arrayOf(song.path), null, null)
            var cover = false; var lyr = false
            if (lookUp) {
                runCatching {
                    val q = android.net.Uri.encode("$artist $title".trim())
                    val j = org.json.JSONObject(com.sudosoc.sudoplay.online.Online.getJson("https://api.deezer.com/search?q=$q&limit=1"))
                    val url = j.optJSONArray("data")?.optJSONObject(0)?.optJSONObject("album")?.let { it.optString("cover_big").ifBlank { it.optString("cover_medium") } }
                    if (!url.isNullOrBlank()) com.sudosoc.sudoplay.online.Online.fetchBytes(url)?.let { b ->
                        android.graphics.BitmapFactory.decodeByteArray(b, 0, b.size)?.let { CoverStore.saveForId(ctx, song.id, it); cover = true }
                    }
                }
                runCatching {
                    val tmp = Song(song.id, lyricTitle(title, artist), artist, "", 0, song.durationMs, song.uri, 0, 0)
                    lyr = LyricsFetcher.fetch(ctx, tmp, force = true) != null
                }
            }
            if (!inFile) "Saved in this phone's library only — this file type cannot be rewritten"
            else "Saved" + (if (cover) " • cover found" else "") + (if (lyr) " • lyrics found" else "")
        }
        refreshLibrary()
        done(msg)
    }
}

fun PlayerViewModel.systemRequestShown() { systemRequest = null }

fun PlayerViewModel.systemRequestResult(ok: Boolean) { val f = pendingSystem; pendingSystem = null; f?.invoke(ok) }

internal fun PlayerViewModel.askSystem(sender: android.content.IntentSender, done: (Boolean) -> Unit) { pendingSystem = done; systemRequest = SystemRequest(sender, done) }

/** Deletes the files, asking Android for confirmation when needed; reports how many went. */
fun PlayerViewModel.deleteDownloads(list: List<Song>, done: (Int) -> Unit) = deleteFiles(list) { gone ->
    if (gone.isNotEmpty()) {
        olib.unmapLocal(gone)
        store.items.toList().forEach { p -> gone.forEach { g -> if (g in p.songIds) store.removeSong(p.id, g) } }
        val c = controller
        if (c != null) for (i in c.mediaItemCount - 1 downTo 0) if (c.getMediaItemAt(i).mediaId.toLongOrNull() in gone) c.removeMediaItem(i)
        refreshLibrary()
    }
    done(gone.size)
}

/** Only the files: [done] gets the ids that are really gone. Playlists are left to the caller. */
internal fun PlayerViewModel.deleteFiles(list: List<Song>, done: (Set<Long>) -> Unit) {
    viewModelScope.launch {
        val gone = HashSet<Long>()
        val refused = ArrayList<Song>()
        var recover: android.content.IntentSender? = null
        withContext(Dispatchers.IO) {
            for (s in list) {
                try { if (ctx.contentResolver.delete(s.uri, null, null) > 0) gone += s.id else refused += s }
                catch (e: SecurityException) {
                    refused += s
                    if (android.os.Build.VERSION.SDK_INT == 29 && e is android.app.RecoverableSecurityException && recover == null) recover = e.userAction.actionIntent.intentSender
                }
            }
        }
        val r29 = recover
        when {
            refused.isNotEmpty() && android.os.Build.VERSION.SDK_INT >= 30 -> {
                val pi = MediaStore.createDeleteRequest(ctx.contentResolver, refused.map { it.uri })
                askSystem(pi.intentSender) { ok -> if (ok) gone += refused.map { it.id }; done(gone) }
            }
            // Android 10 grants one file per question
            r29 != null -> askSystem(r29) { ok -> if (ok) { val s = refused.first(); if (runCatching { ctx.contentResolver.delete(s.uri, null, null) }.getOrDefault(0) > 0) gone += s.id }; done(gone) }
            else -> done(gone)
        }
    }
}

/** [input] is a link, or pasted / loaded text. Creates the playlist and calls [done] with a message (error or result). */
fun PlayerViewModel.importPlaylist(input: String, nameHint: String, done: (String) -> Unit) {
    if (importBusy != null) return
    importBusy = "Reading the playlist…"
    viewModelScope.launch {
        try {
            val text = input.trim()
            val one = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
            val imp = withContext(Dispatchers.IO) {
                if (one.size == 1 && com.sudosoc.sudoplay.online.Online.isLink(one[0])) com.sudosoc.sudoplay.online.PlaylistImport.fromLink(one[0])
                else com.sudosoc.sudoplay.online.PlaylistImport.parseText(nameHint.ifBlank { "Imported playlist" }, text)
            }
            if (imp.tracks.isEmpty()) { done("No songs found in that"); return@launch }
            importBusy = "Adding ${imp.tracks.size} songs…"
            val entries = imp.tracks.map { t ->
                val key = if (t.url.isNotBlank()) t.url else "search:" + (t.artist + "|" + t.title).lowercase().replace(Regex("\\s+"), " ").trim()
                com.sudosoc.sudoplay.data.OnlineEntry(com.sudosoc.sudoplay.online.Online.idFor(key), t.kind?.name ?: "Link", t.title, t.artist, t.thumb, t.durationSec, t.url)
            }
            olib.putAll(entries)
            val p = store.create(nameHint.ifBlank { imp.name })
            store.addSongs(p.id, entries.map { it.id })
            done("Imported ${entries.size} songs into “${p.name}”")
            android.widget.Toast.makeText(ctx, com.sudosoc.sudoplay.ui.Tr.t("Imported ${entries.size} songs — see Playlists"), android.widget.Toast.LENGTH_LONG).show()
        } catch (e: Throwable) {
            val msg = com.sudosoc.sudoplay.online.Friendly.of(e)
            done(msg)
            android.widget.Toast.makeText(ctx, com.sudosoc.sudoplay.ui.Tr.t("Import failed: $msg"), android.widget.Toast.LENGTH_LONG).show()
        } finally { importBusy = null }
    }
}

fun PlayerViewModel.dismissUpdate() { update?.let { prefs.edit().putString("update_dismissed", it.version).apply() }; update = null }

/** [asked] = the user pressed "Check now": answer even when there is nothing new, and ignore "Later". */
fun PlayerViewModel.checkForUpdate(asked: Boolean = false) {
    val day = 24 * 60 * 60 * 1000L
    if (!asked && (!settings.updateCheck.value || offline || System.currentTimeMillis() - prefs.getLong("update_at", 0) < day)) return
    viewModelScope.launch {
        val result = withContext(Dispatchers.IO) { runCatching { com.sudosoc.sudoplay.data.Updates.latest() } }
        if (result.isSuccess) prefs.edit().putLong("update_at", System.currentTimeMillis()).apply()
        val newer = result.getOrNull()?.takeIf { com.sudosoc.sudoplay.data.Updates.isNewer(it.version, com.sudosoc.sudoplay.ui.APP_VERSION) }
        if (newer != null && (asked || prefs.getString("update_dismissed", null) != newer.version)) update = newer
        else if (asked) android.widget.Toast.makeText(ctx, com.sudosoc.sudoplay.ui.Tr.t(if (result.isFailure) "Could not check right now" else "You have the latest version"), android.widget.Toast.LENGTH_SHORT).show()
    }
}

// ---- export a playlist ----
fun PlayerViewModel.playlistM3u(id: String): String {
    val p = store.get(id) ?: return ""
    val lines = p.songIds.mapNotNull { sid ->
        val s = entrySong(sid) ?: return@mapNotNull null
        com.sudosoc.sudoplay.data.M3u.Line(s.title, s.artist, s.durationMs, if (s.online) olib.get(sid)?.url.orEmpty() else s.path.ifBlank { s.uri.toString() })
    }
    return com.sudosoc.sudoplay.data.M3u.write(p.name, lines)
}

fun PlayerViewModel.hiddenFolders(): Set<String> =
    settings.hiddenFolders.value.split("\n").filter { it.isNotEmpty() }.toSet()

fun PlayerViewModel.setFolderHidden(folder: String, hidden: Boolean) {
    val set = hiddenFolders().toMutableSet()
    if (hidden) set.add(folder) else set.remove(folder)
    settings.hiddenFolders.set(set.joinToString("\n"))
    applyLibraryFilters()
}

internal fun PlayerViewModel.applyLibraryFilters() {
    val hid = hiddenFolders()
    val list = if (hid.isEmpty()) rawSongs else rawSongs.filter { it.folder !in hid }
    songs = list; flushReady()
    byId = rawSongs.associateBy { it.id }   // a hidden song that is already queued can still resolve
}

internal fun PlayerViewModel.usedSongIds(): Set<Long> = buildSet {
    store.items.forEach { addAll(it.songIds) }
    addAll(plays.keys); addAll(recent); addAll(bookmarks.keys); addAll(olib.localIds())
    QueueStore.load(prefs)?.items?.forEach { if (it.online == null) add(it.id) }
    prefs.all.keys.forEach { k -> if (k.startsWith("lec_") || k.startsWith("lecs_")) k.substringAfter('_').toLongOrNull()?.let(::add) }
}.filterTo(HashSet()) { it > 0 }

internal fun PlayerViewModel.reconcileIds() {
    if (!hasLibraryAccess || rawSongs.isEmpty()) return
    val saved = songIndex.load()
    val now = rawSongs.associate { it.id to com.sudosoc.sudoplay.data.SongPrint.of(it) }
    val used = usedSongIds()
    val map = com.sudosoc.sudoplay.data.SongIds.plan(saved, now, used)
    if (map.isNotEmpty()) applyIdMap(map)
    val index = HashMap<Long, com.sudosoc.sudoplay.data.SongPrint>()
    used.forEach { old ->
        val id = map[old] ?: old
        // what is on the phone wins; a missing (parked) song keeps its old description so it can be found later
        val print = now[id] ?: saved[old]
        if (print != null) index[id] = print
    }
    if (index != saved) songIndex.save(index)
}

internal fun PlayerViewModel.applyIdMap(map: Map<Long, Long>) {
    fun m(id: Long) = map[id] ?: id
    store.remapIds(map)
    olib.remapLocal(map)
    plays = plays.entries.associate { m(it.key) to it.value }
    recent = recent.map(::m).distinct()
    bookmarks = bookmarks.entries.associate { m(it.key) to it.value }
    saveBookmarks()
    val all = prefs.all
    val e = prefs.edit()
    e.putString("plays", plays.entries.joinToString(",") { "${it.key}:${it.value}" }).putString("recent", recent.joinToString(","))
    for (prefix in listOf("lec_", "lecs_")) {
        map.keys.forEach { e.remove(prefix + it) }
        map.forEach { (old, new) ->
            when (val v = all[prefix + old]) { is Long -> e.putLong(prefix + new, v); is Float -> e.putFloat(prefix + new, v) }
        }
    }
    QueueStore.load(prefs)?.let { q ->
        e.putString("q_json", SavedQueueItem.encode(q.items.map { if (it.online == null) SavedQueueItem(m(it.id), null) else it }))
    }
    e.apply()
}

fun PlayerViewModel.smart(kind: Smart): List<Song> = when (kind) {
    Smart.Recent -> recent.mapNotNull { byId[it] }
    Smart.Most -> songs.filter { (plays[it.id] ?: 0) > 0 }.sortedByDescending { plays[it.id] ?: 0 }.take(100)
    Smart.Added -> songs.sortedByDescending { it.dateAdded }.take(100)
    Smart.Unplayed -> songs.filter { (plays[it.id] ?: 0) == 0 }
    Smart.Mix -> {
        val rnd = Random(mixSeed)
        val fav = songs.filter { (plays[it.id] ?: 0) > 0 }.sortedByDescending { plays[it.id] ?: 0 }.take(15)
        val rest = (songs - fav.toSet()).shuffled(rnd).take(30)
        (fav + rest).shuffled(rnd)
    }
}

fun PlayerViewModel.backupJson(): String {
    reconcileIds()      // songs added to a playlist since the last scan get their description too
    return com.sudosoc.sudoplay.data.Backup.export(ctx, prefs)
}

fun PlayerViewModel.restoreJson(json: String): Boolean = com.sudosoc.sudoplay.data.Backup.import(ctx, prefs, json)

fun PlayerViewModel.clearHistory() {
    plays = emptyMap(); recent = emptyList(); lastCounted = -1L
    prefs.edit().remove("plays").remove("recent").apply()
}
