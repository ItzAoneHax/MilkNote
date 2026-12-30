package com.milknote.app.ui.settings

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.milknote.app.di.ServiceLocator
import com.milknote.app.ui.common.MilkConfirmDialog
import com.milknote.app.ui.common.MilkIcons
import com.milknote.app.ui.common.MilkOptionCard
import com.milknote.app.ui.common.MilkOptionRow
import com.milknote.app.ui.common.MilkSegmented
import com.milknote.app.ui.common.MilkSwitch
import com.milknote.app.ui.common.MilkTextField
import com.milknote.app.ui.common.MilkToast
import com.milknote.app.ui.common.PaperColorSelector
import com.milknote.app.ui.theme.AccentTone
import com.milknote.app.ui.theme.DarkBase
import com.milknote.app.ui.theme.LocalMilkDark
import com.milknote.app.ui.theme.LocalMilkMotion
import com.milknote.app.ui.theme.LocalMilkWarning
import com.milknote.app.ui.theme.MilkMotion
import com.milknote.app.ui.theme.MilkRadius
import com.milknote.app.ui.theme.MilkSpace
import com.milknote.app.ui.theme.MilkText
import com.milknote.app.ui.theme.PaperLight
import com.milknote.app.ui.theme.UiTextScale
import com.milknote.app.ui.writer.MinorDock
import com.milknote.device.pen.PenAction
import com.milknote.device.pen.PenTrigger
import com.milknote.ink.input.PenHoldAction
import com.milknote.ink.input.PressureCurve
import com.milknote.ink.model.PressureGamma
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 设置页(第二代 · DESIGN-V2):
 * - ≥680dp:224dp 通栏左导航(底色铺满全高、延伸进系统栏)+ 右侧 ≤640dp 居中列
 * - <680dp:紧凑顶部栏(返回 + 标题 + 分组徽标 + 横向胶囊条)+ 全宽内容列
 * 六个分区:外观 / 书写 / 触控笔 / 手势与快捷键 / 模型与隐私 / 存储与更新。所有开关即时生效并持久化(DataStore)。
 */
