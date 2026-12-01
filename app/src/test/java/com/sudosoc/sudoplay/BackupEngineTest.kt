package com.sudosoc.sudoplay

import com.sudosoc.sudoplay.backup.*
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/** Enough of Google Drive to run a backup against: resumable uploads, listing, download and delete. */
class FakeDrive : Dispatcher() {
    class Stored(val name: String, var bytes: ByteArray)
    val files = LinkedHashMap<String, Stored>()
    private val sessions = HashMap<String, Pair<String, Buffer>>()
    private var next = 0
    val uploads = ArrayList<String>()
    var token = "good"
    /** answer the next chunk by keeping only this many of its bytes */
    var keepOnly = -1
    var failures = 0
    var full = false

    override fun dispatch(request: RecordedRequest): MockResponse {
        if (request.getHeader("Authorization") != "Bearer $token") return MockResponse().setResponseCode(401)
        if (failures > 0) { failures--; return MockResponse().setResponseCode(503) }
        val url = request.requestUrl!!
        val path = url.encodedPath
        val method = request.method
        return when {
            path == "/drive/v3/files" && method == "GET" -> {
                val a = JSONArray()
                files.entries.reversed().forEach { (id, f) -> a.put(JSONObject().put("id", id).put("name", f.name).put("size", f.bytes.size.toString())) }
                MockResponse().setBody(JSONObject().put("files", a).toString())
            }
            path.startsWith("/upload/") && url.queryParameter("upload_id") == null -> {
                if (full) return MockResponse().setResponseCode(403).setBody("""{"error":{"errors":[{"reason":"storageQuotaExceeded"}]}}""")
                val id = if (method == "PATCH") path.substringAfterLast('/') else "id${next++}"
                if (method == "POST") assertEquals("appDataFolder", JSONObject(request.body.clone().readUtf8()).getJSONArray("parents").getString(0))
                val name = JSONObject(request.body.readUtf8()).getString("name")
                val s = "s${next++}"
                sessions[s] = "$id/$name" to Buffer()
                MockResponse().setHeader("Location", url.newBuilder().addQueryParameter("upload_id", s).build().toString())
            }
            path.startsWith("/upload/") -> {
                val (key, got) = sessions[url.queryParameter("upload_id")]!!
                val range = request.getHeader("Content-Range")!!
                val total = range.substringAfter('/').toLong()
                var body = request.body.readByteArray()
                if (body.isNotEmpty()) assertEquals(got.size, range.substringAfter(' ').substringBefore('-').toLong())
                if (keepOnly >= 0 && body.size > keepOnly) { body = body.copyOf(keepOnly); keepOnly = -1 }
                got.write(body)
                if (got.size == total) {
                    val id = key.substringBefore('/'); val name = key.substringAfter('/')
                    files.remove(id); files[id] = Stored(name, got.clone().readByteArray()); uploads += name
                    MockResponse().setBody("""{"id":"$id"}""")
                } else MockResponse().setResponseCode(308).apply { if (got.size > 0) setHeader("Range", "bytes=0-${got.size - 1}") }
            }
            method == "GET" -> files[path.substringAfterLast('/')]?.let { MockResponse().setBody(Buffer().write(it.bytes)) } ?: MockResponse().setResponseCode(404)
            method == "DELETE" -> { files.remove(path.substringAfterLast('/')); MockResponse().setResponseCode(204) }
            else -> MockResponse().setResponseCode(400)
        }
    }
}

class BackupEngineTest {
    @get:Rule val dir = TemporaryFolder()
    private val phone = LinkedHashMap<String, ByteArray>()
    private var reads = 0
    private val stamps = HashMap<String, Long>()

    private fun put(path: String, text: String) { phone[path] = text.toByteArray(); stamps[path] = (stamps[path] ?: 0) + 1 }
    private fun items() = phone.map { (p, b) -> LocalItem(p, b.size.toLong(), stamps[p]!!, if (p.startsWith("app/")) Kind.APP else Kind.SONG) { reads++; b.inputStream() } }

    private val cache by lazy { HashCache(File(dir.root, "hashes.json")) }
    private fun run(t: BackupTarget, missing: Missing = Missing.Ask, takeOver: Boolean = false, device: String = "A") =
        BackupEngine.backup(t, items(), device, "Phone $device", cache, missing, takeOver)
    private fun done(o: Outcome) = (o as Outcome.Done).report
    private fun blobs(d: File) = d.listFiles()!!.filter { it.name.startsWith("d-") }.size

