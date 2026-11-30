package com.sudosoc.sudoplay

import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.viewModelScope
import com.sudosoc.sudoplay.data.ExternalIds
import com.sudosoc.sudoplay.data.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "Open with SUDOPLAY": plays an audio file given by another app. */
fun PlayerViewModel.playExternal(uri: Uri, positionMs: Long = 0) {
    viewModelScope.launch {
        // give the library a moment, so a file it already knows plays as that song
        if (hasLibraryAccess) { var n = 0; while (!libraryLoaded && n++ < 40) delay(100) }
        val read = withContext(Dispatchers.IO) { readExternal(appContext(), uri) }
        if (read == null) {
            android.widget.Toast.makeText(appContext(), com.sudosoc.sudoplay.ui.Tr.t("Couldn't open this file"), android.widget.Toast.LENGTH_LONG).show()
            return@launch
        }
        val (song, fileName) = read
        val known = matchLibrary(songs, uri.authority, uri.lastPathSegment, fileName, song.durationMs)
        if (known != null) play(listOf(known), 0) else { onlineSongs[song.id] = song; play(listOf(song), 0) }
        if (positionMs > 0) seekTo(positionMs)
        requestPlayer()
    }
}

/** Plays a file that was just made, as the library song it became. */
fun PlayerViewModel.playMade(file: MadeFile) {
    showTools = false; closeJoiner()
    val song = songs.firstOrNull { it.id == file.id }
    if (song != null) { play(listOf(song), 0); requestPlayer() } else playExternal(file.uri)
}

/** The same file in the library: by Android's own number, or by file name and length. */
fun matchLibrary(songs: List<Song>, authority: String?, lastSegment: String?, fileName: String?, durationMs: Long): Song? {
    if (authority == "media") lastSegment?.toLongOrNull()?.let { id -> songs.firstOrNull { it.id == id }?.let { return it } }
    if (fileName.isNullOrBlank() || durationMs <= 0) return null
    return songs.firstOrNull { it.path.substringAfterLast('/') == fileName && kotlin.math.abs(it.durationMs - durationMs) < 1_500 }
}

internal fun readExternal(ctx: android.content.Context, uri: Uri): Pair<Song, String?>? {
    var name: String? = null
    runCatching {
        if (uri.scheme == "content") ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) name = c.getString(0) }
    }
    if (name == null) name = uri.lastPathSegment?.substringAfterLast('/')
    // can it be read at all?
    runCatching { ctx.contentResolver.openInputStream(uri)!!.close() }.getOrElse { return null }
    var title: String? = null; var artist: String? = null; var album: String? = null; var duration = 0L
    val r = MediaMetadataRetriever()
    try {
        r.setDataSource(ctx, uri)
        title = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
        artist = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
        album = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
        duration = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
    } catch (_: Throwable) {
        // no tags: the player may still know the format
    } finally { runCatching { r.release() } }
    val song = Song(
        ExternalIds.of(uri.toString()), title?.takeIf { it.isNotBlank() } ?: name?.substringBeforeLast('.')?.takeIf { it.isNotBlank() } ?: "Audio file",
        artist?.takeIf { it.isNotBlank() } ?: "Unknown artist", album.orEmpty(), -1, duration, uri, 0, 0,
    )
    return song to name
}
