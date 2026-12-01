package com.sudosoc.sudoplay.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject
import java.io.File

/** One JSON file with every setting, scene, play count and playlist (online songs included), so a new phone (or a reinstall) can pick up where you left off. */
object Backup {
    private val LIBRARY_KEYS = setOf("plays", "recent", "hours", "bookmarks", "fav_sheikhs", "online_hist", "q_ids", "q_idx", "q_json", "q_pos")

    /** A preference that is about the user's music (history, places, queue), not about how the app looks and sounds. */
    fun isLibrary(key: String) = key in LIBRARY_KEYS ||
        // the place and speed kept per recording; "lec_on" and "lec_min" are ordinary settings
        ((key.startsWith("lec_") || key.startsWith("lecs_")) && key.substringAfter('_').toLongOrNull() != null)

    /**
     * Set once a restore has replaced the files while the app is still running: from then until it starts again,
     * what is in memory is out of date and must not be written over them.
     */
    @Volatile var replaced = false

    /**
     * [pictures] = playlist pictures inside the text. [onPhone] describes the songs here, so the index is complete even if the app was not opened lately.
     * [settings] and [library] choose the two halves: how the app is set up, and playlists with play history.
     */
    fun export(
        ctx: Context, prefs: SharedPreferences, pictures: Boolean = true, onPhone: Map<Long, SongPrint> = emptyMap(),
        settings: Boolean = true, library: Boolean = true,
    ): String {
        val p = JSONObject()
        for ((k, v) in prefs.all) {
            if (!(if (isLibrary(k)) library else settings)) continue
            val o = JSONObject()
            when (v) {
                is Boolean -> o.put("t", "b").put("v", v)
                is Int -> o.put("t", "i").put("v", v)
                is Long -> o.put("t", "l").put("v", v)
                is Float -> o.put("t", "f").put("v", v.toDouble())
                is String -> o.put("t", "s").put("v", v)
                else -> continue
            }
            p.put(k, o)
        }
        val root = JSONObject().put("app", "SUDOPLAY").put("version", 1)
            .put("parts", org.json.JSONArray(listOfNotNull("settings".takeIf { settings }, "library".takeIf { library }))).put("prefs", p)
        if (library) {
            AsyncFile.flush()
            fun read(name: String) = File(ctx.filesDir, name).takeIf { it.exists() }?.readText()
            // what each song number means, so another phone can find the same files under its own numbers
            var index = read(SongIndex.FILE) ?: ""
            if (onPhone.isNotEmpty()) {
                // what was saved describes ids that may be parked or gone, so it wins; sorted so an unchanged phone gives an unchanged text
                val all = onPhone + SongIndex.decode(index)
                index = SongIndex.encode(all.toSortedMap())
            }
            // online songs inside playlists travel too (the "downloaded as" map does not: file ids differ on another phone)
            root.put("playlists", read("playlists.json") ?: "[]").put("onlinelib", runCatching { read("onlinelib.json") }.getOrNull() ?: "")
                .put("songindex", index).put("subs", read("subscriptions.json") ?: "")
        }
        return root.put("covers", if (pictures) pictures(ctx) else JSONObject()).toString()
    }

    private fun pictures(ctx: Context): JSONObject {
        val o = JSONObject()
        File(ctx.filesDir, PlaylistCovers.FOLDER).listFiles()?.forEach { o.put(it.name, java.util.Base64.getEncoder().encodeToString(it.readBytes())) }
        return o
    }

    /**
     * Returns true when the file was a valid SUDOPLAY backup and has been applied (restart the app afterwards).
     * A file holding only one half replaces only that half.
     */
    fun import(ctx: Context, prefs: SharedPreferences, json: String): Boolean = runCatching {
        val root = JSONObject(json)
        if (root.optString("app") != "SUDOPLAY") return false
        val p = root.getJSONObject("prefs")
        val parts = root.optJSONArray("parts")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }
        val settings = parts == null || "settings" in parts
        val library = parts == null || "library" in parts
        // read and check the whole file first: a damaged backup must not wipe the current settings
        val playlists = root.optString("playlists", "")
        val onlineLib = root.optString("onlinelib", "")
        if (library) {
            val parsed = org.json.JSONArray(playlists)
            for (i in 0 until parsed.length()) parsed.getJSONObject(i).let { it.getString("id"); it.getString("name"); val s = it.getJSONArray("songs"); for (n in 0 until s.length()) s.getLong(n) }
            if (onlineLib.isNotBlank()) JSONObject(onlineLib)
        }
        fun mine(key: String) = if (isLibrary(key)) library else settings
        val e = prefs.edit()
        prefs.all.keys.filter(::mine).forEach { e.remove(it) }
        for (k in p.keys()) {
            if (!mine(k)) continue
            val o = p.getJSONObject(k)
            when (o.getString("t")) {
                "b" -> e.putBoolean(k, o.getBoolean("v"))
                "i" -> e.putInt(k, o.getInt("v"))
                "l" -> e.putLong(k, o.getLong("v"))
                "f" -> e.putFloat(k, o.getDouble("v").toFloat())
                "s" -> e.putString(k, o.getString("v"))
            }
        }
        if (library) {
            AsyncFile.flush()
            File(ctx.filesDir, "playlists.json").writeText(playlists)
            val index = root.optString("songindex", "")
            if (onlineLib.isNotBlank()) {
                // without the index, "downloaded as" numbers from another phone mean nothing
                val lib = if (index.isBlank()) JSONObject(onlineLib).put("l", org.json.JSONArray()).toString() else onlineLib
                File(ctx.filesDir, "onlinelib.json").writeText(lib)
            }
            val indexFile = File(ctx.filesDir, SongIndex.FILE)
            if (index.isBlank()) indexFile.delete() else indexFile.writeText(index)
            val subs = root.optString("subs", "")
            val subsFile = File(ctx.filesDir, "subscriptions.json")
            if (subs.isBlank()) subsFile.delete() else subsFile.writeText(subs)
        }
        root.optJSONObject("covers")?.let { covers ->
            val dir = File(ctx.filesDir, PlaylistCovers.FOLDER).apply { mkdirs() }
            for (name in covers.keys()) if (Regex("[A-Za-z0-9-]+\\.jpg").matches(name))
                runCatching { File(dir, name).writeBytes(java.util.Base64.getDecoder().decode(covers.getString(name))) }
        }
        SubStore.forget()
        e.commit()
        true
    }.getOrDefault(false)
}