@Composable
fun SettingsScreen(onBack: () -> Unit, initialPage: String = "appearance") {
    val scope = rememberCoroutineScope()
    val settings = ServiceLocator.appSettings
    val appSettings by settings.flow.collectAsState(initial = AppSettings())
    val router = ServiceLocator.penRouter
    val mapping by router.mapping.collectAsState()
    val caps by ServiceLocator.penPort.capabilities.collectAsState()
    val battery by ServiceLocator.penBattery.level.collectAsState()
    val batterySource by ServiceLocator.penBattery.sourceName.collectAsState()

    var page by rememberSaveable(initialPage) { mutableStateOf(initialPage) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var compactSearchOpen by rememberSaveable { mutableStateOf(false) }
    var toastText by remember { mutableStateOf<String?>(null) }
    var toastNonce by remember { mutableStateOf(0) }
    var toastVisible by remember { mutableStateOf(false) }
    val reducedMotion = LocalMilkMotion.current
    val searching = searchQuery.isNotBlank()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    // 窄屏内容列的滚动位置:顶栏底边 hairline 只在离开顶部后浮现(宽度/断点切换时复用同一状态)
    val narrowScrollState = rememberScrollState()
    val wideScrollState = rememberScrollState()
    val narrowScrolled by remember(searching) { derivedStateOf { !searching && narrowScrollState.value > 0 } }

    // 以递增序号驱动:同一句提示连续触发两次也会重新弹出
    LaunchedEffect(toastNonce) {
        if (toastNonce > 0) {
            toastVisible = true
            delay(1800)
            toastVisible = false
        }
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) ServiceLocator.penBattery.refresh()
    }

    val clearSearch = {
        searchQuery = ""
        compactSearchOpen = false
        focus.clearFocus()
        keyboard?.hide()
        Unit
    }
    val back = { if (searching || compactSearchOpen) clearSearch() else onBack() }
    BackHandler(enabled = searching || compactSearchOpen, onBack = clearSearch)
    val selectPage: (String) -> Unit = {
        if (page != it || searching) {
            scope.launch {
                wideScrollState.scrollTo(0)
                narrowScrollState.scrollTo(0)
            }
        }
        page = it
        clearSearch()
    }
    val showToast: (String) -> Unit = { msg -> toastText = msg; toastNonce++ }

    val searchEntries = if (searching) {
        settingsSearchEntries(appSettings, mapping, caps, battery, batterySource, permLauncher, showToast)
    } else {
        emptyList()
    }

    // 页面内容:分区组内紧凑 8dp、组间 22dp(间距必须落在 AnimatedContent 内部的 Column 上)
    val pageBody: @Composable () -> Unit = {
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                MilkMotion.pageEnter(reducedMotion).togetherWith(MilkMotion.pageExit(reducedMotion))
            },
            label = "settingsPage",
        ) { p ->
            Column(
                Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                when (p) {
                    "appearance" -> AppearancePage(
                        appSettings = appSettings,
                        setThemeMode = { ServiceLocator.appScope.launch(Dispatchers.Main.immediate) { settings.setThemeMode(it) } },
                        setAccent = { ServiceLocator.appScope.launch(Dispatchers.Main.immediate) { settings.setAccentTone(it) } },
                        setDarkBase = { ServiceLocator.appScope.launch(Dispatchers.Main.immediate) { settings.setDarkBase(it) } },
                        setTextScale = { ServiceLocator.appScope.launch(Dispatchers.Main.immediate) { settings.setUiTextScale(it) } },
                        setReducedMotion = { ServiceLocator.appScope.launch(Dispatchers.Main.immediate) { settings.setReducedMotion(it) } },
                        setCoverScale = { ServiceLocator.appScope.launch(Dispatchers.Main.immediate) { settings.setCoverScale(it) } },
                        setDefaultPaper = { ServiceLocator.appScope.launch(Dispatchers.Main.immediate) { settings.setDefaultPaper(it) } },
                        setDefaultPaperColor = { ServiceLocator.appScope.launch(Dispatchers.Main.immediate) { settings.setDefaultPaperColor(it) } },
                        setBookshelfList = { ServiceLocator.appScope.launch(Dispatchers.Main.immediate) { settings.setBookshelfListView(it) } },
                        setWriterDock = { ServiceLocator.appScope.launch(Dispatchers.Main.immediate) { settings.setWriterDock(it) } },
                    )
                    "writing" -> WritingPage(
                        appSettings = appSettings,
                        setPressure = { ServiceLocator.appScope.launch(Dispatchers.Main.immediate) { settings.setPressureGamma(it) } },
                        setFrontBuffer = { ServiceLocator.appScope.launch(Dispatchers.Main.immediate) { settings.setFrontBufferInk(it) } },
                        setSwipeNewPage = { ServiceLocator.appScope.launch(Dispatchers.Main.immediate) { settings.setSwipeNewPage(it) } },
                        setPenHoldAction = { action, enabled -> ServiceLocator.appScope.launch(Dispatchers.Main.immediate) { settings.setPenHoldAction(action, enabled) } },
                    )
                    "pen" -> PenPage(
                        mapping = mapping,
                        caps = caps,
                        battery = battery,
                        batterySource = batterySource,
                        permLauncher = permLauncher,
                    )
                    "shortcuts" -> ShortcutsPage()
                    "agent" -> {
                        SettingsPageHeader("模型与隐私")
                        SettingsGroup {
                            SettingsSectionHeader("模型服务")
                            AgentSettingsSection()
                        }
                        AgentBehaviorSettingsSection()
                        SettingsGroup {
                            SettingsSectionHeader("隐私")
                            SettingsCard {
                                SettingsRow(
                                    title = "API Key 存储",
                                    subtitle = "Android Keystore 加密",
                                    trailing = {
                                        Text(
                                            "仅本机",
                                            style = MilkText.monoBody,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    },
                                )
                                Hairline()
                                SettingsRow(
                                    title = "上下文边界",
                                    subtitle = "只上传显式框选的切片或手动附加的页面，不扫描整本笔记",
                                )
                            }
                        }
                    }
                    "storage" -> StoragePage(appSettings = appSettings, onToast = showToast)
                    "skills_tools" -> SkillsAndToolsPage()
                }
            }
        }
    }

    val content: @Composable (Modifier, Boolean) -> Unit = { modifier, wide ->
        val horizontalPadding = if (wide) 36.dp else MilkSpace.xl
        Box(modifier, contentAlignment = Alignment.TopCenter) {
            val column = Modifier.widthIn(max = 640.dp).fillMaxWidth()
            if (searching) {
                SettingsSearchResults(searchQuery, searchEntries, selectPage, horizontalPadding, column)
            } else {
                Column(
                    column
                        .verticalScroll(if (wide) wideScrollState else narrowScrollState)
                        .padding(horizontal = horizontalPadding, vertical = if (wide) 28.dp else MilkSpace.xl),
                ) { pageBody() }
            }
        }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        val wide = maxWidth >= 680.dp
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                SettingsNavRail(
                    selected = page,
                    onSelect = selectPage,
                    versionLine = "v${com.milknote.app.BuildConfig.VERSION_NAME}\n${fmtTime(com.milknote.app.BuildConfig.BUILD_TIME)}",
                    onBack = back,
                    searchQuery = searchQuery,
                    onSearchChange = { searchQuery = it },
                )
                content(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        // 侧栏自己吃 Start 侧 safe area,内容只吃 Vertical + End,避免双份内边距
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.End),
                        )
                        .imePadding(),
                    true,
                )
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                SettingsCompactBar(
                    selected = page,
                    onSelect = selectPage,
                    onBack = back,
                    searchQuery = searchQuery,
                    onSearchChange = { searchQuery = it },
                    scrolled = narrowScrolled,
                    searchOpen = compactSearchOpen,
                    onToggleSearch = {
                        if (compactSearchOpen || searching) clearSearch() else compactSearchOpen = true
                    },
                )
                content(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                        )
                        .imePadding(),
                    false,
                )
            }
        }

        MilkToast(
            visible = toastVisible,
            text = toastText.orEmpty(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
                .padding(bottom = MilkSpace.xxl),
        )
    }
}

