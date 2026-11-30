package com.sudosoc.sudoplay.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * A playlist that follows a link: new songs of the source are added to it (and downloaded if asked).
 * [known] = every source song seen so far, so one the user removed is never brought back.
 * [todo] = new songs still waiting to be downloaded (no Wi-Fi, no source found yet…).
 */
data class Sub(
    val playlistId: String, val url: String,
    val on: Boolean = true, val download: Boolean = true,
    val known: Set<Long> = emptySet(), val todo: Set<Long> = emptySet(),
    val checked: Long = 0, val lastNew: Int = 0, val error: String = "",
)

class SubStore(ctx: Context) {
    companion object {
        @Volatile private var one: SubStore? = null
        fun shared(ctx: Context): SubStore = one ?: synchronized(this) { one ?: SubStore(ctx.applicationContext).also { one = it } }
        internal fun forget() { one = null }
    }

    private val file = File(ctx.filesDir, "subscriptions.json")
    private val map = LinkedHashMap<String, Sub>()
    /** Bumped on every change so the playlist page redraws. */
    var version by mutableIntStateOf(0); private set

    init { load() }

    @Synchronized fun get(playlistId: String): Sub? { version; return map[playlistId] }
    @Synchronized fun all(): List<Sub> { version; return map.values.toList() }
    fun put(s: Sub) { synchronized(this) { map[s.playlistId] = s; save() }; version++ }
    fun remove(playlistId: String) { val had = synchronized(this) { (map.remove(playlistId) != null).also { if (it) save() } }; if (had) version++ }

    private fun load() {
        if (!file.exists()) return
        runCatching {
            val a = JSONArray(file.readText())
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                fun ids(k: String): Set<Long> { val x = o.optJSONArray(k) ?: return emptySet(); return (0 until x.length()).map { x.getLong(it) }.toSet() }
                val s = Sub(o.getString("p"), o.getString("u"), o.optBoolean("on", true), o.optBoolean("dl", true),
                    ids("known"), ids("todo"), o.optLong("at"), o.optInt("new"), o.optString("err"))
                map[s.playlistId] = s
            }
        }
    }

    private fun save() {
        val a = JSONArray()
        map.values.forEach { s ->
            a.put(JSONObject().put("p", s.playlistId).put("u", s.url).put("on", s.on).put("dl", s.download)
                .put("known", JSONArray(s.known)).put("todo", JSONArray(s.todo)).put("at", s.checked).put("new", s.lastNew).put("err", s.error))
        }
        AsyncFile.write(file, a.toString())
    }
}
