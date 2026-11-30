package com.sudosoc.sudoplay.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

private fun copy(input: InputStream, out: OutputStream, onBytes: (Long) -> Unit): Long {
    val b = ByteArray(1 shl 16)
    var done = 0L
    while (true) {
        val n = input.read(b)
        if (n < 0) return done
        out.write(b, 0, n); done += n; onBytes(done)
    }
}

/** A plain directory (used by the tests, and by anything that has real file access). */
class FileTarget(private val dir: File) : BackupTarget {
    override fun list(): Map<String, Long> {
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("The backup folder is not available")
        return dir.listFiles().orEmpty().filter { it.isFile && !it.name.endsWith(".part") }.associate { it.name to it.length() }
    }

    override fun put(name: String, size: Long, input: InputStream, onBytes: (Long) -> Unit) {
        dir.mkdirs()
        val part = File(dir, "$name.part")
        try {
            if (part.outputStream().use { copy(input, it, onBytes) } != size) throw LocalReadException("The file changed")
            if (!part.renameTo(File(dir, name))) { File(dir, name).delete(); if (!part.renameTo(File(dir, name))) throw IOException("Cannot write in the backup folder") }
        } finally { part.delete() }
    }

    override fun get(name: String, out: OutputStream, onBytes: (Long) -> Unit) { File(dir, name).inputStream().use { copy(it, out, onBytes) } }
    override fun delete(name: String) { File(dir, name).delete() }
}

/** A folder the user picked in Android's own file chooser (phone, memory card, USB drive). Files go in "SUDOPLAY Backup" inside it. */
class TreeTarget(private val ctx: Context, private val tree: Uri) : BackupTarget {
    private val resolver = ctx.contentResolver
    private var folder: String? = null
    private var ids: HashMap<String, Pair<String, Long>>? = null

    private fun children(parent: String): List<Triple<String, String, Long>> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent)
        val c = resolver.query(uri, arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_SIZE), null, null, null)
            ?: throw IOException("The backup folder is not available")
        return c.use { buildList { while (it.moveToNext()) add(Triple(it.getString(0), it.getString(1), it.getLong(2))) } }
    }

    private fun create(parent: String, mime: String, name: String): Uri =
        DocumentsContract.createDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, parent), mime, name)
            ?: throw IOException("Cannot write in the backup folder")

    private fun folderId(): String = folder ?: try {
        val root = DocumentsContract.getTreeDocumentId(tree)
        (children(root).firstOrNull { it.second == FOLDER }?.first
            ?: DocumentsContract.getDocumentId(create(root, Document.MIME_TYPE_DIR, FOLDER))).also { folder = it }
    } catch (e: IOException) { throw e } catch (e: Exception) { throw IOException("The backup folder is not available", e) }

    private fun uri(id: String) = DocumentsContract.buildDocumentUriUsingTree(tree, id)

    override fun list(): Map<String, Long> {
        val found = HashMap<String, Pair<String, Long>>()
        for ((id, name, size) in children(folderId())) if (!name.endsWith(".part")) found[name] = id to size
        ids = found
        return found.mapValues { it.value.second }
    }

    private fun entry(name: String): Pair<String, Long>? { if (ids == null) list(); return ids!![name] }

    override fun put(name: String, size: Long, input: InputStream, onBytes: (Long) -> Unit) {
        val old = entry(name)
        // written under another name first, so a half-written file never looks complete
        val part = create(folderId(), "application/octet-stream", "$name.part")
        try {
            val written = resolver.openOutputStream(part, "w")?.use { copy(input, it, onBytes) } ?: throw IOException("Cannot write in the backup folder")
            if (written != size) throw LocalReadException("The file changed")
            old?.let { runCatching { DocumentsContract.deleteDocument(resolver, uri(it.first)) } }
            val done = DocumentsContract.renameDocument(resolver, part, name) ?: part
            ids?.put(name, DocumentsContract.getDocumentId(done) to size)
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(resolver, part) }
            throw e as? IOException ?: IOException("Cannot write in the backup folder", e)
        }
    }

    override fun get(name: String, out: OutputStream, onBytes: (Long) -> Unit) {
        val id = entry(name)?.first ?: throw IOException("$name is not in the backup")
        resolver.openInputStream(uri(id))?.use { copy(it, out, onBytes) } ?: throw IOException("Cannot read the backup folder")
    }

    override fun delete(name: String) {
        val id = entry(name)?.first ?: return
        DocumentsContract.deleteDocument(resolver, uri(id))
        ids?.remove(name)
    }

    private companion object { const val FOLDER = "SUDOPLAY Backup" }
}
