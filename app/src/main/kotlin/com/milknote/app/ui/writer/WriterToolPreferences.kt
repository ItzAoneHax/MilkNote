package com.milknote.app.ui.writer

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.milknote.ink.model.LassoContent
import com.milknote.ink.model.LassoMode
import com.milknote.ink.model.PressureGamma

private val autoRevertKey = booleanPreferencesKey("eraser_auto_revert")
private val eraseTargetsKey = stringSetPreferencesKey("eraser_targets")
private val lassoModeKey = stringPreferencesKey("lasso_mode")
private val lassoFiltersKey = stringSetPreferencesKey("lasso_filters")

private class PenKeys(id: String) {
    val color = longPreferencesKey("writer_${id}_color")
    val width = floatPreferencesKey("writer_${id}_width")
    val palette = stringPreferencesKey("writer_${id}_palette")
    val widths = stringPreferencesKey("writer_${id}_width_presets")
    val gamma = stringPreferencesKey("writer_${id}_gamma")
}

private val penKeys = configurablePens.associateWith { PenKeys(it.id) }
private val defaults = WriterToolSettings()

internal fun Preferences.readWriterTools(): WriterToolSettings {
    val targets = this[eraseTargetsKey]
    val filters = this[lassoFiltersKey]
    return defaults.copy(
        eraserAutoRevert = this[autoRevertKey] ?: defaults.eraserAutoRevert,
        eraserTargets = defaults.eraserTargets.filter { it.id in targets.orEmpty() }.toSet()
            .ifEmpty { defaults.eraserTargets },
        lassoMode = LassoMode.entries.firstOrNull { it.name == this[lassoModeKey] } ?: defaults.lassoMode,
        lassoFilters = LassoContent.entries.filter { it.name in filters.orEmpty() }.toSet()
            .ifEmpty { defaults.lassoFilters },
        configs = defaults.configs.mapValues { (tool, config) ->
            val keys = penKeys[tool] ?: return@mapValues config
            config.copy(
                color = this[keys.color] ?: config.color,
                baseWidthMm = this[keys.width]?.takeIf { it in penWidthRange } ?: config.baseWidthMm,
            )
        },
        palettes = defaults.palettes.mapValues { (tool, palette) ->
            this[penKeys.getValue(tool).palette]?.split(',')?.mapNotNull { it.toLongOrNull() }
                ?.takeIf { it.size == palette.size } ?: palette
        },
        widthPresets = penKeys.mapNotNull { (tool, keys) ->
            this[keys.widths]?.split(',')?.mapNotNull { it.toFloatOrNull()?.takeIf { mm -> mm in penWidthRange } }
                ?.takeIf { it.size == 3 }?.let { tool to it }
        }.toMap(),
        gammaOverrides = penKeys.mapNotNull { (tool, keys) ->
            PressureGamma.entries.firstOrNull { it.name == this[keys.gamma] }?.let { tool to it }
        }.toMap(),
    )
}

internal fun MutablePreferences.updateWriterTools(transform: (WriterToolSettings) -> WriterToolSettings) {
    val previous = readWriterTools()
    val settings = transform(previous)
    if (settings.eraserAutoRevert != previous.eraserAutoRevert) this[autoRevertKey] = settings.eraserAutoRevert
    if (settings.eraserTargets != previous.eraserTargets) this[eraseTargetsKey] = settings.eraserTargets.map { it.id }.toSet()
    if (settings.lassoMode != previous.lassoMode) this[lassoModeKey] = settings.lassoMode.name
    if (settings.lassoFilters != previous.lassoFilters) this[lassoFiltersKey] = settings.lassoFilters.map { it.name }.toSet()
    penKeys.forEach { (tool, keys) ->
        val oldConfig = previous.configs.getValue(tool)
        val config = settings.configs.getValue(tool)
        if (config.color != oldConfig.color) this[keys.color] = config.color
        if (config.baseWidthMm != oldConfig.baseWidthMm) this[keys.width] = config.baseWidthMm
        val palette = settings.palettes.getValue(tool)
        if (palette != previous.palettes[tool]) this[keys.palette] = palette.joinToString(",")
        val widths = settings.widthPresets[tool]
        if (widths != previous.widthPresets[tool]) setOrRemove(keys.widths, widths?.joinToString(","))
        val gamma = settings.gammaOverrides[tool]
        if (gamma != previous.gammaOverrides[tool]) setOrRemove(keys.gamma, gamma?.name)
    }
}

private fun MutablePreferences.setOrRemove(key: Preferences.Key<String>, value: String?) {
    if (value == null) remove(key) else this[key] = value
}
