package com.sudosoc.sudoplay.data

import com.sudosoc.sudoplay.online.Online

/** "Is there a newer version?" — asks GitHub which release is the latest. Nothing about you or your music is sent. */
object Updates {
    const val PAGE = "https://github.com/sudosoc/SUDOPLAY/releases/latest"

    class Release(val version: String) {
        val apkUrl get() = "https://github.com/sudosoc/SUDOPLAY/releases/download/v$version/SUDOPLAY-$version.apk"
    }

    /** The version inside ".../releases/tag/v1.2.3", or null for any other address. */
    fun versionOf(url: String): String? = Regex("/releases/tag/v?(\\d+(?:\\.\\d+)*)/?$").find(url)?.groupValues?.get(1)

    fun isNewer(candidate: String, current: String): Boolean {
        val a = candidate.split('.').map { it.toIntOrNull() ?: 0 }
        val b = current.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** The latest release; throws when GitHub cannot be reached. Blocking. */
    fun latest(): Release? {
        val t0 = System.currentTimeMillis()
        // the "latest" page redirects to the release's own address, which carries the version
        Online.http.newCall(okhttp3.Request.Builder().url(PAGE).head().build()).execute().use { r ->
            Online.log("HEAD", PAGE, r.code, 0, System.currentTimeMillis() - t0)
            if (!r.isSuccessful) throw java.io.IOException("HTTP ${r.code}")
            return versionOf(r.request.url.toString())?.let { Release(it) }
        }
    }
}
