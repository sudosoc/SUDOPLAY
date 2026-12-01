package com.sudosoc.sudoplay.backup

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import com.sudosoc.sudoplay.data.Backup
import com.sudosoc.sudoplay.data.CoverStore
import com.sudosoc.sudoplay.data.MusicRepository
import com.sudosoc.sudoplay.data.PlaylistCovers
import com.sudosoc.sudoplay.data.Song
import com.sudosoc.sudoplay.data.SongPrint
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException

/** Reads what the phone has to back up, and puts it back. */
object PhoneData {
    const val SETTINGS = "app/settings.json"
    /** playlists, favourites and history, apart from the settings so each can be switched off on its own */
    const val LIBRARY = "app/library.json"
    /** marks a second file with the same folder and name; no file name can hold it */
    private const val DOUBLE = '\u0001' 
    private const val LYRICS = "lyrics"
    private val appFolders = listOf("covers", PlaylistCovers.FOLDER, LYRICS)

    /** Switched off by the user: what the backup already holds of it is left as it is (not updated, not deleted). */
    fun leftOut(e: Entry, config: BackupConfig): Boolean = when (e.kind) {
        Kind.SETTINGS -> if (e.path == LIBRARY) !config.libraryPart.value else !config.settingsPart.value
        Kind.APP -> if (e.path.startsWith("app/$LYRICS/")) !config.lyrics.value else !config.pictures.value
        Kind.SONG -> config.songs.value == 0 || (config.songs.value == 1 && !e.path.substringBeforeLast('/', "").contains("SUDOPLAY", true))
        Kind.VOICE -> !config.voice.value
        else -> false
    }

    private data class FileInfo(val size: Long, val modified: Long, val name: String)

