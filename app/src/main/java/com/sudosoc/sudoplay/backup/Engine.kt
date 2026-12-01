package com.sudosoc.sudoplay.backup

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

/** Where a backup is kept: Google Drive, or a folder. Names are flat. Every call may throw IOException. */
interface BackupTarget {
    /** name → size of everything stored. */
    fun list(): Map<String, Long>
    /** Creates or replaces [name] with exactly [size] bytes read from [input]. */
    fun put(name: String, size: Long, input: InputStream, onBytes: (Long) -> Unit = {})
    fun get(name: String, out: OutputStream, onBytes: (Long) -> Unit = {})
    fun delete(name: String)
}

/** One thing on the phone that belongs in the backup. [path] says where it goes back on restore. */
class LocalItem(val path: String, val size: Long, val modified: Long, val kind: String, val open: () -> InputStream)

object Kind {
    const val SONG = "song"
    const val VOICE = "voice"
    const val APP = "app"
    const val SETTINGS = "settings"
    fun isAudio(k: String) = k == SONG || k == VOICE
}

/** One line of the backup's list. [kept]: no longer on the phone, but the user asked to keep it in the backup. */
data class Entry(val path: String, val size: Long, val modified: Long, val hash: String, val kind: String, val kept: Boolean = false) {
    val blob get() = BLOB + hash
    companion object { const val BLOB = "d-" }
}

data class Manifest(val device: String, val deviceName: String, val time: Long, val entries: List<Entry>) {
    fun encode(): ByteArray = JSONObject().put("app", "SUDOPLAY").put("format", 1).put("device", device).put("name", deviceName).put("time", time)
        .put("files", JSONArray().also { a ->
            entries.forEach { e ->
                a.put(JSONObject().put("p", e.path).put("s", e.size).put("m", e.modified).put("h", e.hash).put("k", e.kind).apply { if (e.kept) put("keep", true) })
            }
        }).toString().toByteArray()

    fun count(kind: String) = entries.count { it.kind == kind }
    val bytes get() = entries.distinctBy { it.hash }.sumOf { it.size }

    companion object {
        const val NAME = "manifest.json"
        const val SPARE = "manifest-spare.json"
        /** Throws when the text is not a SUDOPLAY list or is a newer format. */
        fun decode(bytes: ByteArray): Manifest {
            val o = JSONObject(String(bytes))
            require(o.getString("app") == "SUDOPLAY" && o.getInt("format") == 1)
            val a = o.getJSONArray("files")
            return Manifest(o.getString("device"), o.optString("name"), o.getLong("time"), (0 until a.length()).map { i ->
                val f = a.getJSONObject(i)
                val hash = f.getString("h")
                require(hash.length == 64 && hash.all { it in "0123456789abcdef" })
                Entry(f.getString("p"), f.getLong("s"), f.optLong("m"), hash, f.getString("k"), f.optBoolean("keep"))
            })
        }
    }
}

/** A file on the phone could not be read (deleted or changed while being backed up). The rest of the backup goes on. */
class LocalReadException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** Remembers each file's hash so an unchanged file is never read again. */
class HashCache(private val file: File?) {
    private val map = HashMap<String, Triple<Long, Long, String>>()

    init {
        runCatching {
            val o = JSONObject(file!!.readText())
            o.keys().forEach { k -> val a = o.getJSONArray(k); map[k] = Triple(a.getLong(0), a.getLong(1), a.getString(2)) }
        }
    }

    fun get(item: LocalItem) = map[item.path]?.takeIf { it.first == item.size && it.second == item.modified && item.modified > 0 }?.third
    fun put(item: LocalItem, hash: String) { map[item.path] = Triple(item.size, item.modified, hash) }
    fun forget(item: LocalItem) { map.remove(item.path) }

    fun save() {
        val f = file ?: return
        runCatching {
            val o = JSONObject()
            map.forEach { (k, v) -> o.put(k, JSONArray().put(v.first).put(v.second).put(v.third)) }
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(o.toString())
            if (!tmp.renameTo(f)) { f.writeText(o.toString()); tmp.delete() }
        }
    }
}

