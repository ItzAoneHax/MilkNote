package com.milknote.app.ui.writer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EraserPresetsTest {
    @Test
    fun libraryCanGrowWhileToolbarIsLimitedAndSelectionSurvivesReload() {
        val defaults = EraserPresets.decode("")
        val updated = defaults.save(null, 7.4f).save(null, 11.2f)
        val custom = updated.all.last()
        assertEquals(5, updated.all.size)
        assertEquals(3, updated.equipped.size)
        assertEquals(updated, updated.equip(custom.id, true))
        assertEquals(updated, updated.select(custom.id))

        val selected = updated.equip(defaults.selectedId, false)
            .equip(custom.id, true).select(custom.id).save(custom.id, 10.6f)
        assertEquals(10.6f, selected.selected.diameterMm)
        assertEquals(selected, EraserPresets.decode(selected.encode()))
        assertEquals("small", selected.delete(custom.id).selectedId)
    }

    @Test
    fun atLeastOneEquippedPresetRemainsAndInvalidSizesAreIgnored() {
        val presets = EraserPresets.defaults.equip("medium", false).equip("large", false)
        assertFalse(presets.canChangeEquipment(presets.selected))
        assertEquals(presets, presets.delete("small"))
        assertEquals(presets, presets.equip("small", false))
        assertEquals(presets, presets.save(null, Float.NaN))
        assertEquals(presets, presets.save("small", 20f))
        assertTrue(presets.selected.equipped)
    }
}
