package com.milknote.app.ui.writer

import androidx.compose.animation.AnimatedVisibility
import kotlinx.coroutines.delay
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.milknote.app.ui.common.MilkIcons
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.milknote.app.di.ServiceLocator
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import com.milknote.app.ui.agent.AgentDrawerHost
import com.milknote.app.ui.agent.SnipOverlay
import com.milknote.app.ui.cards.CardsViewModel
import com.milknote.app.ui.common.MilkActionPanel
import com.milknote.app.ui.common.MilkConfirmDialog
import com.milknote.app.ui.common.MilkPanelAction
import com.milknote.app.ui.common.MilkToast
import com.milknote.app.ui.common.milkEdgeHairline
import com.milknote.app.ui.common.milkGlassRim
import com.milknote.app.ui.common.softClickable
import com.milknote.app.ui.common.softShadow
import com.milknote.app.ui.theme.LocalMilkCanvas
import com.milknote.app.ui.theme.LocalMilkWriterPaper
import com.milknote.app.ui.theme.LocalMilkDark
import com.milknote.app.ui.theme.LocalMilkMotion
import com.milknote.app.ui.theme.MilkMotion
import com.milknote.app.ui.theme.MilkRadius
import com.milknote.app.ui.theme.MilkText
import com.milknote.app.ui.theme.OverlayBorderDark
import com.milknote.app.ui.theme.OverlayErrorDark
import com.milknote.app.ui.theme.OverlayMuted
import com.milknote.app.ui.theme.OverlaySurfaceDark
import com.milknote.app.ui.theme.OverlaySurfaceLight
import com.milknote.app.ui.theme.OverlayText
import com.milknote.app.ui.theme.PillShape
import com.milknote.device.pen.PenAction
import com.milknote.ink.input.InkAction
import com.milknote.ink.input.PenHoldAction
import com.milknote.ink.model.InkTool
import com.milknote.ink.model.MediaElement
import com.milknote.ink.render.InkSurfaceView
import com.milknote.notes.storage.PageInsertPosition

