package com.milknote.app.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.milknote.app.ui.common.MilkOptionCard
import com.milknote.app.ui.common.MilkOptionRow
import com.milknote.app.ui.common.MilkOptionTile
import com.milknote.app.ui.common.MilkSegmented
import com.milknote.app.ui.theme.AccentTone
import com.milknote.app.ui.theme.ChromeBlack
import com.milknote.app.ui.theme.ChromeDark
import com.milknote.app.ui.theme.ChromeLight
import com.milknote.app.ui.theme.DarkBase
import com.milknote.app.ui.theme.InkDark
import com.milknote.app.ui.theme.InkLight
import com.milknote.app.ui.theme.LineBlack
import com.milknote.app.ui.theme.LineDark
import com.milknote.app.ui.theme.LineLight
import com.milknote.app.ui.theme.LocalMilkDark
import com.milknote.app.ui.theme.LocalMilkSurfaceElevated
import com.milknote.app.ui.theme.MilkRadius
import com.milknote.app.ui.theme.MilkSpace
import com.milknote.app.ui.theme.MilkText
import com.milknote.app.ui.theme.PaperBlack
import com.milknote.app.ui.theme.PaperDark
import com.milknote.app.ui.theme.PaperLight
import com.milknote.app.ui.writer.MinorDock

@Composable
internal fun <T> AppearanceChoiceRow(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    enabled: Boolean = true,
    subtitle: String? = null,
) {
    val control: @Composable () -> Unit = {
        MilkSegmented(options, selected, label, onSelect, Modifier.widthIn(max = 168.dp), enabled = enabled)
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 320.dp) {
            SettingsRow(title = title, subtitle = subtitle, enabled = enabled, trailing = { control() })
        } else {
            val cs = MaterialTheme.colorScheme
            Column(
                Modifier.fillMaxWidth().padding(horizontal = MilkSpace.lg, vertical = MilkSpace.md),
                verticalArrangement = Arrangement.spacedBy(MilkSpace.xs),
            ) {
                Text(
                    title,
                    style = MilkText.rowTitle,
                    color = if (enabled) cs.onBackground else cs.onSurfaceVariant.copy(alpha = 0.5f),
                )
                if (subtitle != null) {
                    Text(subtitle, style = MilkText.caption, color = cs.onSurfaceVariant)
                }
                control()
            }
        }
    }
}

