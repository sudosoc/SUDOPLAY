package com.sudosoc.sudoplay

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import com.sudosoc.sudoplay.data.AudioFiles
import com.sudosoc.sudoplay.data.CoverStore
import com.sudosoc.sudoplay.data.EditSpec
import com.sudosoc.sudoplay.data.Song
import com.sudosoc.sudoplay.data.TagWriter
import com.sudosoc.sudoplay.data.Tags
import com.sudosoc.sudoplay.playback.AacSink
import com.sudosoc.sudoplay.playback.ArtLoader
import com.sudosoc.sudoplay.playback.AudioRender
import com.sudosoc.sudoplay.playback.WavSink
import com.sudosoc.sudoplay.playback.WaveDetail
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** One editing session. It lives in the view model, so turning the phone does not lose the work. */
class AudioEdit(val song: Song, val ringtone: Boolean) {
    private val duration = song.durationMs.coerceAtLeast(EditSpec.MIN_MS)
    /** A ringtone starts as the first half minute with a soft ending; the editor starts as the whole song. */
    val initial = if (ringtone) EditSpec(0, minOf(duration, 30_000), fadeOutMs = if (duration > 30_000) 1_000 else 0, sourceMs = duration)
        else EditSpec(0, duration, sourceMs = duration)
    var spec by mutableStateOf(initial)
    val durationMs get() = duration
    /** 0..1 while a file is being made, null otherwise. */
    var progress by mutableStateOf<Float?>(null); internal set
    internal var cancel = false

    /** The detailed waveform, filled in while the song is read. */
    var peaks by mutableStateOf(IntArray(0))
    var peaksRead by mutableFloatStateOf(0f)
    internal var reading = false
    /** The loudest value of the parts that will be saved (0 until the whole song is read). */
    fun peakOfSelection(s: EditSpec = spec): Int {
        val p = peaks
        if (p.isEmpty() || peaksRead < 1f) return 0
        var best = 0
        for ((a, b) in s.segments()) for (i in (a * p.size / duration).toInt().coerceIn(0, p.size - 1)..((b * p.size - 1) / duration).toInt().coerceIn(0, p.size - 1)) if (p[i] > best) best = p[i]
        return best
    }

    fun select(start: Long, end: Long) { val (s, e) = EditSpec.clamp(start, end, duration); spec = spec.copy(startMs = s, endMs = e) }

    // ---- undo / redo ----
    private val history = ArrayList<EditSpec>().apply { add(initial) }
    private var at by mutableIntStateOf(0)
    private var count by mutableIntStateOf(1)
    /** Remembers the present state as a step that can be returned to. */
    fun commit() {
        if (spec == history[at]) return
        while (history.size > at + 1) history.removeAt(history.lastIndex)
        history.add(spec)
        if (history.size > 60) history.removeAt(0)
        at = history.lastIndex; count = history.size
    }
    val canUndo get() = at > 0 || spec != initial
    val canRedo get() = at < count - 1
    fun undo() { commit(); if (at > 0) { at--; spec = history[at] } }
    fun redo() { if (at < history.lastIndex && spec == history[at]) { at++; spec = history[at] } }
}

/** What was just made, so the next step (share it, play it) is one tap away. */
class MadeFile(val uri: android.net.Uri, val id: Long, val name: String, val message: String)

fun PlayerViewModel.openEditor(song: Song, ringtone: Boolean) {
    if (song.online) return
    // opening another file must not throw away one that is being written
    if (editor?.progress != null) { android.widget.Toast.makeText(ctx, com.sudosoc.sudoplay.ui.Tr.t("Finish saving the open file first"), android.widget.Toast.LENGTH_LONG).show(); return }
    editor?.cancel = true
    if (song.durationMs <= EditSpec.MIN_MS) { android.widget.Toast.makeText(ctx, com.sudosoc.sudoplay.ui.Tr.t("This file is too short to edit"), android.widget.Toast.LENGTH_SHORT).show(); return }
    controller?.pause()
    editor = AudioEdit(song, ringtone)
}

fun PlayerViewModel.closeEditor() { editor?.cancel = true; editor = null }

fun PlayerViewModel.cancelRender() { editor?.cancel = true }

/** The detailed waveform of the song being edited; reads it once. */
fun PlayerViewModel.readWaveform(edit: AudioEdit) {
    if (edit.reading) return
    edit.reading = true
    viewModelScope.launch(Dispatchers.IO) {
        try {
            WaveDetail.read(ctx, edit.song.uri, edit.durationMs, { editor !== edit || !isActive }) { p, done -> edit.peaks = p; edit.peaksRead = done }
        } catch (_: AudioRender.Cancelled) {
            edit.reading = false
        } catch (e: Throwable) {
            android.util.Log.w("SUDOPLAY", "editor: no waveform", e)
        }
    }
}