/** 书写页：固定纸面坐标 + P016 两级 chrome + 覆盖式页面/摘取栏。 */
@Composable
fun WriterScreen(
    vm: WriterViewModel,
    cardsVm: CardsViewModel,
    dark: Boolean,
    onBack: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenPalette: () -> Unit = {},
    onOpenSettings: (page: String) -> Unit = {},
    onOpenExport: () -> Unit = {},
) {
    val state by vm.state.collectAsState()
    val thumbs by vm.thumbs.collectAsState()
    val penPresets by vm.penPresets.collectAsState()
    val appSettings by ServiceLocator.appSettings.flow.collectAsState(initial = com.milknote.app.ui.settings.AppSettings())
    val battery by ServiceLocator.penBattery.level.collectAsState()
    val batterySource by ServiceLocator.penBattery.sourceName.collectAsState()
    val penConnected = batterySource != null || battery >= 0   // GATT 已连笔 → 手指不写
    // Agent 顶栏按钮状态(A-16):只订阅派生布尔流,流式 token 不触发书写页重组
    val agentDrawerOpen by remember {
        ServiceLocator.agentController.state.map { it.drawerOpen }.distinctUntilChanged()
    }.collectAsState(false)
    val agentBusy by remember {
        ServiceLocator.agentController.state.map {
            it.phase == com.milknote.agent.AgentMessage.Phase.STREAMING ||
                it.phase == com.milknote.agent.AgentMessage.Phase.SENDING
        }.distinctUntilChanged()
    }.collectAsState(false)
    // 专注模式(F-07):chrome 以「同尺寸背景占位」退出,纸张 bounds/坐标严格不变
    var focusMode by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var hasOpenedBilibili by remember { mutableStateOf(false) }
    if (state.bilibili.open && !hasOpenedBilibili) SideEffect { hasOpenedBilibili = true }
    var toast by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        vm.toasts.collect { toast = it.text }
    }

    // 笔键接管兜底:应用内更新(PackageInstaller)会清掉 adb 授予的
    // WRITE_SECURE_SETTINGS —— 检测并补写/提示,避免静默降级
    val writerCtx = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) {
        if (com.milknote.app.pen.PenKeyTakeover.canWrite(writerCtx)) {
            com.milknote.app.pen.PenKeyTakeover.set(writerCtx, true)
        } else {
            vm.toast("笔键长按接管未激活(更新后需重新 adb 授权),长按将弹系统提示")
        }
    }

    // 接管生命周期闭环:MainActivity.onStop(退后台)会把 gb_boosting 写回 0 恢复系统行为;
    // 直接恢复到书写页(不走页面导航)时在此补写,不依赖 DisposableEffect(screen) 重跑
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME &&
                com.milknote.app.pen.PenKeyTakeover.canWrite(writerCtx)
            ) {
                com.milknote.app.pen.PenKeyTakeover.set(writerCtx, true)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(toast) {
        if (toast != null) { kotlinx.coroutines.delay(2000); toast = null }
    }

    // Agent toast 并入书写页轻提示(chips 截断/插入批注等)
    LaunchedEffect(Unit) {
        var last: String? = null
        ServiceLocator.agentController.state.collect { st ->
            val t = st.toast
            if (t != null && t != last) { last = t; toast = t; ServiceLocator.agentController.consumeToast() }
        }
    }

    // 画布引用(④ 框选遮罩需要视口↔页坐标变换)
    val viewport = remember { WriterViewport() }
    val splitViewport = remember { WriterViewport() }
    var selectedMajorTool by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf(WriterMajorTool.BRUSH)
    }
    var toolBeforeReading by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf(WriterMajorTool.BRUSH)
    }
    var railMode by androidx.compose.runtime.saveable.rememberSaveable {
        mutableStateOf<WriterRailMode?>(null)
    }
    var minorCollapsed by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val minorDock = appSettings.writerDock
    var dockPreview by remember { mutableStateOf<MinorDock?>(null) }
    var centralPanelState by remember { mutableStateOf(WriterPanelState()) }
    var detailTool by remember { mutableStateOf<InkTool?>(null) }
    var detailColor by remember { mutableStateOf<Int?>(null) }
    var editingText by remember { mutableStateOf<com.milknote.ink.model.AnnotationCard?>(null) }
    var textToolStyle by remember { mutableStateOf(com.milknote.ink.model.CardTextStyle()) }
    var shapeConfig by remember { mutableStateOf<ShapeConfig?>(null) }
    var shapeTool by remember { mutableStateOf(InkTool.RECT) }
    var shapeColor by remember { mutableStateOf(state.tool.color) }
    var shapeWidth by remember { mutableStateOf(state.tool.baseWidthMm) }
    var newPageAnchor by remember { mutableStateOf<String?>(null) }
    var playbackElement by remember { mutableStateOf<MediaElement?>(null) }
    // 从悬浮笔匣色点直接进取色:关闭时收起整个笔面板而不是退回笔设置
    var colorDetailDirect by remember { mutableStateOf(false) }
    // Studio 抽屉当前占用宽度(自身调宽时会上报),笔匣与画布据此让位
    var agentDrawerWidth by remember { mutableStateOf(360.dp) }

    fun setCentralPanel(panel: WriterPanel, visible: Boolean) {
        centralPanelState = if (visible) centralPanelState.open(panel) else centralPanelState.dismiss()
        if (!visible) detailColor = null
    }
    fun closeCentralPanel() {
        centralPanelState = centralPanelState.dismiss()
        detailColor = null
        colorDetailDirect = false
    }
    fun openToolPanel(tool: InkTool, colorIndex: Int? = null) {
        detailTool = tool
        detailColor = colorIndex
        setCentralPanel(WriterPanel.TOOL, true)
    }
    fun openTextPanel(card: com.milknote.ink.model.AnnotationCard? = null) {
        editingText = card
        setCentralPanel(WriterPanel.TEXT, true)
    }
    val openNewPage: (String?) -> Unit = { anchor ->
        newPageAnchor = anchor
        setCentralPanel(WriterPanel.NEW_PAGE, true)
    }
    androidx.activity.compose.BackHandler(enabled = centralPanelState.open != null) {
        closeCentralPanel()
    }
    LaunchedEffect(railMode) {
        if (railMode == WriterRailMode.SNIPPETS) cardsVm.refresh()
    }
    LaunchedEffect(state.toolSettings.currentTool, state.toolSettings.eraserTemporary) {
        if (state.toolSettings.eraserTemporary) {
            if (selectedMajorTool == WriterMajorTool.READING) minorCollapsed = false
            selectedMajorTool = WriterMajorTool.ERASER
        } else {
            when (state.toolSettings.currentTool) {
                InkTool.HIGHLIGHTER -> {
                    if (selectedMajorTool == WriterMajorTool.READING) minorCollapsed = false
                    selectedMajorTool = WriterMajorTool.HIGHLIGHTER
                }
                InkTool.DOODLE -> {
                    if (selectedMajorTool == WriterMajorTool.READING) minorCollapsed = false
                    selectedMajorTool = WriterMajorTool.DOODLE
                }
                InkTool.LASER -> {
                    if (selectedMajorTool == WriterMajorTool.READING) minorCollapsed = false
                    selectedMajorTool = WriterMajorTool.LASER
                }
                InkTool.PEN, InkTool.BALL -> if (selectedMajorTool in listOf(
                    WriterMajorTool.BRUSH, WriterMajorTool.HIGHLIGHTER, WriterMajorTool.ERASER,
                    WriterMajorTool.DOODLE, WriterMajorTool.LASER,
                )) selectedMajorTool = WriterMajorTool.BRUSH
                else -> Unit
            }
        }
    }
    LaunchedEffect(state.lassoArmed) {
        if (state.lassoArmed) {
            if (selectedMajorTool == WriterMajorTool.READING) minorCollapsed = false
            selectedMajorTool = WriterMajorTool.LASSO
        }
    }
    var recordPermission by remember {
        mutableStateOf(
            if (androidx.core.content.ContextCompat.checkSelfPermission(
                    writerCtx, android.Manifest.permission.RECORD_AUDIO,
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            ) RecordPermission.GRANTED else RecordPermission.UNKNOWN,
        )
    }
    val audioPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted -> recordPermission = if (granted) RecordPermission.GRANTED else RecordPermission.DENIED }
    val videoLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent(),
    ) { uri -> if (uri != null) vm.insertVideo(uri) }
    // 从系统设置返回后刷新权限(永久拒绝仅能由用户去设置页开启)。
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME &&
                androidx.core.content.ContextCompat.checkSelfPermission(
                    writerCtx, android.Manifest.permission.RECORD_AUDIO,
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                recordPermission = RecordPermission.GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val openRecord: () -> Unit = {
        playbackElement = null
        setCentralPanel(WriterPanel.RECORD, true)
        if (recordPermission != RecordPermission.GRANTED) {
            audioPermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
        }
    }
    val openVideo: () -> Unit = { setCentralPanel(WriterPanel.VIDEO, true) }
    val materialImageLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent(),
    ) { uri -> if (uri != null) vm.insertMaterial(uri) }
    val exitReading: () -> Unit = {
        selectedMajorTool = restoreToolAfterReading(toolBeforeReading)
        minorCollapsed = false
    }
    val onMajorTool: (WriterMajorTool) -> Unit = { tool ->
        val active = isMajorToolActive(tool, selectedMajorTool, state)
        val settingsOpen = when (tool) {
            WriterMajorTool.BRUSH, WriterMajorTool.HIGHLIGHTER, WriterMajorTool.ERASER,
            WriterMajorTool.DOODLE, WriterMajorTool.LASER -> centralPanelState.open == WriterPanel.TOOL
            WriterMajorTool.LASSO -> centralPanelState.open == WriterPanel.LASSO
            WriterMajorTool.IMAGE -> centralPanelState.open == WriterPanel.IMAGE
            WriterMajorTool.TEXT -> centralPanelState.open == WriterPanel.TEXT
            WriterMajorTool.SHAPE -> centralPanelState.open == WriterPanel.SHAPE
            WriterMajorTool.TAPE -> centralPanelState.open == WriterPanel.MATERIAL
            else -> false
        }
        when (resolveToolTap(active, settingsOpen)) {
            ToolTapOutcome.CLOSE_SETTINGS -> closeCentralPanel()
            ToolTapOutcome.OPEN_SETTINGS -> {
                closeCentralPanel()
                when (tool) {
                    WriterMajorTool.BRUSH, WriterMajorTool.HIGHLIGHTER, WriterMajorTool.ERASER,
                    WriterMajorTool.DOODLE, WriterMajorTool.LASER -> openToolPanel(writerInkTool(tool, state.toolSettings))
                    WriterMajorTool.LASSO -> setCentralPanel(WriterPanel.LASSO, true)
                    WriterMajorTool.IMAGE -> setCentralPanel(WriterPanel.IMAGE, true)
                    WriterMajorTool.TEXT -> openTextPanel()
                    WriterMajorTool.SHAPE -> setCentralPanel(WriterPanel.SHAPE, true)
                    WriterMajorTool.SNIP -> if (state.snip.phase == SnipPhase.IDLE) vm.enterSnip()
                    WriterMajorTool.TAPE -> setCentralPanel(WriterPanel.MATERIAL, true)
                    WriterMajorTool.READING -> exitReading()
                }
            }
            ToolTapOutcome.ACTIVATE -> {
                closeCentralPanel()
                detailTool = null
                if (tool == WriterMajorTool.READING && selectedMajorTool != WriterMajorTool.READING) {
                    toolBeforeReading = selectedMajorTool
                }
                if (selectedMajorTool == WriterMajorTool.READING) minorCollapsed = false
                selectedMajorTool = tool
                if (tool != WriterMajorTool.SHAPE) shapeConfig = null
                if (tool != WriterMajorTool.LASSO && state.lassoArmed) vm.toggleLasso()
                when (tool) {
                    WriterMajorTool.BRUSH, WriterMajorTool.HIGHLIGHTER,
                    WriterMajorTool.DOODLE, WriterMajorTool.LASER -> vm.setTool(writerInkTool(tool, state.toolSettings))
                    WriterMajorTool.ERASER -> if (!state.toolSettings.eraserTemporary) vm.toggleEraser()
                    WriterMajorTool.LASSO -> if (!state.lassoArmed) vm.toggleLasso()
                    WriterMajorTool.SNIP -> vm.enterSnip()
                    WriterMajorTool.READING -> {
                        railMode = null
                        minorCollapsed = true
                    }
                    else -> Unit
                }
            }
        }
    }
    val showRail: (WriterRailMode) -> Unit = { target ->
        closeCentralPanel()
        railMode = toggleWriterRail(railMode, target)
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout)),
    ) {
        // 第二代:chrome 仅 44dp 顶栏;笔匣悬浮在画布之上,不占布局高度
        val chromeHeight = if (focusMode) 0.dp else WriterMajorToolbarHeight
        val minorVisible = !focusMode && !minorCollapsed && selectedMajorTool != WriterMajorTool.READING
        val splitVisible = state.splitEnabled && state.splitNotebook != null
        val splitHeaderHeight = 36.dp
        val reduced = LocalMilkMotion.current
        // 左侧栏宽度:与页面栏自身的滑入/滑出同步,画布与笔匣随之平移而不是跳变。
        // 这里只保留 State、不读值,逐个下发给真正需要它的子层:栏宽每帧变化时
        // 纸面画布(AndroidView update)、抽屉、顶栏、选区条都不再跟着整树重组
        val railWidthState = animateDpAsState(
            targetValue = if (!focusMode && railMode != null) WriterExpandedRailWidth else 0.dp,
            animationSpec = when {
                reduced -> tween(MilkMotion.reduced)
                !focusMode && railMode != null -> tween(MilkMotion.drawerEnter, easing = MilkMotion.EaseDrawer)
                else -> tween(MilkMotion.drawerExit, easing = MilkMotion.EaseDrawer)
            },
            label = "writerRailWidth",
        )
        val railWidth: () -> Dp = { railWidthState.value }
        // 纸面画布让位:开合两端各布局一次,不在位移动画的每一帧重排 InkSurface。
        var drawerInsetVisible by remember { mutableStateOf(!focusMode && agentDrawerOpen) }
        LaunchedEffect(agentDrawerOpen, focusMode, reduced) {
            if (!focusMode && agentDrawerOpen) {
                drawerInsetVisible = true
            } else {
                delay(if (reduced) MilkMotion.reduced.toLong() else MilkMotion.drawerExit.toLong())
                drawerInsetVisible = false
            }
        }
        val paperInset: () -> Dp = { if (drawerInsetVisible) agentDrawerWidth else 0.dp }
        // 笔匣/工具栏保留随抽屉连续压缩的动画;它只重排悬浮层,不触发纸面画布 resize。
        val dockInsetAnim = remember {
            Animatable(if (!focusMode && agentDrawerOpen) agentDrawerWidth.value else 0f)
        }
        LaunchedEffect(agentDrawerOpen, focusMode, reduced) {
            val target = if (!focusMode && agentDrawerOpen) agentDrawerWidth.value else 0f
            val spec: AnimationSpec<Float> = when {
                reduced -> tween(MilkMotion.reduced)
                target > dockInsetAnim.value -> tween(MilkMotion.drawerEnter, easing = MilkMotion.EaseDrawer)
                else -> tween(MilkMotion.drawerExit, easing = MilkMotion.EaseDrawer)
            }
            dockInsetAnim.animateTo(target, spec)
        }
        LaunchedEffect(agentDrawerWidth, agentDrawerOpen, focusMode) {
            if (!focusMode && agentDrawerOpen && !dockInsetAnim.isRunning) {
                dockInsetAnim.snapTo(agentDrawerWidth.value)
            }
        }
        val dockInset: () -> Dp = { dockInsetAnim.value.dp }
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(LocalMilkCanvas.current),
        ) {
                val splitNb = state.splitNotebook
                if (state.splitEnabled && splitNb != null) {
                    // 同一本同一页:右侧重复窗格只读(状态由主窗格整体镜像,避免两个撤销栈分叉)
                    val duplicateSplit = splitNb.id == state.notebook?.id &&
                        state.splitPageId == state.currentPageId
                    val topDockSpace = if (minorVisible && minorDock == MinorDock.TOP) WriterMinorBarThickness + 14.dp else 0.dp
                    val bottomDockSpace = if (minorVisible && minorDock == MinorDock.BOTTOM) WriterMinorBarThickness + 16.dp else 12.dp
                    val sideDockSpace = if (minorVisible && minorDock in listOf(MinorDock.LEFT, MinorDock.RIGHT)) {
                        WriterMinorBarThickness
                    } else 0.dp
                    Row(
                        Modifier
                            .fillMaxSize()
                            .padding(top = chromeHeight + topDockSpace, bottom = bottomDockSpace)
                            // 左右让位在布局期读取:栏宽/抽屉动画只重测两个窗格,不重组画布
                            .railInsets(
                                start = { railWidth() + 12.dp + if (minorDock == MinorDock.LEFT) sideDockSpace else 0.dp },
                                end = { paperInset() + 12.dp + if (minorDock == MinorDock.RIGHT) sideDockSpace else 0.dp },
                            ),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(Modifier.weight(1f).fillMaxHeight()) {
                            Row(
                                Modifier.fillMaxWidth().height(splitHeaderHeight).padding(horizontal = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    state.notebook?.name ?: "",
                                    style = MilkText.caption,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                SplitPageStep(
                                    icon = MilkIcons.ChevronLeft,
                                    label = "上一页",
                                    enabled = state.canPreviousPage,
                                    onClick = vm::previousPage,
                                )
                                Text(
                                    "${state.currentPageIndex + 1} / ${state.pages.size.coerceAtLeast(1)}",
                                    style = MilkText.monoMeta,
                                    maxLines = 1,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                SplitPageStep(
                                    icon = MilkIcons.ChevronRight,
                                    label = "下一页",
                                    enabled = state.canNextPage,
                                    onClick = vm::nextPage,
                                )
                            }
                            val splitPaneShape = RoundedCornerShape(MilkRadius.xs)
                            Box(
                                Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .clip(splitPaneShape)
                                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f), splitPaneShape),
                            ) {
                                PaperCanvas(
                                    vm, state, dark, penConnected, viewport,
                                    readingMode = selectedMajorTool == WriterMajorTool.READING,
                                    penHoldActions = appSettings.penHoldActions,
                                    swipeNewPage = appSettings.swipeNewPage,
                                )
                                WriterViewportOverlay(viewport, focus = focusMode)
                            }
                        }
                        Column(Modifier.weight(1f).fillMaxHeight()) {
                            Row(
                                Modifier.fillMaxWidth().height(splitHeaderHeight).padding(horizontal = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    splitNb.name,
                                    style = MilkText.caption,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (duplicateSplit) {
                                        Text(
                                            "同页 · 只读",
                                            style = MilkText.monoMeta,
                                            maxLines = 1,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier
                                                .padding(end = 6.dp)
                                                .testTag("writer-split-duplicate-readonly"),
                                        )
                                    }
                                    SplitPageStep(
                                        icon = MilkIcons.ChevronLeft,
                                        label = "上一页",
                                        enabled = state.splitPageIndex > 0,
                                        onClick = { vm.stepSplitPage(-1) },
                                    )
                                    Text(
                                        "${(state.splitPageIndex + 1).coerceAtLeast(1)} / ${state.splitPages.size.coerceAtLeast(1)}",
                                        style = MilkText.monoMeta,
                                        maxLines = 1,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 2.dp),
                                    )
                                    SplitPageStep(
                                        icon = MilkIcons.ChevronRight,
                                        label = "下一页",
                                        enabled = state.splitPageIndex >= 0 &&
                                            state.splitPageIndex < state.splitPages.lastIndex,
                                        onClick = { vm.stepSplitPage(1) },
                                    )
                                }
                            }
                            val splitPaneShape = RoundedCornerShape(MilkRadius.xs)
                            Box(
                                Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .clip(splitPaneShape)
                                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f), splitPaneShape),
                            ) {
                                SplitPaperCanvas(
                                    vm, state, dark, penConnected, splitViewport,
                                    readingMode = selectedMajorTool == WriterMajorTool.READING || duplicateSplit,
                                    penHoldActions = appSettings.penHoldActions,
                                )
                                WriterViewportOverlay(splitViewport, split = true, focus = focusMode)
                            }
                        }
                    }
                } else {
                    PaperCanvas(
                        vm, state, dark, penConnected, viewport,
                        readingMode = selectedMajorTool == WriterMajorTool.READING,
                        penHoldActions = appSettings.penHoldActions,
                        swipeNewPage = appSettings.swipeNewPage,
                    )
                    val dockSpace = if (minorVisible) WriterMinorBarThickness + 10.dp else 0.dp
                    WriterViewportOverlay(
                        viewport,
                        modifier = Modifier.railInsets(
                            start = { railWidth() },
                            end = { dockInset() + if (minorDock == MinorDock.RIGHT) dockSpace else 0.dp },
                        ).padding(bottom = if (minorDock == MinorDock.BOTTOM) dockSpace + 4.dp else 0.dp),
                        compactBottom = selectedMajorTool == WriterMajorTool.READING || minorCollapsed,
                        focus = focusMode,
                    )
                }
                shapeConfig?.let { config ->
                    if (state.snip.phase == SnipPhase.IDLE) {
                        ShapeOverlay(
                            config = config,
                            onComplete = { start, end ->
                                viewport.surface?.let { surface ->
                                    vm.addShape(config, surface.viewToPage(start.x, start.y), surface.viewToPage(end.x, end.y))
                                }
                            },
                            onCancel = { shapeConfig = null },
                        )
                    }
                }
                // ④ 框选遮罩(冻结画布+压暗;AGENT-BACKEND §4.2)
                if (state.snip.phase != com.milknote.app.ui.writer.SnipPhase.IDLE) {
                    SnipOverlay(
                        state = state.snip,
                        surface = { viewport.surface },
                        onDrag = vm::snipDrag,
                        onRelease = vm::snipRelease,
                        onRectChanged = vm::snipRectChanged,
                        onResetDrag = vm::snipResetDrag,
                        onFullPage = vm::snipFullPage,
                        onCancel = vm::exitSnip,
                        onIntent = vm::snipPickIntent,
                        onSend = vm::snipSend,
                        onSaveCard = vm::snipSaveCard,
                        onAttach = vm::snipAttachOnly,
                    )
                }
                // ⑤ 右侧三合一 Studio 抽屉(AI / Markdown / 关联，默认收起)
                val cardsState by cardsVm.state.collectAsState()
                val relatedNotebooks = remember(state.notebook?.id, state.openTabs) {
                    ServiceLocator.repository.listNotebooks(includeTrashed = false)
                        .filter { it.id != state.notebook?.id }
                }
                AgentDrawerHost(
                    onOpenSettings = onOpenSettings,
                    onSnip = vm::enterSnip,
                    onSnipToAttachment = vm::enterSnipForAttachment,
                    onExplainPage = { quickAgentIntent(vm, com.milknote.agent.Intents.Id.EXPLAIN) },
                    onSummarizeChapter = { quickAgentIntent(vm, com.milknote.agent.Intents.Id.SUMMARIZE) },
                    pageLabel = "第 ${state.currentPageIndex + 1} 页",
                    pageMarkdown = state.pageMarkdown,
                    onMarkdownChange = vm::updatePageMarkdown,
                    onSaveMarkdownCard = vm::saveMarkdownAsCard,
                    relatedNotebooks = relatedNotebooks,
                    relatedCards = cardsState.cards,
                    onOpenSplitNotebook = { vm.toggleSplit(it) },
                    onInsertCard = { vm.insertLibraryCard(it, state.currentPageId) },
                    onSaveMessageCard = vm::saveTextAsCard,
                    allNotebooks = remember(state.notebook?.id) { ServiceLocator.repository.listNotebooks(includeTrashed = false) },
                    onOccupiedWidthChange = { agentDrawerWidth = it },
                    modifier = Modifier.align(Alignment.CenterEnd).padding(top = chromeHeight),
                )
                // 混合选区操作条:锚定当前选框,空间不足时自动换到下方。
                SelectionBar(
                    visible = state.selectionCount > 0 && state.snip.phase == SnipPhase.IDLE,
                    box = state.selectionBox,
                    viewport = viewport,
                    availableWidthPx = constraints.maxWidth,
                    availableHeightPx = constraints.maxHeight,
                    topDockClearance = if (minorVisible && minorDock == MinorDock.TOP) WriterMinorBarThickness + 14.dp else 0.dp,
                    accentOnOverlay = appSettings.accentTone.primary(dark = true),
                    canMoveUp = state.selectionCanMoveUp,
                    canMoveDown = state.selectionCanMoveDown,
                    snapEnabled = state.selectionSnapEnabled,
                    onToggleSnap = vm::toggleSelectionSnap,
                    onMoveUp = { vm.reorderSelection(true) },
                    onMoveDown = { vm.reorderSelection(false) },
                    onSend = vm::sendSelectionToAgent,
                    onEdit = if (state.selectionCount == 1 && vm.selectedTextCard() != null) {
                        { vm.selectedTextCard()?.let { openTextPanel(it) } }
                    } else null,
                    onDelete = vm::deleteSelection,
                    onClear = vm::clearSelection,
                    onPlay = if (state.selectionCount == 1) {
                        vm.selectedMedia()?.let { element ->
                            {
                                playbackElement = element
                                setCentralPanel(WriterPanel.PLAYBACK, true)
                            }
                        }
                    } else null,
                )
                // 轻提示 toast:底部滑入
                var lastToast by remember { mutableStateOf("") }
                toast?.let { lastToast = it }
                MilkToast(
                    visible = toast != null,
                    text = lastToast,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp),
                )
            }

        if (!focusMode) {
            // 记住最近非空页签:退出动画期间继续渲染旧内容,不做空切
            var lastRailMode by remember { mutableStateOf(WriterRailMode.PAGES) }
            LaunchedEffect(railMode) { railMode?.let { lastRailMode = it } }
            AnimatedVisibility(
                visible = railMode != null,
                modifier = Modifier.align(Alignment.TopStart).padding(top = chromeHeight),
                enter = if (reduced) fadeIn(tween(MilkMotion.reduced))
                else slideInHorizontally(tween(MilkMotion.drawerEnter, easing = MilkMotion.EaseDrawer)) { -it } +
                    fadeIn(tween(MilkMotion.enter, easing = MilkMotion.EaseOut)),
                exit = if (reduced) fadeOut(tween(MilkMotion.reduced))
                else slideOutHorizontally(tween(MilkMotion.drawerExit, easing = MilkMotion.EaseDrawer)) { -it } +
                    fadeOut(tween(MilkMotion.exit, easing = MilkMotion.EaseOut)),
            ) {
                val outlineEntries by vm.outline.collectAsState()
                if ((railMode ?: lastRailMode) == WriterRailMode.OUTLINE) {
                    // 大纲读取在 VM 里后台执行;组合期只触发,不做磁盘 I/O
                    LaunchedEffect(state.notebook?.id, state.currentPageId, state.pages, state.pageMarkdown) {
                        vm.refreshOutline()
                    }
                }
                when (railMode ?: lastRailMode) {
                    WriterRailMode.PAGES -> WriterPageRail(
                        state = state,
                        thumbs = thumbs,
                        onSwitch = vm::switchPage,
                        onNewPage = openNewPage,
                        onDuplicatePage = vm::duplicatePage,
                        onClearPage = vm::clearPage,
                        onDeletePage = vm::deletePage,
                        onMovePage = vm::movePage,
                        onPrevious = vm::previousPage,
                        onNext = vm::nextPage,
                        onShowSnippets = { railMode = WriterRailMode.SNIPPETS },
                        onShowOutline = { railMode = WriterRailMode.OUTLINE },
                    )
                    WriterRailMode.SNIPPETS -> WriterSnippetRail(
                        vm = cardsVm,
                        currentNotebookId = state.notebook?.id,
                        currentPageId = state.currentPageId,
                        onInsert = { vm.insertLibraryCard(it, state.currentPageId) },
                        onShowPages = { railMode = WriterRailMode.PAGES },
                        onShowOutline = { railMode = WriterRailMode.OUTLINE },
                    )
                    WriterRailMode.OUTLINE -> WriterOutlineRail(
                        state = state,
                        entries = outlineEntries,
                        onSwitch = vm::switchPage,
                        onShowPages = { railMode = WriterRailMode.PAGES },
                        onShowSnippets = { railMode = WriterRailMode.SNIPPETS },
                    )
                }
            }
            // 笔匣四边停靠(拖拽柄):松手按最近边吸附;拖动中显示落位预览条
            val windowSize = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
            fun nearestDock(x: Float, y: Float): MinorDock = listOf(
                MinorDock.TOP to y,
                MinorDock.BOTTOM to windowSize.height - y,
                MinorDock.LEFT to x,
                MinorDock.RIGHT to windowSize.width - x,
            ).minByOrNull { it.second }?.first ?: MinorDock.TOP
            val haptic = LocalHapticFeedback.current
            val onDockDrag: (Offset, Offset) -> Unit = { dragged, handleCenter ->
                val target = nearestDock(handleCenter.x + dragged.x, handleCenter.y + dragged.y)
                // 预览切换停靠边时给一次轻触感,提示"会停到哪"
                if (dockPreview != null && target != dockPreview) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                dockPreview = target
            }
            val onDockDrop: (Offset, Offset) -> Unit = { dragged, handleCenter ->
                val target = nearestDock(handleCenter.x + dragged.x, handleCenter.y + dragged.y)
                if (target != minorDock) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    vm.setWriterDock(target)
                }
                dockPreview = null
            }
            val onDockCancel: () -> Unit = { dockPreview = null }
            // 笔设置入口:按当前工具打开对应面板(钢笔/荧光笔/图案笔/激光 → 笔设置;其余 → 各自面板)
            val openTune: () -> Unit = {
                when (selectedMajorTool) {
                    WriterMajorTool.BRUSH, WriterMajorTool.HIGHLIGHTER, WriterMajorTool.DOODLE, WriterMajorTool.LASER ->
                        openToolPanel(writerInkTool(selectedMajorTool, state.toolSettings))
                    WriterMajorTool.ERASER -> openToolPanel(com.milknote.ink.model.InkTool.ERASER)
                    WriterMajorTool.LASSO -> setCentralPanel(WriterPanel.LASSO, true)
                    WriterMajorTool.IMAGE -> setCentralPanel(WriterPanel.IMAGE, true)
                    WriterMajorTool.TEXT -> openTextPanel()
                    WriterMajorTool.SHAPE -> setCentralPanel(WriterPanel.SHAPE, true)
                    WriterMajorTool.TAPE -> setCentralPanel(WriterPanel.MATERIAL, true)
                    else -> openToolPanel(state.toolSettings.currentTool)
                }
            }
            // 笔匣内容按「可用尺寸」参数化:栏宽/抽屉宽只在笔匣层内读取,不再污染根作用域
            val minorBar: @Composable (MinorDock, Dp, Dp) -> Unit = { dock, contentMaxWidth, contentMaxHeight ->
                WriterMinorToolbar(
                    state = state,
                    selectedTool = selectedMajorTool,
                    textStyle = textToolStyle,
                    shapeTool = shapeTool,
                    shapeColor = shapeColor,
                    shapeWidth = shapeWidth,
                    dock = dock,
                    maxWidth = contentMaxWidth,
                    maxHeight = contentMaxHeight,
                    onDockDrag = onDockDrag,
                    onDockDrop = onDockDrop,
                    onDockCancel = onDockCancel,
                    onUndo = vm::undo,
                    onRedo = vm::redo,
                    onCollapse = { minorCollapsed = true },
                    onTool = onMajorTool,
                    onColor = vm::setColor,
                    onColorDetail = { index ->
                        colorDetailDirect = true
                        openToolPanel(
                            writerInkTool(selectedMajorTool, state.toolSettings),
                            colorIndex = index,
                        )
                    },
                    onWidth = vm::setWidth,
                    onEraserPreset = vm::selectEraserPreset,
                    onLassoMode = vm::setLassoMode,
                    onLassoFilter = vm::toggleLassoFilter,
                    onLassoSettings = { setCentralPanel(WriterPanel.LASSO, true) },
                    onImage = { setCentralPanel(WriterPanel.IMAGE, true) },
                    onTextEditor = { openTextPanel() },
                    onTextStyle = { textToolStyle = it },
                    onShapeTool = { shapeTool = it },
                    onShapeColor = { shapeColor = it },
                    onShapeWidth = { shapeWidth = it },
                    onStartShape = { shapeConfig = ShapeConfig(shapeTool, shapeColor, shapeWidth) },
                    onSnip = vm::enterSnip,
                    onTape = { vm.insertBuiltinMaterial(com.milknote.ink.model.PageImageKind.TAPE, it) },
                    onMaterials = { setCentralPanel(WriterPanel.MATERIAL, true) },
                    onTune = openTune,
                )
            }
            var moreExpanded by remember { mutableStateOf(false) }
            val moreContent: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {
                val kind = state.notebook?.pageSpec(state.currentPageId)?.paper ?: "dot"
                com.milknote.app.ui.common.MilkMenuRow(
                    MilkPanelAction(
                        label = "本页纸张",
                        icon = MilkIcons.Book,
                        trailingText = com.milknote.notes.model.PAPER_KINDS.firstOrNull { it.first == kind }?.second,
                        onClick = {
                            moreExpanded = false
                            setCentralPanel(WriterPanel.PAPER, true)
                        },
                    ),
                )
                com.milknote.app.ui.common.MilkMenuDivider()
                com.milknote.app.ui.common.MilkMenuRow(com.milknote.app.ui.common.MilkPanelAction(label = "素材", icon = MilkIcons.Shapes, onClick = { moreExpanded = false; setCentralPanel(WriterPanel.MATERIAL, true) }))
                com.milknote.app.ui.common.MilkMenuRow(MilkPanelAction(label = "插入本地视频", icon = MilkIcons.Video, onClick = { moreExpanded = false; openVideo() }))
                com.milknote.app.ui.common.MilkMenuRow(com.milknote.app.ui.common.MilkPanelAction(label = "新建页面", icon = MilkIcons.PageAdd, onClick = { moreExpanded = false; openNewPage(state.currentPageId) }))
                com.milknote.app.ui.common.MilkMenuRow(com.milknote.app.ui.common.MilkPanelAction(label = "清空本页手绘", icon = MilkIcons.ClearSweep, onClick = { moreExpanded = false; vm.clearPage(state.currentPageId) }))
                com.milknote.app.ui.common.MilkMenuRow(com.milknote.app.ui.common.MilkPanelAction(label = "导出", icon = MilkIcons.Export, onClick = { moreExpanded = false; onOpenExport() }))
                com.milknote.app.ui.common.MilkMenuRow(com.milknote.app.ui.common.MilkPanelAction(label = "命令面板", icon = MilkIcons.Search, onClick = { moreExpanded = false; onOpenPalette() }))
                com.milknote.app.ui.common.MilkMenuRow(com.milknote.app.ui.common.MilkPanelAction(label = "笔诊断", icon = MilkIcons.PulseDiag, onClick = { moreExpanded = false; onOpenDiagnostics() }))
            }
            WriterMajorToolbar(
                state = state,
                railMode = railMode,
                onBack = onBack,
                onToggleRail = { railMode = if (railMode == null) WriterRailMode.PAGES else null },
                onRecord = openRecord,
                recording = centralPanelState.open == WriterPanel.RECORD,
                onAgent = {
                    if (agentDrawerOpen) ServiceLocator.agentController.closeDrawer() else openAgentDrawer(vm)
                },
                agentOpen = agentDrawerOpen,
                agentBusy = agentBusy,
                onFunctionGraph = {
                    setCentralPanel(
                        WriterPanel.FUNCTION_GRAPH,
                        centralPanelState.open != WriterPanel.FUNCTION_GRAPH,
                    )
                },
                functionGraphOpen = centralPanelState.open == WriterPanel.FUNCTION_GRAPH,
                onBilibili = vm::toggleBilibiliPlayer,
                bilibiliOpen = state.bilibili.open,
                onSelectTab = { vm.open(it) },
                onCloseTab = vm::closeTab,
                onToggleSplit = { vm.toggleSplit() },
                onEnterFocus = { focusMode = true },
                moreExpanded = moreExpanded,
                onMoreToggle = { moreExpanded = !moreExpanded },
                onMoreDismiss = { moreExpanded = false },
                moreContent = moreContent,
            )
            // 悬浮笔匣 + 拖拽落位预览:栏宽/抽屉宽只在独立层内读取,
            // 展开/收起 Studio 抽屉时不再把纸面画布与顶栏一起拖进重组
            if (minorVisible || dockPreview != null) {
                WriterMinorDockLayer(
                    availableWidth = maxWidth,
                    availableHeight = maxHeight,
                    chromeHeight = chromeHeight,
                    dock = minorDock,
                    preview = dockPreview,
                    showDock = minorVisible,
                    railWidth = railWidth,
                    studioInset = dockInset,
                    dockContent = minorBar,
                )
            }
            val isReading = selectedMajorTool == WriterMajorTool.READING
            val showRestoreMinor = minorCollapsed && !isReading
            val showPagePill = railMode == null && !splitVisible
            if (isReading || showRestoreMinor || showPagePill) {
                val bottomInset = if (minorVisible && minorDock == MinorDock.BOTTOM) {
                    WriterMinorBarThickness + 22.dp
                } else 12.dp
                Row(
                    Modifier
                        .align(Alignment.BottomStart)
                        // 左栏宽只在布局期读取:页面栏开合不会让这排胶囊触发重组
                        .offset { IntOffset(railWidth().roundToPx(), 0) }
                        .padding(
                            start = 12.dp + if (minorVisible && minorDock == MinorDock.LEFT) {
                                WriterMinorBarThickness + 8.dp
                            } else 0.dp,
                            bottom = bottomInset,
                        ),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isReading) {
                        Row(
                            Modifier
                                .height(48.dp)
                                .milkGlassRim(PillShape, dark = dark, elevation = 8.dp)
                                .softClickable(onClick = exitReading)
                                .padding(horizontal = 14.dp)
                                .testTag("writer-exit-reading")
                                .semantics { contentDescription = "退出阅读" },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                MilkIcons.Close,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                "退出阅读",
                                style = MilkText.label,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                        }
                    }
                    if (showRestoreMinor) {
                        Box(
                            Modifier
                                .size(48.dp)
                                .milkGlassRim(PillShape, dark = dark, elevation = 8.dp)
                                .softClickable { minorCollapsed = false }
                                .testTag("writer-restore-minor"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(MilkIcons.PenDock, "展开笔匣", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        }
                    }
                    if (showPagePill) {
                        WriterPagePill(
                            state = state,
                            onPrevious = vm::previousPage,
                            onNext = vm::nextPage,
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = focusMode,
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 12.dp),
            enter = if (reduced) fadeIn(tween(MilkMotion.reduced))
            else fadeIn(tween(MilkMotion.enter, easing = MilkMotion.EaseOut)) +
                slideInVertically(tween(MilkMotion.enter, easing = MilkMotion.EaseOut)) { -it / 2 },
            exit = if (reduced) fadeOut(tween(MilkMotion.reduced))
            else fadeOut(tween(MilkMotion.exit, easing = MilkMotion.EaseOut)) +
                slideOutVertically(tween(MilkMotion.exit, easing = MilkMotion.EaseOut)) { -it / 2 },
        ) {
            Row(
                Modifier
                    .height(48.dp)
                    .milkGlassRim(PillShape, dark = dark, elevation = 8.dp)
                    .softClickable { focusMode = false }
                    .padding(horizontal = 16.dp)
                    .testTag("writer-exit-focus"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    MilkIcons.Close,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Text("退出专注", style = MilkText.label, color = MaterialTheme.colorScheme.onSurface)
            }
        }
        if (focusMode) {
            androidx.activity.compose.BackHandler(enabled = true) { focusMode = false }
        }

        val retainBilibiliVideo = hasOpenedBilibili &&
            state.bilibili.activePage == BilibiliNavPage.PLAYER && state.bilibili.loadedUrl != null
        if (state.bilibili.open || retainBilibiliVideo) {
            val density = LocalDensity.current
            val minTopPx = with(density) { (chromeHeight + 8.dp).toPx() }
            // 顶部悬浮笔匣可见时，首次打开默认落在笔匣下方避免遮挡（仍可自由拖至顶栏下方）
            val defaultTopOffsetPx = with(density) {
                if (!focusMode && !minorCollapsed && selectedMajorTool != WriterMajorTool.READING && minorDock == MinorDock.TOP) {
                    (WriterMinorBarThickness + 10.dp).toPx()
                } else {
                    0f
                }
            }
            BilibiliFloatingPlayer(
                state = state.bilibili,
                containerWidthPx = constraints.maxWidth.toFloat(),
                containerHeightPx = constraints.maxHeight.toFloat(),
                minTopPx = minTopPx,
                defaultTopOffsetPx = defaultTopOffsetPx,
                dark = dark,
                onStateChange = vm::updateBilibiliState,
                onClose = vm::closeBilibiliPlayer,
                onInsertScreenshot = { bmp, done -> vm.insertCapturedBitmap(bmp, done) },
                onSaveScreenshotCard = { bmp, done ->
                    vm.saveCapturedBitmapAsCard(bmp, state.bilibili.title, done)
                },
                onSendScreenshotToAi = { bmp, done -> vm.sendCapturedBitmapToAi(bmp, done) },
                onToast = vm::toast,
            )
        }

    when (centralPanelState.open) {
        WriterPanel.TOOL -> {
            val penScroll = androidx.compose.foundation.rememberScrollState()
            val colorIndex = detailColor
            if (colorIndex == null) {
                detailTool?.let { tool ->
                    PenSettingsDialog(
                        tool = tool,
                        settings = state.toolSettings,
                        onDismiss = ::closeCentralPanel,
                        onWidth = vm::setWidth,
                        onSelectColor = vm::setColor,
                        onColorDetail = { colorDetailDirect = false; detailColor = it },
                        penScroll = penScroll,
                        onSelectEraserPreset = vm::selectEraserPreset,
                        onSaveEraserPreset = vm::saveEraserPreset,
                        onEquipEraserPreset = vm::equipEraserPreset,
                        onDeleteEraserPreset = vm::deleteEraserPreset,
                        onEraseTargets = vm::setEraserTargets,
                        onAutoRevert = vm::setEraserAutoRevert,
                        onGamma = vm::setPenGamma,
                        presets = penPresets,
                        onSavePreset = vm::saveCurrentPenPreset,
                        onApplyPreset = { preset ->
                            vm.applyPenPreset(preset)
                            detailTool = preset.tool
                        },
                        onClearPresets = vm::clearPenPresets,
                        onSaveWidthPresets = vm::setWidthPresets,
                    )
                }
            } else {
                val tool = detailTool
                state.toolSettings.palettes[tool]?.getOrNull(colorIndex)?.let { color ->
                    ColorSettingsDialog(
                        initialColor = color,
                        onDismiss = {
                            // 从笔匣色点直达:关闭时收起整个笔面板,不退回笔设置
                            if (colorDetailDirect) closeCentralPanel() else detailColor = null
                        },
                        onColorChange = { vm.setPaletteColor(colorIndex, it) },
                    )
                }
            }
        }
        WriterPanel.TEXT -> {
            val existing = editingText
            TextBoxDialog(
                existing = existing,
                initialStyle = textToolStyle,
                onDismiss = ::closeCentralPanel,
                onCreate = { text, style ->
                    textToolStyle = style
                    if (existing == null) vm.createTextCard(text, style) else vm.updateTextCard(existing, text, style)
                    closeCentralPanel()
                },
            )
        }
        WriterPanel.SHAPE -> ShapeSettingsDialog(
            initialTool = shapeTool,
            initialColor = shapeColor,
            initialWidth = shapeWidth,
            onDismiss = ::closeCentralPanel,
            onStart = {
                shapeConfig = it
                shapeTool = it.tool
                shapeColor = it.color
                shapeWidth = it.widthMm
                closeCentralPanel()
            },
        )
        WriterPanel.IMAGE -> RecentImagesDialog(
            onDismiss = ::closeCentralPanel,
            onSelect = { vm.insertImage(it); closeCentralPanel() },
        )
        WriterPanel.LASSO -> LassoFilterPanel(
            selected = state.lassoFilters,
            onToggle = vm::toggleLassoFilter,
            onDismiss = ::closeCentralPanel,
        )
        WriterPanel.MATERIAL -> MaterialLibraryPanel(
            onDismiss = ::closeCentralPanel,
            onImportImage = { closeCentralPanel(); materialImageLauncher.launch("image/*") },
            onDoodle = {
                closeCentralPanel()
                selectedMajorTool = WriterMajorTool.DOODLE
                vm.setTool(InkTool.DOODLE)
            },
            onBuiltin = { kind, variant -> closeCentralPanel(); vm.insertBuiltinMaterial(kind, variant) },
            onMaterial = { file, kind -> closeCentralPanel(); vm.insertMaterialFile(file, kind) },
        )
        WriterPanel.PAPER -> PagePaperPanel(
            spec = state.notebook?.pageSpec(state.currentPageId) ?: com.milknote.notes.model.PageSpec(),
            onPaper = { vm.setPagePaper(paper = it) },
            onColor = { vm.setPagePaper(paperColor = it) },
            onDismiss = ::closeCentralPanel,
        )
        WriterPanel.NEW_PAGE -> NewPagePanel(
            anchorPageId = newPageAnchor,
            paperDescription = paperDescription(state),
            onDismiss = ::closeCentralPanel,
            onInsert = { position ->
                closeCentralPanel()
                vm.insertPage(position, newPageAnchor)
            },
        )
        WriterPanel.RECORD -> AudioRecordPanel(
            permission = recordPermission,
            onRequestPermission = { audioPermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO) },
            onInserted = vm::insertRecordedAudio,
            onDismiss = ::closeCentralPanel,
        )
        WriterPanel.VIDEO -> VideoInsertPanel(
            onChoose = {
                closeCentralPanel()
                videoLauncher.launch("video/*")
            },
            onDismiss = ::closeCentralPanel,
        )
        WriterPanel.FUNCTION_GRAPH -> FunctionGraphPanel(
            onDismiss = ::closeCentralPanel,
            onInsert = { spec, crop, onDone -> vm.insertFunctionGraph(spec, crop, onDone) },
        )
        WriterPanel.PLAYBACK -> {
            val element = playbackElement
            val notebook = state.notebook
            if (element == null || notebook == null) {
                LaunchedEffect(Unit) { closeCentralPanel() }
            } else {
                MediaPlaybackPanel(
                    element = element,
                    notebookDir = ServiceLocator.repository.notebookDir(notebook.id),
                    onDismiss = {
                        playbackElement = null
                        closeCentralPanel()
                    },
                )
            }
        }
        WriterPanel.MORE -> Unit   // 「更多」已改为顶栏锚定菜单,不再走中央面板
        null -> Unit
    }
    }
}

/** 选区悬浮菜单:48dp 图标钮 + 深胶囊;上方优先、下方回退、横向边界钳制。 */
@Composable
private fun SelectionBar(
    visible: Boolean,
    box: com.milknote.ink.model.StrokeGeom.Box?,
    viewport: WriterViewport,
    availableWidthPx: Int,
    availableHeightPx: Int,
    topDockClearance: Dp,
    accentOnOverlay: Color,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    snapEnabled: Boolean,
    onToggleSnap: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onSend: () -> Unit,
    onEdit: (() -> Unit)? = null,
    onPlay: (() -> Unit)? = null,
    onDelete: () -> Unit,
    onClear: () -> Unit,
) {
    val reduced = LocalMilkMotion.current
    val dark = LocalMilkDark.current
    val density = LocalDensity.current
    var menuSize by remember { mutableStateOf(IntSize.Zero) }
    var position by remember { mutableStateOf(IntOffset.Zero) }
    val surface = viewport.surface
    if (visible && box != null && surface != null) {
        // A pan/zoom changes screen coordinates without changing the selected page elements.
        viewport.selectionRevision
        val (l, t) = surface.pageToView(box.l, box.t)
        val (r, b) = surface.pageToView(box.r, box.b)
        val gap = with(density) { 12.dp.roundToPx() }
        val edge = with(density) { 8.dp.roundToPx() }
        val topSafe = with(density) { (WriterChromeHeight + topDockClearance + 8.dp).roundToPx() }
        val x = ((l + r) / 2f - menuSize.width / 2f).toInt()
            .coerceIn(edge, (availableWidthPx - menuSize.width - edge).coerceAtLeast(edge))
        val rotationClearance = with(density) { 64.dp.roundToPx() }
        val above = t.toInt() - menuSize.height - gap - rotationClearance
        val below = b.toInt() + gap
        val y = (if (above >= topSafe) above else below)
            .coerceIn(topSafe, (availableHeightPx - menuSize.height - edge).coerceAtLeast(topSafe))
        position = IntOffset(x, y)
    }
    AnimatedVisibility(
        visible = visible,
        modifier = Modifier
            .offset { position }
            .onSizeChanged { menuSize = it },
        enter = if (reduced) fadeIn(tween(MilkMotion.reduced))
        else fadeIn(tween(MilkMotion.enter, easing = MilkMotion.EaseOut)) +
            slideInVertically(tween(MilkMotion.enter, easing = MilkMotion.EaseOut)) { -it / 3 },
        exit = if (reduced) fadeOut(tween(MilkMotion.reduced))
        else fadeOut(tween(MilkMotion.exit, easing = MilkMotion.EaseOut)) +
            slideOutVertically(tween(MilkMotion.exit, easing = MilkMotion.EaseOut)) { -it / 3 },
    ) {
        Row(
            Modifier
                .softShadow(10.dp, PillShape)
                .clip(PillShape)
                .background(if (dark) OverlaySurfaceDark else OverlaySurfaceLight)
                .border(1.dp, OverlayBorderDark, PillShape)
                .padding(horizontal = 4.dp)
                .testTag("writer-selection-bar"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val tint = OverlayText
            IconToggleButton(
                icon = { Icon(MilkIcons.ChevronUp, "上移一层", tint = tint, modifier = Modifier.size(18.dp)) },
                enabled = canMoveUp, onClick = onMoveUp,
            )
            IconToggleButton(
                icon = { Icon(MilkIcons.ChevronDown, "下移一层", tint = tint, modifier = Modifier.size(18.dp)) },
                enabled = canMoveDown, onClick = onMoveDown,
            )
            IconToggleButton(
                icon = {
                    Icon(
                        MilkIcons.MagnetSnap,
                        if (snapEnabled) "关闭吸附" else "开启吸附",
                        tint = if (snapEnabled) accentOnOverlay else OverlayMuted,
                        modifier = Modifier.size(18.dp),
                    )
                },
                enabled = true, active = snapEnabled, activeBg = accentOnOverlay.copy(alpha = 0.22f), onClick = onToggleSnap,
            )
            if (onEdit != null) {
                IconToggleButton(
                    icon = { Icon(MilkIcons.Edit, "编辑文字", tint = tint, modifier = Modifier.size(18.dp)) },
                    enabled = true, onClick = onEdit,
                )
            }
            if (onPlay != null) {
                IconToggleButton(
                    icon = { Icon(MilkIcons.Play, "播放媒体", tint = accentOnOverlay, modifier = Modifier.size(18.dp)) },
                    enabled = true, onClick = onPlay,
                )
            }
            IconToggleButton(
                icon = { Icon(MilkIcons.Sparkle, "发送给 Agent", tint = accentOnOverlay, modifier = Modifier.size(18.dp)) },
                enabled = true, onClick = onSend,
            )
            IconToggleButton(
                icon = { Icon(MilkIcons.Trash, "删除选中元素", tint = OverlayErrorDark, modifier = Modifier.size(18.dp)) },
                enabled = true, onClick = onDelete,
            )
            IconToggleButton(
                icon = { Icon(MilkIcons.Close, "取消选择", tint = tint, modifier = Modifier.size(18.dp)) },
                enabled = true, onClick = onClear,
            )
        }
    }
}

/** chrome 带边缘 hairline(1px,随主题;§5.1 顶栏/状态条/侧栏分界) —— 委托共享实现 */
internal fun Modifier.edgeHairline(
    color: Color,
    left: Boolean = false,
    top: Boolean = false,
    right: Boolean = false,
    bottom: Boolean = false,
): Modifier = milkEdgeHairline(color, left = left, top = top, right = right, bottom = bottom)

/** 顶栏图标钮:48dp 命中(A-09),图标保持 18dp;单击语义——不注册空双击/长按(A-34) */
@Composable
internal fun IconToggleButton(
    icon: @Composable () -> Unit,
    enabled: Boolean,
    active: Boolean = false,
    onClick: () -> Unit,
    badge: Boolean = false,
    activeBg: Color? = null,
    modifier: Modifier = Modifier,
) {
    val activeFill = activeBg ?: MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    Box(
        modifier
            .size(48.dp)
            .clip(RoundedCornerShape(MilkRadius.sm))
            .background(if (active) activeFill else Color.Transparent)
            .alpha(if (enabled) 1f else 0.38f)
            .softClickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        icon()
        if (badge) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 7.dp, end = 7.dp)
                    .size(6.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
            )
        }
    }
}