    @Test fun onlyChangesAreSentAndDeletionsAreMirrored() {
        val store = dir.newFolder("store"); val t = FileTarget(store)
        put("Music/a.mp3", "aaaa"); put("Music/b.mp3", "bbbbbb"); put("app/covers/s1.jpg", "pic")
        assertEquals(3, done(run(t)).uploaded)
        reads = 0
        val again = done(run(t))
        assertEquals(0, again.uploaded); assertEquals(3, again.unchanged); assertEquals("unchanged files are not even read", 0, reads)
        // next week: one new, one deleted, one moved
        put("Music/c.mp3", "c"); phone.remove("Music/a.mp3")
        phone["Music/Old/b.mp3"] = phone.remove("Music/b.mp3")!!; stamps["Music/Old/b.mp3"] = 1
        val third = done(run(t))
        assertEquals(1, third.uploaded); assertEquals(1, third.removed); assertEquals(3, blobs(store))
        assertEquals(listOf("Music/Old/b.mp3", "Music/c.mp3", "app/covers/s1.jpg"), BackupEngine.look(t)!!.entries.map { it.path }.sorted())
    }

    @Test fun twoCopiesOfOneSongAreStoredOnce() {
        val store = dir.newFolder("store")
        put("Music/a.mp3", "same"); put("Download/a copy.mp3", "same")
        assertEquals(1, done(run(FileTarget(store))).uploaded); assertEquals(1, blobs(store))
        phone.remove("Download/a copy.mp3")
        assertEquals(0, done(run(FileTarget(store))).removed); assertEquals(1, blobs(store))
    }

    @Test fun losingManySongsAsksFirst() {
        val store = dir.newFolder("store"); val t = FileTarget(store)
        for (i in 1..30) put("Music/$i.mp3", "song $i")
        run(t)
        val all = LinkedHashMap(phone); phone.clear()
        val q = (run(t) as Outcome.Ask).question
        assertEquals(30, q.missing); assertEquals(30, blobs(store))
        val kept = done(run(t, Missing.Keep))
        assertEquals(0, kept.removed); assertEquals(30, blobs(store))
        // once answered it is not asked again, and what comes back is not sent again
        assertEquals(0, done(run(t)).uploaded)
        phone.putAll(all)
        assertEquals(0, done(run(t)).uploaded)
        assertTrue(BackupEngine.look(t)!!.entries.none { it.kept })
        phone.clear()
        assertEquals(30, done(run(t, Missing.Delete)).removed); assertEquals(0, blobs(store))
    }

    @Test fun anotherPhoneDoesNotOverwriteWithoutPermission() {
        val t = FileTarget(dir.newFolder("store"))
        put("Music/a.mp3", "a"); run(t)
        phone.clear(); put("Music/z.mp3", "z")
        val q = (run(t, device = "B") as Outcome.Ask).question
        assertEquals("Phone A", q.otherDevice)
        assertEquals(listOf("Music/a.mp3"), BackupEngine.look(t)!!.entries.map { it.path })
        assertEquals(1, done(run(t, takeOver = true, device = "B")).uploaded)
    }

    @Test fun aDamagedListIsNeverSilentlyReplaced() {
        val store = dir.newFolder("store"); val t = FileTarget(store)
        put("Music/a.mp3", "a"); run(t)
        File(store, "manifest.json").writeText("{broken"); File(store, "manifest-spare.json").writeText("{broken")
        phone.clear()
        assertTrue((run(t) as Outcome.Ask).question.damaged)
        assertEquals(1, blobs(store))
    }

    @Test fun anUnreadableFileKeepsItsOldCopy() {
        val store = dir.newFolder("store"); val t = FileTarget(store)
        put("Music/a.mp3", "a"); put("Music/b.mp3", "b"); run(t)
        val bad = items().map { if (it.path == "Music/a.mp3") LocalItem(it.path, 9, 99, it.kind) { throw IOException("locked") } else it }
        val r = done(BackupEngine.backup(t, bad, "A", "A", cache))
        assertEquals(1, r.skipped); assertEquals(0, r.removed); assertEquals(2, blobs(store))
    }

    @Test fun stoppingLosesNothingAndResumes() {
        val store = dir.newFolder("store"); val t = FileTarget(store)
        for (i in 1..5) put("Music/$i.mp3", "song $i")
        var sent = 0
        val counting = object : BackupTarget by t {
            override fun put(name: String, size: Long, input: java.io.InputStream, onBytes: (Long) -> Unit) { t.put(name, size, input, onBytes); sent++ }
        }
        try { BackupEngine.backup(counting, items(), "A", "A", cache, stop = { sent >= 2 }); fail() } catch (_: Cancelled) {}
        assertEquals(3, done(run(t)).uploaded)
    }

