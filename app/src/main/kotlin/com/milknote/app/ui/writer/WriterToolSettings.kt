package com.milknote.app.ui.writer

import com.milknote.app.ui.theme.BallBlueArgb
import com.milknote.app.ui.theme.HighlightBlueArgb
import com.milknote.app.ui.theme.HighlightGreenArgb
import com.milknote.app.ui.theme.HighlightPinkArgb
import com.milknote.app.ui.theme.HighlightYellowArgb
import com.milknote.app.ui.theme.InkBlackArgb
import com.milknote.app.ui.theme.InkBlueArgb
import com.milknote.app.ui.theme.InkGreenArgb
import com.milknote.app.ui.theme.InkPurpleArgb
import com.milknote.app.ui.theme.InkRedArgb
import com.milknote.ink.model.LassoContent
import com.milknote.ink.model.LassoMode
import com.milknote.ink.model.InkTool
import com.milknote.ink.model.PressureGamma
import com.milknote.ink.model.ToolConfig
import com.milknote.ink.model.isShape

/** 笔盒收藏:一支笔的 工具 + 墨色 + 粗细(DESIGN-V2 pop-pen);以 "tool|color|width|name;…" 编码存入设置 */
data class PenPreset(
    val id: String,
    val name: String,
    val tool: InkTool,
    val color: Long,
    val widthMm: Float,
)

object PenPresets {
    fun encode(list: List<PenPreset>): String = list.joinToString(";") { p ->
        "${p.tool.id}|${p.color}|${p.widthMm}|${p.name.replace('|', ' ').replace(';', ' ')}"
    }

    fun decode(raw: String): List<PenPreset> = raw.split(';').mapNotNull { seg ->
        val parts = seg.split('|')
        if (parts.size < 4) return@mapNotNull null
        val tool = InkTool.of(parts[0])
        val color = parts[1].toLongOrNull() ?: return@mapNotNull null
        val width = parts[2].toFloatOrNull() ?: return@mapNotNull null
        PenPreset(parts[0] + parts[1] + parts[2], parts[3], tool, color, width.coerceIn(0.2f, 3f))
    }
}

internal val writingTools = listOf(InkTool.PEN, InkTool.BALL, InkTool.HIGHLIGHTER, InkTool.DOODLE)
internal val configurablePens = writingTools + InkTool.LASER
internal val penWidthRange = 0.2f..3f

/** 每种笔独立的样式与色板，以及橡皮和套索的偏好。 */
data class WriterToolSettings(
    val currentTool: InkTool = InkTool.PEN,
    val configs: Map<InkTool, ToolConfig> = defaultToolConfigs,
    val palettes: Map<InkTool, List<Long>> = defaultToolPalettes,
    val eraserTemporary: Boolean = false,
    val eraserPresets: EraserPresets = EraserPresets.defaults,
    val eraserTargets: Set<InkTool> = defaultEraseTargets,
    val eraserAutoRevert: Boolean = false,
    /** 单笔压感档覆盖(千本「笔尖/压感灵敏度」);缺省用全局设置档 */
    val gammaOverrides: Map<InkTool, PressureGamma> = emptyMap(),
    val widthPresets: Map<InkTool, List<Float>> = emptyMap(),
    val lassoMode: LassoMode = LassoMode.FREEHAND,
    val lassoFilters: Set<LassoContent> = LassoContent.entries.toSet(),
) {
    val eraserWidthMm: Float get() = eraserPresets.selected.diameterMm

    val current: ToolConfig get() = configs.getValue(currentTool).let { config ->
        gammaOverrides[currentTool]?.let { config.copy(pressureGamma = it) } ?: config
    }
    val effective: ToolConfig get() = if (eraserTemporary) {
        configs.getValue(InkTool.ERASER).copy(baseWidthMm = eraserWidthMm, pressureGamma = current.pressureGamma)
    } else current

    fun selectTool(tool: InkTool): WriterToolSettings {
        if (tool == InkTool.ERASER) return copy(eraserTemporary = true)
        val config = (configs[tool] ?: current).copy(tool = tool)
        return copy(currentTool = tool, configs = configs + (tool to config), eraserTemporary = false)
    }

    fun toggleEraser(): WriterToolSettings = copy(eraserTemporary = !eraserTemporary)

    /** 橡皮内容开关(千本 P019:擦除画笔/荧光笔/涂鸦笔…);不可关闭最后一类,避免橡皮失效难排查 */
    fun setEraserTarget(tool: InkTool, enabled: Boolean): WriterToolSettings {
        return setEraserTargets(setOf(tool), enabled)
    }

    fun setEraserTargets(tools: Set<InkTool>, enabled: Boolean): WriterToolSettings {
        val updated = if (enabled) eraserTargets + tools else eraserTargets - tools
        if (updated.isEmpty()) return this
        return copy(eraserTargets = updated)
    }

    fun setEraserAutoRevert(enabled: Boolean): WriterToolSettings = copy(eraserAutoRevert = enabled)

    /** 当前笔的压感档覆盖(千本钢笔「笔尖」/画笔「压感灵敏度」);LASER 无笔锋不响应 */
    fun selectPressureGamma(gamma: PressureGamma): WriterToolSettings {
        if (currentTool !in writingTools) return this
        if (gammaOverrides[currentTool] == gamma) return this
        return copy(gammaOverrides = gammaOverrides + (currentTool to gamma))
    }

    fun selectColor(color: Long): WriterToolSettings {
        if (currentTool !in writingTools && currentTool != InkTool.LASER) return this
        return updateCurrent(current.copy(color = color))
    }

    fun selectWidth(mm: Float): WriterToolSettings {
        if (currentTool !in configurablePens || !mm.isFinite()) return this
        return updateCurrent(current.copy(baseWidthMm = mm.coerceIn(penWidthRange)))
    }

    fun widthsFor(tool: InkTool): List<Float> = widthPresets[tool] ?: when (tool) {
        InkTool.HIGHLIGHTER -> listOf(1.2f, 2f, 3f)
        else -> listOf(0.4f, 0.7f, 1.2f)
    }

    fun editWidthPresets(tool: InkTool, widths: List<Float>): WriterToolSettings {
        if (tool !in configurablePens || widths.size != 3 || widths.any { it !in penWidthRange }) return this
        val config = configs.getValue(tool)
        val slot = widthsFor(tool).indexOf(config.baseWidthMm)
        return copy(
            widthPresets = widthPresets + (tool to widths),
            configs = if (slot == -1) configs else configs + (tool to config.copy(baseWidthMm = widths[slot])),
        )
    }

    /** 自定义颜色写回当前笔的对应色板槽位,并同步当前墨色。 */
    fun updatePaletteColor(index: Int, color: Long): WriterToolSettings {
        if (currentTool !in writingTools && currentTool != InkTool.LASER) return this
        val palette = palettes.getValue(currentTool)
        if (index !in palette.indices) return this
        return copy(
            configs = configs + (currentTool to current.copy(color = color)),
            palettes = palettes + (currentTool to palette.toMutableList().apply { this[index] = color }),
            eraserTemporary = false,
        )
    }

    fun withPressureGamma(gamma: PressureGamma): WriterToolSettings = copy(
        configs = configs.mapValues { (_, config) -> config.copy(pressureGamma = gamma) },
    )

    private fun updateCurrent(config: ToolConfig): WriterToolSettings = copy(
        configs = configs + (currentTool to config),
        eraserTemporary = false,
    )
}

