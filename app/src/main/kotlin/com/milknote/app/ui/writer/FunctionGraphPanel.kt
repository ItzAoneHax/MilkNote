package com.milknote.app.ui.writer

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isFinite
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.milknote.agent.FunctionGraph
import com.milknote.agent.FunctionGraphSpec
import com.milknote.agent.GraphCrop
import com.milknote.agent.GraphViewport
import com.milknote.app.graph.FunctionGraphRenderer
import com.milknote.app.ui.agent.LatexNativeFormula
import com.milknote.app.ui.common.MilkButton
import com.milknote.app.ui.common.MilkButtonVariant
import com.milknote.app.ui.common.MilkCenterPanel
import com.milknote.app.ui.common.MilkChip
import com.milknote.app.ui.common.MilkIcons
import com.milknote.app.ui.common.MilkInlineAction
import com.milknote.app.ui.common.MilkInlineTone
import com.milknote.app.ui.common.MilkSectionLabel
import com.milknote.app.ui.common.MilkTextField
import com.milknote.app.ui.theme.MilkRadius
import com.milknote.app.ui.theme.MilkSpace
import com.milknote.app.ui.theme.MilkText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.log10
import kotlin.math.roundToInt

/** 表达式编辑防抖。平移和缩放期间持续重采样。 */
private const val EDIT_RENDER_DEBOUNCE_MS = 120L
private const val PREVIEW_ASPECT_RATIO = 1.5f
private const val MIN_GRAPH_GESTURE_SPAN = 1e-6

/** 视口文本 → 模型(纯逻辑,便于 JVM 单测) */
internal fun parseGraphViewport(values: List<String>): Result<GraphViewport> = runCatching {
    require(values.size == 4) { "需要 4 个视口数值" }
    val nums = values.map { it.trim().toDoubleOrNull() ?: error("视口必须是数字") }
    val vp = GraphViewport(nums[0], nums[1], nums[2], nums[3])
    FunctionGraph.validateViewport(vp)
    vp
}

internal fun formatGraphViewportValue(v: Double, fractionDigits: Int = 4): String =
    if (v == v.roundToInt().toDouble()) {
        v.roundToInt().toString()
    } else {
        String.format(java.util.Locale.US, "%.${fractionDigits}f", v).trimEnd('0').trimEnd('.')
    }

private fun formatGraphViewportRange(min: Double, max: Double): List<String> {
    val digits = (ceil(-log10(max - min)).toInt() + 4).coerceIn(4, 15)
    val minText = formatGraphViewportValue(min, digits)
    val maxText = formatGraphViewportValue(max, digits)
    return if (minText.toDouble() < maxText.toDouble()) listOf(minText, maxText)
    else listOf(min.toString(), max.toString())
}

/** 让上一个触点中心下的坐标随手势移到新的触点中心。 */
internal fun transformGraphViewport(
    viewport: GraphViewport,
    plotSize: Size,
    pan: Offset,
    zoom: Float = 1f,
    anchor: Offset = Offset.Zero,
): GraphViewport {
    if (!pan.isFinite || !anchor.isFinite || !zoom.isFinite() || zoom <= 0f ||
        !plotSize.width.isFinite() || !plotSize.height.isFinite() || plotSize.isEmpty() ||
        (pan == Offset.Zero && zoom == 1f)
    ) return viewport

    val xSpan = viewport.xMax - viewport.xMin
    val ySpan = viewport.yMax - viewport.yMin
    if (xSpan <= 0.0 || ySpan <= 0.0) return viewport
    val limit = FunctionGraph.MAX_VIEWPORT_ABS
    val maxSpan = 2 * limit
    val spanScale = (1.0 / zoom).coerceIn(
        // 手动输入的更小范围仍可保留，并可通过手势缩小图像。
        minOf(1.0, MIN_GRAPH_GESTURE_SPAN / minOf(xSpan, ySpan)),
        maxSpan / maxOf(xSpan, ySpan),
    )
    val nextXSpan = (xSpan * spanScale).coerceAtMost(maxSpan)
    val nextYSpan = (ySpan * spanScale).coerceAtMost(maxSpan)
    val xAnchor = anchor.x.toDouble() / plotSize.width
    val yAnchor = 1.0 - anchor.y.toDouble() / plotSize.height
    val xMin = (viewport.xMin + (xSpan - nextXSpan) * xAnchor - nextXSpan * pan.x / plotSize.width)
        .coerceIn(-limit, limit - nextXSpan)
    val yMin = (viewport.yMin + (ySpan - nextYSpan) * yAnchor + nextYSpan * pan.y / plotSize.height)
        .coerceIn(-limit, limit - nextYSpan)
    val xMax = (xMin + nextXSpan).coerceAtMost(limit)
    val yMax = (yMin + nextYSpan).coerceAtMost(limit)
    return if (xMax > xMin && yMax > yMin) GraphViewport(xMin, xMax, yMin, yMax) else viewport
}