// ==================== 外观 ====================

@Composable
private fun AppearancePage(
    appSettings: AppSettings,
    setThemeMode: (ThemeMode) -> Unit,
    setAccent: (AccentTone) -> Unit,
    setDarkBase: (DarkBase) -> Unit,
    setTextScale: (UiTextScale) -> Unit,
    setReducedMotion: (Boolean) -> Unit,
    setCoverScale: (CoverScale) -> Unit,
    setDefaultPaper: (String) -> Unit,
    setDefaultPaperColor: (String) -> Unit,
    setBookshelfList: (Boolean) -> Unit,
    setWriterDock: (MinorDock) -> Unit,
) {
    SettingsPageHeader("外观")
    SettingsGroup {
        SettingsSectionHeader("主题模式", THEME_DESCRIPTION)
        ThemeModeOptions(appSettings.themeMode, appSettings.darkBase, setThemeMode)
    }
    SettingsGroup {
        SettingsSectionHeader("强调色")
        AccentToneRow(selected = appSettings.accentTone, onSelect = setAccent)
    }
    SettingsGroup {
        SettingsSectionHeader("界面")
        SettingsCard {
            AppearanceChoiceRow(
                title = "深色背景",
                subtitle = if (!LocalMilkDark.current) "切换到深色模式后生效" else null,
                options = DarkBase.entries,
                selected = appSettings.darkBase,
                label = { it.label },
                onSelect = setDarkBase,
                enabled = LocalMilkDark.current,
            )
            Hairline()
            AppearanceChoiceRow(
                title = "字号",
                options = UiTextScale.entries,
                selected = appSettings.uiTextScale,
                label = { it.label },
                onSelect = setTextScale,
            )
            Hairline()
            SettingsToggleRow(
                title = "减弱动效",
                checked = appSettings.reducedMotion,
                onChange = setReducedMotion,
            )
        }
    }
    SettingsGroup {
        SettingsSectionHeader("书架")
        SettingsCard {
            AppearanceChoiceRow(
                title = "默认视图",
                options = listOf(false, true),
                selected = appSettings.bookshelfListView,
                label = ::bookshelfViewLabel,
                onSelect = setBookshelfList,
            )
            Hairline()
            Column(Modifier.padding(horizontal = MilkSpace.lg, vertical = MilkSpace.md)) {
                Text("封面尺寸", style = MilkText.rowTitle, color = MaterialTheme.colorScheme.onBackground)
                Spacer(Modifier.height(10.dp))
                MilkOptionRow(itemCount = CoverScale.entries.size) { index ->
                    val scale = CoverScale.entries[index]
                    CoverScaleOptionTile(
                        scale = scale,
                        selected = appSettings.coverScale == scale,
                        onClick = { setCoverScale(scale) },
                    )
                }
            }
        }
    }
    SettingsGroup {
        SettingsSectionHeader("默认纸张")
        SettingsCard {
            Column(Modifier.padding(horizontal = MilkSpace.lg, vertical = MilkSpace.md)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "默认纸纹",
                        style = MilkText.rowTitle,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "长按纸样预览",
                        style = MilkText.micro,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(10.dp))
                DefaultPaperKindSelector(
                    selected = appSettings.defaultPaper,
                    onSelect = setDefaultPaper,
                    paperColor = appSettings.defaultPaperColor,
                )
            }
            Hairline()
            Column(Modifier.padding(horizontal = MilkSpace.lg, vertical = MilkSpace.md)) {
                Text("默认纸色", style = MilkText.rowTitle, color = MaterialTheme.colorScheme.onBackground)
                Spacer(Modifier.height(10.dp))
                PaperColorSelector(selected = appSettings.defaultPaperColor, onSelect = setDefaultPaperColor)
            }
        }
    }
    SettingsGroup {
        SettingsSectionHeader("书写页")
        SettingsCard {
            Column(Modifier.padding(horizontal = MilkSpace.lg, vertical = MilkSpace.md)) {
                Text("笔匣停靠", style = MilkText.rowTitle, color = MaterialTheme.colorScheme.onBackground)
                Spacer(Modifier.height(10.dp))
                MilkOptionRow(itemCount = MinorDock.entries.size) { index ->
                    val dock = MinorDock.entries[index]
                    DockOptionTile(
                        dock = dock,
                        selected = appSettings.writerDock == dock,
                        onClick = { setWriterDock(dock) },
                    )
                }
            }
        }
    }
}

