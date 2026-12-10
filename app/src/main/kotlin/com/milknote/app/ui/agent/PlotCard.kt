package com.milknote.app.ui.agent

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.milknote.app.diagram.DiagramPreview
import com.milknote.app.ui.common.MilkIcons
import com.milknote.app.ui.common.MilkInlineAction
import com.milknote.app.ui.common.MilkInlineTone
import com.milknote.app.ui.common.MilkSlider
import com.milknote.app.ui.common.MilkStatusBadge
import com.milknote.app.ui.common.MilkStatusTone
import com.milknote.app.ui.theme.LocalMilkWarning
import com.milknote.app.ui.theme.MilkRadius
import com.milknote.app.ui.theme.MilkSpace
import com.milknote.app.ui.theme.MilkText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 函数绘图卡:Compose Canvas 实时预览,滑块只重采样曲线;预览/插入走 PlotSvgBuilder → 示意图端口。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlotCard(
    block: MarkdownLite.Block.Plot,
    onPreview: ((title: String, subtitle: String, bytes: ByteArray) -> Unit)? = null,
    onInsert: ((svg: String, title: String?) -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(MilkRadius.lg)
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var copied by remember(block.source) { mutableStateOf(false) }
    var showSource by remember(block.source) { mutableStateOf(false) }
    var sliderValues by remember(block.source) { mutableStateOf<Map<String, Double>>(emptyMap()) }

    val document = remember(block.source, block.title, block.type, block.xMin, block.xMax, block.yMin, block.yMax, block.params) {
        PlotDsl.parse(
            source = block.source,
            titleHint = block.title,
            typeHint = block.type,
            xMinHint = block.xMin,
            xMaxHint = block.xMax,
            yMinHint = block.yMin,
            yMaxHint = block.yMax,
            headerParams = block.params,
        )
    }
    val model = remember(document, sliderValues) {
        PlotEvaluator.build(document, sliderValues)
    }
    val svgResult = remember(model) { PlotSvgBuilder.build(model) }
    val canInsert = !document.hasError && svgResult.svg != null

    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(1.dp, cs.outline.copy(alpha = 0.75f), shape)
            .background(cs.surface)
            .padding(MilkSpace.md),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = MilkIcons.Blocks,
                contentDescription = null,
                tint = cs.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(MilkSpace.sm))
            Text(
                text = document.title,
                style = MilkText.rowTitle,
                color = cs.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(MilkSpace.xs))
            MilkStatusBadge(
                text = if (document.type == PlotType.DENSITY) "密度" else "函数",
                tone = MilkStatusTone.ACCENT,
                mono = true,
            )
        }
        Spacer(Modifier.height(MilkSpace.xs))
        Text(
            text = "x ∈ [${fmt(document.xMin)}, ${fmt(document.xMax)}] · y ∈ [${fmt(document.yMin)}, ${fmt(document.yMax)}]",
            style = MilkText.monoMeta,
            color = cs.onSurfaceVariant,
        )
        Spacer(Modifier.height(MilkSpace.sm))

        if (document.hasError) {
            document.issues.filter { it.severity == PlotSeverity.ERROR }.take(4).forEach { issue ->
                Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.Top) {
                    Icon(
                        imageVector = MilkIcons.ErrorCircle,
                        contentDescription = null,
                        tint = cs.error,
                        modifier = Modifier.size(14.dp).padding(top = 1.dp),
                    )
                    Spacer(Modifier.width(MilkSpace.xxs))
                    Text(issue.message, style = MilkText.caption, color = cs.error)
                }
            }
        } else {
            PlotCanvas(model)
            Spacer(Modifier.height(MilkSpace.xs))
            Legend(document)
            if (document.sliders.isNotEmpty()) {
                Spacer(Modifier.height(MilkSpace.xs))
                document.sliders.forEach { slider ->
                    val value = sliderValues[slider.name] ?: slider.value
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${slider.label} = ${fmt(value)}",
                            style = MilkText.monoMeta,
                            color = cs.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "${fmt(slider.min)}..${fmt(slider.max)}",
                            style = MilkText.monoMicro,
                            color = cs.onSurfaceVariant,
                        )
                    }
                    MilkSlider(
                        value = value.toFloat(),
                        onValueChange = { next ->
                            sliderValues = sliderValues + (slider.name to next.toDouble())
                        },
                        valueRange = slider.min.toFloat()..slider.max.toFloat(),
                        modifier = Modifier.semantics {
                            contentDescription = "${slider.label} 滑块"
                        },
                    )
                }
            }
        }

        document.issues.filter { it.severity == PlotSeverity.WARNING }.take(2).forEach { issue ->
            Spacer(Modifier.height(MilkSpace.xxs))
            Text(issue.message, style = MilkText.monoMicro, color = LocalMilkWarning.current)
        }

        Spacer(Modifier.height(MilkSpace.sm))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs),
            verticalArrangement = Arrangement.spacedBy(MilkSpace.xs),
        ) {
            onPreview?.let { preview ->
                MilkInlineAction(
                    label = "预览",
                    onClick = {
                        val svg = svgResult.svg ?: return@MilkInlineAction
                        scope.launch {
                            val rendered = withContext(Dispatchers.Default) {
                                DiagramPreview.load(svg, "print").rendered
                            } ?: return@launch
                            preview(
                                document.title,
                                "受控 SVG · ${document.curves.size} 条曲线",
                                rendered.png,
                            )
                        }
                    },
                    icon = MilkIcons.ExpandOpen,
                    enabled = svgResult.svg != null,
                )
            }
            onInsert?.let { insert ->
                MilkInlineAction(
                    label = "插入当前页",
                    onClick = {
                        val svg = svgResult.svg ?: return@MilkInlineAction
                        insert(svg, document.title)
                    },
                    icon = MilkIcons.NoteInsert,
                    tone = MilkInlineTone.ACCENT,
                    enabled = canInsert,
                )
            }
            MilkInlineAction(
                label = if (copied) "已复制" else "复制 DSL",
                onClick = {
                    clipboard.setText(AnnotatedString(plotDsl(block)))
                    copied = true
                },
                icon = if (copied) MilkIcons.Check else MilkIcons.Copy,
                tone = if (copied) MilkInlineTone.SUCCESS else MilkInlineTone.NEUTRAL,
                minWidth = 92.dp,
            )
            MilkInlineAction(
                label = if (showSource) "收起源" else "查看源",
                onClick = { showSource = !showSource },
                icon = MilkIcons.Article,
            )
        }

        if (showSource) {
            Spacer(Modifier.height(MilkSpace.sm))
            HorizontalDivider(color = cs.outline.copy(alpha = 0.5f))
            Spacer(Modifier.height(MilkSpace.xs))
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 220.dp)
                    .clip(RoundedCornerShape(MilkRadius.sm))
                    .background(cs.surfaceVariant.copy(alpha = 0.35f))
                    .verticalScroll(rememberScrollState())
                    .padding(MilkSpace.sm),
            ) {
                Text(plotDsl(block), style = MilkText.monoBody, color = cs.onSurface)
            }
        }
    }
}