@Composable
internal fun ThemeModeOptions(selected: ThemeMode, darkBase: DarkBase, onSelect: (ThemeMode) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val pureBlack = darkBase == DarkBase.BLACK
    val darkPaper = if (pureBlack) PaperBlack else PaperDark
    val darkChrome = if (pureBlack) ChromeBlack else ChromeDark
    val darkLine = if (pureBlack) LineBlack else LineDark
    val frameShape = RoundedCornerShape(MilkRadius.sm)
    MilkOptionRow(itemCount = ThemeMode.entries.size) { index ->
        val mode = ThemeMode.entries[index]
        MilkOptionCard(selected = mode == selected, label = mode.label, onClick = { onSelect(mode) }) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.6f)
                    .clip(frameShape)
                    .border(0.75.dp, cs.outline.copy(alpha = 0.85f), frameShape),
            ) {
                if (mode != ThemeMode.DARK) {
                    ThemePreviewHalf(PaperLight, ChromeLight, LineLight, InkLight, Modifier.weight(1f).fillMaxHeight())
                }
                if (mode == ThemeMode.FOLLOW) {
                    Box(Modifier.width(0.75.dp).fillMaxHeight().background(cs.outline))
                }
                if (mode != ThemeMode.LIGHT) {
                    ThemePreviewHalf(darkPaper, darkChrome, darkLine, InkDark, Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
    }
}

@Composable
private fun ThemePreviewHalf(paper: Color, chrome: Color, line: Color, ink: Color, modifier: Modifier) {
    Canvas(modifier) {
        drawRect(paper)
        val barH = size.height * 0.28f
        drawRect(chrome, size = Size(size.width, barH))
        drawLine(
            color = line,
            start = Offset(0f, barH),
            end = Offset(size.width, barH),
            strokeWidth = 0.75.dp.toPx(),
        )
        fun previewLine(color: Color, top: Float, width: Float, height: Float) {
            drawRoundRect(
                color = color,
                topLeft = Offset(size.width * 0.10f, size.height * top),
                size = Size(size.width * width, size.height * height),
                cornerRadius = CornerRadius(size.height * height / 2),
            )
        }
        previewLine(ink.copy(alpha = 0.55f), top = 0.10f, width = 0.22f, height = 0.05f)
        previewLine(ink.copy(alpha = 0.72f), top = 0.40f, width = 0.68f, height = 0.05f)
        previewLine(ink.copy(alpha = 0.22f), top = 0.51f, width = 0.80f, height = 0.045f)
        previewLine(ink.copy(alpha = 0.22f), top = 0.60f, width = 0.54f, height = 0.045f)
    }
}

/** 强调色选项:一颗实心色点就是选项本身;选中由卡片描边表达 */
@Composable
internal fun AccentOptionTile(
    tone: AccentTone,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = LocalMilkDark.current
    MilkOptionTile(
        selected = selected,
        label = tone.label,
        onClick = onClick,
        modifier = modifier,
        previewHeight = 36.dp,
    ) {
        Box(
            Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(tone.primary(dark))
                .border(0.5.dp, MaterialTheme.colorScheme.outline, CircleShape),
        )
    }
}

/** 强调色一行:固定宽度的色卡 + 流式换行,窄屏 3 个/宽屏 5 个都不会被压扁 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AccentToneRow(
    selected: AccentTone,
    onSelect: (AccentTone) -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs),
        verticalArrangement = Arrangement.spacedBy(MilkSpace.xs),
    ) {
        AccentTone.entries.forEach { tone ->
            AccentOptionTile(
                tone = tone,
                selected = selected == tone,
                onClick = { onSelect(tone) },
                modifier = Modifier.width(84.dp),
            )
        }
    }
}

/**
 * 封面尺寸选项:同一高度的一排书本,书的宽度直接表达网格密度(4 / 3 / 2 本)。
 * 书本只用 surface / outline,不随主题反转出突兀的白块。
 */
@Composable
internal fun CoverScaleOptionTile(
    scale: CoverScale,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val dark = LocalMilkDark.current
    val idleFill = if (dark) LocalMilkSurfaceElevated.current else cs.surfaceVariant
    val outline = if (selected) cs.primary else cs.onSurfaceVariant.copy(alpha = 0.50f)
    val figures = when (scale) {
        CoverScale.COMPACT -> 4
        CoverScale.STANDARD -> 3
        CoverScale.ROOMY -> 2
    }
    val shape = RoundedCornerShape(2.dp)
    MilkOptionTile(
        selected = selected,
        label = scale.label,
        onClick = onClick,
        modifier = modifier,
        previewHeight = 44.dp,
    ) {
        Row(
            Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(MilkSpace.xxs, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(figures) {
                Box(
                    Modifier
                        .width(
                            when (figures) {
                                4 -> 16.dp
                                3 -> 22.dp
                                else -> 32.dp
                            },
                        )
                        .fillMaxHeight(0.94f)
                        .clip(shape)
                        .background(if (selected) cs.primary.copy(alpha = if (dark) 0.24f else 0.18f) else idleFill)
                        .border(1.dp, outline, shape),
                )
            }
        }
    }
}

/** 笔匣停靠选项:一页纸 + 贴边的一条笔匣 */
@Composable
internal fun DockOptionTile(
    dock: MinorDock,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val dark = LocalMilkDark.current
    val pageFill = if (dark) LocalMilkSurfaceElevated.current.copy(alpha = 0.85f) else cs.surfaceVariant.copy(alpha = 0.55f)
    val bar = if (selected) cs.primary else cs.onSurfaceVariant
    val pageShape = RoundedCornerShape(2.dp)
    MilkOptionTile(
        selected = selected,
        label = dock.label,
        onClick = onClick,
        modifier = modifier,
        previewHeight = 44.dp,
    ) {
        Box(
            Modifier
                .size(width = 42.dp, height = 40.dp)
                .clip(pageShape)
                .background(pageFill)
                .border(0.75.dp, cs.onSurfaceVariant.copy(alpha = 0.50f), pageShape)
                .padding(3.dp),
        ) {
            val thickness = 3.dp
            val barModifier = when (dock) {
                MinorDock.TOP -> Modifier.align(Alignment.TopCenter).fillMaxWidth(0.72f).height(thickness)
                MinorDock.BOTTOM -> Modifier.align(Alignment.BottomCenter).fillMaxWidth(0.72f).height(thickness)
                MinorDock.LEFT -> Modifier.align(Alignment.CenterStart).fillMaxHeight(0.72f).width(thickness)
                MinorDock.RIGHT -> Modifier.align(Alignment.CenterEnd).fillMaxHeight(0.72f).width(thickness)
            }
            Box(
                barModifier
                    .clip(RoundedCornerShape(MilkRadius.xs / 2))
                    .background(bar.copy(alpha = 0.75f)),
            )
        }
    }
}
