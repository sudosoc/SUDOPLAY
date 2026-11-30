package com.sudosoc.sudoplay

import com.sudosoc.sudoplay.data.FxSection
import com.sudosoc.sudoplay.data.FxSections
import com.sudosoc.sudoplay.data.FxState
import com.sudosoc.sudoplay.data.ParamPresets
import org.junit.Assert.*
import org.junit.Test

class FxSectionsTest {
    @Test fun everySectionHasReadyPresetsWithUniqueNames() {
        FxSection.entries.forEach { s ->
            val names = FxSections.builtIn(s).map { it.name }
            // the two equalizers take their curves from ParamPresets / EqPresets instead
            if (s != FxSection.Device && s != FxSection.Param) assertTrue("$s", names.size >= 3)
            assertEquals("$s", names.size, names.toSet().size)
        }
    }

    @Test fun applyingAPresetTouchesOnlyItsOwnSection() {
        val base = FxState()
        FxSection.entries.forEach { s ->
            FxSections.builtIn(s).forEach { p ->
                val after = s.take(p.patch(base), base)
                assertTrue(s.isOn(after))
                FxSection.entries.filter { it != s }.forEach { other ->
                    assertEquals("$s/${p.name} changed $other", other.values(base, base), other.values(after, base))
                    assertEquals("$s/${p.name} switched $other", other.isOn(base), other.isOn(after))
                }
            }
        }
    }

    @Test fun parametricPresetsOnlyTouchTheParametricEq() {
        val base = FxState(bass = 40, room = 61)
        assertTrue(ParamPresets.all.size >= 15)
        ParamPresets.all.forEach { p ->
            val after = FxSection.Param.take(p.apply(base), base)
            assertEquals(p.name, base.bass, after.bass)
            assertEquals(p.name, base.room, after.room)
        }
    }

    @Test fun switchingASectionLeavesTheOthersAlone() {
        val base = FxState()
        FxSection.entries.forEach { s ->
            val off = s.switch(base, false)
            assertFalse(s.isOn(off))
            FxSection.entries.filter { it != s }.forEach { assertEquals("$s -> $it", it.isOn(base), it.isOn(off)) }
            assertTrue(s.isOn(s.switch(off, true)))
        }
    }

    @Test fun savedPresetsAndSwitchesSurviveStorage() {
        val state = FxSection.Bass.switch(FxState(room = 61, bass = 40), false)
        val back = FxSections.decode(FxSections.encode(listOf("Mine" to state)))
        assertEquals("Mine", back.single().first)
        assertEquals(state, back.single().second)
    }

    @Test fun damagedPresetStorageGivesAnEmptyList() { assertTrue(FxSections.decode("{oops").isEmpty()) }
}