@Composable
private fun PlotCanvas(model: PlotModel) {
    val cs = MaterialTheme.colorScheme
    val viewport = model.viewport
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(220.dp)
            .clip(RoundedCornerShape(MilkRadius.md))
            .background(Color(0xFFFAF9F5))
            .border(1.dp, cs.outline.copy(alpha = 0.35f), RoundedCornerShape(MilkRadius.md)),
    ) {
        val left = 30.dp.toPx()
        val top = 10.dp.toPx()
        val right = size.width - 10.dp.toPx()
        val bottom = size.height - 18.dp.toPx()
        fun px(x: Double): Float =
            (left + ((x - viewport.xMin) / (viewport.xMax - viewport.xMin) * (right - left)).toFloat())
                .coerceIn(left, right)
        fun py(y: Double): Float =
            (bottom - ((y - viewport.yMin) / (viewport.yMax - viewport.yMin) * (bottom - top)).toFloat())
                .coerceIn(top, bottom)

        if (model.density != null) {
            val density = model.density
            val cellW = (right - left) / density.columns
            val cellH = (bottom - top) / density.rows
            repeat(density.rows) { row ->
                repeat(density.columns) { column ->
                    val value = density.values.getOrElse(row * density.columns + column) { 0f }
                    drawRect(
                        color = cs.primary.copy(alpha = 0.04f + value * 0.9f),
                        topLeft = Offset(left + column * cellW, top + row * cellH),
                        size = androidx.compose.ui.geometry.Size(cellW + 0.5f, cellH + 0.5f),
                    )
                }
            }
            return@Canvas
        }

        drawLine(cs.outline.copy(alpha = 0.45f), Offset(left, py(0.0)), Offset(right, py(0.0)), 1.2f)
        drawLine(cs.outline.copy(alpha = 0.45f), Offset(px(0.0), top), Offset(px(0.0), bottom), 1.2f)

        model.shades.forEach { shade ->
            shade.segments.forEach { segment ->
                if (segment.size < 2) return@forEach
                val path = Path()
                segment.forEachIndexed { index, point ->
                    val x = px(point.x)
                    val y = py(point.y)
                    if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.lineTo(px(segment.last().x), py(0.0))
                path.lineTo(px(segment.first().x), py(0.0))
                path.close()
                drawPath(path, plotColor(shade.shade.color, cs).copy(alpha = 0.22f))
            }
        }
        model.curves.forEach { curveModel ->
            curveModel.segments.forEach { segment ->
                if (segment.size < 2) return@forEach
                val path = Path()
                segment.forEachIndexed { index, point ->
                    val x = px(point.x)
                    val y = py(point.y)
                    if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(
                    path,
                    plotColor(curveModel.curve.color, cs),
                    style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round),
                )
            }
        }
        model.hlines.forEach { line ->
            drawLine(
                Color(0xFFD2483C),
                Offset(left, py(line.y)),
                Offset(right, py(line.y)),
                1.2f,
            )
        }
        model.vlines.forEach { line ->
            drawLine(
                Color(0xFFD2483C),
                Offset(px(line.x), top),
                Offset(px(line.x), bottom),
                1.2f,
            )
        }
        model.points.forEach { point ->
            drawCircle(cs.primary, 4.dp.toPx(), Offset(px(point.x), py(point.y)))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legend(document: PlotDocument) {
    val cs = MaterialTheme.colorScheme
    if (document.curves.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs)) {
        document.curves.forEach { curve ->
            MilkStatusBadge(
                text = curve.label ?: curve.expression,
                tone = MilkStatusTone.ACCENT,
                mono = true,
            )
        }
        document.shades.forEach { shade ->
            MilkStatusBadge(
                text = "区域 ${fmt(shade.fromX)}..${fmt(shade.toX)}",
                tone = MilkStatusTone.NEUTRAL,
                mono = true,
            )
        }
    }
}

private fun plotColor(token: PlotColorToken, cs: androidx.compose.material3.ColorScheme): Color = when (token) {
    PlotColorToken.ACCENT -> cs.primary
    PlotColorToken.ACCENT_SOFT -> cs.primary.copy(alpha = 0.55f)
    PlotColorToken.INK -> cs.onSurface
    PlotColorToken.RED -> cs.error
    PlotColorToken.GREEN -> Color(0xFF1F9D6B)
    PlotColorToken.MUTED -> cs.onSurfaceVariant
}

private fun plotDsl(block: MarkdownLite.Block.Plot): String = buildString {
    append("```milkplot")
    block.type?.takeIf { it.isNotBlank() }?.let { append(" type=\"").append(it).append('"') }
    block.title?.takeIf { it.isNotBlank() }?.let {
        append(" title=\"").append(it.replace('"', '\'')).append('"')
    }
    block.xMin?.takeIf { it.isNotBlank() }?.let { append(" xMin=\"").append(it).append('"') }
    block.xMax?.takeIf { it.isNotBlank() }?.let { append(" xMax=\"").append(it).append('"') }
    block.yMin?.takeIf { it.isNotBlank() }?.let { append(" yMin=\"").append(it).append('"') }
    block.yMax?.takeIf { it.isNotBlank() }?.let { append(" yMax=\"").append(it).append('"') }
    append('\n').append(block.source).append("\n```")
}

private fun fmt(value: Double): String {
    if (!value.isFinite()) return "—"
    val rounded = if (kotlin.math.abs(value) >= 100) {
        String.format(java.util.Locale.US, "%.0f", value)
    } else {
        String.format(java.util.Locale.US, "%.3f", value)
    }
    return if (rounded.contains('.')) rounded.trimEnd('0').trimEnd('.') else rounded
}
