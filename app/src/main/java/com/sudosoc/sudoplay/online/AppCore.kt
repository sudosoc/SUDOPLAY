package com.sudosoc.sudoplay.online

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import com.sudosoc.sudoplay.data.CoverStore
import com.sudosoc.sudoplay.data.LyricsFetcher
import com.sudosoc.sudoplay.data.OnlineLibrary
import com.sudosoc.sudoplay.data.PlaylistStore
import com.sudosoc.sudoplay.data.Song
import com.sudosoc.sudoplay.data.TagWriter
import com.sudosoc.sudoplay.data.Tags
import com.sudosoc.sudoplay.lyricArtist
import com.sudosoc.sudoplay.lyricTitle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * What downloading needs, set up once for the whole process: it works the same whether it was started from the app,
 * from the "share to SUDOPLAY" window or by the playlist sync in the background.
 */
object AppCore {
    private var ready = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Set by the open app so its lists reload after a file was saved. */
    @Volatile var libraryChanged: () -> Unit = {}

    @Synchronized fun init(context: Context) {
        val ctx = context.applicationContext
        Online.attach(ctx)
        if (ready) return
        ready = true
        val store = PlaylistStore.shared(ctx)
        val olib = OnlineLibrary.shared(ctx)
        DownloadCenter.alreadySaved = { item, extra ->
            listOfNotNull(extra, item.url.takeIf { it.isNotBlank() }?.let { Online.idFor(it) }).firstNotNullOfOrNull { olib.localFor(it) }?.takeIf { exists(ctx, it) }
        }
        DownloadCenter.onAlreadyHave = { _, _, localId, playlistId -> playlistId?.let { store.addSong(it, localId) } }
        DownloadCenter.attach(ctx) { job ->
            if (job.songId > 0) {
                job.playlistId?.let { store.addSong(it, job.songId) }
                job.origIds.forEach { olib.mapLocal(it, job.songId) }
                saveExtras(ctx, job)
            }
            libraryChanged()
        }
        DownloadCenter.restore()   // unfinished downloads from last time carry on
    }

    private fun exists(ctx: Context, id: Long): Boolean = runCatching {
        ctx.contentResolver.query(ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id), arrayOf(MediaStore.Audio.Media._ID), null, null, null)?.use { it.moveToFirst() } == true
    }.getOrDefault(false)

    /** Cover and lyrics next to a download, and the name written inside the file. */
    private fun saveExtras(ctx: Context, job: DlJob) {
        if (!ctx.getSharedPreferences("sudoplay", Context.MODE_PRIVATE).getBoolean("dl_extras", true)) return
        val id = job.songId
        scope.launch {
            var coverJpeg: ByteArray? = null
            runCatching {
                job.thumb?.let { u ->
                    Online.fetchBytes(u)?.let { b ->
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
                LyricsFetcher.fetch(ctx, Song(id, lyricTitle(title, artist), artist, "", 0, job.durSec * 1000, android.net.Uri.EMPTY, 0, 0))
            }
            // finally put the name, cover and lyrics inside the file itself, so they travel with it
            runCatching {
                if (id > 0) TagWriter.write(ctx, ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id), null,
                    Tags(job.title, job.artist, cover = coverJpeg, lyrics = LyricsFetcher.raw(ctx, id)))
            }
        }
    }
}
