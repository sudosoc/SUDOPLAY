package com.sudosoc.sudoplay.data

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import com.sudosoc.sudoplay.online.Online
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** "Is there a newer version?" — asks GitHub which release is the latest. Nothing about you or your music is sent. */
object Updates {
    const val PAGE = "https://github.com/sudosoc/SUDOPLAY/releases/latest"
    private const val API = "https://api.github.com/repos/sudosoc/SUDOPLAY/releases/latest"

    class Release(val version: String, val notes: String = "", val size: Long = 0L) {
        /** Always built from the version: an address found in the release's text is never followed. */
        val apkUrl get() = "https://github.com/sudosoc/SUDOPLAY/releases/download/v$version/SUDOPLAY-$version.apk"
        val page get() = "https://github.com/sudosoc/SUDOPLAY/releases/tag/v$version"
    }

    class Notes(val fresh: List<String>, val fixed: List<String>)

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

    /** The release described by GitHub's answer, or null when it is not one that can be installed. */
    fun fromJson(json: String): Release? {
        val o = JSONObject(json)
        if (o.optBoolean("draft") || o.optBoolean("prerelease")) return null
        val v = o.optString("tag_name").removePrefix("v")
        if (!Regex("\\d+(\\.\\d+)*").matches(v)) return null
        val assets = o.optJSONArray("assets") ?: return null
        val apk = (0 until assets.length()).map { assets.getJSONObject(it) }.firstOrNull { it.optString("name") == "SUDOPLAY-$v.apk" } ?: return null
        return Release(v, if (o.isNull("body")) "" else o.optString("body"), apk.optLong("size"))
    }

    /**
     * The release text sorted into what is new and what was fixed. Headings ("### New", "### Fixed", "### جديد",
     * "### اتصلح") say which is which; Arabic lines are shown in Arabic, when there are any.
     */
    fun parseNotes(body: String, arabic: Boolean): Notes {
        val fresh = ArrayList<String>(); val fixed = ArrayList<String>()
        var into: ArrayList<String>? = fresh
        for (raw in body.lines()) {
            val line = raw.trim()
            if (line.startsWith("#")) {
                val h = line.trimStart('#').trim().lowercase()
                into = when {
                    listOf("fix", "اتصلح", "إصلاح", "اصلاح").any { it in h } -> fixed
                    listOf("new", "add", "feature", "improv", "chang", "جديد", "تحسين").any { it in h } -> fresh
                    h.matches(Regex("v?\\d.*")) -> fresh
                    else -> null
                }
                continue
            }
            if (!(line.startsWith("- ") || line.startsWith("* "))) continue
            val text = line.drop(2).replace(Regex("\\[([^\\]]+)]\\([^)]*\\)"), "$1").replace("**", "").replace("`", "").trim()
            if (text.isNotEmpty() && "Full Changelog" !in text) into?.add(text)
        }
        fun isArabic(s: String) = s.count { it in '؀'..'ۿ' } > s.count { it in 'a'..'z' || it in 'A'..'Z' }
        val useArabic = arabic && (fresh + fixed).any(::isArabic)
        fun pick(l: List<String>) = l.filter { isArabic(it) == useArabic }
        return Notes(pick(fresh), pick(fixed))
    }

    /** The latest release; throws when GitHub cannot be reached. Blocking. */
    fun latest(): Release? {
        runCatching {
            val t0 = System.currentTimeMillis()
            val req = okhttp3.Request.Builder().url(API).header("Accept", "application/vnd.github+json").header("User-Agent", "SUDOPLAY").build()
            Online.http.newCall(req).execute().use { r ->
                val text = r.body?.string().orEmpty()
                Online.log("GET", API, r.code, text.length.toLong(), System.currentTimeMillis() - t0)
                if (r.isSuccessful) return fromJson(text)
            }
        }
        // GitHub limits that answer per address; the "latest" page still redirects to the release, which carries the version
        val t0 = System.currentTimeMillis()
        Online.http.newCall(okhttp3.Request.Builder().url(PAGE).head().build()).execute().use { r ->
            Online.log("HEAD", PAGE, r.code, 0, System.currentTimeMillis() - t0)
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            return versionOf(r.request.url.toString())?.let { Release(it) }
        }
    }

    fun folder(ctx: Context) = File(ctx.cacheDir, "updates")

    /** Removes installers that are no longer needed (this version and older, and half downloads). */
    fun tidy(ctx: Context, current: String) {
        folder(ctx).listFiles()?.forEach { f ->
            val v = Regex("SUDOPLAY-(.+)\\.apk").matchEntire(f.name)?.groupValues?.get(1)
            if (v == null || !isNewer(v, current)) f.delete()
        }
    }

    /** Downloads the installer, telling [progress] how far it is (0..1). Blocking; stops when [alive] says no. */
    fun download(ctx: Context, release: Release, alive: () -> Boolean, progress: (Float) -> Unit): File {
        val dir = folder(ctx).apply { mkdirs() }
        val done = File(dir, "SUDOPLAY-${release.version}.apk")
        if (done.exists() && release.size > 0 && done.length() == release.size) return done
        val part = File(dir, done.name + ".part")
        val t0 = System.currentTimeMillis()
        Online.http.newCall(okhttp3.Request.Builder().url(release.apkUrl).build()).execute().use { r ->
            val body = r.body
            if (!r.isSuccessful || body == null) throw IOException("HTTP ${r.code}")
            val total = body.contentLength().takeIf { it > 0 } ?: release.size
            var got = 0L
            body.byteStream().use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var shown = -1
                    while (true) {
                        if (!alive()) throw IOException("cancelled")
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n); got += n
                        if (total > 0) { val pct = (got * 100 / total).toInt(); if (pct != shown) { shown = pct; progress(pct / 100f) } }
                    }
                }
            }
            Online.log("GET", release.apkUrl, r.code, got, System.currentTimeMillis() - t0)
            if (total > 0 && got != total) throw IOException("incomplete download")
        }
        done.delete()
        if (!part.renameTo(done)) throw IOException("could not save the file")
        return done
    }

    /** Why this file must not be installed over the app, or null when it is fine. */
    fun refuse(ctx: Context, apk: File): String? {
        val pm = ctx.packageManager
        @Suppress("DEPRECATION")
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val file = pm.getPackageArchiveInfo(apk.path, flags) ?: return "The downloaded file is damaged"
        val mine = pm.getPackageInfo(ctx.packageName, flags)
        if (file.packageName != ctx.packageName) return "The downloaded file is a different app"
        if (code(file) <= code(mine)) return "The downloaded file is not newer than this version"
        val a = signers(file); val b = signers(mine)
        // when Android cannot read the file's signature here, its installer still checks it
        if (a.isNotEmpty() && b.isNotEmpty() && a.intersect(b).isEmpty()) return "The new version is signed with a different key"
        return null
    }

    @Suppress("DEPRECATION")
    private fun code(p: PackageInfo): Long = if (Build.VERSION.SDK_INT >= 28) p.longVersionCode else p.versionCode.toLong()

    @Suppress("DEPRECATION")
    private fun signers(p: PackageInfo): Set<String> {
        val list = if (Build.VERSION.SDK_INT >= 28) p.signingInfo?.let { if (it.hasMultipleSigners()) it.apkContentsSigners else it.signingCertificateHistory } else p.signatures
        return list?.map { it.toCharsString() }?.toSet().orEmpty()
    }
}