    private fun audioCollection(): Uri =
        if (Build.VERSION.SDK_INT >= 29) MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL) else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI

    private fun fileInfo(ctx: Context): Map<Long, FileInfo> {
        val out = HashMap<Long, FileInfo>()
        val m = MediaStore.Audio.Media._ID
        ctx.contentResolver.query(
            audioCollection(), arrayOf(m, MediaStore.Audio.Media.SIZE, MediaStore.Audio.Media.DATE_MODIFIED, MediaStore.Audio.Media.DISPLAY_NAME), null, null, null,
        )?.use { c -> while (c.moveToNext()) out[c.getLong(0)] = FileInfo(c.getLong(1), c.getLong(2), c.getString(3).orEmpty()) }
            ?: throw IOException("Cannot read the songs on this phone")
        return out
    }

    fun canReadSongs(ctx: Context) = androidx.core.content.ContextCompat.checkSelfPermission(
        ctx, if (Build.VERSION.SDK_INT >= 33) android.Manifest.permission.READ_MEDIA_AUDIO else android.Manifest.permission.READ_EXTERNAL_STORAGE,
    ) == android.content.pm.PackageManager.PERMISSION_GRANTED

    /** The folder as MediaStore writes it ("Music/Mix"), whatever the Android version. */
    private fun relative(folder: String): String {
        @Suppress("DEPRECATION")
        val root = Environment.getExternalStorageDirectory().path
        return folder.removePrefix(root).removePrefix("/storage/").trim('/')
    }

    /** Everything the choices ask for: settings first, then the app's own pictures and lyrics, then songs. */
    fun items(ctx: Context, config: BackupConfig): List<LocalItem> {
        if ((config.songs.value > 0 || config.voice.value) && !canReadSongs(ctx)) throw IOException("Allow SUDOPLAY to read your music first")
        val prefs = ctx.getSharedPreferences("sudoplay", Context.MODE_PRIVATE)
        val audio = if (canReadSongs(ctx)) MusicRepository(ctx).loadAudio(0, true) else MusicRepository.Audio(emptyList(), emptyList())
        val out = ArrayList<LocalItem>()

        val prints = (audio.songs + audio.voice).associate { it.id to SongPrint.of(it) }
        fun addText(path: String, settings: Boolean) {
            val bytes = Backup.export(ctx, prefs, pictures = false, onPhone = prints, settings = settings, library = !settings).toByteArray()
            out += LocalItem(path, bytes.size.toLong(), 0, Kind.SETTINGS) { ByteArrayInputStream(bytes) }
        }
        if (config.settingsPart.value) addText(SETTINGS, true)
        if (config.libraryPart.value) addText(LIBRARY, false)
        val folders = appFolders.filter { if (it == LYRICS) config.lyrics.value else config.pictures.value }
        for (folder in folders) File(ctx.filesDir, folder).listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") }?.sortedBy { it.name }?.forEach { f ->
            out += LocalItem("app/$folder/${f.name}", f.length(), f.lastModified(), Kind.APP) { f.inputStream() }
        }

        val info = if (canReadSongs(ctx)) fileInfo(ctx) else emptyMap()
        val taken = HashSet<String>()
        fun add(s: Song, kind: String) {
            val i = info[s.id] ?: return
            if (i.size <= 0) return
            val name = i.name.ifEmpty { s.path.substringAfterLast('/') }
            var path = listOf(relative(s.folder), name).filter { it.isNotEmpty() }.joinToString("/")
            // the same folder and name can exist on the phone and on a memory card
            if (!taken.add(path)) path = "$path$DOUBLE${s.id}".also { taken += it }
            out += LocalItem(path, i.size, i.modified, kind) { ctx.contentResolver.openInputStream(s.uri) ?: throw IOException("gone") }
        }
        when (config.songs.value) {
            1 -> audio.songs.filter { it.folder.contains("SUDOPLAY", true) }.forEach { add(it, Kind.SONG) }
            2 -> audio.songs.forEach { add(it, Kind.SONG) }
        }
        if (config.voice.value) audio.voice.forEach { add(it, Kind.VOICE) }
        return out
    }

    fun deviceName(): String = listOf(Build.MANUFACTURER.replaceFirstChar { it.uppercase() }, Build.MODEL).distinct().joinToString(" ")

    // ---------------- putting things back ----------------
    private fun cleanName(path: String) = path.substringBefore(DOUBLE).substringAfterLast('/').ifEmpty { "file" }

    /** Android only lets audio be created in its own audio folders; anything else goes under Music/Restored. */
    fun restoreFolder(path: String, sdk: Int = Build.VERSION.SDK_INT): String {
        val parts = path.substringBeforeLast('/', "").split('/').filter { it.isNotBlank() && it != "." && it != ".." }
        val allowed = mutableListOf("Alarms", "Audiobooks", "Music", "Notifications", "Podcasts", "Ringtones")
        if (sdk >= 31) allowed += "Recordings"
        val first = parts.firstOrNull()
        val known = allowed.firstOrNull { it.equals(first, true) }
        return if (known != null) (listOf(known) + parts.drop(1)).joinToString("/")
        else (listOf("Music", "Restored") + parts.takeLast(2)).joinToString("/")
    }

    private fun mimeOf(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "m4a", "m4b" -> "audio/mp4"
            "opus" -> "audio/ogg"
            "amr" -> "audio/amr"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)?.takeIf { it.startsWith("audio/") } ?: "audio/mpeg"
        }
    }

    class PhoneSink(private val ctx: Context) : BackupEngine.Sink {
        private val here: Set<Pair<String, Long>> = if (canReadSongs(ctx)) fileInfo(ctx).values.mapTo(HashSet()) { it.name.lowercase() to it.size } else emptySet()
        private val texts = LinkedHashMap<String, String>()

        override fun has(entry: Entry) = Kind.isAudio(entry.kind) && (cleanName(entry.path).lowercase() to entry.size) in here

        override fun save(entry: Entry, file: File) {
            when {
                entry.kind == Kind.SETTINGS -> texts[entry.path] = file.readText()
                entry.kind == Kind.APP -> saveAppFile(entry.path, file)
                else -> saveAudio(entry.path, file)
            }
        }

        private fun saveAppFile(path: String, file: File) {
            val parts = path.split('/')
            if (parts.size != 3 || parts[0] != "app" || parts[1] !in appFolders || parts[2].startsWith(".")) return
            val dir = File(ctx.filesDir, parts[1]).apply { mkdirs() }
            file.copyTo(File(dir, parts[2]), overwrite = true)
        }

        private fun saveAudio(path: String, file: File) {
            val name = cleanName(path)
            val folder = restoreFolder(path)
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, name)
                    put(MediaStore.Audio.Media.MIME_TYPE, mimeOf(name))
                    put(MediaStore.Audio.Media.RELATIVE_PATH, folder)
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }
                val resolver = ctx.contentResolver
                val uri = resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values) ?: throw IOException("Cannot create $name")
                try {
                    resolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
                    resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
                } catch (e: Exception) { runCatching { resolver.delete(uri, null, null) }; throw e }
            } else {
                @Suppress("DEPRECATION")
                val dir = File(Environment.getExternalStorageDirectory(), folder)
                if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Allow SUDOPLAY to save files first")
                var target = File(dir, name)
                var n = 2
                while (target.exists()) target = File(dir, "${name.substringBeforeLast('.')} ($n).${name.substringAfterLast('.', "mp3")}").also { n++ }
                file.copyTo(target)
                MediaScannerConnection.scanFile(ctx, arrayOf(target.path), null, null)
            }
        }

        /** The settings go in last, once the files they mention are there. False when there is nothing readable. */
        fun applySettings(): Boolean {
            val prefs = ctx.getSharedPreferences("sudoplay", Context.MODE_PRIVATE)
            // an older backup has both halves in settings.json: the separate library file, when there is one, comes after it
            val ok = texts.entries.sortedBy { if (it.key == LIBRARY) 1 else 0 }.map { Backup.import(ctx, prefs, it.value) }
            if (ok.any { it }) { Backup.replaced = true; CoverStore.reload() }
            return ok.isNotEmpty() && ok.all { it }
        }
    }
}
