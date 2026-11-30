package com.sudosoc.sudoplay.playback

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.util.Size
import com.sudosoc.sudoplay.data.CoverStore

/** Loads artwork for a song's content Uri: user cover first, then album art / embedded picture. */
object ArtLoader {
    private val cache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val missing = HashSet<String>()

    /** Network covers that failed, and when: tried again after a minute or as soon as the connection returns. */
    private val failedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private const val RETRY_MS = 60_000L
    fun retryFailed() { if (failedAt.isNotEmpty()) { failedAt.clear(); epoch++ } }
    /** Bumped when failed covers are worth another try, so rows on screen ask again. */
    var epoch by androidx.compose.runtime.mutableIntStateOf(0); private set

    fun clearCache() {
        failedAt.clear()
        cache.evictAll()
        synchronized(missing) { missing.clear() }
    }

    private val netClient by lazy { okhttp3.OkHttpClient.Builder().connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS).readTimeout(15, java.util.concurrent.TimeUnit.SECONDS).build() }

    private fun loadHttp(uri: Uri, size: Int): Bitmap? {
        val key = "$uri:$size"
        cache.get(key)?.let { return it }
        failedAt[key]?.let { if (System.currentTimeMillis() - it < RETRY_MS) return null }
        val t0 = System.currentTimeMillis()
        val bmp = runCatching {
            netClient.newCall(okhttp3.Request.Builder().url(uri.toString()).build()).execute().use { r ->
                val bytes = r.body?.bytes() ?: return@use null
                com.sudosoc.sudoplay.online.Online.log("GET", uri.toString(), r.code, bytes.size.toLong(), System.currentTimeMillis() - t0)
                if (!r.isSuccessful) return@use null
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
                var s = 1; while (o.outWidth / (s * 2) >= size && o.outHeight / (s * 2) >= size) s *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = s })
            }
        }.getOrNull()
        if (bmp != null) { cache.put(key, bmp); failedAt.remove(key) } else failedAt[key] = System.currentTimeMillis()
        return bmp
    }

    fun load(ctx: Context, songUri: Uri, size: Int): Bitmap? {
        if (songUri.scheme == "http" || songUri.scheme == "https") return loadHttp(songUri, size)
        // a file opened from another app has an address without a number
        val id = runCatching { songUri.takeIf { it.authority == android.provider.MediaStore.AUTHORITY }?.let(ContentUris::parseId) }.getOrNull()?.takeIf { it >= 0 } ?: (-2L - (songUri.toString().hashCode().toLong() and 0xffffffffL))
        val key = "$id:$size"
        cache.get(key)?.let { return it }
        synchronized(missing) { if (key in missing) return null }

        var bmp: Bitmap? = null
        CoverStore.fileFor(ctx, id)?.let { f -> bmp = decodeFile(f.path, size) }
        if (bmp == null && Build.VERSION.SDK_INT >= 29) {
            bmp = runCatching { ctx.contentResolver.loadThumbnail(songUri, Size(size, size), null) }.getOrNull()
        }
        if (bmp == null) {
            bmp = runCatching {
                val r = MediaMetadataRetriever()
                try {
                    r.setDataSource(ctx, songUri)
                    r.embeddedPicture?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                } finally { r.release() }
            }.getOrNull()
        }
        val out = bmp
        if (out != null) cache.put(key, out) else synchronized(missing) { missing.add(key) }
        return out
    }

    private fun decodeFile(path: String, target: Int): Bitmap? = runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, o)
        var sample = 1
        while (o.outWidth / (sample * 2) >= target && o.outHeight / (sample * 2) >= target) sample *= 2
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()
}
