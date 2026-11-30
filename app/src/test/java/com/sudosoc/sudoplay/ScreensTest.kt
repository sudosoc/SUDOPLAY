package com.sudosoc.sudoplay

import android.net.Uri
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.sudosoc.sudoplay.data.Song
import com.sudosoc.sudoplay.ui.AudioEditor
import com.sudosoc.sudoplay.ui.JoinScreen
import com.sudosoc.sudoplay.ui.LibraryTab
import com.sudosoc.sudoplay.ui.QuickPlayCard
import com.sudosoc.sudoplay.ui.ToolsScreen
import com.sudosoc.sudoplay.ui.SudoPlayTheme
import com.sudosoc.sudoplay.ui.Themes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The new screens can be drawn and their buttons answer. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h900dp")
class ScreensTest {
    @get:Rule val screen = createComposeRule()

    private fun vm(): PlayerViewModel {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        // there is no media service on a computer: the screens must work without it
        org.robolectric.Shadows.shadowOf(app).declareComponentUnbindable(android.content.ComponentName(app, com.sudosoc.sudoplay.playback.PlaybackService::class.java))
        return PlayerViewModel(app)
    }

    @Test fun libraryChipsSwitchSections() {
        val vm = vm()
        // stepped by hand: a loading placeholder pulses forever, so the screen is never "idle"
        screen.mainClock.autoAdvance = false
        screen.setContent { SudoPlayTheme(Themes.all[0].id) { LibraryTab(vm) {} } }
        listOf("Albums", "Artists", "Folders", "Playlists").forEach { screen.onNodeWithText(it).performClick(); screen.mainClock.advanceTimeBy(300) }
        screen.onNodeWithText("New playlist").assertExists()
    }

    @Test fun editorTabsOpen() {
        val vm = vm()
        val edit = AudioEdit(Song(1, "Tune", "a", "al", 1, 60_000, Uri.parse("content://media/external/audio/media/1"), 0, 0), false)
        screen.mainClock.autoAdvance = false
        screen.setContent { SudoPlayTheme(Themes.all[0].id) { AudioEditor(vm, edit) } }
        listOf("Styles", "Speed", "Volume", "EQ", "Effects", "Cut").forEach { screen.onNodeWithText(it).performClick(); screen.mainClock.advanceTimeBy(300) }
        // (dialogs with a text field never settle on this computer-only runner, so saving is not clicked here)
        screen.onNodeWithText("Reverb").assertDoesNotExist()
        screen.onNodeWithText("Effects").performClick(); screen.mainClock.advanceTimeBy(300)
        screen.onNodeWithText("Reverb").assertExists()
        screen.onNodeWithText("Remove vocals (karaoke)").assertExists()
        screen.onNodeWithText("Styles").performClick(); screen.mainClock.advanceTimeBy(300)
        screen.onNodeWithText("Nightcore").performClick(); screen.mainClock.advanceTimeBy(900)
        assertEquals(1.25f, edit.spec.speed)
        screen.onNodeWithContentDescription("Undo").performClick(); screen.mainClock.advanceTimeBy(900)
        assertEquals(1f, edit.spec.speed)
    }

    @Test fun smallPlayerShowsTheFileAndItsActions() {
        vm()
        val model = QuickPlayModel(ApplicationProvider.getApplicationContext())
        var opened = 0
        var closed = 0
        screen.mainClock.autoAdvance = false
        screen.setContent { SudoPlayTheme(Themes.all[0].id) { QuickPlayCard(model, { closed++ }, { opened++ }, {}, {}, {}, {}) } }
        listOf("Save", "Edit", "Ringtone", "Share", "Open app").forEach { screen.onNodeWithText(it).assertExists() }
        screen.onNodeWithText("Open app").performClick()
        screen.onNodeWithContentDescription("Close").performClick()
        // nothing is loaded yet, so the file actions are off
        assertEquals(0, opened); assertEquals(1, closed)
    }

    @Test fun audioToolsAndJoinScreensOpen() {
        val vm = vm()
        screen.mainClock.autoAdvance = false
        screen.setContent { SudoPlayTheme(Themes.all[0].id) { ToolsScreen(vm) } }
        listOf("Edit a file", "Sound from a video", "Make a ringtone", "Duplicate finder").forEach { screen.onNodeWithText(it).assertExists() }
        screen.onNodeWithText("Join songs").performClick(); screen.mainClock.advanceTimeBy(300)
        assertNotNull(vm.joiner)
    }

    @Test fun joinScreenShowsTheSongsInOrder() {
        val vm = vm()
        val job = JoinJob()
        job.songs = (1L..3L).map { Song(it, "Part $it", "a", "al", 1, 60_000, Uri.parse("content://media/external/audio/media/$it"), 0, 0) }
        screen.mainClock.autoAdvance = false
        screen.setContent { SudoPlayTheme(Themes.all[0].id) { JoinScreen(vm, job) } }
        (1..3).forEach { screen.onNodeWithText("Part $it").assertExists() }
        screen.onNodeWithText("3 songs • 3:00").assertExists()
        screen.onNodeWithText("5 s").performClick(); screen.mainClock.advanceTimeBy(300)
        assertEquals(5_000, job.crossfadeMs)
    }
}
