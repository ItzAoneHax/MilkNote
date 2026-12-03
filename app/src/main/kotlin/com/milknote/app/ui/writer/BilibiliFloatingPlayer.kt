package com.milknote.app.ui.writer

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.milknote.app.di.ServiceLocator
import com.milknote.app.ui.common.MilkButton
import com.milknote.app.ui.common.MilkButtonSize
import com.milknote.app.ui.common.MilkButtonVariant
import com.milknote.app.ui.common.MilkIcons
import com.milknote.app.ui.common.MilkInlineAction
import com.milknote.app.ui.common.MilkInlineTone
import com.milknote.app.ui.common.MilkTextField
import com.milknote.app.ui.common.softShadow
import com.milknote.app.ui.theme.AccentBlue
import com.milknote.app.ui.theme.AccentBlueDark
import com.milknote.app.ui.theme.MilkRadius
import com.milknote.app.ui.theme.MilkSpace
import com.milknote.app.ui.theme.MilkText
import com.milknote.app.ui.theme.OverlayBorderDark
import com.milknote.app.ui.theme.OverlayMuted
import com.milknote.app.ui.theme.OverlaySurfaceLight
import com.milknote.app.ui.theme.OverlayText
import com.milknote.app.ui.theme.PillShape
import com.milknote.app.ui.theme.ScrimCanvas
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** 书写页内置 Bilibili 悬浮播放器状态（在 ViewModel 中持有，切页/开关保留链接与窗口几何）。 */
data class BilibiliPlayerUiState(
    val open: Boolean = false,
    val inputText: String = "",
    val loadedUrl: String? = null,
    val videoRef: BilibiliVideoRef? = null,
    val playbackMode: BilibiliPlaybackMode = BilibiliPlaybackMode.EMBED,
    val title: String = "Bilibili",
    val bounds: BilibiliWindowBounds? = null,
)

private val BilibiliHeaderHeight = 38.dp
private val BilibiliResizeBarHeight = 20.dp
private val BilibiliMinWidth = 300.dp
private val BilibiliMinHeight = 220.dp
private val BilibiliDefaultWidth = 480.dp
private val BilibiliEdgeMargin = 8.dp

private val EMBED_VIEWPORT_FIX_JS = """
    (function() {
      try {
        if (!document.querySelector('meta[name="viewport"]')) {
          var m = document.createElement('meta');
          m.name = 'viewport';
          m.content = 'width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no';
          if (document.head) document.head.appendChild(m);
        }
        document.documentElement.style.width = '100%';
        document.documentElement.style.height = '100%';
        document.body.style.width = '100%';
        document.body.style.height = '100%';
        var root = document.getElementById('shinonome');
        if (root) {
          root.style.width = '100vw';
          root.style.height = '100vh';
        }
      } catch (e) {}
    })();
""".trimIndent()

private val EMBED_TITLE_EXTRACT_JS = """
    (function() {
      try {
        var sels = ['.bpx-player-top-issue-title', '.bpx-player-video-title', '.bpx-player-top-title'];
        for (var i = 0; i < sels.length; i++) {
          var el = document.querySelector(sels[i]);
          if (el && el.textContent && el.textContent.trim()) return el.textContent.trim();
        }
        return '';
      } catch (e) { return ''; }
    })();
""".trimIndent()

/**
 * 书写页内置 Bilibili 悬浮播放器：
 * - 非模态浮于纸面之上，窗外仍可直接手写、缩放与翻页；
 * - 顶栏拖拽移动，底角/底边/左右边拖拽调整尺寸，自动边界钳制；
 * - 支持 BV/AV/分享文本/短链纯净播放与 B站网页浏览一键切换；
 * - 内置框选截图：冻结当前视频帧 → 拖框微调 → 插入当前笔记页 / 存卡片 / 发给 AI。
 */