/** 新建页中央面板:位置 + 复用当前纸张;替换页面暂不实现。 */
@Composable
private fun NewPagePanel(
    anchorPageId: String?,
    paperDescription: String,
    onDismiss: () -> Unit,
    onInsert: (PageInsertPosition) -> Unit,
) {
    MilkActionPanel(
        title = "新建页面",
        subtitle = "添加位置 · $paperDescription",
        actions = listOf(
            MilkPanelAction(
                label = "页面之前",
                icon = MilkIcons.ChevronUp,
                trailingText = anchorPageId,
                enabled = anchorPageId != null,
                onClick = { onInsert(PageInsertPosition.BEFORE) },
            ),
            MilkPanelAction(
                label = "页面之后",
                icon = MilkIcons.ChevronDown,
                trailingText = anchorPageId,
                enabled = anchorPageId != null,
                onClick = { onInsert(PageInsertPosition.AFTER) },
            ),
            MilkPanelAction(
                label = "最后一页",
                icon = MilkIcons.Add,
                onClick = { onInsert(PageInsertPosition.END) },
            ),
        ),
        onDismiss = onDismiss,
    )
}

/** 中央二次确认(删除/跨页清除);不使用系统 AlertDialog,保持统一表面。 */
@Composable
internal fun ConfirmPagePanel(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    icon: ImageVector? = MilkIcons.Trash,
) {
    MilkConfirmDialog(
        title = title,
        body = message,
        confirmLabel = confirmLabel,
        onDismiss = onDismiss,
        onConfirm = onConfirm,
        destructive = true,
        icon = icon,
    )
}

