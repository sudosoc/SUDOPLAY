package com.sudosoc.sudoplay.data

import android.net.Uri
import android.os.Bundle
import com.sudosoc.sudoplay.online.OnlineItem
import com.sudosoc.sudoplay.online.OnlineKind
import org.json.JSONArray
import org.json.JSONObject

/**
 * Everything needed to rebuild an online song that is in the queue: the song as it plays now, and the search result it came
 * from ([origin]), which is what a fresh stream link is fetched with when the old one expires.
 */
class OnlineRef(val song: Song, val origin: OnlineItem?) {
    private fun fields(): Map<String, String> = buildMap {
        put("t", song.title); put("a", song.artist); put("u", song.uri.toString()); put("d", song.durationMs.toString())
        song.artUrl?.let { put("art", it) }
        origin?.let { o -> put("ok", o.kind.name); put("ou", o.url); put("ot", o.title); put("os", o.subtitle); put("od", o.durationSec.toString()); o.thumb?.let { put("oth", it) } }
    }

    fun toBundle(): Bundle = Bundle().also { b -> fields().forEach { (k, v) -> b.putString(k, v) } }
    fun toJson(): JSONObject = JSONObject().also { o -> fields().forEach { (k, v) -> o.put(k, v) } }

    companion object {
        private fun from(id: Long, get: (String) -> String?): OnlineRef? {
            val url = get("u") ?: return null
            val song = Song(
                id = id, title = get("t").orEmpty(), artist = get("a").orEmpty(), album = "Online", albumId = 0,
                durationMs = get("d")?.toLongOrNull() ?: 0, uri = Uri.parse(url), dateAdded = 0, track = 0, artUrl = get("art"), online = true,
            )
            val kind = get("ok")?.let { n -> OnlineKind.entries.firstOrNull { it.name == n } }
            val page = get("ou")
            val origin = if (kind != null && !page.isNullOrBlank()) OnlineItem(kind, get("ot").orEmpty(), get("os").orEmpty(), get("oth"), get("od")?.toLongOrNull() ?: 0, page) else null
            return OnlineRef(song, origin)
        }

        fun fromBundle(id: Long, b: Bundle?): OnlineRef? = b?.let { from(id) { k -> it.getString(k) } }
        fun fromJson(id: Long, o: JSONObject): OnlineRef? = from(id) { k -> if (o.has(k)) o.getString(k) else null }
    }
}

/** One saved queue position: a library song (id only) or an online one with its details. */
class SavedQueueItem(val id: Long, val online: OnlineRef?) {
    companion object {
        fun encode(items: List<SavedQueueItem>): String = JSONArray().also { a ->
            items.forEach { q -> a.put(JSONObject().put("i", q.id).apply { q.online?.let { put("o", it.toJson()) } }) }
        }.toString()

        fun decode(text: String): List<SavedQueueItem>? = runCatching {
            val a = JSONArray(text)
            List(a.length()) { n ->
                val x = a.getJSONObject(n)
                val id = x.getLong("i")
                SavedQueueItem(id, x.optJSONObject("o")?.let { OnlineRef.fromJson(id, it) })
            }
        }.getOrNull()
    }
}
