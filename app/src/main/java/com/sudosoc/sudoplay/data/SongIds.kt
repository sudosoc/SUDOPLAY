package com.sudosoc.sudoplay.data

import android.content.Context
import org.json.JSONObject
import java.io.File

/** What identifies a file on the phone apart from the number Android gave it (that number changes on a new phone, or when a file is moved). */
data class SongPrint(val title: String, val artist: String, val file: String, val durationMs: Long) {
    /** Same recording: the length matches and either the file name or the title (with the artist) does. */
    fun same(o: SongPrint): Boolean {
        if (kotlin.math.abs(durationMs - o.durationMs) > 2_000) return false
        if (file.isNotEmpty() && file.equals(o.file, ignoreCase = true)) return true
        return title.equals(o.title, ignoreCase = true) && artist.equals(o.artist, ignoreCase = true)
    }

    companion object {
        fun of(s: Song) = SongPrint(s.title, s.artist, s.path.substringAfterLast('/'), s.durationMs)
    }
}

object SongIds {
    /** Ids parked here point at a file that is not on this phone (yet); they never collide with a real MediaStore id. */
    private const val PARKED = 1L shl 50

    /**
     * Which saved ids have to change. [saved] is what each id meant when it was stored, [now] is what is on the phone,
     * [used] are the ids playlists / counts / bookmarks refer to. An id that now belongs to a different file is moved to the
     * right file, or parked until that file shows up.
     */
    fun plan(saved: Map<Long, SongPrint>, now: Map<Long, SongPrint>, used: Set<Long>): Map<Long, Long> {
        val out = HashMap<Long, Long>()
        val byLength = now.entries.sortedBy { it.value.durationMs }
        // ids that are still right keep their file, and nothing else may be moved onto it
        val kept = used.filterTo(HashSet()) { id -> val p = saved[id]; p != null && now[id]?.same(p) == true }
        val taken = HashSet(kept)
        var parked = maxOf(PARKED, (used.maxOrNull() ?: 0L) + 1)
        for (id in used.sorted()) {
            val print = saved[id] ?: continue
            if (id in kept) continue
            val candidates = byLength.filter { it.key !in taken && print.same(it.value) }
            val best = candidates.firstOrNull { it.value.file.equals(print.file, true) && it.value.title.equals(print.title, true) } ?: candidates.firstOrNull()
            if (best != null) { out[id] = best.key; taken += best.key }
            else if (id < PARKED && id in now) out[id] = parked++
        }
        return out
    }
}

/** The fingerprints of every song the user's data refers to, kept in one small file (and in the backup). */
class SongIndex(ctx: Context) {
    private val file = File(ctx.filesDir, FILE)

    fun load(): Map<Long, SongPrint> = if (file.exists()) decode(runCatching { file.readText() }.getOrDefault("")) else emptyMap()
    fun save(map: Map<Long, SongPrint>) = AsyncFile.write(file, encode(map))

    companion object {
        const val FILE = "songindex.json"
        fun encode(map: Map<Long, SongPrint>): String = JSONObject().also { o ->
            map.forEach { (id, p) -> o.put(id.toString(), JSONObject().put("t", p.title).put("a", p.artist).put("f", p.file).put("d", p.durationMs)) }
        }.toString()

        fun decode(text: String): Map<Long, SongPrint> = runCatching {
            val o = JSONObject(text)
            o.keys().asSequence().associate { k ->
                val x = o.getJSONObject(k)
                k.toLong() to SongPrint(x.optString("t"), x.optString("a"), x.optString("f"), x.optLong("d"))
            }
        }.getOrDefault(emptyMap())
    }
}