/** 当前笔记本纸张摘要(新建页面板副标题;不逐页改纸张)。 */
private fun paperDescription(state: WriterUiState): String {
    val nb = state.notebook
    val paper = com.milknote.notes.model.PAPER_KINDS
        .firstOrNull { it.first == (nb?.paper ?: "dot") }
        ?.second ?: "点阵"
    val orientation = if (nb?.orientation == "landscape") "横向" else "竖向"
    return "沿用本书纸张:$paper · ${nb?.pageSize ?: "A4"} $orientation"
}

/** 双开分屏页码步进:32dp 点击区、禁用态明确,替代裸字符 */
@Composable
private fun SplitPageStep(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(MilkRadius.xs))
            .clickable(enabled = enabled, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = cs.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.38f),
        )
    }
}

/** 纸面画布:InkSurfaceView(device-mi 拦截器 + 按住修饰接线在此) */
@Composable
private fun PaperCanvas(
    vm: WriterViewModel,
    state: WriterUiState,
    dark: Boolean,
    penConnected: Boolean,
    viewport: WriterViewport,
    readingMode: Boolean,
    penHoldActions: Set<PenHoldAction>,
    swipeNewPage: Boolean = true,
) {
    val workspace = LocalMilkCanvas.current.toArgb()
    val themedPaper = LocalMilkWriterPaper.current.toArgb()
    AndroidView(
        factory = { ctx ->
            InkSurfaceView(ctx).apply {
                viewport.attach(this)
                inputInterceptor = ServiceLocator.penPort::onDispatchTouchEvent
                onPreviousPage = vm::previousPage
                onNextPage = vm::nextPage
                // 按住+书写修饰(PEN-ADAPTATION §4.3):落笔瞬间同步查询
                // 「主/副键按住」触发器 → 映射动作 → 套索圈选/临时橡皮
                holdActionProvider = {
                    val trigger = ServiceLocator.penPort.holdWriteTrigger
                    when (trigger?.let { ServiceLocator.penRouter.actionOf(it) }) {
                        PenAction.LASO -> InkAction.LASO
                        PenAction.TEMP_ERASER -> InkAction.TEMP_ERASER
                        else -> null
                    }
                }
            }
        },
        update = { view ->
            view.controller = vm.controller
            view.penHoldActions = penHoldActions
            val spec = state.notebook?.pageSpec(state.currentPageId)
            view.paperStyle = spec?.paper ?: "dot"
            view.imageDir = state.notebook?.id?.let { ServiceLocator.repository.notebookDir(it) }
            view.frontBufferEnabled = state.frontBufferEnabled
            view.readingMode = readingMode
            view.applyWriterPaper(dark, workspace, themedPaper, spec?.paperColor)
            view.penConnected = penConnected
            view.canTurnPrevious = state.canPreviousPage
            view.canTurnNext = state.canNextPage
            view.onNextPageAtEnd = if (swipeNewPage) vm::appendPageAtEnd else null
            // 纸张尺寸+方向(旧笔记本缺字段 → A4 竖,几何与历史一致)
            val nb = state.notebook
            val (pw, ph) = nb?.pageMm(state.currentPageId, view.mmToPx) ?: (210f * view.mmToPx to 297f * view.mmToPx)
            view.bindPage(nb?.id.orEmpty(), state.currentPageId, pw, ph)
        },
        modifier = Modifier.fillMaxSize().testTag("writer-paper"),
    )
}