@Composable
internal fun BilibiliFloatingPlayer(
    state: BilibiliPlayerUiState,
    containerWidthPx: Float,
    containerHeightPx: Float,
    minTopPx: Float,
    dark: Boolean,
    onStateChange: ((BilibiliPlayerUiState) -> BilibiliPlayerUiState) -> Unit,
    onClose: () -> Unit,
    onInsertScreenshot: (Bitmap, (Boolean) -> Unit) -> Unit,
    onSaveScreenshotCard: (Bitmap, (Boolean) -> Unit) -> Unit,
    onSendScreenshotToAi: (Bitmap, (Boolean) -> Unit) -> Unit,
    onToast: (String) -> Unit,
    defaultTopOffsetPx: Float = 0f,
    captureOverride: (suspend () -> Bitmap?)? = null,
) {
    if (containerWidthPx <= 0f || containerHeightPx <= 0f) return

    val cs = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val clipboard = LocalClipboardManager.current
    val hostView = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val marginPx = with(density) { BilibiliEdgeMargin.toPx() }
    val minWidthPx = with(density) { BilibiliMinWidth.toPx() }
    val minHeightPx = with(density) { BilibiliMinHeight.toPx() }
    val defaultWidthPx = with(density) { BilibiliDefaultWidth.toPx() }
    val chromePx = with(density) { (BilibiliHeaderHeight + BilibiliResizeBarHeight).toPx() }

    val resolvedBounds = remember(
        state.bounds, containerWidthPx, containerHeightPx, minTopPx, defaultTopOffsetPx, marginPx, minWidthPx, minHeightPx,
    ) {
        val current = state.bounds ?: BilibiliWindowGeometry.defaultBounds(
            containerWidth = containerWidthPx,
            containerHeight = containerHeightPx,
            minTop = minTopPx,
            margin = marginPx,
            preferredWidth = defaultWidthPx,
            chromeHeight = chromePx,
            minWidth = minWidthPx,
            minHeight = minHeightPx,
            initialTopOffset = defaultTopOffsetPx,
        )
        BilibiliWindowGeometry.clamp(
            bounds = current,
            containerWidth = containerWidthPx,
            containerHeight = containerHeightPx,
            minTop = minTopPx,
            margin = marginPx,
            minWidth = minWidthPx,
            minHeight = minHeightPx,
        )
    }

    LaunchedEffect(containerWidthPx, containerHeightPx, minTopPx) {
        if (state.bounds == null || state.bounds != resolvedBounds) {
            onStateChange { it.copy(bounds = resolvedBounds) }
        }
    }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val loadedKeyRef = remember { arrayOfNulls<Pair<String, BilibiliPlaybackMode>>(1) }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var canGoBack by remember { mutableStateOf(false) }
    var resolvingLink by remember { mutableStateOf(false) }
    var webError by remember { mutableStateOf<String?>(null) }
    var customFullscreenView by remember { mutableStateOf<Pair<View, WebChromeClient.CustomViewCallback>?>(null) }

    var addressExpanded by remember { mutableStateOf(state.loadedUrl == null) }
    var draftInput by remember { mutableStateOf(state.inputText) }
    LaunchedEffect(state.inputText) {
        if (state.inputText != draftInput && state.inputText.isNotEmpty()) {
            draftInput = state.inputText
        }
    }

    var isDragging by remember { mutableStateOf(false) }
    var isResizing by remember { mutableStateOf(false) }
    var capturingFrame by remember { mutableStateOf(false) }
    var capturedFrame by remember { mutableStateOf<Bitmap?>(null) }
    var snipCrop by remember { mutableStateOf<NormalizedCropRect?>(null) }
    var snipConfirmed by remember { mutableStateOf(false) }
    var snipBusy by remember { mutableStateOf(false) }

    val latestBounds by rememberUpdatedState(resolvedBounds)
    val latestContainerW by rememberUpdatedState(containerWidthPx)
    val latestContainerH by rememberUpdatedState(containerHeightPx)
    val latestMinTop by rememberUpdatedState(minTopPx)
    val latestState by rememberUpdatedState(state)
    val latestOnStateChange by rememberUpdatedState(onStateChange)

    val hostWindow = remember(hostView) {
        BilibiliCapture.findActivityWindow(hostView.context) ?: ServiceLocator.activity?.window
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    webViewRef?.evaluateJavascript(BilibiliCapture.PAUSE_ALL_MEDIA_JS, null)
                    webViewRef?.onPause()
                }
                Lifecycle.Event.ON_RESUME -> {
                    webViewRef?.onResume()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            customFullscreenView?.second?.onCustomViewHidden()
            customFullscreenView = null
        }
    }

    fun applyInput(raw: String) {
        val trimmed = raw.trim()
        draftInput = trimmed
        webError = null
        val parsed = BilibiliUrlParser.parse(trimmed)
        when (parsed) {
            is BilibiliInput.Home -> {
                addressExpanded = false
                onStateChange {
                    it.copy(
                        inputText = "",
                        loadedUrl = BilibiliUrlParser.HOME_URL,
                        videoRef = null,
                        playbackMode = BilibiliPlaybackMode.WEB,
                        title = "Bilibili",
                    )
                }
            }
            is BilibiliInput.Video -> {
                addressExpanded = false
                val url = BilibiliUrlParser.embedPlayerUrl(parsed.ref)
                onStateChange {
                    it.copy(
                        inputText = trimmed,
                        loadedUrl = url,
                        videoRef = parsed.ref,
                        playbackMode = BilibiliPlaybackMode.EMBED,
                        title = parsed.ref.displayId.ifEmpty { "Bilibili" },
                    )
                }
            }
            is BilibiliInput.WebPage -> {
                addressExpanded = false
                val mode = if (BilibiliUrlParser.isEmbedPlayerUrl(parsed.url)) {
                    BilibiliPlaybackMode.EMBED
                } else {
                    BilibiliPlaybackMode.WEB
                }
                onStateChange {
                    it.copy(
                        inputText = trimmed,
                        loadedUrl = parsed.url,
                        videoRef = parsed.videoRef,
                        playbackMode = mode,
                        title = parsed.videoRef?.displayId?.ifEmpty { "Bilibili" } ?: "Bilibili",
                    )
                }
            }
            is BilibiliInput.Search -> {
                addressExpanded = false
                val url = BilibiliUrlParser.searchUrl(parsed.keyword)
                onStateChange {
                    it.copy(
                        inputText = trimmed,
                        loadedUrl = url,
                        videoRef = null,
                        playbackMode = BilibiliPlaybackMode.WEB,
                        title = "搜索 · ${parsed.keyword}",
                    )
                }
            }
            is BilibiliInput.ShortLink -> {
                resolvingLink = true
                scope.launch {
                    val resolved = BilibiliCapture.resolveShortLink(parsed.url)
                    resolvingLink = false
                    val next = resolved?.let { BilibiliUrlParser.parse(it) }
                    when (next) {
                        is BilibiliInput.Video -> {
                            addressExpanded = false
                            onStateChange {
                                it.copy(
                                    inputText = trimmed,
                                    loadedUrl = BilibiliUrlParser.embedPlayerUrl(next.ref),
                                    videoRef = next.ref,
                                    playbackMode = BilibiliPlaybackMode.EMBED,
                                    title = next.ref.displayId.ifEmpty { "Bilibili" },
                                )
                            }
                        }
                        is BilibiliInput.WebPage -> {
                            addressExpanded = false
                            onStateChange {
                                it.copy(
                                    inputText = trimmed,
                                    loadedUrl = next.url,
                                    videoRef = next.videoRef,
                                    playbackMode = BilibiliPlaybackMode.WEB,
                                    title = next.videoRef?.displayId?.ifEmpty { "Bilibili" } ?: "Bilibili",
                                )
                            }
                        }
                        else -> {
                            addressExpanded = false
                            onStateChange {
                                it.copy(
                                    inputText = trimmed,
                                    loadedUrl = parsed.url,
                                    videoRef = null,
                                    playbackMode = BilibiliPlaybackMode.WEB,
                                    title = "Bilibili",
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    fun pasteAndOpen() {
        val text = clipboard.getText()?.text?.trim().orEmpty()
        if (text.isEmpty()) {
            onToast("剪贴板为空")
            return
        }
        applyInput(text)
    }

    fun togglePlaybackMode() {
        val ref = latestState.videoRef ?: return
        if (!ref.hasVideo) return
        val nextMode = if (latestState.playbackMode == BilibiliPlaybackMode.EMBED) {
            BilibiliPlaybackMode.WEB
        } else {
            BilibiliPlaybackMode.EMBED
        }
        val nextUrl = if (nextMode == BilibiliPlaybackMode.EMBED) {
            BilibiliUrlParser.embedPlayerUrl(ref)
        } else {
            BilibiliUrlParser.webVideoUrl(ref)
        }
        webError = null
        onStateChange { it.copy(playbackMode = nextMode, loadedUrl = nextUrl) }
    }

    fun exitSnip(resumeVideo: Boolean) {
        capturedFrame = null
        snipCrop = null
        snipConfirmed = false
        snipBusy = false
        if (resumeVideo) {
            webViewRef?.evaluateJavascript(BilibiliCapture.RESUME_AFTER_SNIP_JS, null)
        }
    }

    fun enterSnip() {
        if (capturedFrame != null) {
            exitSnip(resumeVideo = true)
            return
        }
        if (capturingFrame) return
        val wv = webViewRef
        if (captureOverride == null && (latestState.loadedUrl == null || wv == null)) {
            onToast("请先打开视频后再框选截图")
            return
        }
        capturingFrame = true
        scope.launch {
            wv?.evaluateJavascript(BilibiliCapture.PAUSE_FOR_SNIP_JS, null)
            val frame = if (captureOverride != null) {
                captureOverride()
            } else {
                wv?.let { BilibiliCapture.captureWebViewFrame(it, hostWindow) }
            }
            capturingFrame = false
            if (frame == null) {
                wv?.evaluateJavascript(BilibiliCapture.RESUME_AFTER_SNIP_JS, null)
                onToast("截图失败，请稍后重试")
            } else {
                capturedFrame = frame
                snipCrop = null
                snipConfirmed = false
            }
        }
    }

    fun commitCrop(action: (Bitmap, (Boolean) -> Unit) -> Unit) {
        val frame = capturedFrame ?: return
        val crop = snipCrop ?: NormalizedCropRect.fullFrame()
        if (snipBusy) return
        snipBusy = true
        scope.launch {
            val cropped = withContext(Dispatchers.Default) {
                runCatching { BilibiliCapture.cropBitmap(frame, crop) }.getOrNull()
            }
            if (cropped == null) {
                snipBusy = false
                onToast("裁剪截图失败")
                return@launch
            }
            action(cropped) { ok ->
                snipBusy = false
                if (ok) {
                    exitSnip(resumeVideo = false)
                }
            }
        }
    }

    fun handleResize(
        startBounds: BilibiliWindowBounds,
        handle: BilibiliResizeHandle,
        totalDx: Float,
        totalDy: Float,
    ) {
        val next = BilibiliWindowGeometry.resize(
            bounds = startBounds,
            handle = handle,
            dx = totalDx,
            dy = totalDy,
            containerWidth = latestContainerW,
            containerHeight = latestContainerH,
            minTop = latestMinTop,
            margin = marginPx,
            minWidth = minWidthPx,
            minHeight = minHeightPx,
        )
        latestOnStateChange { it.copy(bounds = next) }
    }

    val shape = RoundedCornerShape(MilkRadius.lg)
    val frameBorder = if (isResizing || isDragging) {
        cs.primary.copy(alpha = 0.65f)
    } else if (dark) {
        Color.White.copy(alpha = 0.14f)
    } else {
        cs.outline
    }
    val chromeBg = cs.surfaceVariant.copy(alpha = if (dark) 0.58f else 0.48f)
    val widthDp = with(density) { resolvedBounds.width.toDp() }
    val heightDp = with(density) { resolvedBounds.height.toDp() }

    Box(
        Modifier
            .offset { IntOffset(resolvedBounds.x.roundToInt(), resolvedBounds.y.roundToInt()) }
            .size(width = widthDp, height = heightDp)
            .softShadow(if (isDragging || isResizing) 18.dp else 12.dp, shape)
            .clip(shape)
            .background(cs.surface)
            .border(if (isResizing || isDragging) 1.5.dp else 1.dp, frameBorder, shape)
            // 作为兄弟层命中屏障阻断穿透到底层纸面，但不消费子控件的 Main 手势事件，也不合并语义树
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Final)
                    }
                }
            }
            .testTag("bilibili-floating-player")
            .semantics {
                contentDescription = "Bilibili 悬浮视频播放器"
                stateDescription =
                    "${resolvedBounds.x.roundToInt()},${resolvedBounds.y.roundToInt()}," +
                    "${resolvedBounds.width.roundToInt()},${resolvedBounds.height.roundToInt()}"
            },
    ) {
        Column(Modifier.fillMaxSize()) {
            // 顶部拖拽栏 + 精简动作
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(BilibiliHeaderHeight)
                    .background(chromeBg)
                    .edgeHairline(cs.outline.copy(alpha = 0.65f), bottom = true)
                    .padding(start = 6.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .rootBoundsDrag(
                            key = "drag-bar",
                            currentBounds = { latestBounds },
                            onActiveChange = { isDragging = it },
                            onTotalDelta = { startBounds, totalDx, totalDy ->
                                val next = BilibiliWindowGeometry.drag(
                                    bounds = startBounds,
                                    dx = totalDx,
                                    dy = totalDy,
                                    containerWidth = latestContainerW,
                                    containerHeight = latestContainerH,
                                    minTop = latestMinTop,
                                    margin = marginPx,
                                    minWidth = minWidthPx,
                                    minHeight = minHeightPx,
                                )
                                latestOnStateChange { it.copy(bounds = next) }
                            },
                        )
                        .padding(horizontal = 4.dp)
                        .testTag("bilibili-drag-bar")
                        .semantics { contentDescription = "拖动播放器窗口" },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        MilkIcons.GripDots,
                        contentDescription = null,
                        tint = cs.onSurfaceVariant,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = state.title,
                        style = MilkText.label,
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (state.videoRef?.hasVideo == true) {
                    val isEmbed = state.playbackMode == BilibiliPlaybackMode.EMBED
                    Box(
                        Modifier
                            .padding(end = 2.dp)
                            .height(26.dp)
                            .clip(RoundedCornerShape(MilkRadius.xs))
                            .background(cs.surface.copy(alpha = 0.8f))
                            .border(1.dp, cs.outline.copy(alpha = 0.8f), RoundedCornerShape(MilkRadius.xs))
                            .clickable(role = Role.Button, onClick = ::togglePlaybackMode)
                            .padding(horizontal = 7.dp)
                            .testTag("bilibili-mode-toggle")
                            .semantics {
                                contentDescription = if (isEmbed) "切换到 B站网页" else "切换到纯净播放"
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (isEmbed) "网页" else "纯净",
                            style = MilkText.micro,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }

                HeaderIconButton(
                    icon = MilkIcons.Search,
                    label = if (addressExpanded) "收起链接栏" else "输入链接或搜索",
                    active = addressExpanded,
                    tag = "bilibili-toggle-address",
                    onClick = { addressExpanded = !addressExpanded },
                )
                HeaderIconButton(
                    icon = MilkIcons.SnipExtract,
                    label = if (capturedFrame != null) "退出框选截图" else "框选截图",
                    active = capturedFrame != null || capturingFrame,
                    tag = "bilibili-snip",
                    onClick = ::enterSnip,
                )
                HeaderIconButton(
                    icon = MilkIcons.Close,
                    label = "关闭播放器",
                    active = false,
                    tag = "bilibili-close",
                    onClick = {
                        webViewRef?.evaluateJavascript(BilibiliCapture.PAUSE_ALL_MEDIA_JS, null)
                        exitSnip(resumeVideo = false)
                        onClose()
                    },
                )
            }

            // 紧凑地址 / 搜索输入条（框选截图态自动隐藏以最大化取景面积）
            if (addressExpanded && capturedFrame == null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(cs.surface)
                        .edgeHairline(cs.outline.copy(alpha = 0.6f), bottom = true)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (canGoBack) {
                        HeaderIconButton(
                            icon = MilkIcons.ChevronLeft,
                            label = "后退",
                            active = false,
                            tag = "bilibili-nav-back",
                            onClick = { webViewRef?.goBack() },
                        )
                    }
                    MilkTextField(
                        value = draftInput,
                        onValueChange = { draftInput = it },
                        placeholder = "B站链接 / BV号 / 搜索词",
                        singleLine = true,
                        imeAction = ImeAction.Search,
                        onDone = { applyInput(draftInput) },
                        onClear = { draftInput = "" },
                        modifier = Modifier.weight(1f),
                        inputModifier = Modifier.testTag("bilibili-url-input"),
                    )
                    MilkInlineAction(
                        label = "粘贴",
                        onClick = ::pasteAndOpen,
                        modifier = Modifier.testTag("bilibili-paste"),
                    )
                    MilkInlineAction(
                        label = "前往",
                        tone = MilkInlineTone.ACCENT,
                        onClick = { applyInput(draftInput) },
                        modifier = Modifier.testTag("bilibili-go"),
                    )
                    if (state.loadedUrl != null) {
                        HeaderIconButton(
                            icon = MilkIcons.Refresh,
                            label = "刷新",
                            active = false,
                            tag = "bilibili-reload",
                            onClick = {
                                webError = null
                                reloadNonce++
                                webViewRef?.reload()
                            },
                        )
                    }
                }
            }

            // 视频播放内容区 + 框选截图遮罩
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(if (state.loadedUrl != null) Color.Black else cs.surface),
            ) {
                val targetUrl = state.loadedUrl
                if (targetUrl == null) {
                    BilibiliLandingView(
                        onBrowseHome = { applyInput("") },
                        onPasteAndPlay = ::pasteAndOpen,
                    )
                } else {
                    BilibiliWebViewHost(
                        url = targetUrl,
                        mode = state.playbackMode,
                        reloadNonce = reloadNonce,
                        loadedKeyRef = loadedKeyRef,
                        onWebViewReady = { webViewRef = it },
                        onProgress = { loadProgress = it },
                        onCanGoBackChange = { canGoBack = it },
                        onTitleReceived = { raw ->
                            val clean = BilibiliUrlParser.cleanTitle(raw, latestState.videoRef)
                            latestOnStateChange { it.copy(title = clean) }
                        },
                        onVisitedUrl = { visited ->
                            if (!BilibiliUrlParser.isEmbedPlayerUrl(visited)) {
                                val detected = BilibiliUrlParser.extractVideoRef(visited)
                                if (detected != null && detected != latestState.videoRef) {
                                    latestOnStateChange { it.copy(videoRef = detected) }
                                }
                            }
                        },
                        onError = { webError = it },
                        onCustomViewShow = { view, callback ->
                            customFullscreenView?.second?.onCustomViewHidden()
                            customFullscreenView = view to callback
                        },
                        onCustomViewHide = {
                            customFullscreenView = null
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                // HTML5 播放器内部全屏视图承接在浮窗内，避免点击全屏黑屏或卡死
                customFullscreenView?.let { (fsView, _) ->
                    AndroidView(
                        factory = {
                            (fsView.parent as? ViewGroup)?.removeView(fsView)
                            fsView
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black),
                    )
                }

                // 页面错误兜底提示
                webError?.let { msg ->
                    Column(
                        Modifier
                            .fillMaxSize()
                            .background(cs.surface.copy(alpha = 0.94f))
                            .padding(MilkSpace.lg),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            MilkIcons.WarningTriangle,
                            contentDescription = null,
                            tint = cs.error,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.height(MilkSpace.sm))
                        Text(
                            msg,
                            style = MilkText.body,
                            color = cs.onSurface,
                        )
                        Spacer(Modifier.height(MilkSpace.md))
                        MilkButton(
                            label = "重新加载",
                            size = MilkButtonSize.SMALL,
                            onClick = {
                                webError = null
                                webViewRef?.reload()
                            },
                        )
                    }
                }

                // 顶部细进度条
                if (resolvingLink || loadProgress in 1..99) {
                    val fraction = if (resolvingLink) 0.35f else (loadProgress / 100f).coerceIn(0.05f, 1f)
                    Box(
                        Modifier
                            .align(Alignment.TopStart)
                            .fillMaxWidth(fraction)
                            .height(2.dp)
                            .background(cs.primary),
                    )
                }

                // 拖拽/缩放窗体期间屏蔽 WebView 抢手势
                if (isDragging || isResizing) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                }
                            },
                    )
                }

                // 截取帧加载指示
                if (capturingFrame) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.35f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            color = Color.White,
                            strokeWidth = 2.dp,
                        )
                    }
                }

                // 框选截图交互层（冻结帧 + 拖框 + 四角精调 + 插入笔记 / 存卡片 / 问 AI）
                capturedFrame?.let { frame ->
                    BilibiliSnipOverlay(
                        frame = frame,
                        crop = snipCrop,
                        confirmed = snipConfirmed,
                        busy = snipBusy,
                        onCropChange = { snipCrop = it },
                        onConfirmPhase = { snipConfirmed = it },
                        onReset = {
                            snipCrop = null
                            snipConfirmed = false
                        },
                        onFullFrame = {
                            snipCrop = NormalizedCropRect.fullFrame()
                            snipConfirmed = true
                        },
                        onCancel = { exitSnip(resumeVideo = true) },
                        onInsert = { commitCrop(onInsertScreenshot) },
                        onSaveCard = { commitCrop(onSaveScreenshotCard) },
                        onSendAi = { commitCrop(onSendScreenshotToAi) },
                    )
                }

                // 左右边缘窄缩放热区（非截图态生效，不遮挡底部进度条）
                if (capturedFrame == null) {
                    EdgeResizeStrip(
                        handle = BilibiliResizeHandle.LEFT,
                        tag = "bilibili-resize-left",
                        label = "拖拽左边调整宽度",
                        currentBounds = { latestBounds },
                        onActiveChange = { isResizing = it },
                        onTotalDelta = { start, dx, dy -> handleResize(start, BilibiliResizeHandle.LEFT, dx, dy) },
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .fillMaxHeight()
                            .width(8.dp),
                    )
                    EdgeResizeStrip(
                        handle = BilibiliResizeHandle.RIGHT,
                        tag = "bilibili-resize-right",
                        label = "拖拽右边调整宽度",
                        currentBounds = { latestBounds },
                        onActiveChange = { isResizing = it },
                        onTotalDelta = { start, dx, dy -> handleResize(start, BilibiliResizeHandle.RIGHT, dx, dy) },
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .width(8.dp),
                    )
                }
            }

            // 底部独立缩放条（位于 WebView 之外，绝不误触视频进度条）
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(BilibiliResizeBarHeight)
                    .background(chromeBg)
                    .edgeHairline(cs.outline.copy(alpha = 0.65f), top = true)
                    .testTag("bilibili-resize-bar"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CornerResizeHandle(
                    isRight = false,
                    tag = "bilibili-resize-bl",
                    label = "左下角缩放播放器",
                    currentBounds = { latestBounds },
                    onActiveChange = { isResizing = it },
                    onTotalDelta = { start, dx, dy -> handleResize(start, BilibiliResizeHandle.BOTTOM_LEFT, dx, dy) },
                )
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .rootBoundsDrag(
                            key = BilibiliResizeHandle.BOTTOM,
                            currentBounds = { latestBounds },
                            onActiveChange = { isResizing = it },
                            onTotalDelta = { start, dx, dy -> handleResize(start, BilibiliResizeHandle.BOTTOM, dx, dy) },
                        )
                        .testTag("bilibili-resize-bottom")
                        .semantics { contentDescription = "底边缩放高度" },
                    contentAlignment = Alignment.Center,
                ) {
                    if (isResizing) {
                        Text(
                            "${widthDp.value.roundToInt()} × ${heightDp.value.roundToInt()}",
                            style = MilkText.monoMicro,
                            color = cs.primary,
                        )
                    } else {
                        Box(
                            Modifier
                                .width(28.dp)
                                .height(3.dp)
                                .clip(PillShape)
                                .background(cs.onSurfaceVariant.copy(alpha = 0.32f)),
                        )
                    }
                }
                CornerResizeHandle(
                    isRight = true,
                    tag = "bilibili-resize-br",
                    label = "右下角缩放播放器",
                    currentBounds = { latestBounds },
                    onActiveChange = { isResizing = it },
                    onTotalDelta = { start, dx, dy -> handleResize(start, BilibiliResizeHandle.BOTTOM_RIGHT, dx, dy) },
                )
            }
        }
    }
}

