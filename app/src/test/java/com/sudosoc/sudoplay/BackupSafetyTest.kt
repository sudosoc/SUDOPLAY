package com.sudosoc.sudoplay

import com.sudosoc.sudoplay.backup.*
import com.sudosoc.sudoplay.data.Backup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class BackupSafetyTest {
    @get:Rule val dir = TemporaryFolder()

    private fun song(path: String, text: String, modified: Long = text.hashCode().toLong().coerceAtLeast(1)) =
        text.toByteArray().let { b -> LocalItem(path, b.size.toLong(), modified, Kind.SONG) { b.inputStream() } }

    private fun run(store: File, items: List<LocalItem>) =
        BackupEngine.backup(FileTarget(store), items, "me", "Me", HashCache(null))

    @Test fun editingManySongsIsNotMistakenForDeletingThem() {
        val store = dir.newFolder()
        run(store, (1..30).map { song("Music/$it.mp3", "old $it") })
        val done = run(store, (1..30).map { song("Music/$it.mp3", "new tags $it") })
        assertTrue("no question: $done", done is Outcome.Done)
        assertEquals(30, (done as Outcome.Done).report.uploaded)
        assertEquals(0, done.report.removed)
        assertEquals("the old content is gone", 30, store.listFiles()!!.count { it.name.startsWith("d-") })
    }

    @Test fun oneOfTheTwoListsIsEnough() {
        val store = dir.newFolder()
        val items = listOf(song("Music/a.mp3", "a"))
        run(store, items)
        File(store, Manifest.NAME).delete()
        assertEquals(1, BackupEngine.look(FileTarget(store))!!.entries.size)
        assertTrue(run(store, items) is Outcome.Done)
        File(store, Manifest.NAME).writeText("half a fi")
        assertEquals(1, BackupEngine.look(FileTarget(store))!!.entries.size)
        assertTrue(run(store, items) is Outcome.Done)
        File(store, Manifest.NAME).writeText("x"); File(store, Manifest.SPARE).writeText("y")
        assertTrue((run(store, items) as Outcome.Ask).question.damaged)
    }

    @Test fun lectureSettingsAreSettingsAndPlacesAreHistory() {
        assertFalse(Backup.isLibrary("lec_on")); assertFalse(Backup.isLibrary("lec_min"))
        assertTrue(Backup.isLibrary("lec_42")); assertTrue(Backup.isLibrary("lecs_42"))
    }
}
