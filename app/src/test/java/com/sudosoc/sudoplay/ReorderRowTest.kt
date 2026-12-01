package com.sudosoc.sudoplay

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.sudosoc.sudoplay.ui.ButtonOrder
import com.sudosoc.sudoplay.ui.ReorderRow
import com.sudosoc.sudoplay.ui.SudoPlayTheme
import com.sudosoc.sudoplay.ui.Themes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A button dragged with a finger lands on the side it was dragged to, in both writing directions. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h900dp")
class ReorderRowTest {
    @get:Rule val screen = createComposeRule()

    private fun dragFirst(direction: LayoutDirection, towards: Float): List<String> {
        var order by mutableStateOf(ButtonOrder.transport)
        screen.setContent {
            SudoPlayTheme(Themes.all[0].id) {
                CompositionLocalProvider(LocalLayoutDirection provides direction) { ReorderRow(order, { true }) { order = it } }
            }
        }
        val name = ButtonOrder.names.getValue(ButtonOrder.transport.first())
        // two and a half places, in small steps like a finger
        screen.onNodeWithText(name).performTouchInput {
            down(center)
            repeat(25) { moveBy(androidx.compose.ui.geometry.Offset(towards * 72.dp.toPx() / 10f, 1f)) }
            up()
        }
        screen.waitForIdle()
        return order
    }

    private fun check(order: List<String>) {
        val moved = ButtonOrder.transport.first()
        assertTrue("moved to place ${order.indexOf(moved)} in $order", order.indexOf(moved) >= 2)
        assertEquals(ButtonOrder.transport.toSet(), order.toSet())
    }

    @Test fun draggingRightInEnglishGoesRight() = check(dragFirst(LayoutDirection.Ltr, 1f))

    // in Arabic the first button is the rightmost one, so towards the end is to the left
    @Test fun draggingLeftInArabicGoesLeft() = check(dragFirst(LayoutDirection.Rtl, -1f))
}
