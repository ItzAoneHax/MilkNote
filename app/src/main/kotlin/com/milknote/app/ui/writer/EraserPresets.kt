package com.milknote.app.ui.writer

import java.util.UUID
import kotlin.math.roundToInt

data class EraserPreset(val id: String, val diameterMm: Float, val equipped: Boolean)

data class EraserPresets private constructor(val all: List<EraserPreset>, val selectedId: String) {
    val equipped: List<EraserPreset> get() = all.filter { it.equipped }
    val selected: EraserPreset get() = all.first { it.id == selectedId }

    fun select(id: String): EraserPresets =
        if (all.any { it.id == id && it.equipped }) copy(selectedId = id) else this

    fun save(id: String?, diameterMm: Float): EraserPresets {
        if (diameterMm !in sizeRange) return this
        val diameter = (diameterMm * 10).roundToInt() / 10f
        if (id == null) return copy(all = all + EraserPreset(UUID.randomUUID().toString(), diameter, false))
        return copy(all = all.map { if (it.id == id) it.copy(diameterMm = diameter) else it })
    }

    fun equip(id: String, equipped: Boolean): EraserPresets {
        val preset = all.firstOrNull { it.id == id } ?: return this
        if (preset.equipped == equipped || !canChangeEquipment(preset)) return this
        return withPresets(all.map { if (it.id == id) it.copy(equipped = equipped) else it })
    }

    fun canChangeEquipment(preset: EraserPreset): Boolean =
        if (preset.equipped) equipped.size > 1 else equipped.size < toolbarLimit

    fun delete(id: String): EraserPresets {
        val preset = all.firstOrNull { it.id == id } ?: return this
        if (preset.equipped && !canChangeEquipment(preset)) return this
        return withPresets(all.filterNot { it.id == id })
    }

    private fun withPresets(presets: List<EraserPreset>): EraserPresets = copy(
        all = presets,
        selectedId = presets.firstOrNull { it.id == selectedId && it.equipped }?.id
            ?: presets.first { it.equipped }.id,
    )

    fun encode(): String = (listOf(selectedId) + all.map {
        "${it.id},${it.diameterMm},${if (it.equipped) 1 else 0}"
    }).joinToString(";")

    companion object {
        const val toolbarLimit = 3
        val sizeRange = 2f..12f
        val defaults = EraserPresets(
            listOf(EraserPreset("small", 2f, true), EraserPreset("medium", 5f, true), EraserPreset("large", 9f, true)),
            selectedId = "medium",
        )

        fun decode(encoded: String): EraserPresets {
            val entries = encoded.split(';')
            var equippedCount = 0
            val presets = entries.drop(1).mapNotNull { entry ->
                val fields = entry.split(',')
                if (fields.size != 3 || fields[0].isBlank()) return@mapNotNull null
                val diameter = fields[1].toFloatOrNull()?.takeIf { it in sizeRange } ?: return@mapNotNull null
                EraserPreset(fields[0], diameter, fields[2] == "1")
            }.distinctBy { it.id }.map { preset ->
                if (!preset.equipped) preset else preset.copy(equipped = ++equippedCount <= toolbarLimit)
            }
            val first = presets.firstOrNull { it.equipped } ?: return defaults
            return EraserPresets(presets, first.id).select(entries.first())
        }
    }
}

internal fun eraserDiameterText(mm: Float): String = mm.toString().removeSuffix(".0")
