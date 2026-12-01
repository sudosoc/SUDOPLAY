package com.sudosoc.sudoplay

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.sudosoc.sudoplay.ui.EqStudio
import com.sudosoc.sudoplay.ui.Onboarding
import com.sudosoc.sudoplay.ui.SudoPlayTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-hdpi")
class LayoutsTest {
    @get:Rule val screen = createAndroidComposeRule<ComponentActivity>()

    private fun model(): PlayerViewModel {
        val app = screen.activity.application
        org.robolectric.Shadows.shadowOf(app).declareComponentUnbindable(android.content.ComponentName(app, com.sudosoc.sudoplay.playback.PlaybackService::class.java))
        return PlayerViewModel(app)
    }

    @Test fun draggingAFaderUpBoostsOnlyThatBand() {
        val vm = model()
        screen.mainClock.autoAdvance = false
        screen.setContent { SudoPlayTheme("midnight") { EqStudio(vm) {} } }
        screen.mainClock.advanceTimeBy(300)
        screen.onNodeWithContentDescription("125 Hz").performTouchInput {
            down(center); repeat(8) { moveBy(Offset(0f, -height / 20f)) }; up()
        }
        screen.mainClock.advanceTimeBy(300)
        assertTrue(vm.fx.enabled && vm.fx.pOn)
        assertTrue(vm.fx.pg[2] > 20)
        assertEquals(0, vm.fx.pg[3])
    }

    @Test fun firstLaunchLetsYouPickALook() {
        val vm = model()
        var done = false
        screen.mainClock.autoAdvance = false
        screen.setContent { SudoPlayTheme(vm.settings.theme.value) { Onboarding(vm) { done = true } } }
        fun tap(text: String) { screen.onNodeWithText(text).performClick(); screen.mainClock.advanceTimeBy(300) }
        tap("Next"); tap("Obsidian Gold")
        assertEquals("gold", vm.settings.theme.value)
        tap("Next"); tap("Next"); tap("Get started")
        assertTrue(done)
    }
}