/** 双开分屏右侧独立纸面画布 */
@Composable
private fun SplitPaperCanvas(
    vm: WriterViewModel,
    state: WriterUiState,
    dark: Boolean,
    penConnected: Boolean,
    viewport: WriterViewport,
    readingMode: Boolean,
    penHoldActions: Set<PenHoldAction>,
) {
    val splitNb = state.splitNotebook ?: return
    val workspace = LocalMilkCanvas.current.toArgb()
    val themedPaper = LocalMilkWriterPaper.current.toArgb()
    AndroidView(
        factory = { ctx ->
            InkSurfaceView(ctx).apply {
                viewport.attach(this)
                inputInterceptor = ServiceLocator.penPort::onDispatchTouchEvent
                onPreviousPage = { vm.stepSplitPage(-1) }
                onNextPage = { vm.stepSplitPage(1) }
            }
        },
        update = { view ->
            view.controller = vm.splitController
            view.penHoldActions = penHoldActions
            val spec = splitNb.pageSpec(state.splitPageId)
            view.paperStyle = spec.paper
            view.imageDir = ServiceLocator.repository.notebookDir(splitNb.id)
            view.frontBufferEnabled = state.frontBufferEnabled
            view.readingMode = readingMode
            view.applyWriterPaper(dark, workspace, themedPaper, spec.paperColor)
            view.penConnected = penConnected
            view.canTurnPrevious = state.splitPageIndex > 0
            view.canTurnNext = state.splitPageIndex >= 0 && state.splitPageIndex < state.splitPages.lastIndex
            val (pw, ph) = splitNb.pageMm(state.splitPageId, view.mmToPx)
            view.bindPage(splitNb.id, state.splitPageId, pw, ph)
        },
        modifier = Modifier.fillMaxSize().testTag("writer-split-paper"),
    )
}

