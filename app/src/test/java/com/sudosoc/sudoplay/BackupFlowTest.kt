package com.sudosoc.sudoplay

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.sudosoc.sudoplay.backup.*
import com.sudosoc.sudoplay.data.AppSettings
import com.sudosoc.sudoplay.data.PlaylistCovers
import com.sudosoc.sudoplay.data.PlaylistStore
import com.sudosoc.sudoplay.data.AsyncFile
import com.sudosoc.sudoplay.data.Song
import com.sudosoc.sudoplay.ui.Detail
import com.sudosoc.sudoplay.ui.Pins
import com.sudosoc.sudoplay.ui.PlSort
import com.sudosoc.sudoplay.ui.sortPlaylist
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupFlowTest {
    @get:Rule val dir = TemporaryFolder()
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private val prefs get() = ctx.getSharedPreferences("sudoplay", Context.MODE_PRIVATE)

    // screen state written here, outside any screen, must be delivered before the screen tests that run after
    @org.junit.After fun settle() {
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2))
    }

    @Test fun settingsPlaylistsAndPicturesGoOutAndComeBack() {
        val store = dir.newFolder("store")
        BackupRunner.targetFor = { _, _ -> FileTarget(store) }
        val config = BackupConfig(ctx)
        config.songs.set(0); config.voice.set(false)
        prefs.edit().putString("theme", "mine").commit()
        val list = PlaylistStore(ctx).create("Road")
        AsyncFile.flush()
        PlaylistCovers.file(ctx, list.id).apply { parentFile!!.mkdirs(); writeText("picture") }

        val first = (BackupRunner.backup(ctx)!!.getOrThrow() as Outcome.Done).report
        assertEquals("settings, library and the picture", 3, first.uploaded)
        assertTrue(config.lastTime > 0)
        // nothing changed: nothing is sent
        assertEquals(0, (BackupRunner.backup(ctx)!!.getOrThrow() as Outcome.Done).report.uploaded)

        prefs.edit().putString("theme", "other").commit()
        PlaylistCovers.file(ctx, list.id).delete()
        File(ctx.filesDir, "playlists.json").writeText("[]")
        BackupRunner.restore(ctx, songs = true, settings = true)!!.getOrThrow()
        assertEquals("mine", prefs.getString("theme", null))
        assertEquals("picture", PlaylistCovers.file(ctx, list.id).readText())
        assertTrue(PlaylistStore(ctx).items.any { it.name == "Road" })
        // the choices about the backup itself are not part of what was restored
        assertEquals(0, config.songs.value.let { BackupConfig(ctx).songs.value })
        BackupRunner.clearRestored()
    }

    @Test fun aSwitchedOffPartKeepsItsEarlierCopy() {
        val store = dir.newFolder("store")
        BackupRunner.targetFor = { _, _ -> FileTarget(store) }
        val config = BackupConfig(ctx)
        config.where.set(""); config.songs.set(0); config.voice.set(false); config.libraryPart.set(true); config.pictures.set(true)
        prefs.edit().clear().putString("theme", "first").putString("plays", "1:5").commit()
        File(ctx.filesDir, "playlists.json").writeText("""[{"id":"p","name":"Old list","songs":[]}]""")
        BackupRunner.backup(ctx)!!.getOrThrow()
        // playlists switched off: later changes to them stay out, and the earlier copy stays in
        config.libraryPart.set(false)
        File(ctx.filesDir, "playlists.json").writeText("""[{"id":"q","name":"New list","songs":[]}]""")
        prefs.edit().putString("theme", "second").commit()
        BackupRunner.backup(ctx)!!.getOrThrow()
        val paths = BackupEngine.look(FileTarget(store))!!.entries.map { it.path }
        assertTrue(PhoneData.LIBRARY in paths); assertTrue(PhoneData.SETTINGS in paths)
        prefs.edit().putString("theme", "third").putString("plays", "9:9").commit()
        BackupRunner.restore(ctx, songs = false, settings = true)!!.getOrThrow()
        assertEquals("second", prefs.getString("theme", null))
        assertEquals("1:5", prefs.getString("plays", null))
        assertTrue(File(ctx.filesDir, "playlists.json").readText().contains("Old list"))
        config.libraryPart.set(true)
        BackupRunner.clearRestored()
    }

    @Test fun aFileWithOneHalfReplacesOnlyThatHalf() {
        prefs.edit().clear().putString("theme", "a").putString("recent", "1").putLong("lec_7", 100).commit()
        File(ctx.filesDir, "playlists.json").writeText("""[{"id":"p","name":"Mine","songs":[]}]""")
        val onlySettings = com.sudosoc.sudoplay.data.Backup.export(ctx, prefs, library = false)
        prefs.edit().putString("theme", "b").putString("recent", "2").putString("extra_setting", "x").commit()
        File(ctx.filesDir, "playlists.json").writeText("""[{"id":"q","name":"Later","songs":[]}]""")
        assertTrue(com.sudosoc.sudoplay.data.Backup.import(ctx, prefs, onlySettings))
        assertEquals("a", prefs.getString("theme", null)); assertEquals(null, prefs.getString("extra_setting", null))
        assertEquals("2", prefs.getString("recent", null)); assertEquals(100L, prefs.getLong("lec_7", 0))
        assertTrue(File(ctx.filesDir, "playlists.json").readText().contains("Later"))
    }

    @Test fun aQuestionIsRememberedForTheSettingsPage() {
        val config = BackupConfig(ctx)
        val q = Question(otherDevice = "Old phone", missing = 3, before = 9)
        config.question = q
        assertEquals(q, BackupConfig(ctx).question)
        config.question = null
        assertEquals(null, BackupConfig(ctx).question)
    }

    @Test fun pinsAndPlaylistOrder() {
        val s = AppSettings(prefs)
        assertTrue(Pins.toggle(s, Detail.Artist("A|B \"x\"")))
        assertTrue(Pins.toggle(s, Detail.Album(7, "Seven")))
        assertEquals(listOf(Detail.Album(7, "Seven"), Detail.Artist("A|B \"x\"")), Pins.parse(s.pins.value))
        assertEquals(false, Pins.toggle(s, Detail.Album(7, "Seven")))
        assertEquals(1, Pins.parse(s.pins.value).size)
        assertTrue(Pins.parse("nonsense").isEmpty())
        fun song(i: Long, t: String, a: String, d: Long) = Song(i, t, a, "", 1, d, android.net.Uri.EMPTY, 0, 0)
        val list = listOf(song(1, "b", "z", 5), song(2, "a", "y", 9), song(3, "c", "x", 1))
        fun ids(o: PlSort) = sortPlaylist(list, o).map { it.id }
        assertEquals(listOf(1L, 2L, 3L), ids(PlSort.Mine))
        assertEquals(listOf(2L, 1L, 3L), ids(PlSort.Title))
        assertEquals(listOf(3L, 2L, 1L), ids(PlSort.Artist))
        assertEquals(listOf(3L, 2L, 1L), ids(PlSort.Newest))
        assertEquals(listOf(2L, 1L, 3L), ids(PlSort.Longest))
    }
}