/** What to do with songs that are in the backup but not on the phone any more, when there are suspiciously many. */
enum class Missing { Ask, Delete, Keep }

/** Something only the user can decide; nothing was changed in the backup. */
data class Question(val otherDevice: String? = null, val damaged: Boolean = false, val missing: Int = 0, val before: Int = 0)

data class Report(val uploaded: Int, val uploadedBytes: Long, val unchanged: Int, val removed: Int, val skipped: Int, val total: Int, val totalBytes: Long)

sealed interface Outcome {
    data class Done(val report: Report) : Outcome
    data class Ask(val question: Question) : Outcome
}

/** [reading] = still comparing files; after that, uploading or downloading. */
data class Progress(val reading: Boolean, val done: Int, val count: Int, val bytes: Long, val totalBytes: Long, val name: String)

class Cancelled : IOException("Stopped")

object BackupEngine {
    /** Deleting this much at once is more likely a lost memory card or permission than the user tidying up. */
    fun isSuspicious(missing: Int, before: Int, now: Int): Boolean =
        missing > 0 && ((missing >= 20 && missing * 5 >= before) || (missing >= 5 && missing * 2 > before) || (now == 0 && missing >= 3))

    /**
     * Reads the list, from its second copy when the first is missing or unreadable (a folder cannot swap a file in one
     * step, so a phone that died at that moment leaves only one of the two). Throws when neither can be read.
     */
    private fun readManifest(target: BackupTarget, names: Set<String>): Manifest {
        var problem: Exception? = null
        for (name in listOf(Manifest.NAME, Manifest.SPARE)) {
            if (name !in names) continue
            val out = java.io.ByteArrayOutputStream()
            target.get(name, out)     // a connection problem is not damage: let it out
            try { return Manifest.decode(out.toByteArray()) } catch (e: Exception) { if (problem == null) problem = e }
        }
        throw problem ?: IllegalStateException("No list")
    }

    private fun hasManifest(names: Set<String>) = Manifest.NAME in names || Manifest.SPARE in names

    /** The backup's list, or null when there is no backup yet. */
    fun look(target: BackupTarget): Manifest? {
        val names = target.list().keys
        return if (hasManifest(names)) readManifest(target, names) else null
    }