private fun InkSurfaceView.applyWriterPaper(dark: Boolean, workspace: Int, themedPaper: Int, savedColor: String?) {
    darkTheme = dark
    backdropColor = workspace
    val savedPaperColor = savedColor?.let { runCatching { android.graphics.Color.parseColor(it) }.getOrNull() }
        ?: android.graphics.Color.WHITE
    if (!dark) paperColor = savedPaperColor
    editorDarkPaperColor = themedPaper
    editorPaperPatternOpacity = 0.62f
    preservePdfInkColors = true
}

/** 顶栏 Agent / ⌥A:直接开 ⑤ 抽屉(当前页上下文,无选区;AGENT-BACKEND §8.3) */
private fun openAgentDrawer(vm: WriterViewModel) {
    val st = vm.state.value
    val nb = st.notebook ?: return
    ServiceLocator.agentController.openDrawer(com.milknote.agent.PageRef(nb.id, st.currentPageId), async = true)
}

/** Agent 空态三动作(A-19):绑定当前页并直接执行意图(与 ⌘K 同管线) */
private fun quickAgentIntent(vm: WriterViewModel, intent: com.milknote.agent.Intents.Id) {
    val st = vm.state.value
    val nb = st.notebook ?: return
    ServiceLocator.agentController.let {
        it.bindPage(com.milknote.agent.PageRef(nb.id, st.currentPageId))
        it.quickIntent(intent)
    }
}

