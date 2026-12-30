package com.milknote.app.ui.agent

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.delay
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.milknote.app.diagram.DiagramPreview
import com.milknote.app.ui.common.MilkHairlineDivider
import com.milknote.app.ui.common.MilkIcons
import com.milknote.app.ui.common.MilkInlineAction
import com.milknote.app.ui.common.MilkInlineTone
import com.milknote.app.ui.common.MilkSlider
import com.milknote.app.ui.common.MilkStatusBadge
import com.milknote.app.ui.common.MilkStatusTone
import com.milknote.app.ui.theme.LocalMilkMotion
import com.milknote.app.ui.theme.LocalMilkSuccess
import com.milknote.app.ui.theme.LocalMilkWarning
import com.milknote.app.ui.theme.MilkMotion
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
    val reduced = LocalMilkMotion.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var copied by remember(block) { mutableStateOf(false) }
    var showSource by remember(block) { mutableStateOf(false) }
    var probe by remember(block) { mutableStateOf<Float?>(null) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1500)
            copied = false
        }
    }
    var sliderValues by remember(block) { mutableStateOf<Map<String, Double>>(emptyMap()) }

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
    val reading = remember(model, probe) { probe?.let { model.read(it) } }
    // 拖动参数时只重采样曲线。仅用户预览或插入时才需要构建 SVG。
    val canInsert = !document.hasError && (model.curves.isNotEmpty() || model.density != null)

    StudyCardShell(
        icon = MilkIcons.FunctionGraph,
        title = document.title,
        badgeText = if (document.type == PlotType.DENSITY) "密度" else "函数",
        badgeTone = MilkStatusTone.ACCENT,
    ) {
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
            PlotCanvas(model, reading) { probe = it }
            Spacer(Modifier.height(MilkSpace.xs))
            if (model.curves.isNotEmpty()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    MilkInlineAction(
                        label = "读数",
                        selected = reading != null,
                        onClick = { probe = if (probe == null) 0.5f else null },
                        icon = MilkIcons.FocusExpand,
                    )
                    if (reading != null) {
                        Text("x = ${studyNumber(reading.x)}", style = MilkText.monoBody, color = cs.onSurface,
                            modifier = Modifier.weight(1f).padding(start = MilkSpace.sm))
                    } else Spacer(Modifier.weight(1f))
                    if (sliderValues.isNotEmpty()) {
                        MilkInlineAction("重置", { sliderValues = emptyMap() }, icon = MilkIcons.Reset)
                    }
                }
                if (reading != null) {
                    MilkSlider(
                        value = probe ?: 0.5f,
                        onValueChange = { probe = it },
                        modifier = Modifier.semantics { contentDescription = "读数位置" },
                    )
                }
            }
            Legend(document, reading)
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
                            text = "${fmt(slider.min)} – ${fmt(slider.max)}",
                            style = MilkText.monoMicro,
                            color = cs.onSurfaceVariant,
                        )
                    }
                    MilkSlider(
                        value = ((value - slider.min) / (slider.max - slider.min)).toFloat(),
                        onValueChange = { next ->
                            val snapped = slider.snap(next)
                            sliderValues = if (snapped == slider.value) sliderValues - slider.name
                                else sliderValues + (slider.name to snapped)
                        },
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
                        scope.launch {
                            val rendered = withContext(Dispatchers.Default) {
                                val svg = PlotSvgBuilder.build(model).svg ?: return@withContext null
                                DiagramPreview.load(svg, "print").rendered
                            } ?: return@launch
                            preview(
                                document.title,
                                "${document.curves.size} 条曲线",
                                rendered.png,
                            )
                        }
                    },
                    icon = MilkIcons.ExpandOpen,
                    enabled = canInsert,
                )
            }
            onInsert?.let { insert ->
                MilkInlineAction(
                    label = "插入当前页",
                    onClick = {
                        scope.launch {
                            val svg = withContext(Dispatchers.Default) { PlotSvgBuilder.build(model).svg } ?: return@launch
                            insert(svg, document.title)
                        }
                    },
                    icon = MilkIcons.NoteInsert,
                    tone = MilkInlineTone.ACCENT,
                    enabled = canInsert,
                )
            }
            MilkInlineAction(
                label = if (showSource) "收起源" else "查看源",
                onClick = { showSource = !showSource },
                icon = MilkIcons.Article,
            )
        }

        AnimatedVisibility(
            visible = showSource,
            enter = fadeIn(tween(if (reduced) MilkMotion.reduced else MilkMotion.color, easing = MilkMotion.EaseOut)) +
                if (reduced) EnterTransition.None else expandVertically(tween(MilkMotion.enter, easing = MilkMotion.EaseOut)),
            exit = fadeOut(tween(if (reduced) MilkMotion.reduced else MilkMotion.exit, easing = MilkMotion.EaseOut)) +
                if (reduced) ExitTransition.None else shrinkVertically(tween(MilkMotion.exit, easing = MilkMotion.EaseOut)),
        ) {
            Column(Modifier.fillMaxWidth()) {
                Spacer(Modifier.height(MilkSpace.sm))
                MilkHairlineDivider()
                Spacer(Modifier.height(MilkSpace.xs))
                MilkInlineAction(
                    label = if (copied) "已复制" else "复制 DSL",
                    onClick = {
                        clipboard.setText(AnnotatedString(plotDsl(block)))
                        copied = true
                    },
                    icon = if (copied) MilkIcons.Check else MilkIcons.Copy,
                    tone = if (copied) MilkInlineTone.SUCCESS else MilkInlineTone.NEUTRAL,
                    minWidth = 88.dp,
                )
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
}

@Composable
private fun PlotCanvas(model: PlotModel, reading: PlotReading?, onRead: (Float) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val success = LocalMilkSuccess.current
    val viewport = model.viewport
    val read by rememberUpdatedState(onRead)
    val measurer = rememberTextMeasurer()
    val tickStyle = MilkText.monoMicro.copy(color = cs.onSurfaceVariant)
    val (xLabels, yLabels) = remember(viewport, tickStyle, measurer) {
        fun labels(from: Double, to: Double) = plotTickLabels(from, to).map {
            measurer.measure(it, style = tickStyle, maxLines = 1)
        }
        labels(viewport.xMin, viewport.xMax) to labels(viewport.yMax, viewport.yMin)
    }
    val inset = with(LocalDensity.current) { yLabels.maxOf { it.size.width } + 12.dp.toPx() }
    val gestures = if (model.curves.isEmpty()) Modifier else Modifier
        .semantics { contentDescription = "函数图读数" }
        .pointerInput(viewport, inset) {
            detectTapGestures { point ->
                read(plotFraction(point.x, size.width.toFloat(), inset))
            }
        }
        .pointerInput(viewport, inset) {
            detectHorizontalDragGestures { change, _ ->
                read(plotFraction(change.position.x, size.width.toFloat(), inset))
            }
        }
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(220.dp)
            .clip(RoundedCornerShape(MilkRadius.md))
            .background(cs.surfaceVariant.copy(alpha = 0.38f))
            .then(gestures)
            .border(1.dp, cs.outline.copy(alpha = 0.35f), RoundedCornerShape(MilkRadius.md)),
    ) {
        val left = plotInset(size.width, inset)
        val top = maxOf(12.dp.toPx(), yLabels.first().size.height / 2f + 2.dp.toPx())
        val right = size.width - left
        val bottom = size.height - xLabels.maxOf { it.size.height } - 12.dp.toPx()
        if (right <= left || bottom <= top) return@Canvas
        fun px(x: Double): Float =
            (left + ((x - viewport.xMin) / (viewport.xMax - viewport.xMin) * (right - left)).toFloat())
                .coerceIn(left, right)
        fun py(y: Double): Float =
            (bottom - ((y - viewport.yMin) / (viewport.yMax - viewport.yMin) * (bottom - top)).toFloat())
                .coerceIn(top, bottom)

        val xStep = (right - left) / 4f
        val stride = when {
            xLabels.maxOf { it.size.width } + 6.dp.toPx() <= xStep -> 1
            xLabels.maxOf { it.size.width } + 6.dp.toPx() <= xStep * 2f -> 2
            else -> 4
        }
        repeat(5) { i ->
            val x = left + xStep * i
            val y = top + (bottom - top) * i / 4f
            val yLabel = yLabels[i]
            if (yLabel.size.width <= left - 6.dp.toPx()) {
                drawText(yLabel, topLeft = Offset(left - 6.dp.toPx() - yLabel.size.width, y - yLabel.size.height / 2f))
            }
            if (i % stride == 0 && xLabels[i].size.width < size.width / 2f) {
                val label = xLabels[i]
                val start = (x - label.size.width / 2f).coerceIn(0f, size.width - label.size.width)
                drawText(label, topLeft = Offset(start, bottom + 5.dp.toPx()))
            }
            if (model.density == null) {
                val grid = cs.onSurfaceVariant.copy(alpha = 0.15f)
                drawLine(grid, Offset(left, y), Offset(right, y))
                drawLine(grid, Offset(x, top), Offset(x, bottom))
            }
        }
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

        if (0.0 in viewport.yMin..viewport.yMax) {
            drawLine(cs.onSurfaceVariant.copy(alpha = 0.5f), Offset(left, py(0.0)), Offset(right, py(0.0)), 1.dp.toPx())
        }
        if (0.0 in viewport.xMin..viewport.xMax) {
            drawLine(cs.onSurfaceVariant.copy(alpha = 0.5f), Offset(px(0.0), top), Offset(px(0.0), bottom), 1.dp.toPx())
        }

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
                drawPath(path, plotColor(shade.shade.color, cs, success).copy(alpha = 0.22f))
            }
        }
        model.visibleCurves.forEach { curveModel ->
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
                    plotColor(curveModel.curve.color, cs, success),
                    style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round),
                )
            }
        }
        model.hlines.forEach { line ->
            drawLine(
                cs.error,
                Offset(left, py(line.y)),
                Offset(right, py(line.y)),
                1.2f,
            )
        }
        model.vlines.forEach { line ->
            drawLine(
                cs.error,
                Offset(px(line.x), top),
                Offset(px(line.x), bottom),
                1.2f,
            )
        }
        model.points.forEach { point ->
            val center = Offset(px(point.x), py(point.y))
            if (point.inView(viewport)) {
                drawCircle(cs.primary, 4.dp.toPx(), center)
            } else {
                drawCircle(cs.primary, 4.dp.toPx(), center, style = Stroke(1.5.dp.toPx()))
            }
        }
        if (reading != null) {
            val x = px(reading.x)
            drawLine(cs.onSurfaceVariant.copy(alpha = 0.65f), Offset(x, top), Offset(x, bottom), 1.dp.toPx())
            reading.values.forEachIndexed { index, value ->
                if (value != null && value in viewport.yMin..viewport.yMax) {
                    val point = Offset(x, py(value))
                    drawCircle(cs.surface, 5.dp.toPx(), point)
                    drawCircle(plotColor(model.curves[index].curve.color, cs, success), 3.5.dp.toPx(), point)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legend(document: PlotDocument, reading: PlotReading?) {
    val cs = MaterialTheme.colorScheme
    val success = LocalMilkSuccess.current
    if (document.curves.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(MilkSpace.lg)) {
        document.curves.forEachIndexed { index, curve ->
            val label = curve.label ?: curve.expression
            val value = reading?.values?.getOrNull(index)
            Row(
                Modifier.padding(vertical = MilkSpace.xxs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs),
            ) {
                Box(
                    Modifier.width(14.dp).height(3.dp)
                        .background(plotColor(curve.color, cs, success), RoundedCornerShape(2.dp)),
                )
                Text(
                    text = if (reading == null) label else "$label = ${value?.let { studyNumber(it) } ?: "未定义"}",
                    style = MilkText.monoBody,
                    color = cs.onSurface,
                )
            }
        }
        document.shades.forEach { shade ->
            MilkStatusBadge(
                text = "区域 ${fmt(shade.fromX)} – ${fmt(shade.toX)}",
                tone = MilkStatusTone.NEUTRAL,
                mono = true,
            )
        }
    }
}

private fun plotColor(
    token: PlotColorToken,
    cs: androidx.compose.material3.ColorScheme,
    success: Color,
): Color = when (token) {
    PlotColorToken.ACCENT -> cs.primary
    PlotColorToken.ACCENT_SOFT -> cs.primary.copy(alpha = 0.55f)
    PlotColorToken.INK -> cs.onSurface
    PlotColorToken.RED -> cs.error
    PlotColorToken.GREEN -> success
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

private fun fmt(value: Double) = studyNumber(value)

// 触摸与绘图共用留白，保证读数游标落在手指下。
private fun plotInset(width: Float, inset: Float): Float = minOf(inset, width * 0.22f)

private fun plotFraction(x: Float, width: Float, inset: Float): Float {
    val left = plotInset(width, inset)
    val span = width - 2f * left
    return ((x - left) / span.coerceAtLeast(1f)).coerceIn(0f, 1f)
}