    private fun hashOf(item: LocalItem, stop: () -> Boolean): String {
        val md = MessageDigest.getInstance("SHA-256")
        var read = 0L
        try {
            item.open().use { s ->
                val buffer = ByteArray(1 shl 16)
                while (true) {
                    if (stop()) throw Cancelled()
                    val n = s.read(buffer)
                    if (n < 0) break
                    md.update(buffer, 0, n); read += n
                }
            }
        } catch (e: Cancelled) { throw e } catch (e: Exception) { throw LocalReadException("Cannot read ${item.path}", e) }
        if (read != item.size) throw LocalReadException("${item.path} changed")
        return hex(md.digest())
    }

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    /**
     * Makes the backup match the phone: uploads only content it does not hold yet, then writes the new list, and only
     * then removes what the list no longer mentions. Stopping half-way loses nothing: the old list stays valid and
     * what was already uploaded is not sent again.
     */
    fun backup(
        target: BackupTarget, items: List<LocalItem>, device: String, deviceName: String, cache: HashCache,
        missing: Missing = Missing.Ask, takeOver: Boolean = false, now: Long = System.currentTimeMillis(),
        progress: (Progress) -> Unit = {}, stop: () -> Boolean = { false }, restoredFrom: String? = null,
        leftOut: (Entry) -> Boolean = { false },
    ): Outcome {
        val remote = target.list()
        var previous: Manifest? = null
        if (hasManifest(remote.keys)) {
            try { previous = readManifest(target, remote.keys) }
            catch (e: IOException) { throw e }
            catch (e: Exception) { if (!takeOver) return Outcome.Ask(Question(damaged = true)) }
        }
        // a phone that restored this backup is its rightful successor
        if (previous != null && previous.device != device && previous.device != restoredFrom && !takeOver) return Outcome.Ask(Question(otherDevice = previous.deviceName))
        val before = previous?.entries.orEmpty()
        val beforeByPath = before.associateBy { it.path }

        // 1. what is on the phone
        val entries = ArrayList<Entry>()
        val sources = HashMap<String, LocalItem>()
        var skipped = 0
        try {
            items.forEachIndexed { i, item ->
                if (stop()) throw Cancelled()
                if (i % 10 == 0) progress(Progress(true, i, items.size, 0, 0, item.path.substringAfterLast('/')))
                val hash = cache.get(item) ?: try { hashOf(item, stop).also { cache.put(item, it) } } catch (e: LocalReadException) {
                    skipped++
                    // an unreadable file keeps its earlier copy
                    beforeByPath[item.path]?.let { entries += it }
                    return@forEachIndexed
                }
                entries += Entry(item.path, item.size, item.modified, hash, item.kind)
                sources.putIfAbsent(hash, item)
            }
        } finally { cache.save() }

        // 2. what disappeared from the phone since last time
        val present = entries.mapTo(HashSet()) { it.hash }
        // (what the user switched off did not disappear: it stays in the backup untouched. Neither did a file that
        // is still in its place with new content, such as a song whose tags were edited)
        val chosen = before.filterNot(leftOut)
        val here = entries.mapTo(HashSet()) { it.path }
        val gone = chosen.filter { Kind.isAudio(it.kind) && !it.kept && it.hash !in present && it.path !in here }.distinctBy { it.hash }
        val countBefore = chosen.count { Kind.isAudio(it.kind) && !it.kept }
        if (missing == Missing.Ask && isSuspicious(gone.size, countBefore, entries.count { Kind.isAudio(it.kind) }))
            return Outcome.Ask(Question(missing = gone.size, before = countBefore))
        val kept = chosen.filter { Kind.isAudio(it.kind) && it.kept && it.hash !in present } + if (missing == Missing.Keep) gone.map { it.copy(kept = true) } else emptyList()
        entries += kept
        val paths = entries.mapTo(HashSet()) { it.path }
        entries += before.filter { leftOut(it) && it.path !in paths }

        // 3. send what the backup does not hold
        val wanted = entries.distinctBy { it.hash }
        val toSend = wanted.filter { remote[it.blob] != it.size }
        val total = toSend.sumOf { it.size }
        var sent = 0L
        var sentCount = 0
        val failed = HashSet<String>()
        // settings and small things first: even an interrupted first backup then holds them
        toSend.sortedBy { if (Kind.isAudio(it.kind)) 1 else 0 }.forEachIndexed { i, e ->
            if (stop()) throw Cancelled()
            val item = sources[e.hash]
            val name = e.path.substringAfterLast('/')
            progress(Progress(false, i, toSend.size, sent, total, name))
            if (item == null) { failed += e.hash; return@forEachIndexed }
            try {
                val md = MessageDigest.getInstance("SHA-256")
                val stream = try { item.open() } catch (x: Exception) { throw LocalReadException("Cannot read ${item.path}", x) }
                Checked(stream, md).use { s ->
                    var last = 0L
                    target.put(e.blob, e.size, s) { done ->
                        if (stop()) throw Cancelled()
                        if (done - last >= 262_144 || done == e.size) { last = done; progress(Progress(false, i, toSend.size, sent + done, total, name)) }
                    }
                }
                if (hex(md.digest()) != e.hash) { target.delete(e.blob); cache.forget(item); throw LocalReadException("${item.path} changed") }
                sent += e.size; sentCount++
            } catch (x: LocalReadException) { failed += e.hash; skipped++ }
        }
        // a file that failed keeps its earlier copy, if there is one
        val stored = entries.mapNotNull { e -> if (e.hash !in failed) e else beforeByPath[e.path]?.takeIf { remote.containsKey(it.blob) } }

        // 4. the new list, and only after it the clean-up
        if (stop()) throw Cancelled()
        val manifest = Manifest(device, deviceName, now, stored)
        val bytes = manifest.encode()
        // the spare first: whatever happens from here on, one complete list is always there
        target.put(Manifest.SPARE, bytes.size.toLong(), bytes.inputStream())
        target.put(Manifest.NAME, bytes.size.toLong(), bytes.inputStream())
        cache.save()
        val referenced = stored.mapTo(HashSet()) { it.blob }
        val orphans = remote.keys.filter { it.startsWith(Entry.BLOB) && it !in referenced }
        orphans.forEach { runCatching { target.delete(it) } }
        val stillThere = stored.mapTo(HashSet()) { it.hash }
        val pathsNow = stored.mapTo(HashSet()) { it.path }
        val removed = before.filter { Kind.isAudio(it.kind) && it.hash !in stillThere && it.path !in pathsNow }.distinctBy { it.hash }.size
        val audio = stored.count { Kind.isAudio(it.kind) }
        progress(Progress(false, toSend.size, toSend.size, total, total, ""))
        return Outcome.Done(Report(sentCount, sent, wanted.size - toSend.size, removed, skipped, audio, manifest.bytes))
    }