/**
 * 函数图像用户面板:1–6 个函数、MathQuill 格式化输入、数学符号键盘、颜色/视口、实时预览与框选/平移。
 * 公式输入区由本地 MathQuill WebView 排版并提供可见 caret;原始 LaTeX 不作为可见正文。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FunctionGraphPanel(
    onDismiss: () -> Unit,
    onInsert: (FunctionGraphSpec, GraphCrop?, (Boolean) -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val mathQuillController = remember { MathQuillEditorController() }

    var expressions by remember { mutableStateOf(listOf("x^2")) }
    var colors by remember { mutableStateOf(listOf(FunctionGraph.colorAt(0))) }
    var selected by remember { mutableStateOf(0) }
    var mathQuillReady by remember { mutableStateOf(false) }
    var viewportText by remember {
        mutableStateOf(
            listOf(
                formatGraphViewportValue(GraphViewport().xMin),
                formatGraphViewportValue(GraphViewport().xMax),
                formatGraphViewportValue(GraphViewport().yMin),
                formatGraphViewportValue(GraphViewport().yMax),
            ),
        )
    }
    var buildError by remember { mutableStateOf<String?>(null) }
    var viewportError by remember { mutableStateOf<String?>(null) }
    var spec by remember { mutableStateOf<FunctionGraphSpec?>(null) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var crop by remember { mutableStateOf<GraphCrop?>(null) }
    var cropMode by remember { mutableStateOf(false) }
    var activeCrop by remember { mutableStateOf<GraphCrop?>(null) }
    var dragStart by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var previewSize by remember { mutableStateOf(IntSize.Zero) }
    var inserting by remember { mutableStateOf(false) }
    var panning by remember { mutableStateOf(false) }
    var renderRevision by remember { mutableIntStateOf(0) }
    var panRenderCount by remember { mutableIntStateOf(0) }
    val contentScroll = rememberScrollState()
    val renderQueue = remember { PreviewRenderQueue() }
    val renderRequests = remember { Channel<PreviewRenderRequest>(Channel.CONFLATED) }

    LaunchedEffect(Unit) {
        for (request in renderRequests) {
            val rendered = withContext(Dispatchers.Default) {
                FunctionGraphRenderer.render(request.spec, request.width, request.height)
            }
            // 只有比当前画面更新的渲染可以落到预览;合并队列保证拖动中也能连续出图。
            if (renderQueue.shouldDisplay(request.revision)) {
                preview = rendered
                renderRevision += 1
                if (request.panning) panRenderCount += 1
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose { renderRequests.close() }
    }

    fun select(index: Int) {
        selected = index.coerceIn(0, expressions.lastIndex)
    }

    fun updateSelectedLatex(value: String) {
        if (selected !in expressions.indices) return
        if (expressions[selected] == value) return
        expressions = expressions.toMutableList().also { it[selected] = value }
    }

    fun addExpression() {
        if (expressions.size >= FunctionGraph.MAX_CURVES) return
        expressions = expressions + "x"
        colors = colors + FunctionGraph.colorAt(expressions.lastIndex)
        select(expressions.lastIndex)
    }

    fun removeAt(index: Int) {
        if (expressions.size <= FunctionGraph.MIN_CURVES) return
        if (index !in expressions.indices) return
        val wasSelected = selected
        expressions = expressions.toMutableList().also { it.removeAt(index) }
        colors = colors.toMutableList().also { it.removeAt(index) }
        val nextSelected = when {
            wasSelected == index -> index.coerceAtMost(expressions.lastIndex)
            wasSelected > index -> wasSelected - 1
            else -> wasSelected
        }
        select(nextSelected)
    }

    LaunchedEffect(expressions, colors, viewportText, previewSize, panning) {
        val vp = parseGraphViewport(viewportText).getOrElse {
            viewportError = it.message ?: "视口范围不合法"
            return@LaunchedEffect
        }
        viewportError = null
        val built = runCatching { FunctionGraph.build(expressions, colors, vp) }
        if (built.isFailure) {
            buildError = built.exceptionOrNull()?.message ?: "函数表达式不合法"
            return@LaunchedEffect
        }
        buildError = null
        val value = built.getOrThrow()
        spec = value
        val rasterSize = previewSize
        if (rasterSize.width <= 0 || rasterSize.height <= 0) return@LaunchedEffect
        val fromPan = panning
        // 按预览的实际像素尺寸绘制，平移期间也使用相同分辨率。
        if (!fromPan) delay(EDIT_RENDER_DEBOUNCE_MS)
        renderRequests.trySend(
            PreviewRenderRequest(
                spec = value,
                width = rasterSize.width,
                height = rasterSize.height,
                revision = renderQueue.nextRevision(),
                panning = fromPan,
            ),
        )
    }

    fun doInsert(cropToUse: GraphCrop?) {
        val vp = parseGraphViewport(viewportText).getOrElse {
            viewportError = it.message ?: "视口范围不合法"
            return
        }
        val current = runCatching { FunctionGraph.build(expressions, colors, vp) }.getOrElse {
            buildError = it.message ?: "函数表达式不合法"
            return
        }
        if (cropToUse != null) {
            runCatching { FunctionGraph.validateCrop(cropToUse) }.onFailure {
                buildError = it.message ?: "框选区域太小"
                return
            }
        }
        inserting = true
        onInsert(current, cropToUse) { ok ->
            inserting = false
            if (ok) onDismiss()
        }
    }

    MilkCenterPanel(
        title = "函数图像",
        subtitle = "1–6 条曲线 · 普通算式或 LaTeX",
        onDismiss = onDismiss,
        modifier = modifier.testTag("function-graph-panel"),
        maxWidth = 780.dp,
        maxHeight = 780.dp,
        footer = {
            if (crop != null) {
                MilkInlineAction(
                    label = "插入整图",
                    onClick = { doInsert(null) },
                    enabled = spec != null && buildError == null && !inserting,
                    tone = MilkInlineTone.NEUTRAL,
                )
                Spacer(Modifier.width(MilkSpace.sm))
            }
            Spacer(Modifier.weight(1f))
            MilkButton(
                label = "取消",
                onClick = onDismiss,
                variant = MilkButtonVariant.SECONDARY,
            )
            Spacer(Modifier.width(MilkSpace.sm))
            MilkButton(
                label = if (crop != null) "将选区加入笔记" else "将图像加入笔记",
                onClick = { doInsert(crop) },
                enabled = spec != null && buildError == null && viewportError == null && !inserting,
                busy = inserting,
                modifier = Modifier.testTag("function-graph-insert"),
            )
        },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(contentScroll)
                .testTag("function-graph-content"),
            verticalArrangement = Arrangement.spacedBy(MilkSpace.md),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MilkSectionLabel("函数", Modifier.weight(1f))
                MilkInlineAction(
                    label = "添加",
                    onClick = ::addExpression,
                    icon = MilkIcons.Add,
                    tone = MilkInlineTone.ACCENT,
                    enabled = expressions.size < FunctionGraph.MAX_CURVES,
                    modifier = Modifier.testTag("function-graph-add"),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                expressions.forEachIndexed { index, raw ->
                    val color = colors.getOrNull(index) ?: FunctionGraph.colorAt(index)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(MilkRadius.md))
                            .background(
                                if (index == selected) cs.primary.copy(alpha = 0.08f)
                                else Color.Transparent,
                            )
                            .clickable(role = Role.Button) { select(index) }
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                            .testTag("function-graph-row-$index"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(Color(color.toInt())),
                        )
                        Spacer(Modifier.width(10.dp))
                        Box(
                            Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState()),
                        ) {
                            LatexNativeFormula(
                                latex = raw.ifBlank { "\\square" },
                                displayMode = true,
                                fontSize = 16.sp,
                                color = cs.onSurface,
                            )
                        }
                        if (expressions.size > FunctionGraph.MIN_CURVES) {
                            Box(
                                Modifier
                                    .size(30.dp)
                                    .clip(RoundedCornerShape(MilkRadius.sm))
                                    .clickable(role = Role.Button) { removeAt(index) }
                                    .testTag("function-graph-remove-$index"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    MilkIcons.Close,
                                    contentDescription = "删除函数 ${index + 1}",
                                    tint = cs.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                }
            }

            MilkSectionLabel("颜色")
            FunctionGraphColorRow(
                colors = colors,
                selected = selected,
                onSelect = { color ->
                    colors = colors.toMutableList().also { it[selected] = color }
                },
            )

            MathQuillEditor(
                latex = expressions.getOrElse(selected) { "" },
                controller = mathQuillController,
                onLatexChange = ::updateSelectedLatex,
                onReady = { mathQuillReady = true },
                onError = { mathQuillReady = false },
            )
            Text(
                "MathQuill 格式化输入;按 / 生成分式,符号按钮在当前光标处插入",
                style = MilkText.caption,
                color = cs.onSurfaceVariant,
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                @Composable
                fun key(label: String, tag: String, symbol: String) {
                    MilkChip(
                        label = label,
                        selected = false,
                        onClick = { mathQuillController.symbol(symbol) },
                        enabled = mathQuillReady,
                        small = true,
                        role = Role.Button,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag(tag),
                    )
                }
                key("a/b", "function-graph-key-fraction", "frac")
                key("√", "function-graph-key-sqrt", "sqrt")
                key("x²", "function-graph-key-square", "square")
                key("π", "function-graph-key-pi", "pi")
                key("( )", "function-graph-key-parens", "parens")
                key("sin", "function-graph-key-sin", "sin")
                key("cos", "function-graph-key-cos", "cos")
                key("tan", "function-graph-key-tan", "tan")
                key("ln", "function-graph-key-ln", "ln")
                key("log", "function-graph-key-log", "log")
                key("|x|", "function-graph-key-abs", "abs")
                key("←", "function-graph-key-left", "left")
                key("→", "function-graph-key-right", "right")
                key("⌫", "function-graph-key-delete", "delete")
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                MilkSectionLabel("视口", Modifier.weight(1f))
                MilkInlineAction(
                    label = "恢复默认",
                    onClick = {
                        val vp = GraphViewport()
                        viewportText = listOf(
                            formatGraphViewportValue(vp.xMin),
                            formatGraphViewportValue(vp.xMax),
                            formatGraphViewportValue(vp.yMin),
                            formatGraphViewportValue(vp.yMax),
                        )
                    },
                    modifier = Modifier.testTag("function-graph-viewport-reset"),
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val labels = listOf("x min", "x max", "y min", "y max")
                labels.forEachIndexed { index, label ->
                    MilkTextField(
                        value = viewportText.getOrElse(index) { "" },
                        onValueChange = { value ->
                            viewportText = viewportText.toMutableList().also { it[index] = value }
                        },
                        label = label,
                        keyboardType = KeyboardType.Text,
                        mono = true,
                        modifier = Modifier
                            .width(126.dp)
                            .testTag("function-graph-viewport-$index"),
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                MilkSectionLabel("预览", Modifier.weight(1f))
                MilkChip(
                    label = if (cropMode) "拖拽框选" else "框选",
                    selected = cropMode,
                    onClick = {
                        cropMode = !cropMode
                        if (cropMode) {
                            crop = null
                            activeCrop = null
                        }
                    },
                    small = true,
                    role = Role.Button,
                    modifier = Modifier.testTag("function-graph-crop"),
                )
                if (crop != null) {
                    Spacer(Modifier.width(6.dp))
                    MilkInlineAction(
                        label = "重选",
                        onClick = {
                            cropMode = true
                            crop = null
                            activeCrop = null
                        },
                    )
                    Spacer(Modifier.width(4.dp))
                    MilkInlineAction(
                        label = "取消",
                        onClick = {
                            cropMode = false
                            crop = null
                            activeCrop = null
                        },
                    )
                }
            }

            val scrollHeight = with(LocalDensity.current) { contentScroll.viewportSize.toDp() }
            // 矮屏上为图外的滚动手势留出空间。
            val maxPreviewWidth = if (scrollHeight > 0.dp) {
                (scrollHeight - 48.dp).coerceAtLeast(scrollHeight / 2) * PREVIEW_ASPECT_RATIO
            } else Dp.Unspecified
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .widthIn(max = maxPreviewWidth)
                    .fillMaxWidth()
                    .aspectRatio(PREVIEW_ASPECT_RATIO)
                    .clip(RoundedCornerShape(MilkRadius.md))
                    .background(cs.surface)
                    .border(1.dp, cs.outline, RoundedCornerShape(MilkRadius.md))
                    .onSizeChanged { previewSize = it }
                    .then(
                        if (cropMode) {
                            Modifier.pointerInput(cropMode, previewSize) {
                                detectDragGestures(
                                    onDragStart = { offset ->
                                        val n = offset.toNormalized(previewSize)
                                        if (n != null) {
                                            dragStart = n
                                            activeCrop = GraphCrop.fromDrag(n.first, n.second, n.first, n.second)
                                        }
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        val start = dragStart ?: return@detectDragGestures
                                        val n = change.position.toNormalized(previewSize) ?: return@detectDragGestures
                                        activeCrop = GraphCrop.fromDrag(start.first, start.second, n.first, n.second)
                                    },
                                    onDragEnd = {
                                        val candidate = activeCrop
                                        dragStart = null
                                        if (candidate != null &&
                                            candidate.width >= 0.05 && candidate.height >= 0.05
                                        ) {
                                            crop = candidate
                                            cropMode = false
                                        } else {
                                            activeCrop = null
                                        }
                                    },
                                    onDragCancel = {
                                        dragStart = null
                                        activeCrop = null
                                    },
                                )
                            }
                        } else {
                            Modifier.pointerInput(previewSize) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    var viewport = parseGraphViewport(viewportText).getOrNull()
                                        ?: return@awaitEachGesture
                                    val plot = FunctionGraphRenderer.plotBounds(size.width.toFloat(), size.height.toFloat())
                                    val plotSize = Size(plot.width(), plot.height())
                                    val plotOrigin = Offset(plot.left, plot.top)
                                    var totalPan = Offset.Zero
                                    var totalZoom = 1f
                                    try {
                                        do {
                                            val event = awaitPointerEvent()
                                            if (event.changes.any { it.isConsumed }) break
                                            val pan = event.calculatePan()
                                            val zoom = event.calculateZoom()
                                            if (pan != Offset.Zero || zoom != 1f) {
                                                val anchor = event.calculateCentroid(useCurrent = false) - plotOrigin
                                                viewport = transformGraphViewport(viewport, plotSize, pan, zoom, anchor)
                                                if (!panning) {
                                                    totalPan += pan
                                                    totalZoom *= zoom
                                                    val zoomMotion = abs(1f - totalZoom) *
                                                        event.calculateCentroidSize(useCurrent = false)
                                                    val slop = viewConfiguration.touchSlop
                                                    panning = totalPan.getDistance() > slop || zoomMotion > slop
                                                }
                                                if (panning) {
                                                    viewportText = formatGraphViewportRange(viewport.xMin, viewport.xMax) +
                                                        formatGraphViewportRange(viewport.yMin, viewport.yMax)
                                                }
                                            }
                                            if (panning) {
                                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                                            }
                                        } while (event.changes.any { it.pressed })
                                    } finally {
                                        panning = false
                                    }
                                }
                            }
                        },
                    )
                    .semantics {
                        stateDescription = "viewport:" + viewportText.joinToString(",") +
                            "|panning:$panning|renders:$renderRevision|panRenders:$panRenderCount" +
                            "|raster:${preview?.width ?: 0}x${preview?.height ?: 0}"
                    }
                    .testTag("function-graph-preview"),
                contentAlignment = Alignment.Center,
            ) {
                val bitmap = preview
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "函数图像预览",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text("正在生成预览…", style = MilkText.caption, color = cs.onSurfaceVariant)
                }
                if (panning) {
                    Text(
                        "正在调整视图",
                        style = MilkText.caption,
                        color = cs.onSurface,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(8.dp)
                            .background(
                                cs.surface.copy(alpha = 0.88f),
                                RoundedCornerShape(MilkRadius.sm),
                            )
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                val shown = activeCrop ?: crop
                if (shown != null) {
                    androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
                        val left = (shown.left * size.width).toFloat()
                        val top = (shown.top * size.height).toFloat()
                        val right = (shown.right * size.width).toFloat()
                        val bottom = (shown.bottom * size.height).toFloat()
                        val scrim = Color.Black.copy(alpha = 0.18f)
                        drawRect(scrim, Offset(0f, 0f), Size(size.width, top))
                        drawRect(scrim, Offset(0f, bottom), Size(size.width, size.height - bottom))
                        drawRect(scrim, Offset(0f, top), Size(left, bottom - top))
                        drawRect(scrim, Offset(right, top), Size(size.width - right, bottom - top))
                        drawRect(
                            color = cs.primary,
                            topLeft = Offset(left, top),
                            size = Size(right - left, bottom - top),
                            style = Stroke(width = 2.dp.toPx()),
                        )
                    }
                }
            }
            if (crop != null) {
                Text(
                    "已选择区域;插入时只保留选区",
                    style = MilkText.caption,
                    color = cs.onSurfaceVariant,
                )
            }

            val error = viewportError ?: buildError
            if (error != null) {
                Text(error, style = MilkText.caption, color = cs.error)
            }
        }
    }
}

private fun Offset.toNormalized(size: IntSize): Pair<Double, Double>? {
    if (size.width <= 0 || size.height <= 0) return null
    val x = (x / size.width.toFloat()).coerceIn(0f, 1f).toDouble()
    val y = (y / size.height.toFloat()).coerceIn(0f, 1f).toDouble()
    return x to y
}

/**
 * 曲线颜色行:固定 6 色、44dp 命中区、统一间距。
 * 用 FlowRow 在窄屏自动换行,宁可多一行也不裁掉最后一颗。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FunctionGraphColorRow(
    colors: List<Long>,
    selected: Int,
    onSelect: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        FunctionGraph.palette.forEachIndexed { index, color ->
            InkColorDot(
                color = color,
                label = "曲线颜色 ${index + 1}",
                active = colors.getOrNull(selected) == color,
                modifier = Modifier.testTag("function-graph-color-$index"),
                onClick = { onSelect(color) },
            )
        }
    }
}

private data class PreviewRenderRequest(
    val spec: FunctionGraphSpec,
    val width: Int,
    val height: Int,
    val revision: Int,
    val panning: Boolean,
)

/**
 * 预览渲染版本:入队序号单调递增,渲染循环串行执行,
 * 只接受比已显示更新的结果 —— 拖动中连续出图,旧渲染也不会覆盖新预览。
 */
private class PreviewRenderQueue {
    private var issued = 0
    private var displayed = 0

    fun nextRevision(): Int = ++issued

    fun shouldDisplay(revision: Int): Boolean {
        if (revision <= displayed) return false
        displayed = revision
        return true
    }
}
