package com.sudosoc.sudoplay

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.sudosoc.sudoplay.data.Backup
import com.sudosoc.sudoplay.data.OnlineLibrary
import com.sudosoc.sudoplay.data.PlaylistStore
import com.sudosoc.sudoplay.online.DownloadCenter
import com.sudosoc.sudoplay.online.TitleKey
import com.sudosoc.sudoplay.ui.EmptyState
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Runs on the computer against Android's own classes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppStartTest {
    @get:Rule val screen = createComposeRule()
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    @Test fun aButtonOnScreenWorks() {
        var taps = 0
        screen.setContent { com.sudosoc.sudoplay.ui.SudoPlayTheme(com.sudosoc.sudoplay.ui.Themes.all[0].id) { EmptyState("Nothing here", "Try again") { taps++ } } }
        screen.onNodeWithText("Try again").performClick()
        screen.runOnIdle { assertEquals(1, taps) }
    }

    @Test fun backupRoundTripKeepsPlaylists() {
        val prefs = ctx.getSharedPreferences("sudoplay", Context.MODE_PRIVATE)
        prefs.edit().putString("fx", "x").commit()
        val store = PlaylistStore(ctx)
        val id = store.create("Mine").id
        store.addSongs(id, listOf(7L, 8L))
        val json = Backup.export(ctx, prefs)
        prefs.edit().clear().commit()
        assertTrue(Backup.import(ctx, prefs, json))
        assertEquals("x", prefs.getString("fx", null))
        assertEquals(listOf(7L, 8L), PlaylistStore(ctx).get(id)!!.songIds)
        assertNotNull(OnlineLibrary(ctx))
    }

    @Test fun damagedBackupChangesNothing() {
        val prefs = ctx.getSharedPreferences("sudoplay", Context.MODE_PRIVATE)
        prefs.edit().putString("keep", "me").commit()
        assertFalse(Backup.import(ctx, prefs, """{"app":"SUDOPLAY","prefs":{},"playlists":"[{broken"}"""))
        assertEquals("me", prefs.getString("keep", null))
    }

    @Test fun failedDownloadsAreStillThereAfterARestart() {
        val jobs = DownloadCenter.decodeQueue("""[{"t":"A","a":"B","u":"https://x","k":"YouTube","f":true,"e":"no"},{"t":"C","a":"D","u":"https://y","k":"Audius"}]""")
        assertEquals(listOf("Failed", "Queued"), jobs.map { it.state })
        val again = DownloadCenter.decodeQueue(DownloadCenter.encodeQueue(jobs))
        assertEquals(listOf("A", "C"), again.map { it.title })
        assertEquals("no", again[0].error)
    }

    @Test fun titleKeyRuns() { assertEquals(TitleKey.of("Song (Official Video)"), TitleKey.of("song")) }
}