/** 主题预览卡:缩小的「纸面 + chrome」小样,跟随系统 = 左亮右暗对半 */
// ==================== 书写 ====================

@Composable
private fun WritingPage(
    appSettings: AppSettings,
    setPressure: (PressureGamma) -> Unit,
    setFrontBuffer: (Boolean) -> Unit,
    setSwipeNewPage: (Boolean) -> Unit,
    setPenHoldAction: (PenHoldAction, Boolean) -> Unit,
) {
    SettingsPageHeader("书写")
    SettingsGroup {
        SettingsSectionHeader("压感曲线", PRESSURE_DESCRIPTION)
        MilkOptionRow(itemCount = PressureGamma.entries.size) { index ->
            val gamma = PressureGamma.entries[index]
            PressureCurveCard(
                gamma = gamma,
                selected = appSettings.pressureGamma == gamma,
                onClick = { setPressure(gamma) },
            )
        }
    }
    PenHoldSettings(appSettings.penHoldActions, setPenHoldAction)
    SettingsGroup {
        SettingsSectionHeader("出墨与翻页")
        SettingsCard {
            SettingsToggleRow(
                title = "前置缓冲出墨",
                subtitle = FRONT_BUFFER_DESCRIPTION,
                checked = appSettings.frontBufferInk,
                onChange = setFrontBuffer,
            )
            Hairline()
            SettingsToggleRow(
                title = SWIPE_NEW_PAGE_TITLE,
                subtitle = SWIPE_NEW_PAGE_DESCRIPTION,
                checked = appSettings.swipeNewPage,
                onChange = setSwipeNewPage,
            )
        }
    }
}

/** 压感曲线卡:左轻右重的示意笔迹(走真实 PressureCurve) */
@Composable
private fun PressureCurveCard(gamma: PressureGamma, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val ink = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    MilkOptionCard(
        selected = selected,
        label = gamma.label,
        onClick = onClick,
        modifier = modifier,
        meta = "γ ${gamma.gamma}",
    ) {
        Canvas(Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 2.dp)) {
            val steps = 48
            val maxR = size.height * 0.32f
            var prev: Offset? = null
            for (i in 0..steps) {
                val t = i / steps.toFloat()
                val x = 4f + (size.width - 8f) * t
                val y = size.height / 2f
                val r = PressureCurve.widthRatio(com.milknote.ink.model.InkTool.PEN, t, gamma)
                val radius = maxR * r / PressureCurve.MAX_RATIO
                val p = Offset(x, y)
                prev?.let { drawLine(ink, it, p, strokeWidth = radius * 2f, cap = StrokeCap.Round) }
                prev = p
            }
        }
    }
}

