package com.milknote.app.ui.writer

import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.foundation.border
import com.milknote.app.ui.common.MilkAnchoredMenu
import com.milknote.app.ui.common.MilkIcons
import com.milknote.app.ui.common.MilkMenuDivider
import com.milknote.app.ui.common.MilkMenuRow
import com.milknote.app.ui.common.MilkPanelAction
import com.milknote.app.ui.common.milkGlassRim
import com.milknote.app.ui.common.softClickable
import com.milknote.app.ui.theme.HighlightYellowArgb
import com.milknote.app.ui.theme.InkBlackArgb
import com.milknote.app.ui.theme.InkBlueArgb
import com.milknote.app.ui.theme.InkGreenArgb
import com.milknote.app.ui.theme.InkRedArgb
import com.milknote.app.ui.theme.LocalMilkDark
import com.milknote.app.ui.theme.LocalMilkMotion
import com.milknote.app.ui.theme.MilkMotion
import com.milknote.app.ui.theme.MilkRadius
import com.milknote.app.ui.theme.MilkSpace
import com.milknote.app.ui.theme.MilkText
import com.milknote.app.ui.theme.PaperLight
import com.milknote.app.ui.theme.PillShape
import com.milknote.app.ui.writer.WriterMajorTool.BRUSH
import com.milknote.app.ui.writer.WriterMajorTool.ERASER
import com.milknote.app.ui.writer.WriterMajorTool.HIGHLIGHTER
import com.milknote.app.ui.writer.WriterMajorTool.LASER
import com.milknote.app.ui.writer.WriterMajorTool.READING
import com.milknote.app.ui.writer.WriterMajorTool.SHAPE
import com.milknote.ink.model.CardTextAlign
import com.milknote.ink.model.CardTextStyle
import com.milknote.ink.model.InkTool
import com.milknote.ink.model.LassoContent
import com.milknote.ink.model.LassoMode
import kotlin.math.abs
import kotlinx.coroutines.launch

internal val WriterMinorToolbarHeight = 48.dp
internal val WriterMinorBarThickness = 56.dp
internal val WriterChromeHeight = WriterMajorToolbarHeight

private val DockPadding = 4.dp
private val DockDividerSpace = MilkSpace.sm + 1.dp
private val DockHandleLength = 32.dp
private val DockMaxLength = 1040.dp
private val DockOptionsMaxLength = WriterMinorToolbarHeight * 8 + DockDividerSpace

/** 辅助栏停靠边(拖拽柄拖到哪边就吸附哪边) */
enum class MinorDock(val label: String) {
    TOP("上"), BOTTOM("下"), LEFT("左"), RIGHT("右");
}

/** 悬浮笔匣常驻六工具(其余工具收进「更多工具」溢出菜单) */
internal val dockCoreTools: List<WriterMajorTool> = listOf(BRUSH, HIGHLIGHTER, ERASER, SHAPE, LASER, READING)
internal val dockOverflowTools: List<WriterMajorTool> = listOf(
    WriterMajorTool.LASSO, WriterMajorTool.IMAGE, WriterMajorTool.TEXT,
    WriterMajorTool.DOODLE, WriterMajorTool.TAPE, WriterMajorTool.SNIP,
)

internal val writerShapeToolOrder = listOf(
    InkTool.LINE to "直线",
    InkTool.DASHED_LINE to "虚线",
    InkTool.ARROW to "箭头",
    InkTool.RECT to "矩形",
    InkTool.OVAL to "椭圆",
    InkTool.TRIANGLE to "三角形",
    InkTool.STAR to "星形",
    InkTool.POLYGON to "六边形",
)

/** 辅助栏内容条目(横/竖布局共用同一 LazyListScope DSL) */
private class MinorItems(
    val state: WriterUiState,
    val selectedTool: WriterMajorTool,
    val textStyle: CardTextStyle,
    val shapeTool: InkTool,
    val shapeColor: Long,
    val shapeWidth: Float,
    val onColor: (Long) -> Unit,
    val onColorDetail: (Int) -> Unit,
    val onWidth: (Float) -> Unit,
    val onEraserPreset: (String) -> Unit,
    val onLassoMode: (LassoMode) -> Unit,
    val onLassoFilter: (LassoContent) -> Unit,
    val onLassoSettings: () -> Unit,
    val onImage: () -> Unit,
    val onTextEditor: () -> Unit,
    val onTextStyle: (CardTextStyle) -> Unit,
    val onShapeTool: (InkTool) -> Unit,
    val onShapeColor: (Long) -> Unit,
    val onShapeWidth: (Float) -> Unit,
    val onStartShape: () -> Unit,
    val onSnip: () -> Unit,
    val onTape: (Int) -> Unit,
    val onMaterials: () -> Unit,
)