    data class Restored(val written: Int, val present: Int, val failed: Int)

    /** Where restored things go. */
    interface Sink {
        /** Already on the phone: no need to download it. */
        fun has(entry: Entry): Boolean
        fun save(entry: Entry, file: File)
    }

    /** Brings back [entries] of [manifest]; each download is checked against its hash before it is saved. */
    fun restore(
        target: BackupTarget, entries: List<Entry>, sink: Sink, workDir: File,
        progress: (Progress) -> Unit = {}, stop: () -> Boolean = { false },
    ): Restored {
        val wanted = entries.filter { !sink.has(it) }
        val total = wanted.sumOf { it.size }
        var done = 0L
        var written = 0
        var failed = 0
        workDir.mkdirs()
        val temp = File(workDir, "restore.part")
        var lastError: IOException? = null
        var failedInARow = 0
        try {
            wanted.forEachIndexed { i, e ->
                if (stop()) throw Cancelled()
                val name = e.path.substringAfterLast('/')
                progress(Progress(false, i, wanted.size, done, total, name))
                try {
                    val md = MessageDigest.getInstance("SHA-256")
                    temp.outputStream().use { file ->
                        val checked = java.security.DigestOutputStream(file, md)
                        var last = 0L
                        target.get(e.blob, checked) { n ->
                            if (stop()) throw Cancelled()
                            if (n - last >= 262_144) { last = n; progress(Progress(false, i, wanted.size, done + n, total, name)) }
                        }
                    }
                    if (hex(md.digest()) != e.hash) throw IOException("Damaged download")
                    sink.save(e, temp)
                    written++; failedInARow = 0
                } catch (x: Cancelled) { throw x } catch (x: Exception) {
                    failed++; failedInARow++
                    lastError = x as? IOException ?: IOException(x.message, x)
                    // the connection is gone: say so instead of failing every remaining file
                    if (failedInARow >= 4) throw lastError!!
                }
                done += e.size
            }
        } finally { temp.delete() }
        return Restored(written, entries.size - wanted.size, failed)
    }

    /** Hashes what goes by, and reports a read problem as the phone's, not the target's. */
    private class Checked(s: InputStream, private val md: MessageDigest) : FilterInputStream(s) {
        override fun read(): Int { val b = guard { super.read() }; if (b >= 0) md.update(b.toByte()); return b }
        override fun read(b: ByteArray, off: Int, len: Int): Int { val n = guard { super.read(b, off, len) }; if (n > 0) md.update(b, off, n); return n }
        private fun <T> guard(f: () -> T): T = try { f() } catch (e: Exception) { throw LocalReadException("Cannot read the file", e) }
    }
}
