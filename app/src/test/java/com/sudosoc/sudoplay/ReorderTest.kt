package com.sudosoc.sudoplay

import com.sudosoc.sudoplay.ui.reorderTarget
import org.junit.Assert.assertEquals
import org.junit.Test

class ReorderTest {
    @Test fun `pulling right moves towards the end in English`() = assertEquals(2, reorderTarget(1, 5, 100f, 100f, false).first)

    @Test fun `pulling right moves towards the start in Arabic`() = assertEquals(0, reorderTarget(1, 5, 100f, 100f, true).first)

    @Test fun `the button stays under the finger after changing place`() {
        // 130 px to the right with places 100 px apart: one place on, 30 px past it, in both directions
        assertEquals(2 to 30f, reorderTarget(1, 5, 130f, 100f, false))
        assertEquals(0 to 30f, reorderTarget(1, 5, 130f, 100f, true))
    }

    @Test fun `it cannot leave the row`() {
        assertEquals(4, reorderTarget(3, 5, 900f, 100f, false).first)
        assertEquals(4, reorderTarget(3, 5, -900f, 100f, true).first)
    }
}