private fun writerDockAvailableWidth(width: Dp, rail: Dp, studio: Dp): Dp =
    (width - rail - studio - 24.dp).coerceAtLeast(0.dp)

private fun writerDockAvailableHeight(height: Dp, chrome: Dp): Dp =
    (height - chrome - 24.dp).coerceAtLeast(0.dp)

/**
 * 悬浮笔匣与拖拽落位预览的独立层:页面栏宽 / Studio 抽屉宽的读取全部收在这里,
 * 抽屉开合与调宽只重组这一小块,纸面画布、顶栏、选区条不再跟着整树重组。
 */
@Composable
private fun BoxScope.WriterMinorDockLayer(
    availableWidth: Dp,
    availableHeight: Dp,
    chromeHeight: Dp,
    dock: MinorDock,
    preview: MinorDock?,
    showDock: Boolean,
    railWidth: () -> Dp,
    studioInset: () -> Dp,
    dockContent: @Composable (MinorDock, Dp, Dp) -> Unit,
) {
    // 笔匣可用宽度随两侧栏宽收缩;顶/底停靠的居中偏移走布局期,动画期间零重组。
    // 内容宽度按一个工具槽(48dp)量化:位移动画仍逐帧,但工具栏只在跨槽时重组,
    // 避免 260ms 内每帧重排整条笔匣导致掉帧。
    val density = LocalDensity.current
    val contentMaxWidth by remember(availableWidth, density) {
        derivedStateOf {
            val raw = writerDockAvailableWidth(availableWidth, railWidth(), studioInset())
            val stepPx = with(density) { WriterMinorToolbarHeight.toPx() }
            val rawPx = with(density) { raw.toPx() }
            // 不足一个槽时保持连续,避免刚展开/收起时宽度被量化到 0 或越界
            val quantizedPx = if (rawPx <= stepPx) rawPx else (rawPx / stepPx).toInt() * stepPx
            with(density) { quantizedPx.toDp() }
        }
    }
    val contentMaxHeight = writerDockAvailableHeight(availableHeight, chromeHeight)
    if (showDock) {
        val dockModifier = when (dock) {
            MinorDock.TOP -> Modifier
                .align(Alignment.TopCenter)
                .offset { IntOffset(((railWidth() - studioInset()) / 2).roundToPx(), 0) }
                .padding(top = chromeHeight + 10.dp)
            MinorDock.BOTTOM -> Modifier
                .align(Alignment.BottomCenter)
                .offset { IntOffset(((railWidth() - studioInset()) / 2).roundToPx(), 0) }
                .padding(bottom = 14.dp)
            MinorDock.LEFT -> Modifier
                .align(Alignment.CenterStart)
                .offset { IntOffset((railWidth() + 10.dp).roundToPx(), 0) }
                .padding(top = chromeHeight + 12.dp, bottom = 12.dp)
            MinorDock.RIGHT -> Modifier
                .align(Alignment.CenterEnd)
                .offset { IntOffset(-(studioInset() + 10.dp).roundToPx(), 0) }
                .padding(top = chromeHeight + 12.dp, bottom = 12.dp)
        }
        Box(dockModifier) { dockContent(dock, contentMaxWidth, contentMaxHeight) }
    }
    // 拖拽中的停靠预览:目标边显示半透明落位条(松手前可见"会停到哪")
    preview?.let { target ->
        val previewShape = PillShape
        val previewWidth = minOf(320.dp, contentMaxWidth.coerceAtLeast(120.dp))
        val previewHeight = minOf(220.dp, contentMaxHeight.coerceAtLeast(120.dp))
        val previewModifier = when (target) {
            MinorDock.TOP -> Modifier
                .align(Alignment.TopCenter)
                .offset { IntOffset(((railWidth() - studioInset()) / 2).roundToPx(), 0) }
                .padding(top = chromeHeight + 10.dp)
                .width(previewWidth)
                .height(WriterMinorBarThickness)
            MinorDock.BOTTOM -> Modifier
                .align(Alignment.BottomCenter)
                .offset { IntOffset(((railWidth() - studioInset()) / 2).roundToPx(), 0) }
                .padding(bottom = 14.dp)
                .width(previewWidth)
                .height(WriterMinorBarThickness)
            MinorDock.LEFT -> Modifier
                .align(Alignment.CenterStart)
                .offset { IntOffset((railWidth() + 10.dp).roundToPx(), 0) }
                .padding(top = chromeHeight + 12.dp)
                .width(WriterMinorBarThickness)
                .height(previewHeight)
            MinorDock.RIGHT -> Modifier
                .align(Alignment.CenterEnd)
                .offset { IntOffset(-(studioInset() + 10.dp).roundToPx(), 0) }
                .padding(top = chromeHeight + 12.dp)
                .width(WriterMinorBarThickness)
                .height(previewHeight)
        }
        Box(
            previewModifier
                .padding(6.dp)
                .clip(previewShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                .border(1.dp, MaterialTheme.colorScheme.primary, previewShape)
                .testTag("writer-dock-preview"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                MilkIcons.GripDots,
                "停靠预览",
                Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/**
 * 横向让位(左侧页面栏 + 右侧 Studio 抽屉):宽度在布局阶段才读取,
 * 栏宽动画只驱动重测/重放,不驱动组合 —— 分屏画布与笔匣随之平移而不重组。
 */
private fun Modifier.railInsets(start: () -> Dp, end: () -> Dp): Modifier =
    layout { measurable, constraints ->
        val startPx = start().roundToPx()
        val endPx = end().roundToPx()
        val contentWidth = if (constraints.hasBoundedWidth) {
            (constraints.maxWidth - startPx - endPx).coerceAtLeast(0)
        } else {
            constraints.maxWidth
        }
        val placeable = measurable.measure(
            Constraints(
                minWidth = contentWidth,
                maxWidth = contentWidth,
                minHeight = constraints.minHeight,
                maxHeight = constraints.maxHeight,
            ),
        )
        val containerWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else placeable.width + startPx + endPx
        layout(containerWidth, placeable.height) { placeable.place(startPx, 0) }
    }