/**
 * Writes a temporary file with [make] (which returns the length it wrote), checks it, and puts it in the library
 * or in Ringtones. Used by the editor and by joining songs.
 */
internal suspend fun makeAudioFile(
    ctx: android.content.Context, name: String, ext: String, kind: AudioFiles.Kind, folder: String,
    artist: String, album: String, cover: android.net.Uri?, make: (File) -> Long,
): Pair<AudioFiles.Saved?, String?> = withContext(Dispatchers.IO) {
    val temp = File(ctx.cacheDir, "edit-${System.nanoTime()}.$ext")
    try {
        val written = make(temp)
        // title and cover go inside the file, so other players show them too (very long files are left untagged)
        if (ext == "m4a" && temp.length() < 40L * 1024 * 1024) runCatching {
            val art = cover?.let { ArtLoader.load(ctx, it, 600) }?.let { b -> java.io.ByteArrayOutputStream().also { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray() }
            TagWriter.tagM4a(temp.readBytes(), Tags(name, artist, album, art))?.let { temp.writeBytes(it) }
        }
        // the finished file must be as long as what went into it, or it is not handed to the user
        val length = fileLength(temp)
        if (length != null && !lengthMatches(written, length)) {
            android.util.Log.w("SUDOPLAY", "editor: wrote $written ms but the file says $length ms")
            null to "The file came out with the wrong length, so it was not saved"
        } else AudioFiles.publish(ctx, temp, name, ext, kind, folder, name, artist, album) to null
    } catch (e: AudioRender.Cancelled) {
        null to "Cancelled"
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        android.util.Log.w("SUDOPLAY", "editor: could not make the file", e)
        null to (e.message?.takeIf { it.startsWith("Allow storage") || it.startsWith("Too long") || it.startsWith("No sound") || it.startsWith("One of the songs") } ?: "Could not make the file")
    } finally {
        temp.delete()
    }
}

private fun fileLength(f: File): Long? {
    val r = android.media.MediaMetadataRetriever()
    return try { r.setDataSource(f.absolutePath); r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() }
    catch (_: Throwable) { null } finally { runCatching { r.release() } }
}

/** AAC adds a few frames at the edges: a second and a half, or 3%, of difference is normal. */
fun lengthMatches(writtenMs: Long, fileMs: Long): Boolean = kotlin.math.abs(writtenMs - fileMs) <= maxOf(1_500L, writtenMs * 3 / 100)

/** Makes the file described by the editor. [done] gets the file or why not. */
private fun PlayerViewModel.produce(edit: AudioEdit, name: String, wav: Boolean, kbps: Int, kind: AudioFiles.Kind, folder: String, done: (AudioFiles.Saved?, String?) -> Unit) {
    if (edit.progress != null) return
    edit.cancel = false
    edit.progress = 0f
    val spec = edit.spec
    val song = edit.song
    viewModelScope.launch {
        val artist = song.artist.takeUnless { it.equals("<unknown>", true) || it == "Unknown artist" }.orEmpty()
        val album = song.album.takeUnless { it == "Unknown album" }.orEmpty()
        val (saved, error) = makeAudioFile(ctx, name.ifBlank { song.title }, if (wav) "wav" else "m4a", kind, folder, artist, album, song.uri) { temp ->
            val sink = if (wav) WavSink(temp) else AacSink(temp, kbps * 1000)
            AudioRender.render(ctx, song.uri, spec, sink, cancelled = { edit.cancel || !isActive }) { p -> edit.progress = p }
        }
        edit.progress = null
        done(saved, error)
    }
}

/** Saves the edit as a new song, or in place of the original. */
fun PlayerViewModel.saveEdit(name: String, wav: Boolean, kbps: Int, replace: Boolean, done: (String) -> Unit) {
    val edit = editor ?: return
    val song = edit.song
    val spec = edit.spec
    val original = song.path.substringAfterLast('/').substringBeforeLast('.').ifBlank { song.title }
    val title = if (replace) song.title else name.trim().ifBlank { song.title }
    produce(edit, title, wav, kbps, AudioFiles.Kind.Music, AudioFiles.musicFolder(song.folder)) { file, error ->
        if (file == null) { done(error ?: "Could not make the file"); return@produce }
        if (!replace) { closeEditor(); refreshLibrary(); madeFile = MadeFile(file.uri, file.id, file.name, "Saved as a new song"); return@produce }
        // the new file exists and is complete: only now is the original removed
        edit.progress = 1f       // nothing else can be started while Android asks about deleting
        deleteFiles(listOf(song)) { gone ->
            var message = "The song was replaced"
            if (song.id !in gone) message = "The original was kept — the edited version is saved next to it"
            else {
                adoptReplacement(song, file, spec)
                if (android.os.Build.VERSION.SDK_INT >= 29) runCatching {
                    val ext = file.name.substringAfterLast('.')
                    ctx.contentResolver.update(file.uri, android.content.ContentValues().apply { put(android.provider.MediaStore.Audio.Media.DISPLAY_NAME, AudioFiles.safeName(original) + ".$ext") }, null, null)
                }
            }
            refreshLibrary()
            closeEditor()
            madeFile = MadeFile(file.uri, file.id, file.name, message)
        }
    }
}

/** Everything that pointed at the old song now points at the new file. */
private fun PlayerViewModel.adoptReplacement(old: Song, file: AudioFiles.Saved, spec: EditSpec) {
    val timeChanged = spec.startMs > 0 || spec.speed != 1f || spec.cutOut || spec.reverse
    // marks and remembered positions are times inside the old sound
    if (timeChanged) { bookmarks = bookmarks - old.id; prefs.edit().remove("lec_${old.id}").remove("lecs_${old.id}").apply() }
    CoverStore.fileFor(ctx, old.id)?.let { f -> android.graphics.BitmapFactory.decodeFile(f.path)?.let { CoverStore.saveForId(ctx, file.id, it) } }
    applyIdMap(mapOf(old.id to file.id))
    val c = controller ?: return
    val fresh = old.copy(id = file.id, uri = file.uri, durationMs = spec.outputMs())
    for (i in 0 until c.mediaItemCount) if (c.getMediaItemAt(i).mediaId == old.id.toString()) c.replaceMediaItem(i, toItem(fresh))
}

/** Saves the selection as a tone in the Ringtones folder. */
fun PlayerViewModel.makeTone(name: String, done: (AudioFiles.Saved?, String?) -> Unit) {
    val edit = editor ?: return
    produce(edit, name.trim().ifBlank { edit.song.title }, false, 192, AudioFiles.Kind.Ringtone, "Ringtones/SUDOPLAY", done)
}

// ---- joining songs ----
/** The songs picked to become one file, in order. */
class JoinJob {
    var songs by mutableStateOf<List<Song>>(emptyList())
    var crossfadeMs by mutableStateOf(0L)
    var progress by mutableStateOf<Float?>(null); internal set
    internal var cancel = false
}

fun PlayerViewModel.openJoiner(first: List<Song> = emptyList()) { controller?.pause(); joiner = JoinJob().also { j -> j.songs = first.filter { !it.online } } }
fun PlayerViewModel.closeJoiner() { joiner?.cancel = true; joiner = null }
fun PlayerViewModel.cancelJoin() { joiner?.cancel = true }

fun PlayerViewModel.saveJoin(name: String, wav: Boolean, done: (String) -> Unit) {
    val job = joiner ?: return
    if (job.progress != null || job.songs.size < 2) return
    job.cancel = false; job.progress = 0f
    val list = job.songs
    val fade = job.crossfadeMs
    viewModelScope.launch {
        val (file, error) = makeAudioFile(ctx, name.ifBlank { "Joined" }, if (wav) "wav" else "m4a", AudioFiles.Kind.Music, "Music/SUDOPLAY", "", "", list.first().uri) { temp ->
            AudioRender.join(ctx, list.map { it.uri }, fade, if (wav) WavSink(temp) else AacSink(temp), cancelled = { job.cancel || !isActive }) { p -> job.progress = p }
        }
        job.progress = null
        if (file == null) done(error ?: "Could not make the file") else { closeJoiner(); refreshLibrary(); madeFile = MadeFile(file.uri, file.id, file.name, "Saved as a new song") }
    }
}

/** An audio or video file picked from anywhere: open it in the editor (a video gives its sound). */
fun PlayerViewModel.editFile(uri: android.net.Uri, ringtone: Boolean) {
    viewModelScope.launch {
        val read = withContext(Dispatchers.IO) { readExternal(ctx, uri) }
        if (read == null || read.first.durationMs <= EditSpec.MIN_MS) {
            android.widget.Toast.makeText(ctx, com.sudosoc.sudoplay.ui.Tr.t("Couldn't open this file"), android.widget.Toast.LENGTH_LONG).show()
            return@launch
        }
        val (song, name) = read
        // a file already in the library is edited as that song, so it can be replaced
        openEditor(matchLibrary(songs, uri.authority, uri.lastPathSegment, name, song.durationMs) ?: song, ringtone)
    }
}