/**
 * 基于根坐标（root space）的 1:1 拖拽手势：
 * 在窗体自身平移或缩放导致局部坐标系逐帧变化时，仍以手势起点根坐标与初始矩形计算总位移，
 * 避免局部 positionChange 自我抵消或累积漂移。
 */
@Composable
private fun Modifier.rootBoundsDrag(
    key: Any,
    currentBounds: () -> BilibiliWindowBounds,
    onActiveChange: (Boolean) -> Unit,
    onTotalDelta: (startBounds: BilibiliWindowBounds, totalDx: Float, totalDy: Float) -> Unit,
): Modifier {
    val latestBounds by rememberUpdatedState(currentBounds)
    val latestOnActive by rememberUpdatedState(onActiveChange)
    val latestOnDelta by rememberUpdatedState(onTotalDelta)
    val coordsRef = remember(key) { arrayOfNulls<LayoutCoordinates>(1) }
    return this
        .onGloballyPositioned { coordsRef[0] = it }
        .pointerInput(key) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val startCoords = coordsRef[0] ?: return@awaitEachGesture
                val startRoot = startCoords.localToRoot(down.position)
                val startBounds = latestBounds()
                val slop = awaitTouchSlopOrCancellation(down.id) { change, _ ->
                    change.consume()
                } ?: return@awaitEachGesture
                latestOnActive(true)
                try {
                    coordsRef[0]?.let { c ->
                        val delta = c.localToRoot(slop.position) - startRoot
                        latestOnDelta(startBounds, delta.x, delta.y)
                    }
                    drag(slop.id) { change ->
                        change.consume()
                        val c = coordsRef[0] ?: return@drag
                        val delta = c.localToRoot(change.position) - startRoot
                        latestOnDelta(startBounds, delta.x, delta.y)
                    }
                } finally {
                    latestOnActive(false)
                }
            }
        }
}