    @Test fun restoreBringsBackOnlyWhatIsMissingAndChecksIt() {
        val store = dir.newFolder("store"); val t = FileTarget(store)
        put("Music/a.mp3", "aaa"); put("Music/b.mp3", "bbbb"); put("Music/c.mp3", "ccccc"); run(t)
        val m = BackupEngine.look(t)!!
        File(store, m.entries.first { it.path == "Music/c.mp3" }.blob).writeText("XXXXX")
        val got = HashMap<String, String>()
        val sink = object : BackupEngine.Sink {
            override fun has(entry: Entry) = entry.path == "Music/a.mp3"
            override fun save(entry: Entry, file: File) { got[entry.path] = file.readText() }
        }
        val r = BackupEngine.restore(t, m.entries, sink, dir.newFolder("work"))
        assertEquals(BackupEngine.Restored(1, 1, 1), r)
        assertEquals(mapOf("Music/b.mp3" to "bbbb"), got)
    }

    // ---- against a pretend Google Drive ----
    private fun <T> drive(fake: FakeDrive, chunk: Int = 4, token: (Boolean) -> String = { "good" }, block: (() -> DriveTarget) -> T): T {
        val server = MockWebServer()
        server.dispatcher = fake
        server.start()
        return try { block { DriveTarget(token, server.url("/").toString().trimEnd('/'), chunk = chunk, pause = {}) } } finally { server.shutdown() }
    }

    @Test fun driveBackupIsIncrementalAndRestores() {
        val fake = FakeDrive()
        drive(fake) { make ->
            put("Music/a.mp3", "0123456789abcdef-long song"); put("Music/empty.mp3", "")
            assertEquals(2, done(run(make())).uploaded)
            assertEquals("two songs and the two lists", 4, fake.files.size)
            fake.uploads.clear()
            put("Music/b.mp3", "new one"); phone.remove("Music/empty.mp3")
            val r = done(run(make()))
            assertEquals(1, r.uploaded); assertEquals(1, r.removed)
            assertEquals("the list is updated in place", 1, fake.files.values.count { it.name == "manifest.json" })
            assertEquals("a song and the two lists", 3, fake.uploads.size); assertEquals(4, fake.files.size)
            val t = make()
            val m = BackupEngine.look(t)!!
            val out = java.io.ByteArrayOutputStream()
            t.get(m.entries.first { it.path == "Music/a.mp3" }.blob, out)
            assertArrayEquals(phone["Music/a.mp3"], out.toByteArray())
        }
    }

    @Test fun driveSurvivesPartialChunksBusyServersAndOldTokens() {
        val fake = FakeDrive()
        var asked = 0
        fake.token = "second"
        drive(fake, chunk = 8, token = { fresh -> if (fresh) asked++; if (asked > 0) "second" else "first" }) { make ->
            put("Music/a.mp3", "abcdefghijklmnopqrstuvwxyz0123456789")
            fake.keepOnly = 3
            fake.failures = 0
            done(run(make()))
            assertEquals(1, asked)
            assertArrayEquals(phone["Music/a.mp3"], fake.files.values.first { it.name.startsWith("d-") }.bytes)
            fake.failures = 2
            put("Music/b.mp3", "bee")
            assertEquals(1, done(run(make())).uploaded)
        }
    }

    @Test fun aFullDriveSaysSoAndKeepsTheOldBackup() {
        val fake = FakeDrive()
        drive(fake) { make ->
            put("Music/a.mp3", "a"); run(make())
            fake.full = true
            put("Music/b.mp3", "b")
            try { run(make()); fail() } catch (e: DriveException) { assertEquals("Your Google Drive is full", e.message) }
            assertEquals(3, fake.files.size)
        }
    }

    @Test fun restoreGoesOnlyIntoAudioFolders() {
        assertEquals("Music/Mix", PhoneData.restoreFolder("Music/Mix/a.mp3", 35))
        assertEquals("Music/Restored/Media/WhatsApp Audio", PhoneData.restoreFolder("Android/media/com.whatsapp/Media/WhatsApp Audio/a.mp3", 35))
        assertEquals("Music/etc", PhoneData.restoreFolder("Music/../../etc/a.mp3", 35))
        assertEquals("Music/Restored/Recordings", PhoneData.restoreFolder("Recordings/a.m4a", 29))
        assertEquals("Music/Restored", PhoneData.restoreFolder("a.mp3", 35))
    }
}