/** 四边保持单排，侧栏开合时沿停靠方向缩放笔匣的可用长度。 */
@Composable
internal fun WriterMinorToolbar(
    state: WriterUiState,
    selectedTool: WriterMajorTool,
    textStyle: CardTextStyle,
    shapeTool: InkTool,
    shapeColor: Long,
    shapeWidth: Float,
    dock: MinorDock,
    maxWidth: Dp,
    maxHeight: Dp = 600.dp,
    onDockDrag: ((dragged: Offset, handleCenter: Offset) -> Unit)? = null,
    onDockDrop: ((dragged: Offset, handleCenter: Offset) -> Unit)? = null,
    onDockCancel: (() -> Unit)? = null,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onCollapse: () -> Unit,
    onTool: (WriterMajorTool) -> Unit,
    onColor: (Long) -> Unit,
    onColorDetail: (Int) -> Unit = {},
    onWidth: (Float) -> Unit,
    onEraserPreset: (String) -> Unit,
    onLassoMode: (LassoMode) -> Unit,
    onLassoFilter: (LassoContent) -> Unit,
    onLassoSettings: () -> Unit,
    onImage: () -> Unit,
    onTextEditor: () -> Unit,
    onTextStyle: (CardTextStyle) -> Unit,
    onShapeTool: (InkTool) -> Unit,
    onShapeColor: (Long) -> Unit,
    onShapeWidth: (Float) -> Unit,
    onStartShape: () -> Unit,
    onSnip: () -> Unit,
    onTape: (Int) -> Unit,
    onMaterials: () -> Unit,
    onTune: () -> Unit,
) {
    val enabled = state.snip.phase == SnipPhase.IDLE
    val spec = writerMinorSpec(selectedTool, state.toolSettings)
    val items = MinorItems(
        state, selectedTool, textStyle, shapeTool, shapeColor, shapeWidth,
        onColor, onColorDetail, onWidth, onEraserPreset, onLassoMode, onLassoFilter, onLassoSettings,
        onImage, onTextEditor, onTextStyle, onShapeTool, onShapeColor,
        onShapeWidth, onStartShape, onSnip, onTape, onMaterials,
    )
    val listState = rememberLazyListState()
    val vertical = dock == MinorDock.LEFT || dock == MinorDock.RIGHT
    val eraserActive = spec.kind == WriterMinorKind.ERASER
    val tuneLabel = if (eraserActive) "橡皮设置" else "笔盒与参数"
    val reduced = LocalMilkMotion.current
    val dark = LocalMilkDark.current
    val scope = rememberCoroutineScope()
    var handleCenter by remember { mutableStateOf(Offset.Zero) }
    // 拖拽起点中心:随手指移动的偏移只进 graphicsLayer,不参与布局
    var dragStartCenter by remember { mutableStateOf(Offset.Zero) }
    var dragTotal by remember { mutableStateOf(Offset.Zero) }
    // 以 dock 为 key:停靠边变化时偏移实例同步重建为 0,形态切换不会残留旧位移
    val dragOffsetX = remember(dock) { Animatable(0f) }
    val dragOffsetY = remember(dock) { Animatable(0f) }
    val liftScale = remember { Animatable(1f) }
    var isDragging by remember { mutableStateOf(false) }

    fun settleBack(velocityX: Float = 0f, velocityY: Float = 0f) {
        scope.launch {
            if (reduced) {
                liftScale.snapTo(1f)
                dragOffsetX.snapTo(0f)
                dragOffsetY.snapTo(0f)
            } else {
                launch {
                    liftScale.animateTo(1f, tween(MilkMotion.press, easing = MilkMotion.EaseOut))
                }
                launch {
                    dragOffsetX.animateTo(
                        0f,
                        MilkMotion.momentumSpring(),
                        initialVelocity = velocityX,
                    )
                }
                launch {
                    dragOffsetY.animateTo(
                        0f,
                        MilkMotion.momentumSpring(),
                        initialVelocity = velocityY,
                    )
                }
            }
        }
    }

    val dragModifier = if (onDockDrop != null) {
        Modifier.pointerInput(dock, reduced) {
            val velocityTracker = VelocityTracker()
            detectDragGestures(
                onDragStart = { pos ->
                    dragTotal = Offset.Zero
                    dragStartCenter = handleCenter
                    velocityTracker.resetTracking()
                    velocityTracker.addPosition(SystemClock.uptimeMillis(), pos)
                    isDragging = true
                    if (!reduced) {
                        scope.launch {
                            liftScale.animateTo(
                                1.02f,
                                tween(MilkMotion.press, easing = MilkMotion.EaseOut),
                            )
                        }
                    }
                },
                onDrag = { change, amount ->
                    change.consume()
                    dragTotal += amount
                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                    // 纯 GPU 平移:1:1 跟手,绝不触发布局重排
                    scope.launch {
                        dragOffsetX.snapTo(dragTotal.x)
                        dragOffsetY.snapTo(dragTotal.y)
                    }
                    onDockDrag?.invoke(dragTotal, dragStartCenter)
                },
                onDragEnd = {
                    val velocity = velocityTracker.calculateVelocity()
                    // 苹果动量投影:松手位置 + 继续滑行距离 → 交给屏幕决定最近停靠边
                    val projected = Offset(
                        dragTotal.x + MilkMotion.project(velocity.x, 0.992f),
                        dragTotal.y + MilkMotion.project(velocity.y, 0.992f),
                    )
                    onDockDrop?.invoke(projected, dragStartCenter)
                    isDragging = false
                    settleBack(velocity.x, velocity.y)
                },
                onDragCancel = {
                    isDragging = false
                    onDockCancel?.invoke()
                    settleBack()
                },
            )
        }
    } else Modifier
    val rimElevation by animateDpAsState(
        targetValue = if (isDragging) 10.dp else 4.dp,
        animationSpec = if (reduced) snap() else tween(MilkMotion.press, easing = MilkMotion.EaseOut),
        label = "dockRimElevation",
    )
    val dockLayer = Modifier.graphicsLayer {
        translationX = dragOffsetX.value
        translationY = dragOffsetY.value
        scaleX = liftScale.value
        scaleY = liftScale.value
    }

    val handle: @Composable () -> Unit = {
        Box(
            Modifier
                .size(dockSize(vertical, DockHandleLength, WriterMinorToolbarHeight))
                .onGloballyPositioned {
                    handleCenter = it.positionInRoot() + Offset(it.size.width / 2f, it.size.height / 2f)
                }
                .then(dragModifier)
                .testTag("writer-dock-handle"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                MilkIcons.GripDots,
                "拖动停靠笔匣",
                Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    val cs = MaterialTheme.colorScheme
    val dockConstraints = if (vertical) Modifier.heightIn(max = maxHeight) else Modifier.widthIn(max = maxWidth)
    BoxWithConstraints(dockConstraints) {
        val availableLength = if (vertical) this.maxHeight else this.maxWidth
        val length = availableLength.coerceAtMost(DockMaxLength)
        val innerLength = (length - DockPadding * 2).coerceAtLeast(0.dp)
        val shape = if (vertical) RoundedCornerShape(MilkRadius.xl) else PillShape
        val divider = cs.onSurface.copy(alpha = if (dark) 0.16f else 0.12f)
        val showHandle = innerLength >= DockHandleLength + WriterMinorToolbarHeight
        val handleLength = if (showHandle) DockHandleLength else 0.dp
        val groupLength = (innerLength - handleLength - WriterMinorToolbarHeight).coerceAtLeast(0.dp)
        val showOptions = groupLength >= WriterMinorToolbarHeight * 2 + DockDividerSpace
        val sharedLength = if (showOptions) groupLength - DockDividerSpace else groupLength
        val optionsLength = if (showOptions) {
            // Keep a full tool target beside the scrolling options at the narrowest widths.
            (sharedLength * 0.60f).coerceIn(
                WriterMinorToolbarHeight, minOf(DockOptionsMaxLength, sharedLength - WriterMinorToolbarHeight),
            )
        } else 0.dp
        val toolsLength = WriterMinorToolbarHeight * (dockCoreTools.size + 2) + DockDividerSpace
        val primaryAndTrailingSpace = sharedLength - optionsLength
        val primarySpace = minOf(primaryAndTrailingSpace, toolsLength)
        val trailingSpace = primaryAndTrailingSpace - primarySpace
        val trailingSlots = ((trailingSpace - DockDividerSpace).coerceAtLeast(0.dp) / WriterMinorToolbarHeight).toInt().coerceAtMost(3)
        val inlineTune = trailingSlots >= 1
        val inlineCollapse = trailingSlots >= 2
        val inlineSnip = trailingSlots == 3
        val scrollPrimary = primarySpace < toolsLength
        val primarySlots = (primarySpace / WriterMinorToolbarHeight).toInt()
        val primaryViewportLength = WriterMinorToolbarHeight * primarySlots
        val primaryState = rememberLazyListState(initialFirstVisibleItemIndex = 2)
        LaunchedEffect(selectedTool, vertical) { listState.scrollToItem(0) }

        val undo: @Composable () -> Unit = {
            DockIcon(MilkIcons.Undo, "撤销", state.canUndo && enabled, false, onUndo, "writer-undo")
        }
        val redo: @Composable () -> Unit = {
            DockIcon(MilkIcons.Redo, "重做", state.canRedo && enabled, false, onRedo, "writer-redo")
        }
        val toolButton: @Composable (WriterMajorTool) -> Unit = { tool ->
            val active = tool == selectedTool
            if (tool in listOf(BRUSH, HIGHLIGHTER, WriterMajorTool.DOODLE, LASER)) {
                val inkTool = writerInkTool(tool, state.toolSettings)
                val inkColor = state.toolSettings.configs[inkTool]?.color ?: state.tool.color
                val bodyTint by animateColorAsState(
                    targetValue = if (active) cs.primary else cs.onSurfaceVariant,
                    animationSpec = if (reduced) snap() else MilkMotion.colorSpec(),
                    label = "dockPenBodyTint",
                )
                WriterControl(
                    label = tool.label,
                    enabled = enabled,
                    active = active,
                    tag = "writer-major-tool-${tool.id}",
                    onClick = { onTool(tool) },
                    selectedSemantics = active,
                ) {
                    RealPenIcon(
                        tool = inkTool,
                        color = inkColor,
                        enabled = enabled,
                        modifier = Modifier.size(20.dp),
                        bodyTint = bodyTint,
                    )
                }
            } else {
                DockIcon(
                    dockToolIcon(tool, state.toolSettings.currentTool), tool.label, enabled, active,
                    { onTool(tool) }, "writer-major-tool-${tool.id}", selectableControl = true,
                )
            }
        }

        val options: @Composable () -> Unit = {
            val modifier = Modifier
                .size(dockSize(vertical, optionsLength.coerceAtLeast(0.dp), WriterMinorToolbarHeight))
                .testTag("writer-minor-tools")
                .semantics { contentDescription = "笔匣选项" }
            DockList(vertical, listState, modifier) {
                minorToolItems(items, enabled, spec, vertical, optionsLength)
            }
        }
        val tune: @Composable () -> Unit = {
            DockIcon(MilkIcons.Sliders, tuneLabel, true, false, onTune, "writer-tune")
        }
        DockStrip(
            vertical = vertical,
            modifier = Modifier
                .size(dockSize(vertical, length, WriterMinorBarThickness))
                .then(dockLayer)
                .milkGlassRim(shape, dark, rimElevation)
                .padding(DockPadding)
                .testTag("writer-dock")
                .semantics { contentDescription = "书写页悬浮笔匣" },
        ) {
            if (showHandle) handle()
            if (scrollPrimary) {
                if (primarySlots > 0) {
                    DockList(
                        vertical, primaryState,
                        Modifier
                            .size(dockSize(vertical, primaryViewportLength, WriterMinorToolbarHeight))
                            .testTag("writer-dock-primary-scroll"),
                    ) {
                        item(key = "undo") { undo() }
                        item(key = "redo") {
                            Box {
                                redo()
                                Box(
                                    Modifier.align(if (vertical) Alignment.BottomCenter else Alignment.CenterEnd)
                                        .size(dockSize(vertical, 1.dp, 18.dp))
                                        .background(divider),
                                )
                            }
                        }
                        items(dockCoreTools.size, key = { dockCoreTools[it].id }) { toolButton(dockCoreTools[it]) }
                    }
                }
                Spacer(Modifier.size(dockSize(vertical, primarySpace - primaryViewportLength, 1.dp)))
            } else {
                undo()
                redo()
                DockDivider(vertical)
                dockCoreTools.forEach { toolButton(it) }
            }
            val activeInMore = selectedTool in dockOverflowTools ||
                (scrollPrimary && (primarySlots == 0 || primaryState.layoutInfo.visibleItemsInfo.none { it.key == selectedTool.id }))
            DockMore(
                dock = dock,
                tools = (if (scrollPrimary) dockCoreTools else emptyList()) + dockOverflowTools,
                selectedTool = selectedTool,
                activeInMore = activeInMore,
                currentInkTool = state.toolSettings.currentTool,
                enabled = enabled,
                onTool = onTool,
                history = if (scrollPrimary) listOf(
                    MilkPanelAction("撤销", onClick = onUndo, icon = MilkIcons.Undo, enabled = state.canUndo && enabled),
                    MilkPanelAction("重做", onClick = onRedo, icon = MilkIcons.Redo, enabled = state.canRedo && enabled),
                ) else emptyList(),
                onSnip = onSnip.takeUnless { inlineSnip },
                onCollapse = onCollapse.takeUnless { inlineCollapse },
                tuneLabel = tuneLabel,
                onTune = onTune.takeUnless { inlineTune },
            )
            if (showOptions) {
                DockDivider(vertical)
                options()
            }
            if (inlineTune) {
                DockDivider(vertical)
                tune()
            }
            if (inlineSnip) DockIcon(MilkIcons.SnipSpark, "框选提问", enabled, false, onSnip, "writer-snip", accent = true)
            if (inlineCollapse) DockIcon(MilkIcons.ChevronUp, "收起笔匣", true, false, onCollapse, "writer-collapse-minor")
        }
    }
}

private fun dockSize(vertical: Boolean, length: Dp, thickness: Dp) =
    if (vertical) DpSize(thickness, length) else DpSize(length, thickness)

@Composable
private fun DockList(vertical: Boolean, state: LazyListState, modifier: Modifier, content: LazyListScope.() -> Unit) {
    val fling = rememberSnapFlingBehavior(state, snapPosition = SnapPosition.Start)
    if (vertical) {
        LazyColumn(state = state, modifier = modifier, flingBehavior = fling,
            horizontalAlignment = Alignment.CenterHorizontally, content = content)
    } else {
        LazyRow(state = state, modifier = modifier, flingBehavior = fling,
            verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

@Composable
private fun DockStrip(vertical: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    if (vertical) {
        Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) { content() }
    } else {
        Row(modifier, verticalAlignment = Alignment.CenterVertically) { content() }
    }
}

@Composable
private fun DockMore(
    dock: MinorDock,
    tools: List<WriterMajorTool>,
    selectedTool: WriterMajorTool,
    activeInMore: Boolean,
    currentInkTool: InkTool,
    enabled: Boolean,
    onTool: (WriterMajorTool) -> Unit,
    history: List<MilkPanelAction>,
    onSnip: (() -> Unit)?,
    onCollapse: (() -> Unit)?,
    tuneLabel: String,
    onTune: (() -> Unit)?,
) {
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(enabled) { if (!enabled) expanded = false }
    val menuOrigin = when (dock) {
        MinorDock.BOTTOM -> TransformOrigin(1f, 1f)
        MinorDock.LEFT -> TransformOrigin(0f, 0f)
        MinorDock.TOP, MinorDock.RIGHT -> TransformOrigin(1f, 0f)
    }
    Box {
        DockIcon(
            MilkIcons.MoreDots, "更多工具", enabled, activeInMore,
            { expanded = true }, "writer-major-tool-more", selectableControl = true,
        )
        MilkAnchoredMenu(
            expanded, onDismiss = { expanded = false },
            anchorHeight = WriterMinorToolbarHeight, minWidth = 176.dp,
            origin = menuOrigin,
            scrollable = true,
        ) {
            history.forEach { action ->
                MilkMenuRow(action.copy(onClick = {
                    expanded = false
                    action.onClick()
                }))
            }
            if (history.isNotEmpty()) MilkMenuDivider()
            tools.forEach { tool ->
                MilkMenuRow(
                    MilkPanelAction(tool.label, onClick = {
                        expanded = false
                        onTool(tool)
                    }, icon = dockToolIcon(tool, currentInkTool)),
                    selected = selectedTool == tool,
                )
            }
            if (onTune != null) {
                MilkMenuRow(MilkPanelAction(tuneLabel, icon = MilkIcons.Sliders, onClick = {
                    expanded = false
                    onTune()
                }))
            }
            if (onSnip != null) {
                MilkMenuRow(MilkPanelAction("框选提问", icon = MilkIcons.SnipSpark, onClick = {
                    expanded = false
                    onSnip()
                }))
            }
            if (onCollapse != null) {
                MilkMenuRow(MilkPanelAction("收起笔匣", icon = MilkIcons.ChevronUp, onClick = {
                    expanded = false
                    onCollapse()
                }))
            }
        }
    }
}

private fun dockToolIcon(tool: WriterMajorTool, currentInkTool: InkTool = InkTool.PEN): ImageVector = when (tool) {
    BRUSH -> if (currentInkTool == InkTool.BALL) MilkIcons.BallpointPen else MilkIcons.FountainPen
    HIGHLIGHTER -> MilkIcons.Highlighter
    ERASER -> MilkIcons.Eraser
    SHAPE -> MilkIcons.Shapes
    LASER -> MilkIcons.LaserPointer
    READING -> MilkIcons.HandPan
    WriterMajorTool.LASSO -> MilkIcons.Lasso
    WriterMajorTool.IMAGE -> MilkIcons.Image
    WriterMajorTool.TEXT -> MilkIcons.TextBox
    WriterMajorTool.DOODLE -> MilkIcons.PatternBrush
    WriterMajorTool.SNIP -> MilkIcons.SnipExtract
    WriterMajorTool.TAPE -> MilkIcons.WashiTape
}

@Composable
private fun DockIcon(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    active: Boolean,
    onClick: () -> Unit,
    tag: String,
    accent: Boolean = false,
    selectableControl: Boolean = active,
) {
    val cs = MaterialTheme.colorScheme
    val reduced = LocalMilkMotion.current
    val tint by animateColorAsState(
        targetValue = if (active || accent) cs.primary else cs.onSurfaceVariant,
        animationSpec = if (reduced) snap() else MilkMotion.colorSpec(),
        label = "dockIconTint",
    )
    WriterControl(
        label, enabled, active, tag, onClick,
        selectedSemantics = active.takeIf { selectableControl },
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = tint)
    }
}

@Composable
private fun DockDivider(vertical: Boolean) {
    val color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (LocalMilkDark.current) 0.16f else 0.12f)
    Box(
        Modifier
            .then(if (vertical) Modifier.padding(vertical = MilkSpace.sm / 2) else Modifier.padding(horizontal = MilkSpace.sm / 2))
            .size(dockSize(vertical, 1.dp, 18.dp))
            .background(color),
    )
}

private fun LazyListScope.minorToolItems(
    items: MinorItems,
    enabled: Boolean,
    spec: WriterMinorSpec,
    vertical: Boolean,
    optionsLength: Dp,
) {
    val state = items.state
    when (spec.kind) {
        WriterMinorKind.PEN, WriterMinorKind.HIGHLIGHTER, WriterMinorKind.LASER -> {
            val colorsLength = WriterMinorToolbarHeight * spec.colors.size
            val remaining = optionsLength - WriterMinorToolbarHeight * spec.widths.size - DockDividerSpace
            if (spec.widths.isNotEmpty() && remaining >= WriterMinorToolbarHeight && remaining < colorsLength) {
                val visibleSlots = (remaining / WriterMinorToolbarHeight).toInt()
                item(key = "palette") {
                    val scroll = rememberScrollState()
                    DockStrip(
                        vertical,
                        Modifier.size(dockSize(vertical, WriterMinorToolbarHeight * visibleSlots, WriterMinorToolbarHeight))
                            .then(if (vertical) Modifier.verticalScroll(scroll) else Modifier.horizontalScroll(scroll)),
                    ) {
                        spec.colors.indices.forEach { InkPaletteSlot(items, spec, it, enabled) }
                    }
                }
            } else {
                items(spec.colors.size, key = { "color-$it" }) { index -> InkPaletteSlot(items, spec, index, enabled) }
            }
            if (spec.widths.isNotEmpty()) {
                if (spec.colors.isNotEmpty()) item(key = "colors-widths") { DockDivider(vertical) }
                items(spec.widths.size, key = { "width-$it" }) { index ->
                    val width = spec.widths[index]
                    MinorWidthDot(
                        widthMm = width,
                        label = "笔触 ${index + 1}，$width mm",
                        selected = spec.widths.indexOf(state.tool.baseWidthMm) == index,
                        enabled = enabled,
                        tag = "writer-minor-width-$index",
                        onClick = { items.onWidth(width) },
                    )
                }
            }
        }
        WriterMinorKind.ERASER -> {
            val presets = state.toolSettings.eraserPresets
            val equipped = presets.equipped
            items(equipped.size, key = { "eraser-${equipped[it].id}" }) { index ->
                val preset = equipped[index]
                EraserPresetButton(preset, index, preset.id == presets.selectedId, enabled, items.onEraserPreset)
            }
        }
        WriterMinorKind.LASSO -> {
            item(key = "lasso-free") {
                DockIcon(MilkIcons.Lasso, "自由套索", enabled, state.lassoMode == LassoMode.FREEHAND,
                    { items.onLassoMode(LassoMode.FREEHAND) }, "writer-lasso-free")
            }
            item(key = "lasso-rect") {
                DockIcon(MilkIcons.LassoRect, "矩形套索", enabled, state.lassoMode == LassoMode.RECTANGLE,
                    { items.onLassoMode(LassoMode.RECTANGLE) }, "writer-lasso-rect")
            }
            LassoContent.entries.forEach { filter ->
                item(key = "lasso-filter-${filter.name}") {
                    DockIcon(
                        lassoFilterIcon(filter),
                        "${filter.label}筛选",
                        enabled,
                        filter in state.lassoFilters,
                        { items.onLassoFilter(filter) },
                        "writer-lasso-filter-${filter.name.lowercase()}",
                    )
                }
            }
            item(key = "lasso-settings") {
                DockIcon(MilkIcons.MoreDots, "套索筛选说明", enabled, false, items.onLassoSettings, "writer-lasso-filter")
            }
        }
        WriterMinorKind.IMAGE -> {
            item(key = "choose-image") {
                if (vertical) {
                    DockIcon(MilkIcons.Add, "选择图片", enabled, false, items.onImage, "writer-choose-image")
                } else {
                    MinorTextAction("选择图片", false, enabled, items.onImage, "writer-choose-image")
                }
            }
            item(key = "recent-image") {
                DockIcon(MilkIcons.Image, "最近图片", enabled, false, items.onImage, "writer-recent-images")
            }
        }
        WriterMinorKind.TEXT -> {
            item(key = "text-input") {
                DockIcon(MilkIcons.TextBox, "输入文字", enabled, false, items.onTextEditor, "writer-text-input")
            }
            item(key = "text-colors") { DockDivider(vertical) }
            items(5, key = { "text-color-$it" }) { index ->
                val color = listOf(InkBlackArgb, InkRedArgb, HighlightYellowArgb, InkBlueArgb, InkGreenArgb)[index]
                InkColorDot(
                    color = color,
                    label = "文字颜色 ${index + 1}",
                    active = items.textStyle.colorArgb == color,
                    enabled = enabled,
                    modifier = Modifier.size(WriterMinorToolbarHeight).testTag("writer-text-color-$index"),
                    onClick = { items.onTextStyle(items.textStyle.copy(colorArgb = color)) },
                )
            }
            item(key = "text-colors-sizes") { DockDivider(vertical) }
            items(4, key = { "font-$it" }) { index ->
                val size = listOf(16f, 24f, 36f, 48f)[index]
                MinorTextAction("${size.toInt()}", items.textStyle.fontSizePx == size, enabled,
                    { items.onTextStyle(items.textStyle.copy(fontSizePx = size)) }, "writer-text-size-$index")
            }
            val aligns = listOf(CardTextAlign.START, CardTextAlign.CENTER, CardTextAlign.END)
            val alignIcons = listOf(MilkIcons.AlignLeft, MilkIcons.AlignCenter, MilkIcons.AlignRight)
            aligns.forEachIndexed { index, align ->
                item(key = "align-$index") {
                    DockIcon(alignIcons[index], listOf("左对齐", "居中", "右对齐")[index], enabled,
                        items.textStyle.align == align, { items.onTextStyle(items.textStyle.copy(align = align)) }, "writer-text-align-$index")
                }
            }
            item(key = "bold") {
                DockIcon(MilkIcons.FormatBold, "粗体", enabled, items.textStyle.bold,
                    { items.onTextStyle(items.textStyle.copy(bold = !items.textStyle.bold)) }, "writer-text-bold")
            }
            item(key = "italic") {
                DockIcon(MilkIcons.FormatItalic, "斜体", enabled, items.textStyle.italic,
                    { items.onTextStyle(items.textStyle.copy(italic = !items.textStyle.italic)) }, "writer-text-italic")
            }
            item(key = "underline") {
                DockIcon(MilkIcons.FormatUnderline, "下划线", enabled, items.textStyle.underline,
                    { items.onTextStyle(items.textStyle.copy(underline = !items.textStyle.underline)) }, "writer-text-underline")
            }
            item(key = "strike") {
                DockIcon(MilkIcons.FormatStrikethrough, "删除线", enabled, items.textStyle.strikethrough,
                    { items.onTextStyle(items.textStyle.copy(strikethrough = !items.textStyle.strikethrough)) }, "writer-text-strike")
            }
        }
        WriterMinorKind.SHAPE -> {
            items(writerShapeToolOrder.size, key = { "shape-$it" }) { index ->
                val (tool, label) = writerShapeToolOrder[index]
                DockIcon(shapeIcon(tool), label, enabled, items.shapeTool == tool,
                    { items.onShapeTool(tool) }, "writer-shape-$index")
            }
            item(key = "shape-colors") { DockDivider(vertical) }
            items(4, key = { "shape-color-$it" }) { index ->
                val color = listOf(InkBlackArgb, InkBlueArgb, InkRedArgb, InkGreenArgb)[index]
                InkColorDot(color, "图形颜色 ${index + 1}", items.shapeColor == color, enabled,
                    modifier = Modifier.size(WriterMinorToolbarHeight).testTag("writer-shape-color-$index"),
                    onClick = { items.onShapeColor(color) })
            }
            item(key = "shape-colors-widths") { DockDivider(vertical) }
            items(3, key = { "shape-width-$it" }) { index ->
                val width = listOf(0.4f, 0.7f, 1.2f)[index]
                MinorWidthDot(width, "图形描边 ${index + 1}，$width mm",
                    abs(items.shapeWidth - width) < 0.05f, enabled, { items.onShapeWidth(width) }, "writer-shape-width-$index")
            }
            item(key = "start-shape") {
                if (vertical) {
                    DockIcon(MilkIcons.Check, "绘制", enabled, true, items.onStartShape, "writer-start-shape")
                } else {
                    MinorTextAction("绘制", true, enabled, items.onStartShape, "writer-start-shape")
                }
            }
        }
        WriterMinorKind.SNIP -> {
            item(key = "start-snip") {
                if (vertical) {
                    DockIcon(MilkIcons.SnipExtract, "圈选摘取", enabled, false, items.onSnip, "writer-start-snip")
                } else {
                    MinorTextAction("圈选摘取", false, enabled, items.onSnip, "writer-start-snip")
                }
            }
        }
        WriterMinorKind.TAPE -> {
            items(4, key = { "tape-$it" }) { index ->
                TapeSwatch(index, enabled, { items.onTape(index) }, "writer-tape-$index")
            }
            item(key = "tape-library") {
                DockIcon(MilkIcons.Add, "胶带素材库", enabled, false, items.onMaterials, "writer-tape-library")
            }
        }
        WriterMinorKind.READING -> Unit
    }
}

@Composable
private fun InkPaletteSlot(items: MinorItems, spec: WriterMinorSpec, index: Int, enabled: Boolean) {
    val color = spec.colors[index]
    val active = items.state.tool.color == color
    InkColorDot(
        color = color,
        label = "${items.selectedTool.label}颜色 ${index + 1}",
        active = active,
        enabled = enabled,
        modifier = Modifier.size(WriterMinorToolbarHeight).testTag("writer-minor-color-$index"),
        onClickLabel = if (active) "精细调色" else null,
        onClick = { if (active) items.onColorDetail(index) else items.onColor(color) },
    )
}

@Composable
private fun EraserPresetButton(
    preset: EraserPreset,
    index: Int,
    selected: Boolean,
    enabled: Boolean,
    onSelect: (String) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val label = "${toolSizeText(preset.diameterMm)} mm"
    val circleColor = if (selected) Color.Black else Color(0xFF707070)
    val previewDiameter = (4f + 2f * preset.diameterMm).dp
    WriterControl("橡皮直径 $label", enabled, selected, "writer-eraser-width-$index", { onSelect(preset.id) }) {
        val swatch = if (LocalMilkDark.current) {
            Modifier
                .background(PaperLight, CircleShape)
                .border(1.dp, if (selected) cs.primary else cs.outline, CircleShape)
        } else Modifier
        Box(Modifier.size(34.dp).then(swatch), contentAlignment = Alignment.Center) {
            Box(Modifier.size(previewDiameter).background(circleColor, CircleShape))
        }
    }
}

private fun lassoFilterIcon(filter: LassoContent): ImageVector = when (filter) {
    LassoContent.INK -> MilkIcons.InkStroke
    LassoContent.SHAPE -> MilkIcons.Shapes
    LassoContent.IMAGE -> MilkIcons.Image
    LassoContent.TEXT -> MilkIcons.TextBox
    LassoContent.DOODLE -> MilkIcons.PatternBrush
    LassoContent.TAPE -> MilkIcons.WashiTape
    LassoContent.STICKER -> MilkIcons.Sticker
    LassoContent.MEDIA -> MilkIcons.MediaPlay
}

private fun shapeIcon(tool: InkTool): ImageVector = when (tool) {
    InkTool.LINE -> MilkIcons.ShapeLine
    InkTool.DASHED_LINE -> MilkIcons.ShapeDashedLine
    InkTool.ARROW -> MilkIcons.ShapeArrow
    InkTool.RECT -> MilkIcons.ShapeRect
    InkTool.OVAL -> MilkIcons.ShapeOval
    InkTool.TRIANGLE -> MilkIcons.ShapeTriangle
    InkTool.STAR -> MilkIcons.ShapeStar
    else -> MilkIcons.ShapeHexagon
}

@Composable
private fun MinorTextAction(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    tag: String,
) {
    val cs = MaterialTheme.colorScheme
    val reduced = LocalMilkMotion.current
    val container by animateColorAsState(
        if (selected) cs.primary.copy(alpha = 0.14f) else Color.Transparent,
        if (reduced) snap() else MilkMotion.colorSpec(), label = "minorActionBg",
    )
    val fg by animateColorAsState(
        if (selected) cs.primary else cs.onSurfaceVariant,
        if (reduced) snap() else MilkMotion.colorSpec(), label = "minorActionFg",
    )
    Box(
        Modifier
            .defaultMinSize(minWidth = 44.dp, minHeight = WriterMinorToolbarHeight)
            .clip(PillShape)
            .softClickable(enabled = enabled, onClick = onClick)
            .testTag(tag)
            .semantics { contentDescription = label }
            .padding(horizontal = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .height(34.dp)
                .clip(PillShape)
                .background(container)
                .padding(horizontal = MilkSpace.sm),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label,
                style = MilkText.label,
                color = fg,
                maxLines = 1,
            )
        }
    }
}

/** 预览线宽与档位的毫米值成比例，保留一个可辨认的最小线宽。 */
@Composable
private fun MinorWidthDot(
    widthMm: Float,
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    tag: String,
) {
    val cs = MaterialTheme.colorScheme
    WriterControl(label, enabled, selected, tag, onClick) {
        Box(
            Modifier
                .width(19.dp)
                .height((widthMm * 4.2f).dp.coerceIn(0.8.dp, 22.dp))
                .background(if (selected) cs.primary else cs.onSurfaceVariant, PillShape),
        )
    }
}

@Composable
private fun TapeSwatch(index: Int, enabled: Boolean, onClick: () -> Unit, tag: String) {
    val colors = listOf(0xFFD9C7A7, 0xFFA8D8EA, 0xFFF2B8C6, 0xFFC7B9E8)
    val shape = RoundedCornerShape(MilkRadius.xs)
    Box(
        Modifier
            .size(44.dp, WriterMinorToolbarHeight)
            .clip(RoundedCornerShape(MilkRadius.sm))
            .softClickable(enabled = enabled, onClick = onClick)
            .testTag(tag)
            .semantics { contentDescription = "胶带样式 ${index + 1}" },
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.Canvas(
            Modifier
                .width(28.dp)
                .height(18.dp)
                .clip(shape)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f), shape),
        ) {
            drawRect(Color(colors[index]))
            val step = 7.dp.toPx()
            var x = -size.height
            while (x < size.width) {
                drawLine(
                    Color.White.copy(alpha = 0.65f),
                    Offset(x, size.height),
                    Offset(x + size.height, 0f),
                    strokeWidth = 1.5.dp.toPx(),
                )
                x += step
            }
        }
    }
}
