package com.sudosoc.sudoplay.data

import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Puts a finished audio file where the whole phone can see it: the Music folder, or the Ringtones folder. */
object AudioFiles {
    class Saved(val uri: Uri, val id: Long, val name: String)

    enum class Kind(val dir: String) { Music("Music"), Ringtone("Ringtones") }

    /** A name every file system accepts. */
    fun safeName(s: String) = s.replace(Regex("[\\\\/:*?\"<>|\\x00-\\x1f]"), " ").replace(Regex("\\s+"), " ").trim().trimStart('.').take(80).trim().ifBlank { "audio" }

    /**
     * Where a new version of a song should go: next to the original when that is a folder apps may write music into,
     * otherwise Music/SUDOPLAY. [folder] is the song's folder as the library reports it.
     */
    fun musicFolder(folder: String): String {
        val f = folder.trim('/')
        return if (f == "Music" || f.startsWith("Music/")) f else "Music/SUDOPLAY"
    }

    fun mime(ext: String) = if (ext == "wav") "audio/x-wav" else "audio/mp4"

    @Suppress("DEPRECATION")
    fun publish(ctx: Context, src: File, base: String, ext: String, kind: Kind, folder: String, title: String, artist: String, album: String): Saved {
        val name = safeName(base) + "." + ext
        val ring = kind == Kind.Ringtone
        fun flags(cv: ContentValues) {
            // a ringtone must not turn up among the songs
            cv.put(MediaStore.Audio.Media.IS_MUSIC, if (ring) 0 else 1)
            cv.put(MediaStore.Audio.Media.IS_RINGTONE, if (ring) 1 else 0)
            cv.put(MediaStore.Audio.Media.IS_NOTIFICATION, if (ring) 1 else 0)
            cv.put(MediaStore.Audio.Media.IS_ALARM, if (ring) 1 else 0)
        }
        fun names(cv: ContentValues) {
            cv.put(MediaStore.Audio.Media.TITLE, title)
            if (artist.isNotBlank()) cv.put(MediaStore.Audio.Media.ARTIST, artist)
            if (album.isNotBlank()) cv.put(MediaStore.Audio.Media.ALBUM, album)
        }
        if (Build.VERSION.SDK_INT >= 29) {
            val cv = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, name)
                put(MediaStore.Audio.Media.MIME_TYPE, mime(ext))
                put(MediaStore.Audio.Media.RELATIVE_PATH, folder)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
                flags(this); names(this)
            }
            val uri = ctx.contentResolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), cv)
                ?: throw IOException("Could not create the file")
            try {
                ctx.contentResolver.openOutputStream(uri)!!.use { o -> src.inputStream().use { it.copyTo(o) } }
                ctx.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            } catch (e: Throwable) {
                runCatching { ctx.contentResolver.delete(uri, null, null) }
                throw e
            }
            // Android re-reads the file after IS_PENDING is cleared: set the names and the kind again
            runCatching { ctx.contentResolver.update(uri, ContentValues().apply { flags(this); names(this) }, null, null) }
            return Saved(uri, android.content.ContentUris.parseId(uri), name)
        }
        // Android 8 / 9: an ordinary file, then the media scanner adds it
        if (androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED)
            throw IOException("Allow storage access for SUDOPLAY in the phone's settings, then retry")
        val root = Environment.getExternalStoragePublicDirectory(kind.dir)
        val dir = File(root, folder.removePrefix(kind.dir).trim('/')).apply { mkdirs() }
        var f = File(dir, name); var n = 2
        while (f.exists()) f = File(dir, name.removeSuffix(".$ext") + " (${n++}).$ext")
        src.copyTo(f)
        val latch = CountDownLatch(1)
        var found: Uri? = null
        android.media.MediaScannerConnection.scanFile(ctx, arrayOf(f.absolutePath), arrayOf(mime(ext))) { _, u -> found = u; latch.countDown() }
        latch.await(15, TimeUnit.SECONDS)
        val uri = found ?: throw IOException("The file was saved but Android did not add it to the library")
        runCatching { ctx.contentResolver.update(uri, ContentValues().apply { flags(this); names(this) }, null, null) }
        return Saved(uri, android.content.ContentUris.parseId(uri), f.name)
    }
}