// ==================== 触控笔 ====================

@Composable
private fun PenPage(
    mapping: Map<PenTrigger, PenAction>,
    caps: com.milknote.device.pen.PenCapabilities?,
    battery: Int,
    batterySource: String?,
    permLauncher: androidx.activity.compose.ManagedActivityResultLauncher<String, Boolean>,
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val router = ServiceLocator.penRouter
    val takeoverGranted = remember { com.milknote.app.pen.PenKeyTakeover.canWrite(ctx) }

    SettingsPageHeader("触控笔")
    SettingsGroup {
        SettingsSectionHeader("长按接管", "接管后书写页内长按侧键不触发系统行为（无提示）")
        SettingsCard {
            if (takeoverGranted) {
                StatusLine("长按接管已启用，长按侧键完全交由下方映射", tone = StatusTone.OK)
            } else {
                val adbCmd = "adb shell pm grant com.milknote.app android.permission.WRITE_SECURE_SETTINGS"
                var copiedCmd by remember { mutableStateOf(false) }
                LaunchedEffect(copiedCmd) {
                    if (copiedCmd) {
                        kotlinx.coroutines.delay(1500)
                        copiedCmd = false
                    }
                }
                StatusLine("未激活：长按侧键仍触发系统截图 / 小米创作。连接电脑执行一次命令即可激活：", tone = StatusTone.WARN)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = MilkSpace.lg, end = MilkSpace.lg, bottom = MilkSpace.md)
                        .clip(RoundedCornerShape(MilkRadius.sm))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(MilkRadius.sm))
                        .padding(start = MilkSpace.md, end = MilkSpace.xs, top = MilkSpace.xs, bottom = MilkSpace.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        adbCmd,
                        style = MilkText.monoMicro,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(MilkSpace.sm))
                    com.milknote.app.ui.common.MilkInlineAction(
                        label = if (copiedCmd) "已复制" else "复制",
                        icon = if (copiedCmd) MilkIcons.Check else MilkIcons.Copy,
                        tone = if (copiedCmd) com.milknote.app.ui.common.MilkInlineTone.SUCCESS else com.milknote.app.ui.common.MilkInlineTone.NEUTRAL,
                        minWidth = 74.dp,
                        onClick = {
                            val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                            cm?.setPrimaryClip(android.content.ClipData.newPlainText("adb", adbCmd))
                            copiedCmd = true
                        },
                    )
                }
            }
        }
    }
    SettingsGroup {
        SettingsSectionHeader("按键映射", PEN_MAPPING_DESCRIPTION)
        SettingsCard {
            if (caps == null) {
                StatusLine("未检测到笔事件——按键探测后将按实际能力过滤", tone = StatusTone.NEUTRAL)
            }
            supportedTriggers(caps?.stylusButtonCount).forEachIndexed { idx, trigger ->
                if (idx > 0 || caps == null) Hairline()
                SelectRow(
                    title = trigger.label,
                    items = PenAction.entries,
                    selected = mapping[trigger] ?: PenAction.NONE,
                    label = { it.label },
                    onPick = { router.rebind(trigger, it) },
                )
            }
            Hairline()
            Row(
                Modifier.fillMaxWidth().padding(horizontal = MilkSpace.md, vertical = MilkSpace.xs),
                horizontalArrangement = Arrangement.End,
            ) {
                TextAction("恢复默认映射", onClick = { router.resetDefault() })
            }
        }
    }
    SettingsGroup {
        SettingsSectionHeader("笔电量")
        SettingsCard {
            SettingsRow(
                title = "电量",
                subtitle = batteryDescription(batterySource),
                trailing = { PenBatteryValue(battery) },
            )
            if (!ServiceLocator.penBattery.permissionGranted) {
                Hairline()
                SettingsRow(
                    title = "蓝牙权限",
                    subtitle = "读取笔电量需要蓝牙连接权限",
                    trailing = {
                        TextAction("授予权限", primary = true) {
                            permLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                        }
                    },
                )
            }
        }
    }
}

internal fun batteryDescription(source: String?): String =
    (source?.let { "来源 $it" } ?: "未识别到笔") + " · Battery 0x180F 订阅，磁吸吸附自动更新"

@Composable
internal fun PenBatteryValue(battery: Int) {
    Text(
        if (battery < 0) "--%" else "$battery%",
        style = MilkText.pageTitle,
        color = if (battery in 0..19) LocalMilkWarning.current else MaterialTheme.colorScheme.onBackground,
    )
}