private val defaultToolConfigs = mapOf(
    InkTool.PEN to ToolConfig(tool = InkTool.PEN, color = InkBlackArgb),
    InkTool.BALL to ToolConfig(tool = InkTool.BALL, color = InkBlackArgb),
    InkTool.HIGHLIGHTER to ToolConfig(tool = InkTool.HIGHLIGHTER, color = HighlightYellowArgb),
    InkTool.DOODLE to ToolConfig(tool = InkTool.DOODLE, color = InkPurpleArgb, baseWidthMm = 2.2f),
    InkTool.LASER to ToolConfig(tool = InkTool.LASER, color = InkRedArgb, baseWidthMm = 0.9f),
    InkTool.ERASER to ToolConfig(tool = InkTool.ERASER),
)

/** 橡皮默认可擦全部笔迹类(画笔/圆珠/荧光/图案/图形);胶带/图片/文本卡不走橡皮(千本胶带擦除为有意差异) */
internal val eraseShapeTools = InkTool.entries.filter { it.isShape }
private val defaultEraseTargets: Set<InkTool> =
    setOf(InkTool.PEN, InkTool.BALL, InkTool.HIGHLIGHTER, InkTool.DOODLE) + eraseShapeTools

private val defaultToolPalettes = mapOf(
    InkTool.PEN to listOf(
        InkBlackArgb, 0xFFF44336, 0xFFFFB300, 0xFF2F80ED, 0xFF4CAF50,
        InkPurpleArgb, 0xFFD98E04, 0xFF858585,
    ),
    InkTool.BALL to listOf(
        InkBlackArgb, BallBlueArgb, InkRedArgb, InkPurpleArgb,
        InkGreenArgb, 0xFFD98E04, 0xFF2C8CC8, 0xFF858585,
    ),
    InkTool.HIGHLIGHTER to listOf(
        HighlightYellowArgb, HighlightPinkArgb, HighlightGreenArgb, HighlightBlueArgb,
        0xFF7C5CE0, 0xFFD98E04, 0xFF2C8CC8, 0xFF858585,
    ),
    InkTool.DOODLE to listOf(
        InkPurpleArgb, InkBlueArgb, InkRedArgb, InkGreenArgb,
        0xFFD98E04, 0xFF2C8CC8, InkBlackArgb, 0xFF858585,
    ),
    InkTool.LASER to listOf(
        InkRedArgb, InkGreenArgb, InkBlueArgb, InkPurpleArgb,
        0xFFD98E04, 0xFF2C8CC8, InkBlackArgb, 0xFF858585,
    ),
)