@Composable
private fun HeaderIconButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(MilkRadius.xs))
            .background(if (active) cs.primary.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(tag)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (active) cs.primary else cs.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun EdgeResizeStrip(
    handle: BilibiliResizeHandle,
    tag: String,
    label: String,
    currentBounds: () -> BilibiliWindowBounds,
    onActiveChange: (Boolean) -> Unit,
    onTotalDelta: (BilibiliWindowBounds, Float, Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .rootBoundsDrag(
                key = handle,
                currentBounds = currentBounds,
                onActiveChange = onActiveChange,
                onTotalDelta = onTotalDelta,
            )
            .testTag(tag)
            .semantics { contentDescription = label },
    )
}

@Composable
private fun CornerResizeHandle(
    isRight: Boolean,
    tag: String,
    label: String,
    currentBounds: () -> BilibiliWindowBounds,
    onActiveChange: (Boolean) -> Unit,
    onTotalDelta: (BilibiliWindowBounds, Float, Float) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val gripColor = cs.onSurfaceVariant.copy(alpha = 0.55f)
    Box(
        Modifier
            .width(36.dp)
            .fillMaxHeight()
            .rootBoundsDrag(
                key = if (isRight) BilibiliResizeHandle.BOTTOM_RIGHT else BilibiliResizeHandle.BOTTOM_LEFT,
                currentBounds = currentBounds,
                onActiveChange = onActiveChange,
                onTotalDelta = onTotalDelta,
            )
            .testTag(tag)
            .semantics { contentDescription = label },
        contentAlignment = if (isRight) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Canvas(
            Modifier
                .padding(horizontal = 8.dp)
                .size(10.dp),
        ) {
            val stroke = 1.4.dp.toPx()
            if (isRight) {
                drawLine(
                    color = gripColor,
                    start = Offset(size.width * 0.25f, size.height),
                    end = Offset(size.width, size.height * 0.25f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = gripColor,
                    start = Offset(size.width * 0.65f, size.height),
                    end = Offset(size.width, size.height * 0.65f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
            } else {
                drawLine(
                    color = gripColor,
                    start = Offset(size.width * 0.75f, size.height),
                    end = Offset(0f, size.height * 0.25f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = gripColor,
                    start = Offset(size.width * 0.35f, size.height),
                    end = Offset(0f, size.height * 0.65f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

@Composable
private fun BilibiliLandingView(
    onBrowseHome: () -> Unit,
    onPasteAndPlay: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxSize()
            .padding(MilkSpace.lg),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            MilkIcons.BilibiliTv,
            contentDescription = null,
            tint = cs.onSurfaceVariant.copy(alpha = 0.72f),
            modifier = Modifier.size(28.dp),
        )
        Spacer(Modifier.height(MilkSpace.sm))
        Text(
            "Bilibili 视频播放器",
            style = MilkText.rowTitle,
            color = cs.onSurface,
        )
        Spacer(Modifier.height(MilkSpace.md))
        Row(
            horizontalArrangement = Arrangement.spacedBy(MilkSpace.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MilkButton(
                label = "浏览 B站",
                size = MilkButtonSize.SMALL,
                onClick = onBrowseHome,
                modifier = Modifier.testTag("bilibili-browse-home"),
            )
            MilkButton(
                label = "粘贴链接",
                variant = MilkButtonVariant.SECONDARY,
                size = MilkButtonSize.SMALL,
                onClick = onPasteAndPlay,
                modifier = Modifier.testTag("bilibili-paste-play"),
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun BilibiliWebViewHost(
    url: String,
    mode: BilibiliPlaybackMode,
    reloadNonce: Int,
    loadedKeyRef: Array<Pair<String, BilibiliPlaybackMode>?>,
    onWebViewReady: (WebView) -> Unit,
    onProgress: (Int) -> Unit,
    onCanGoBackChange: (Boolean) -> Unit,
    onTitleReceived: (String?) -> Unit,
    onVisitedUrl: (String) -> Unit,
    onError: (String?) -> Unit,
    onCustomViewShow: (View, WebChromeClient.CustomViewCallback) -> Unit,
    onCustomViewHide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestOnProgress by rememberUpdatedState(onProgress)
    val latestOnCanGoBack by rememberUpdatedState(onCanGoBackChange)
    val latestOnTitle by rememberUpdatedState(onTitleReceived)
    val latestOnVisited by rememberUpdatedState(onVisitedUrl)
    val latestOnError by rememberUpdatedState(onError)
    val latestOnCustomShow by rememberUpdatedState(onCustomViewShow)
    val latestOnCustomHide by rememberUpdatedState(onCustomViewHide)

    fun loadTarget(view: WebView, targetUrl: String, targetMode: BilibiliPlaybackMode) {
        val isEmbed = targetMode == BilibiliPlaybackMode.EMBED || BilibiliUrlParser.isEmbedPlayerUrl(targetUrl)
        val ua = if (isEmbed) {
            BilibiliUrlParser.DESKTOP_USER_AGENT
        } else {
            BilibiliUrlParser.MOBILE_USER_AGENT
        }
        view.settings.apply {
            if (userAgentString != ua) userAgentString = ua
            // player.bilibili.com 无 <meta viewport>，开 wideViewPort 会让 height:100% 塌缩为 0px
            useWideViewPort = !isEmbed
            loadWithOverviewMode = !isEmbed
        }
        if (isEmbed) {
            view.loadUrl(targetUrl, mapOf("Referer" to BilibiliUrlParser.REFERER_URL))
        } else {
            view.loadUrl(targetUrl)
        }
        loadedKeyRef[0] = targetUrl to targetMode
    }

    AndroidView(
        modifier = modifier.testTag("bilibili-webview"),
        factory = { context ->
            WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                setBackgroundColor(AndroidColor.BLACK)
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    mediaPlaybackRequiresUserGesture = false
                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    useWideViewPort = false
                    loadWithOverviewMode = false
                    setSupportZoom(false)
                    builtInZoomControls = false
                    displayZoomControls = false
                    javaScriptCanOpenWindowsAutomatically = false
                    setSupportMultipleWindows(false)
                    allowFileAccess = false
                    allowContentAccess = false
                }
                val webView = this
                CookieManager.getInstance().apply {
                    setAcceptCookie(true)
                    setAcceptThirdPartyCookies(webView, true)
                }
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView,
                        request: WebResourceRequest,
                    ): Boolean {
                        val nextUrl = request.url?.toString()
                        // 拦截 bilibili://、intent:// 等外部唤起，只允许常规 HTTP(S) 在内嵌页打开
                        return !BilibiliUrlParser.isAllowedNavigationUrl(nextUrl)
                    }

                    override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                        super.doUpdateVisitedHistory(view, url, isReload)
                        latestOnCanGoBack(view.canGoBack())
                        if (!url.isNullOrBlank()) latestOnVisited(url)
                    }

                    override fun onPageFinished(view: WebView, url: String?) {
                        super.onPageFinished(view, url)
                        latestOnCanGoBack(view.canGoBack())
                        if (!url.isNullOrBlank()) {
                            latestOnVisited(url)
                            if (BilibiliUrlParser.isEmbedPlayerUrl(url)) {
                                view.evaluateJavascript(EMBED_VIEWPORT_FIX_JS, null)
                                view.postDelayed({
                                    view.evaluateJavascript(EMBED_TITLE_EXTRACT_JS) { raw ->
                                        val extracted = runCatching {
                                            org.json.JSONTokener(raw ?: "").nextValue() as? String
                                        }.getOrNull()?.trim().orEmpty()
                                        if (extracted.isNotEmpty()) latestOnTitle(extracted)
                                    }
                                }, 900L)
                            }
                        }
                    }

                    override fun onReceivedError(
                        view: WebView,
                        request: WebResourceRequest,
                        error: WebResourceError,
                    ) {
                        if (request.isForMainFrame) {
                            latestOnError("页面加载失败，请检查网络连接")
                        }
                    }

                    override fun onRenderProcessGone(
                        view: WebView,
                        detail: RenderProcessGoneDetail,
                    ): Boolean {
                        latestOnError("播放器渲染进程异常，请重新加载")
                        return true
                    }
                }
                webChromeClient = object : WebChromeClient() {
                    override fun getDefaultVideoPoster(): Bitmap =
                        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)

                    override fun onProgressChanged(view: WebView, newProgress: Int) {
                        latestOnProgress(newProgress)
                    }

                    override fun onReceivedTitle(view: WebView, title: String?) {
                        latestOnTitle(title)
                    }

                    override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                        if (view != null && callback != null) {
                            latestOnCustomShow(view, callback)
                        }
                    }

                    override fun onHideCustomView() {
                        latestOnCustomHide()
                    }
                }
                onWebViewReady(this)
                loadTarget(this, url, mode)
            }
        },
        update = { view ->
            onWebViewReady(view)
            val desired = url to mode
            if (loadedKeyRef[0] != desired) {
                loadTarget(view, url, mode)
            }
            @Suppress("UNUSED_EXPRESSION")
            reloadNonce
        },
        onRelease = { view ->
            loadedKeyRef[0] = null
            runCatching {
                view.evaluateJavascript(BilibiliCapture.PAUSE_ALL_MEDIA_JS, null)
                view.onPause()
                view.stopLoading()
                view.loadUrl("about:blank")
                view.removeAllViews()
                view.destroy()
            }
        },
    )
}

/**
 * 播放器内框选截图遮罩：
 * 展示冻结视频帧，支持拖出选框、拖四角精调、拖框内平移，以及一键整帧/插入笔记/存卡片/问 AI。
 */
@Composable
private fun BilibiliSnipOverlay(
    frame: Bitmap,
    crop: NormalizedCropRect?,
    confirmed: Boolean,
    busy: Boolean,
    onCropChange: (NormalizedCropRect?) -> Unit,
    onConfirmPhase: (Boolean) -> Unit,
    onReset: () -> Unit,
    onFullFrame: () -> Unit,
    onCancel: () -> Unit,
    onInsert: () -> Unit,
    onSaveCard: () -> Unit,
    onSendAi: () -> Unit,
) {
    val density = LocalDensity.current
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    val latestCrop by rememberUpdatedState(crop)
    val latestConfirmed by rememberUpdatedState(confirmed)
    val latestSize by rememberUpdatedState(viewportSize)
    val latestOnCrop by rememberUpdatedState(onCropChange)
    val latestOnConfirm by rememberUpdatedState(onConfirmPhase)

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        val availW = maxWidth
        val availH = maxHeight
        val frameAspect = (frame.width.toFloat() / frame.height.toFloat().coerceAtLeast(1f)).coerceIn(0.2f, 5f)
        val containerAspect = (availW.value / availH.value.coerceAtLeast(1f)).coerceAtLeast(0.01f)
        val fitW = if (frameAspect >= containerAspect) availW else availH * frameAspect
        val fitH = if (frameAspect >= containerAspect) availW / frameAspect else availH

        Box(
            Modifier
                .align(Alignment.Center)
                .size(width = fitW, height = fitH)
                .onSizeChanged { viewportSize = it }
                .pointerInput(Unit) {
                    val handleTolPx = with(density) { 24.dp.toPx() }
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val vw = latestSize.width.toFloat()
                        val vh = latestSize.height.toFloat()
                        if (vw <= 0f || vh <= 0f) return@awaitEachGesture

                        val existing = latestCrop
                        if (latestConfirmed && existing != null) {
                            val corner = NormalizedCropRect.nearestCorner(
                                existing, down.position.x, down.position.y, vw, vh, handleTolPx,
                            )
                            val inside = down.position.x in (existing.left * vw)..(existing.right * vw) &&
                                down.position.y in (existing.top * vh)..(existing.bottom * vh)
                            when {
                                corner != null -> {
                                    var working: NormalizedCropRect = existing
                                    val ok = drag(down.id) { change ->
                                        change.consume()
                                        working = NormalizedCropRect.adjustCorner(
                                            working, corner, change.position.x, change.position.y, vw, vh,
                                        )
                                        latestOnCrop(working)
                                    }
                                    if (!ok) latestOnCrop(existing)
                                    return@awaitEachGesture
                                }
                                inside -> {
                                    var prev = down.position
                                    var working: NormalizedCropRect = existing
                                    val ok = drag(down.id) { change ->
                                        change.consume()
                                        val delta = change.position - prev
                                        prev = change.position
                                        working = NormalizedCropRect.moveBy(working, delta.x, delta.y, vw, vh)
                                        latestOnCrop(working)
                                    }
                                    if (!ok) latestOnCrop(existing)
                                    return@awaitEachGesture
                                }
                                else -> {
                                    // 在选区外拖动直接重画新选框，更符合直觉
                                    val start = down.position
                                    var currentRect: NormalizedCropRect? = null
                                    val ok = drag(down.id) { change ->
                                        change.consume()
                                        currentRect = NormalizedCropRect.fromDrag(
                                            start.x, start.y, change.position.x, change.position.y, vw, vh,
                                        )
                                        latestOnConfirm(false)
                                        latestOnCrop(currentRect)
                                    }
                                    val finalRect = currentRect
                                    if (ok && finalRect != null && finalRect.isValidInView(vw, vh)) {
                                        latestOnCrop(finalRect)
                                        latestOnConfirm(true)
                                    } else {
                                        latestOnCrop(existing)
                                        latestOnConfirm(true)
                                    }
                                    return@awaitEachGesture
                                }
                            }
                        }

                        // 初始拖框阶段
                        val start = down.position
                        var currentRect: NormalizedCropRect? = NormalizedCropRect.fromDrag(
                            start.x, start.y, start.x, start.y, vw, vh,
                        )
                        latestOnCrop(currentRect)
                        val ok = drag(down.id) { change ->
                            change.consume()
                            currentRect = NormalizedCropRect.fromDrag(
                                start.x, start.y, change.position.x, change.position.y, vw, vh,
                            )
                            latestOnCrop(currentRect)
                        }
                        val finalRect = currentRect
                        if (ok && finalRect != null && finalRect.isValidInView(vw, vh)) {
                            latestOnCrop(finalRect)
                            latestOnConfirm(true)
                        } else {
                            latestOnCrop(null)
                            latestOnConfirm(false)
                        }
                    }
                }
                .testTag("bilibili-snip-overlay"),
        ) {
            Image(
                bitmap = frame.asImageBitmap(),
                contentDescription = "已冻结的视频画面",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )

            Canvas(Modifier.fillMaxSize()) {
                val rect = crop
                if (rect == null || rect.width <= 0f || rect.height <= 0f) {
                    drawRect(ScrimCanvas)
                } else {
                    val l = rect.left * size.width
                    val t = rect.top * size.height
                    val r = rect.right * size.width
                    val b = rect.bottom * size.height
                    drawRect(ScrimCanvas, Offset.Zero, Size(l, size.height))
                    drawRect(ScrimCanvas, Offset(r, 0f), Size(size.width - r, size.height))
                    drawRect(ScrimCanvas, Offset(l, 0f), Size(r - l, t))
                    drawRect(ScrimCanvas, Offset(l, b), Size(r - l, size.height - b))

                    drawRoundRect(
                        color = OverlayText,
                        topLeft = Offset(l, t),
                        size = Size(r - l, b - t),
                        cornerRadius = CornerRadius(4f, 4f),
                        style = Stroke(width = 1.5.dp.toPx()),
                    )
                    val radius = 5.5.dp.toPx()
                    val strokeW = 2.dp.toPx()
                    listOf(Offset(l, t), Offset(r, t), Offset(l, b), Offset(r, b)).forEach { pt ->
                        drawCircle(OverlayText, radius = radius, center = pt)
                        drawCircle(AccentBlueDark, radius = radius, center = pt, style = Stroke(strokeW))
                    }
                }
            }
        }

        // 右上角始终可点「取消」
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .clip(PillShape)
                .background(OverlaySurfaceLight)
                .border(1.dp, OverlayBorderDark, PillShape)
                .clickable(enabled = !busy, role = Role.Button, onClick = onCancel)
                .defaultMinSize(minHeight = 30.dp)
                .padding(horizontal = 10.dp)
                .testTag("bilibili-snip-cancel"),
            contentAlignment = Alignment.Center,
        ) {
            Text("取消", style = MilkText.caption, color = OverlayText)
        }

        // 左上角显示裁剪后的真实像素尺寸
        if (crop != null && crop.width > 0f && crop.height > 0f) {
            val pxRect = crop.toPixelRect(frame.width, frame.height)
            Text(
                "${pxRect.width} × ${pxRect.height}",
                style = MilkText.monoMicro,
                color = OverlayText,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(MilkRadius.xs))
                    .background(OverlaySurfaceLight)
                    .padding(horizontal = 7.dp, vertical = 3.dp)
                    .testTag("bilibili-snip-dimensions"),
            )
        }

        if (!confirmed) {
            if (crop == null) {
                Text(
                    "拖动框选画面",
                    style = MilkText.caption,
                    color = OverlayText,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(MilkRadius.sm))
                        .background(OverlaySurfaceLight)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 10.dp)
                    .clip(PillShape)
                    .background(OverlaySurfaceLight)
                    .border(1.dp, OverlayBorderDark, PillShape)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                SnipPillButton(
                    label = "截取整帧",
                    tag = "bilibili-snip-full",
                    enabled = !busy,
                    onClick = onFullFrame,
                )
            }
        } else {
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 8.dp, vertical = 10.dp)
                    .clip(PillShape)
                    .background(OverlaySurfaceLight)
                    .border(1.dp, OverlayBorderDark, PillShape)
                    .horizontalScroll(rememberScrollState())
                    .padding(4.dp)
                    .testTag("bilibili-snip-actions"),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SnipPillButton(
                    label = "重选",
                    tag = "bilibili-snip-reset",
                    enabled = !busy,
                    onClick = onReset,
                )
                SnipPillButton(
                    label = "整帧",
                    tag = "bilibili-snip-full",
                    enabled = !busy,
                    onClick = onFullFrame,
                )
                SnipPillButton(
                    label = "存卡片",
                    tag = "bilibili-snip-card",
                    enabled = !busy,
                    onClick = onSaveCard,
                )
                SnipPillButton(
                    label = "问 AI",
                    tag = "bilibili-snip-ai",
                    enabled = !busy,
                    onClick = onSendAi,
                )
                Box(
                    Modifier
                        .clip(PillShape)
                        .background(AccentBlue)
                        .clickable(enabled = !busy, role = Role.Button, onClick = onInsert)
                        .defaultMinSize(minHeight = 30.dp)
                        .padding(horizontal = 12.dp)
                        .testTag("bilibili-snip-insert"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (busy) "插入中…" else "插入笔记",
                        style = MilkText.caption.copy(fontWeight = FontWeight.Medium),
                        color = Color.White,
                    )
                }
            }
        }
    }
}

@Composable
private fun SnipPillButton(
    label: String,
    tag: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .clip(PillShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = 30.dp)
            .padding(horizontal = 10.dp)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MilkText.caption, color = OverlayMuted)
    }
}
