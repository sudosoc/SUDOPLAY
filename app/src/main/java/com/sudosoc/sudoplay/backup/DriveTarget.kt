package com.sudosoc.sudoplay.backup

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.TimeUnit

class DriveException(val code: Int, val reason: String) : IOException(
    when {
        reason == "storageQuotaExceeded" -> "Your Google Drive is full"
        code == 401 -> "Google sign-in expired"
        reason == "accessNotConfigured" || reason == "SERVICE_DISABLED" -> "Google Drive is not switched on for this version of the app yet"
        code == 403 && (reason == "insufficientPermissions" || reason == "appNotAuthorizedToFile") -> "Google Drive permission was not given"
        else -> "Google Drive error $code $reason".trim()
    },
)

/**
 * The app's private folder in the user's Google Drive (it takes his space, only this app sees it).
 * [token] returns a current access token; with `fresh` the previous one was refused and must be replaced.
 */
class DriveTarget(
    private val token: (fresh: Boolean) -> String,
    private val base: String = "https://www.googleapis.com",
    client: OkHttpClient? = null,
    private val chunk: Int = 8 * 1024 * 1024,
    private val pause: (Long) -> Unit = { Thread.sleep(it) },
) : BackupTarget {
    private val http = client ?: OkHttpClient.Builder().connectTimeout(30, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS).followRedirects(false).build()
    private var ids: HashMap<String, String>? = null
    private val json = "application/json; charset=utf-8".toMediaType()
    private val binary = "application/octet-stream".toMediaType()

    private fun url(path: String, vararg query: Pair<String, String>) =
        "$base/$path".toHttpUrl().newBuilder().apply { query.forEach { addQueryParameter(it.first, it.second) } }.build()

    /** Runs a request with the token; renews it once if refused and waits out "try again" answers. */
    private fun call(build: () -> Request.Builder, accept: Set<Int> = emptySet()): Response {
        var fresh = false
        var attempt = 0
        while (true) {
            val answer = try {
                http.newCall(build().header("Authorization", "Bearer ${token(fresh)}").build()).execute()
            } catch (e: IOException) {
                if (e is Cancelled || e is LocalReadException || ++attempt > 3) throw e
                pause(1000L shl attempt); continue
            }
            fresh = false
            if (answer.isSuccessful || answer.code in accept) return answer
            val code = answer.code
            val reason = reasonOf(runCatching { answer.body?.string() }.getOrNull().orEmpty())
            answer.close()
            val busy = code == 429 || code >= 500 || (code == 403 && reason.contains("ateLimit"))
            if (code == 401 && attempt == 0) { fresh = true; attempt++; continue }
            if (busy && ++attempt <= 4) { pause(1000L shl attempt); continue }
            throw DriveException(code, reason)
        }
    }

    private fun reasonOf(body: String): String = runCatching {
        val e = JSONObject(body).getJSONObject("error")
        e.optJSONArray("errors")?.optJSONObject(0)?.optString("reason")?.ifEmpty { null } ?: e.optString("status")
    }.getOrDefault("")

    override fun list(): Map<String, Long> {
        val sizes = HashMap<String, Long>()
        val found = HashMap<String, String>()
        val doubles = ArrayList<String>()
        var page = ""
        do {
            val u = url("drive/v3/files", "spaces" to "appDataFolder", "pageSize" to "1000", "orderBy" to "modifiedTime desc",
                "fields" to "nextPageToken,files(id,name,size)", *(if (page.isEmpty()) emptyArray() else arrayOf("pageToken" to page)))
            val o = call({ Request.Builder().url(u) }).use { JSONObject(it.body!!.string()) }
            val files = o.optJSONArray("files") ?: JSONArray()
            for (i in 0 until files.length()) {
                val f = files.getJSONObject(i)
                val name = f.getString("name")
                // newest first: an older file with the same name is a leftover
                if (name in found) doubles += f.getString("id")
                else { found[name] = f.getString("id"); sizes[name] = f.optString("size", "0").toLongOrNull() ?: 0 }
            }
            page = o.optString("nextPageToken")
        } while (page.isNotEmpty())
        ids = found
        doubles.forEach { id -> runCatching { call({ Request.Builder().url(url("drive/v3/files/$id")).delete() }, setOf(404)).close() } }
        return sizes
    }

    private fun idOf(name: String): String? { if (ids == null) list(); return ids!![name] }

    override fun put(name: String, size: Long, input: InputStream, onBytes: (Long) -> Unit) {
        val existing = idOf(name)
        val meta = JSONObject().put("name", name).apply { if (existing == null) put("parents", JSONArray().put("appDataFolder")) }.toString()
        val start = url(if (existing == null) "upload/drive/v3/files" else "upload/drive/v3/files/$existing", "uploadType" to "resumable", "fields" to "id")
        val session = call({
            Request.Builder().url(start).header("X-Upload-Content-Length", size.toString())
                .method(if (existing == null) "POST" else "PATCH", meta.toRequestBody(json))
        }).use { it.header("Location") ?: throw IOException("Google Drive did not start the upload") }

        val buffer = ByteArray(minOf(chunk.toLong(), maxOf(size, 1L)).toInt())
        var held = 0          // bytes in the buffer
        var offset = 0L       // position in the file of buffer[0]
        var failures = 0
        while (true) {
            while (held < buffer.size && offset + held < size) {
                val n = input.read(buffer, held, minOf(buffer.size - held.toLong(), size - offset - held).toInt())
                if (n < 0) throw LocalReadException("The file got shorter")
                held += n
            }
            val range = if (size == 0L) "bytes */0" else "bytes $offset-${offset + held - 1}/$size"
            var answer: Response = try {
                call({ Request.Builder().url(session).header("Content-Range", range).put(buffer.toRequestBody(binary, 0, held)) }, setOf(308))
            } catch (e: IOException) {
                if (e is DriveException || e is Cancelled || ++failures > 3) throw e
                // ask how far it got, then carry on from there
                call({ Request.Builder().url(session).header("Content-Range", "bytes */$size").put(ByteArray(0).toRequestBody()) }, setOf(308))
            }
            answer.use { r ->
                if (r.code != 308) {
                    val id = runCatching { JSONObject(r.body!!.string()).optString("id") }.getOrNull()
                    if (!id.isNullOrEmpty()) ids?.put(name, id) else if (existing == null) ids = null
                    onBytes(size)
                    return
                }
                val have = r.header("Range")?.substringAfterLast('-')?.toLongOrNull()?.plus(1) ?: 0L
                if (have < offset || have > offset + held) throw IOException("Google Drive lost part of the upload")
                if (have == offset && ++failures > 6) throw IOException("The upload is not moving")
                val used = (have - offset).toInt()
                System.arraycopy(buffer, used, buffer, 0, held - used)
                held -= used; offset = have
                if (used > 0) failures = 0
                onBytes(offset)
            }
        }
    }

    override fun get(name: String, out: OutputStream, onBytes: (Long) -> Unit) {
        val id = idOf(name) ?: throw IOException("$name is not in the backup")
        call({ Request.Builder().url(url("drive/v3/files/$id", "alt" to "media")) }).use { r ->
            val s = r.body!!.byteStream()
            val b = ByteArray(1 shl 16)
            var done = 0L
            while (true) {
                val n = s.read(b)
                if (n < 0) break
                out.write(b, 0, n); done += n; onBytes(done)
            }
        }
    }

    override fun delete(name: String) {
        val id = idOf(name) ?: return
        call({ Request.Builder().url(url("drive/v3/files/$id")).delete() }, setOf(404)).close()
        ids?.remove(name)
    }

    /** The account's address and its free space in bytes (-1 = no limit), for the settings page. */
    fun account(): Pair<String, Long> {
        val o = call({ Request.Builder().url(url("drive/v3/about", "fields" to "user(emailAddress),storageQuota(limit,usage)")) }).use { JSONObject(it.body!!.string()) }
        val q = o.optJSONObject("storageQuota")
        val limit = q?.optString("limit")?.toLongOrNull()
        val used = q?.optString("usage")?.toLongOrNull() ?: 0
        return o.optJSONObject("user")?.optString("emailAddress").orEmpty() to (if (limit == null) -1L else maxOf(0, limit - used))
    }
}
