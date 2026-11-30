package com.sudosoc.sudoplay.data

import android.content.Context
import com.sudosoc.sudoplay.playback.StreamCache
import java.io.File

/** What the app keeps on the phone besides the songs. Everything listed here can be made or fetched again. */
object Storage {
    private const val STREAM = "stream_cache"

    private fun size(f: File): Long = if (f.isFile) f.length() else f.listFiles()?.sumOf { size(it) } ?: 0
    private fun temporary(ctx: Context) = ctx.cacheDir.listFiles()?.filter { it.name != STREAM }.orEmpty()

    fun replayBytes(ctx: Context): Long = StreamCache.usedBytes(ctx)
    fun temporaryBytes(ctx: Context): Long = temporary(ctx).sumOf { size(it) }
    fun lyricsBytes(ctx: Context): Long = size(File(ctx.filesDir, "lyrics"))
    fun analysisBytes(ctx: Context): Long = size(File(ctx.filesDir, "analysis"))

    fun clearReplay(ctx: Context) = StreamCache.clear(ctx)
    /** Leftovers of editing, clips and the like. */
    fun clearTemporary(ctx: Context) { temporary(ctx).forEach { it.deleteRecursively() } }
    fun clearLyrics(ctx: Context) { File(ctx.filesDir, "lyrics").listFiles()?.forEach { it.delete() } }
    fun clearAnalysis(ctx: Context) { File(ctx.filesDir, "analysis").listFiles()?.forEach { it.delete() } }

    fun label(bytes: Long): String = when {
        bytes >= 1L shl 30 -> "%.1f GB".format(java.util.Locale.US, bytes / 1073741824.0)
        bytes >= 1L shl 20 -> "%.1f MB".format(java.util.Locale.US, bytes / 1048576.0)
        bytes >= 1024 -> "${bytes / 1024} KB"
        else -> "$bytes B"
    }
}