/** Trigger 列表按实际能力过滤 */
internal fun supportedTriggers(buttonCount: Int?): List<PenTrigger> = buildList {
    if (buttonCount == null || buttonCount >= 1) {
        add(PenTrigger.PRIMARY_TAP)
        add(PenTrigger.PRIMARY_DOUBLE)
        add(PenTrigger.PRIMARY_LONG)
        add(PenTrigger.PRIMARY_HOLD_WRITE)
    }
    if (buttonCount == null || buttonCount >= 2) {
        add(PenTrigger.SECONDARY_TAP)
        add(PenTrigger.SECONDARY_HOLD_WRITE)
    }
}

// ==================== 手势与快捷键 ====================

@Composable
private fun ShortcutsPage() {
    SettingsPageHeader("手势与快捷键")
    SettingsGroup {
        SettingsSectionHeader("外接键盘")
        SettingsCard {
            ShortcutRow("搜索与命令面板", "⌘ K")
            Hairline()
            ShortcutRow("右侧 AI / 伴随笔记面板", "⌥ A")
            Hairline()
            ShortcutRow("框选提问", "笔键长按 / 笔匣框选")
        }
    }
    SettingsGroup {
        SettingsSectionHeader("触控手势")
        SettingsCard {
            SettingsRow(title = "手指平移与缩放", subtitle = ZOOM_DESCRIPTION)
            Hairline()
            SettingsRow(title = "滑动翻页", subtitle = TURN_DESCRIPTION)
        }
    }
}

// ==================== 存储与更新 ====================

@Composable
private fun StoragePage(appSettings: AppSettings, onToast: (String) -> Unit) {
    val settings = ServiceLocator.appSettings

    SettingsPageHeader("存储与更新")
    SettingsGroup {
        SettingsSectionHeader("本地数据")
        SettingsCard {
            SettingsRow(
                title = "存储目录",
                subtitle = "notebooks/*.milk",
                trailing = {
                    Text(
                        "本地",
                        style = MilkText.monoBody,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
            )
            Hairline()
            TrashAction(onToast)
            Hairline()
            // 三个互斥档位:独占一行排布,窄屏也不挤压标题列
            SettingsRow(
                title = "回收站保留时长",
                subtitle = TRASH_DAYS_DESCRIPTION,
            )
            Box(Modifier.padding(start = MilkSpace.lg, end = MilkSpace.lg, bottom = 14.dp)) {
                MilkSegmented(
                    options = trashDaysOptions,
                    selected = appSettings.trashDays,
                    label = ::trashDaysLabel,
                    onSelect = { days -> ServiceLocator.appScope.launch(Dispatchers.Main.immediate) { settings.setTrashDays(days) } },
                    modifier = Modifier.fillMaxWidth().widthIn(max = 260.dp),
                )
            }
        }
    }

    SettingsGroup {
        SettingsSectionHeader("更新服务器")
        SettingsCard {
            StatusLine(
                "当前 v${com.milknote.app.BuildConfig.VERSION_NAME} · 构建 ${fmtTime(com.milknote.app.BuildConfig.BUILD_TIME)}",
                tone = StatusTone.NEUTRAL, mono = true,
            )
            Hairline()
            UpdateServerControls(appSettings.updateServer, pageLayout = true)
        }
        FooterHint("电脑上运行 ./gradlew :app:serveUpdates 启动更新服务", mono = true)
    }
}

@Composable
internal fun UpdateServerControls(savedAddress: String, pageLayout: Boolean = false) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val settings = ServiceLocator.appSettings
    val updater = ServiceLocator.appUpdater
    val state by updater.state.collectAsState()
    var server by rememberSaveable(savedAddress) { mutableStateOf(savedAddress) }
    val serverDirty = AppUpdater.normalizeServer(server) != savedAddress
    if (pageLayout) {
        SettingsInputField(
            value = server,
            onValueChange = { server = it },
            placeholder = "http://192.168.x.x:8765",
            label = "电脑地址",
            dirty = serverDirty,
            onSave = { ServiceLocator.appScope.launch { settings.setUpdateServer(AppUpdater.normalizeServer(server)) } },
            onCancel = { server = savedAddress },
        )
        Hairline()
    } else {
        MilkTextField(
            value = server,
            onValueChange = { server = it },
            placeholder = "http://192.168.x.x:8765",
            label = "电脑地址",
            mono = true,
            onClear = { server = "" },
        )
        if (serverDirty) {
            TextAction("保存地址", primary = true) {
                ServiceLocator.appScope.launch { settings.setUpdateServer(AppUpdater.normalizeServer(server)) }
            }
        }
    }
    val statusText = when (val s = state) {
        is AppUpdater.State.Idle -> if (server.isBlank()) "填电脑地址后检查" else "就绪"
        is AppUpdater.State.Checking -> "检查中…"
        is AppUpdater.State.UpToDate -> "已是最新版本"
        is AppUpdater.State.Available -> "发现新版本 ${s.latest.versionName}（${fmtTime(s.latest.buildTime)}）"
        is AppUpdater.State.Downloading -> "下载中 ${s.percent}%"
        is AppUpdater.State.ReadyToInstall -> "已下载，点击「安装」"
        is AppUpdater.State.Failed -> "失败：${s.reason}"
    }
    Row(
        Modifier.fillMaxWidth().padding(
            horizontal = if (pageLayout) MilkSpace.lg else 0.dp,
            vertical = if (pageLayout) MilkSpace.md else MilkSpace.xs,
        ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state is AppUpdater.State.Checking || state is AppUpdater.State.Downloading) {
            androidx.compose.material3.CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(MilkSpace.sm))
        }
        Text(
            statusText,
            style = MilkText.caption,
            color = when (state) {
                is AppUpdater.State.Failed -> MaterialTheme.colorScheme.error
                is AppUpdater.State.UpToDate -> com.milknote.app.ui.theme.LocalMilkSuccess.current
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.weight(1f),
        )
        when (val s = state) {
            is AppUpdater.State.Downloading, is AppUpdater.State.Checking -> {}
            is AppUpdater.State.ReadyToInstall -> {
                val file = s.file
                TextAction("安装", primary = true, onClick = {
                    if (!AppUpdater.canRequestInstall(context)) {
                        context.startActivity(AppUpdater.installPermissionIntent())
                    } else {
                        AppUpdater.launchInstall(context, file)
                    }
                })
            }
            is AppUpdater.State.Available -> {
                val latest = s.latest
                TextAction("下载", primary = true, onClick = { updater.download(server, latest) })
            }
            else -> {
                TextAction("检查更新", primary = true, enabled = server.isNotBlank(), onClick = {
                    ServiceLocator.appScope.launch { settings.setUpdateServer(AppUpdater.normalizeServer(server)) }
                    updater.check(server, com.milknote.app.BuildConfig.VERSION_NAME, com.milknote.app.BuildConfig.BUILD_TIME)
                })
            }
        }
    }
}

@Composable
internal fun TrashAction(onToast: (String) -> Unit, showCount: Boolean = false) {
    val scope = rememberCoroutineScope()
    var trashedCount by remember { mutableStateOf(ServiceLocator.repository.listTrashedNotebooks().size) }
    var confirmEmptyTrash by remember { mutableStateOf(false) }
    val button: @Composable () -> Unit = {
        TextAction(
            label = "清空回收站",
            danger = true,
            enabled = trashedCount > 0,
            onClick = { confirmEmptyTrash = true },
        )
    }
    if (showCount) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$trashedCount 本", style = MilkText.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            button()
        }
    } else {
        SettingsRow(
            title = "回收站（$trashedCount 本）",
            subtitle = EMPTY_TRASH_DESCRIPTION,
            trailing = { button() },
        )
    }

    if (confirmEmptyTrash) {
        MilkConfirmDialog(
            title = "清空回收站？",
            body = "回收站内的 $trashedCount 本笔记本将被永久删除，无法恢复。",
            confirmLabel = "清空",
            icon = MilkIcons.Trash,
            onDismiss = { confirmEmptyTrash = false },
            onConfirm = {
                confirmEmptyTrash = false
                scope.launch(Dispatchers.IO) {
                    ServiceLocator.repository.emptyTrash()
                    val remaining = ServiceLocator.repository.listTrashedNotebooks().size
                    withContext(Dispatchers.Main) {
                        trashedCount = remaining
                        onToast("回收站已清空")
                    }
                }
            },
        )
    }
}

private fun fmtTime(ms: Long) =
    java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.US).format(java.util.Date(ms))
