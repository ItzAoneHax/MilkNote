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
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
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
import com.milknote.app.ui.common.MilkIconButton
import com.milknote.app.ui.common.MilkIcons
import com.milknote.app.ui.common.MilkSegmented
import com.milknote.app.ui.common.milkGlassRim
import com.milknote.app.ui.common.softClickable
import com.milknote.app.ui.theme.LocalMilkMotion
import com.milknote.app.ui.theme.LocalMilkSurfaceElevated
import com.milknote.app.ui.theme.MilkMotion
import com.milknote.app.ui.theme.MilkRadius
import com.milknote.app.ui.theme.MilkSpace
import com.milknote.app.ui.theme.MilkText
import com.milknote.app.ui.theme.OverlayBorderDark
import com.milknote.app.ui.theme.OverlaySurfaceLight
import com.milknote.app.ui.theme.OverlayText
import com.milknote.app.ui.theme.PillShape
import com.milknote.app.ui.theme.ScrimCanvas
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * 书写页内置 Bilibili 悬浮播放器状态（在 ViewModel 中持有，切页/开关完整保留三页状态与窗口几何）。
 */
data class BilibiliPlayerUiState(
    val open: Boolean = false,
    val activePage: BilibiliNavPage = BilibiliNavPage.SEARCH,
    val returnPage: BilibiliNavPage = BilibiliNavPage.SEARCH,
    // 播放页（支持分P与合集）
    val videoRef: BilibiliVideoRef? = null,
    val videoDetail: BilibiliVideoDetail? = null,
    val videoCard: BilibiliVideoCard? = null,
    val currentPage: Int = 1,
    val loadedUrl: String? = null,
    val title: String = "Bilibili",
    // 原生搜索页
    val searchQuery: String = "",
    val submittedSearchQuery: String = "",
    val searchOrder: BilibiliSearchOrder = BilibiliSearchOrder.DEFAULT,
    val searchItems: List<BilibiliVideoCard> = emptyList(),
    val searchPage: Int = 1,
    val searchTotalPages: Int = 1,
    val searchHasSearched: Boolean = false,
    // 原生收藏页
    val libraryPage: BilibiliLibraryPage = BilibiliLibraryPage.LOCAL_FAVORITES,
    val account: BilibiliAccount? = null,
    val browseUid: Long? = null,
    val favFolders: List<BilibiliFavFolder> = emptyList(),
    val selectedFolderId: Long? = null,
    val favItems: List<BilibiliVideoCard> = emptyList(),
    val favPage: Int = 1,
    val favHasMore: Boolean = false,
    // 窗口位置与尺寸
    val bounds: BilibiliWindowBounds? = null,
)

private val BilibiliHeaderHeight = 48.dp
private val BilibiliSubBarHeight = 48.dp
private val BilibiliResizeBarHeight = 20.dp
private val BilibiliMinWidth = 320.dp
private val BilibiliMinHeight = 240.dp
private val BilibiliDefaultWidth = 500.dp
private val BilibiliEdgeMargin = 8.dp
private val BilibiliTabs = listOf(BilibiliNavPage.SEARCH, BilibiliNavPage.FAVORITES, BilibiliNavPage.PLAYER)
internal const val BILIBILI_TOUCH_GESTURES_ASSET = "bilibili/touch-gestures.js"

private val DESKTOP_PLAYER_LAYOUT_JS = """
    (function() {
      if (!document.head || document.getElementById('milknote-player-layout')) return;
      const style = document.createElement('style');
      style.id = 'milknote-player-layout';
      style.textContent = `
        html:has(#bilibili-player .bpx-player-container),
        body:has(#bilibili-player .bpx-player-container) {
          overflow: hidden !important;
          background: black !important;
        }
        #bilibili-player:has(.bpx-player-container) {
          position: fixed !important;
          inset: 0 !important;
          width: 100% !important;
          height: 100% !important;
          background: black;
          z-index: 20;
          visibility: visible !important;
        }
        #bilibili-player .bpx-player-container {
          width: 100% !important;
          height: 100% !important;
        }
        body:has(#bilibili-player .bpx-player-container) :is(#app, .bili-header, #bilibili-player-placeholder) {
          visibility: hidden !important;
        }
        @media (max-width: 520px), (max-height: 280px) {
          #bilibili-player :is(.bpx-player-control-entity, .bpx-player-ctrl-quality) {
            display: block !important;
          }
          #bilibili-player :is(.bpx-player-ctrl-prev, .bpx-player-ctrl-next,
              .bpx-player-ctrl-wide, .bpx-player-ctrl-web, .bpx-player-ctrl-pip) {
            display: none !important;
          }
          #bilibili-player .bpx-player-ctrl-quality-menu {
            max-height: max(56px, calc(100dvh - 70px));
            overflow-y: auto;
          }
        }
        @media (max-height: 280px) {
          #bilibili-player .bpx-player-sending-area {
            display: none !important;
          }
        }
        @media (max-width: 836px), (max-height: 476px) {
          .bili-mini-mask .bili-mini-content-wp {
            box-sizing: border-box;
            width: min(820px, calc(100% - 16px)) !important;
            height: auto !important;
            min-height: 0 !important;
            max-height: calc(100% - 16px) !important;
            overflow: auto;
            flex-direction: column;
            justify-content: flex-start;
            align-items: center;
            gap: 12px;
            padding: 48px 12px 16px;
          }
          .bili-mini-content-wp > :is(.login-scan-wp, .bili-mini-login-right-wp) {
            box-sizing: border-box;
            flex: none;
            min-width: 0;
            max-width: 100%;
            margin: 0 !important;
          }
          .bili-mini-content-wp > .bili-mini-line {
            display: none;
          }
          .bili-mini-content-wp > .login-agreement-wp {
            position: static;
            transform: none;
            width: auto;
            max-width: 100%;
          }
        }
      `;
      document.head.appendChild(style);
    })();
""".trimIndent()

private val DESKTOP_PLAYER_VISIBILITY_JS = """
    (function(visible) {
      const mediaSelector = '#bilibili-player video, #bilibili-player audio';
      let state = window.__milknotePlayerVisibility;
      if (!state) {
        state = window.__milknotePlayerVisibility = { hidden: false, resume: [] };
        document.addEventListener('play', event => {
          if (state.hidden && event.target.matches?.(mediaSelector)) event.target.pause();
        }, true);
      }
      const hidden = !visible;
      if (state.hidden === hidden) return;
      state.hidden = hidden;
      if (hidden) {
        window.dispatchEvent(new Event('milknote-player-hidden'));
        state.resume = Array.from(document.querySelectorAll(mediaSelector))
            .filter(media => !media.paused && !media.ended);
        state.resume.forEach(media => media.pause());
      } else {
        const resume = state.resume;
        state.resume = [];
        resume.forEach(media => {
          if (media.isConnected && media.paused && !media.ended) media.play().catch(() => {});
        });
      }
    })
""".trimIndent()

/**
 * 书写页内置 Bilibili 悬浮播放器：
 * - 原生搜索、收藏和分集入口，播放区加载 B 站官方桌面视频页；
 * - 非模态浮于纸面之上，窗外仍可直接手写、缩放与翻页；
 * - 顶栏根坐标 1:1 拖拽移动，底部独立缩放条与左右边调整尺寸；
 * - 播放页内置框选截图（优先无水印原始 <video> 帧，PixelCopy 兜底），一键插入笔记 / 存卡片 / 问 AI。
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
    dataPort: BilibiliDataPort = DefaultBilibiliDataPort,
    captureOverride: (suspend () -> Bitmap?)? = null,
    libraryStoreOverride: BilibiliLibraryStore? = null,
) {
    if (containerWidthPx <= 0f || containerHeightPx <= 0f) return

    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val density = LocalDensity.current
    val clipboard = LocalClipboardManager.current
    val hostView = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val libraryStore = remember(context, libraryStoreOverride) { libraryStoreOverride ?: BilibiliLibraryStore(context) }
    val library by libraryStore.library.collectAsState(initial = null)
    val latestOnToast by rememberUpdatedState(onToast)

    fun writeLibrary(failureMessage: String? = null, update: suspend BilibiliLibraryStore.() -> Unit) {
        ServiceLocator.appScope.launch(Dispatchers.Main.immediate) {
            try {
                libraryStore.update()
            } catch (_: IOException) {
                if (failureMessage != null) latestOnToast(failureMessage)
            }
        }
    }

    val marginPx = with(density) { BilibiliEdgeMargin.toPx() }
    val minWidthPx = with(density) { BilibiliMinWidth.toPx() }
    val minHeightPx = with(density) { BilibiliMinHeight.toPx() }
    val defaultWidthPx = with(density) { BilibiliDefaultWidth.toPx() }
    val chromePx = with(density) { (BilibiliHeaderHeight + BilibiliSubBarHeight + BilibiliResizeBarHeight).toPx() }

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
    var reloadNonce by remember { mutableIntStateOf(0) }
    var loadProgress by remember { mutableIntStateOf(0) }
    var webError by remember { mutableStateOf<String?>(null) }
    var rendererTerminated by remember { mutableStateOf(false) }
    var customFullscreenView by remember { mutableStateOf<Pair<View, WebChromeClient.CustomViewCallback>?>(null) }
    var partsOpen by remember { mutableStateOf(false) }

    // 搜索页瞬态加载/错误
    var searchLoading by remember { mutableStateOf(false) }
    var searchLoadingMore by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var searchSeq by remember { mutableIntStateOf(0) }
    var shortLinkSeq by remember { mutableIntStateOf(0) }
    var resolvingLink by remember { mutableStateOf(false) }

    // 收藏页瞬态加载/错误
    var favLoadingFolders by remember { mutableStateOf(false) }
    var favLoadingItems by remember { mutableStateOf(false) }
    var favLoadingMore by remember { mutableStateOf(false) }
    var favError by remember { mutableStateOf<String?>(null) }
    var favCheckedAccount by remember { mutableStateOf(false) }
    var favFoldersSeq by remember { mutableIntStateOf(0) }
    var favVideosSeq by remember { mutableIntStateOf(0) }
    var videoDetailSeq by remember { mutableIntStateOf(0) }

    var isDragging by remember { mutableStateOf(false) }
    var isResizing by remember { mutableStateOf(false) }
    var capturingFrame by remember { mutableStateOf(false) }
    var captureSeq by remember { mutableIntStateOf(0) }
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

    val exitSnip: (Boolean) -> Unit = { resumeVideo ->
        captureSeq++
        capturingFrame = false
        capturedFrame = null
        snipCrop = null
        snipConfirmed = false
        snipBusy = false
        if (resumeVideo) {
            webViewRef?.evaluateJavascript(BilibiliCapture.RESUME_AFTER_SNIP_JS, null)
        }
    }

    val exitFullscreen: () -> Unit = {
        val customView = customFullscreenView
        customFullscreenView = null
        customView?.second?.onCustomViewHidden()
    }

    val dismissWindow: () -> Unit = {
        exitFullscreen()
        onClose()
    }

    LaunchedEffect(state.open) {
        if (!state.open) {
            shortLinkSeq++
            resolvingLink = false
            exitFullscreen()
            exitSnip(false)
            partsOpen = false
        }
    }

    val switchTab: (BilibiliNavPage) -> Unit = { target ->
        if (latestState.activePage != target) {
            shortLinkSeq++
            resolvingLink = false
            if (latestState.activePage == BilibiliNavPage.PLAYER) {
                exitFullscreen()
                exitSnip(false)
                partsOpen = false
            }
            onStateChange { it.copy(activePage = target) }
        }
    }

    BackHandler(enabled = state.open) {
        when {
            capturedFrame != null || capturingFrame -> exitSnip(true)
            partsOpen -> partsOpen = false
            customFullscreenView != null -> exitFullscreen()
            state.activePage == BilibiliNavPage.PLAYER -> switchTab(state.returnPage)
            else -> dismissWindow()
        }
    }

    val reloadVideo: () -> Unit = {
        exitFullscreen()
        webError = null
        rendererTerminated = false
        loadProgress = 0
        reloadNonce++
    }

    fun openVideo(
        ref: BilibiliVideoRef,
        sourcePage: BilibiliNavPage,
        initialTitle: String?,
        card: BilibiliVideoCard? = null,
    ) {
        shortLinkSeq++
        resolvingLink = false
        val targetPage = ref.page.coerceAtLeast(1)
        val normalizedRef = ref.copy(page = targetPage)
        val desktopUrl = BilibiliUrlParser.desktopVideoUrl(normalizedRef)
        if (desktopUrl == null) {
            onToast("无法识别此视频编号")
            return
        }
        val reqSeq = ++videoDetailSeq
        exitFullscreen()
        webError = null
        rendererTerminated = false
        loadProgress = 0
        partsOpen = false
        exitSnip(false)
        onStateChange {
            it.copy(
                activePage = if (sourcePage == BilibiliNavPage.PLAYER) it.activePage else BilibiliNavPage.PLAYER,
                returnPage = if (sourcePage == BilibiliNavPage.PLAYER) it.returnPage else sourcePage,
                videoRef = normalizedRef,
                videoDetail = null,
                videoCard = card,
                currentPage = targetPage,
                loadedUrl = desktopUrl,
                title = initialTitle?.takeIf(String::isNotBlank) ?: normalizedRef.displayId.ifEmpty { "Bilibili" },
            )
        }
        scope.launch {
            val detail = dataPort.fetchVideoDetail(normalizedRef).getOrNull() ?: return@launch
            if (reqSeq != videoDetailSeq) return@launch
            onStateChange {
                val current = it.videoRef ?: normalizedRef
                val matchedPart = detail.pages.firstOrNull { part -> part.page == current.page } ?: detail.pages.firstOrNull()
                val resolvedPage = matchedPart?.page ?: current.page
                val updatedRef = current.copy(
                    bvid = detail.bvid.ifBlank { normalizedRef.bvid },
                    aid = detail.aid.ifBlank { normalizedRef.aid },
                    page = resolvedPage,
                    startSec = current.startSec.takeIf { resolvedPage == current.page },
                )
                it.copy(
                    videoRef = updatedRef,
                    videoDetail = detail,
                    currentPage = resolvedPage,
                    loadedUrl = if (resolvedPage == current.page) it.loadedUrl else BilibiliUrlParser.desktopVideoUrl(updatedRef),
                    title = detail.title,
                )
            }
        }
    }

    val selectPart: (BilibiliVideoPart) -> Unit = { part ->
        val curRef = latestState.videoRef
        if (curRef != null) {
            val nextRef = curRef.copy(page = part.page, startSec = null)
            val url = BilibiliUrlParser.desktopVideoUrl(nextRef)
            exitFullscreen()
            webError = null
            rendererTerminated = false
            loadProgress = 0
            partsOpen = false
            exitSnip(false)
            onStateChange {
                it.copy(
                    videoRef = nextRef,
                    currentPage = part.page,
                    loadedUrl = url,
                )
            }
        }
    }

    val selectSeasonEpisode: (BilibiliSeasonEpisode) -> Unit = { ep ->
        val ref = BilibiliVideoRef(
            bvid = ep.bvid.takeIf { it.isNotBlank() },
            aid = ep.aid.takeIf { it.isNotBlank() },
            page = 1,
        )
        openVideo(ref, latestState.returnPage, ep.title)
    }

    val stepPart: (Int) -> Unit = { delta ->
        val detail = latestState.videoDetail
        if (detail != null) {
            if (detail.pages.size > 1) {
                val idx = detail.pages.indexOfFirst { it.page == latestState.currentPage }
                detail.pages.getOrNull(idx + delta)?.let(selectPart)
            } else if (detail.seasonEpisodes.size > 1) {
                val curBvid = latestState.videoRef?.bvid.orEmpty()
                val idx = detail.seasonEpisodes.indexOfFirst { it.bvid == curBvid }
                detail.seasonEpisodes.getOrNull(idx + delta)?.let(selectSeasonEpisode)
            }
        }
    }

    val runSearch: (String, Int, BilibiliSearchOrder) -> Unit = { keyword, page, order ->
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) {
            onToast("请输入搜索关键词或 BV 号")
        } else {
            val reqSeq = ++searchSeq
            searchError = null
            if (page == 1) {
                searchLoading = true
                searchLoadingMore = false
                onStateChange {
                    it.copy(
                        activePage = BilibiliNavPage.SEARCH,
                        submittedSearchQuery = trimmed,
                        searchOrder = order,
                        searchItems = emptyList(),
                        searchPage = 1,
                        searchTotalPages = 1,
                        searchHasSearched = true,
                    )
                }
            } else {
                searchLoadingMore = true
            }
            scope.launch {
                val result = dataPort.searchVideos(trimmed, page, order)
                if (reqSeq != searchSeq) return@launch
                searchLoading = false
                searchLoadingMore = false
                result.onSuccess { res ->
                    onStateChange { st ->
                        val merged = if (page == 1) res.items else st.searchItems + res.items
                        st.copy(
                            searchItems = merged,
                            searchPage = res.page,
                            searchTotalPages = res.totalPages,
                            searchHasSearched = true,
                        )
                    }
                }.onFailure { err ->
                    searchError = err.message ?: "搜索失败，请检查网络连接"
                }
            }
        }
    }

    val submitSearchOrLink: (String) -> Unit = { raw ->
        val linkRequest = ++shortLinkSeq
        resolvingLink = false
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            onToast("请输入搜索词或 B站链接")
        } else {
            when (val parsed = BilibiliUrlParser.parse(trimmed)) {
                is BilibiliInput.Video -> openVideo(parsed.ref, BilibiliNavPage.SEARCH, null)
                is BilibiliInput.WebPage -> {
                    val ref = parsed.videoRef
                    if (ref != null && ref.hasVideo) {
                        openVideo(ref, BilibiliNavPage.SEARCH, null)
                    } else {
                        onToast("请粘贴具体的 B站视频链接或 BV 号")
                    }
                }
                is BilibiliInput.ShortLink -> {
                    resolvingLink = true
                    scope.launch {
                        val resolved = dataPort.resolveShortLink(parsed.url)
                        if (linkRequest != shortLinkSeq) return@launch
                        resolvingLink = false
                        val next = resolved?.let { BilibiliUrlParser.parse(it) }
                        val ref = when (next) {
                            is BilibiliInput.Video -> next.ref
                            is BilibiliInput.WebPage -> next.videoRef
                            else -> null
                        }
                        if (ref != null && ref.hasVideo) {
                            openVideo(ref, BilibiliNavPage.SEARCH, null)
                        } else {
                            onToast("短链解析失败，请检查链接或改用关键词搜索")
                        }
                    }
                }
                is BilibiliInput.Search -> runSearch(parsed.keyword, 1, latestState.searchOrder)
                is BilibiliInput.Home -> onToast("请输入关键词搜索")
            }
        }
    }

    val pasteAndRun: () -> Unit = {
        val text = clipboard.getText()?.text?.trim().orEmpty()
        if (text.isEmpty()) {
            onToast("剪贴板为空")
        } else {
            onStateChange { it.copy(searchQuery = text) }
            submitSearchOrLink(text)
        }
    }

    val loadFavFolderVideos: (Long, Int) -> Unit = { folderId, page ->
        val request = ++favVideosSeq
        favError = null
        if (page == 1) {
            favLoadingItems = true
            favLoadingMore = false
            onStateChange { it.copy(selectedFolderId = folderId, favItems = emptyList(), favPage = 1, favHasMore = false) }
        } else {
            favLoadingMore = true
        }
        scope.launch {
            val res = dataPort.fetchFavVideos(folderId, page)
            if (request != favVideosSeq) return@launch
            favLoadingItems = false
            favLoadingMore = false
            res.onSuccess { data ->
                onStateChange { st ->
                    if (st.selectedFolderId != folderId) return@onStateChange st
                    val merged = if (page == 1) data.items else st.favItems + data.items
                    st.copy(favItems = merged, favPage = data.page, favHasMore = data.hasMore)
                }
            }.onFailure { err ->
                favError = err.message ?: "加载收藏视频失败"
            }
        }
    }

    fun loadFavFoldersForMid(mid: Long) {
        val request = ++favFoldersSeq
        favVideosSeq++
        favLoadingFolders = true
        favLoadingItems = false
        favLoadingMore = false
        favError = null
        scope.launch {
            val res = dataPort.fetchFavFolders(mid)
            if (request != favFoldersSeq) return@launch
            favLoadingFolders = false
            res.onSuccess { folders ->
                val targetId = latestState.selectedFolderId
                    ?.takeIf { id -> folders.any { it.id == id } } ?: folders.firstOrNull()?.id
                onStateChange { st ->
                    st.copy(
                        favFolders = folders,
                        selectedFolderId = targetId,
                        favItems = emptyList(),
                        favPage = 1,
                        favHasMore = false,
                    )
                }
                if (targetId != null) loadFavFolderVideos(targetId, 1)
            }.onFailure { err ->
                favError = err.message ?: "获取收藏夹失败"
            }
        }
    }

    val refreshAccountAndFavorites: () -> Unit = {
        val request = ++favFoldersSeq
        favLoadingFolders = true
        favError = null
        scope.launch {
            val acc = dataPort.fetchAccount()
            if (request != favFoldersSeq) return@launch
            favCheckedAccount = true
            if (acc != null) {
                onStateChange { it.copy(account = acc, browseUid = null) }
                loadFavFoldersForMid(acc.mid)
            } else {
                val uid = latestState.browseUid
                onStateChange { it.copy(account = null) }
                if (uid != null) {
                    loadFavFoldersForMid(uid)
                } else {
                    favLoadingFolders = false
                    onStateChange {
                        it.copy(account = null, favFolders = emptyList(), selectedFolderId = null, favItems = emptyList())
                    }
                }
            }
        }
    }

    LaunchedEffect(state.activePage, state.libraryPage) {
        if (state.activePage == BilibiliNavPage.FAVORITES &&
            state.libraryPage == BilibiliLibraryPage.ACCOUNT_FAVORITES && !favCheckedAccount
        ) {
            refreshAccountAndFavorites()
        }
    }

    val enterSnip: () -> Unit = {
        if (capturedFrame != null) {
            exitSnip(true)
        } else if (!capturingFrame) {
            val wv = webViewRef
            if (captureOverride == null &&
                (latestState.activePage != BilibiliNavPage.PLAYER || latestState.loadedUrl == null || wv == null)
            ) {
                onToast("请先打开视频后再框选截图")
            } else {
                partsOpen = false
                val request = ++captureSeq
                capturingFrame = true
                scope.launch {
                    wv?.evaluateJavascript(BilibiliCapture.PAUSE_FOR_SNIP_JS, null)
                    val frame = if (captureOverride != null) {
                        captureOverride()
                    } else {
                        wv?.let { BilibiliCapture.captureWebViewFrame(it, hostWindow) }
                    }
                    if (request != captureSeq) {
                        frame?.recycle()
                        return@launch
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
        }
    }

    val commitCrop: ((Bitmap, (Boolean) -> Unit) -> Unit) -> Unit = { action ->
        val frame = capturedFrame
        val crop = snipCrop ?: NormalizedCropRect.fullFrame()
        if (frame != null && !snipBusy) {
            snipBusy = true
            scope.launch {
                val cropped = withContext(Dispatchers.Default) {
                    runCatching { BilibiliCapture.cropBitmap(frame, crop) }.getOrNull()
                }
                if (capturedFrame !== frame) {
                    cropped?.takeIf { it !== frame }?.recycle()
                    return@launch
                }
                if (cropped == null) {
                    snipBusy = false
                    onToast("裁剪截图失败")
                } else {
                    action(cropped) { ok ->
                        if (capturedFrame === frame) {
                            snipBusy = false
                            if (ok) exitSnip(false)
                        }
                    }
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

    val reduced = LocalMilkMotion.current
    val shape = RoundedCornerShape(MilkRadius.lg)
    val rimElevation by animateDpAsState(
        targetValue = if (isDragging || isResizing) 12.dp else 8.dp,
        animationSpec = if (reduced) snap() else tween(MilkMotion.press, easing = MilkMotion.EaseOut),
        label = "bilibiliRimElevation",
    )
    val chromeBg = if (dark) LocalMilkSurfaceElevated.current.copy(alpha = 0.85f) else cs.surfaceVariant.copy(alpha = 0.35f)
    val widthDp = with(density) { resolvedBounds.width.toDp() }
    val heightDp = with(density) { resolvedBounds.height.toDp() }
    val compactWindow = widthDp < 400.dp
    val showCapture = state.activePage == BilibiliNavPage.PLAYER &&
        (state.loadedUrl != null || captureOverride != null)

    Box(
        Modifier
            .layout { measurable, constraints ->
                // Keep the browser's layout and composition alive without placing a hit target.
                val content = measurable.measure(constraints)
                if (state.open) {
                    layout(content.width, content.height) { content.place(0, 0) }
                } else {
                    layout(0, 0) {}
                }
            }
            .offset { IntOffset(resolvedBounds.x.roundToInt(), resolvedBounds.y.roundToInt()) }
            .size(width = widthDp, height = heightDp)
            .milkGlassRim(shape, dark = dark, elevation = rimElevation)
            .then(
                if (isResizing || isDragging) Modifier.border(1.5.dp, cs.primary.copy(alpha = 0.65f), shape)
                else Modifier,
            )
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
            // 顶部拖拽栏 + 原生三页导航（播放 / 搜索 / 收藏）+ 框选截图 + 关闭
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(BilibiliHeaderHeight)
                    .background(chromeBg)
                    .edgeHairline(cs.outline.copy(alpha = 0.65f), bottom = true)
                    .padding(horizontal = MilkSpace.xxs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MilkSpace.xxs),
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
                        .padding(horizontal = MilkSpace.xxs)
                        .testTag("bilibili-drag-bar")
                        .semantics { contentDescription = "拖动播放器窗口" },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        MilkIcons.GripDots,
                        contentDescription = null,
                        tint = cs.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                    if (!compactWindow) {
                        Spacer(Modifier.width(MilkSpace.xs))
                        Icon(
                            MilkIcons.BilibiliTv,
                            contentDescription = null,
                            tint = cs.primary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    Spacer(Modifier.width(MilkSpace.xs))
                    Text(
                        text = if (compactWindow) "B 站" else "Bilibili",
                        style = MilkText.rowTitle.copy(fontWeight = FontWeight.SemiBold),
                        color = cs.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                MilkSegmented(
                    options = BilibiliTabs,
                    selected = state.activePage,
                    label = {
                        when (it) {
                            BilibiliNavPage.SEARCH -> "搜索"
                            BilibiliNavPage.FAVORITES -> "视频库"
                            BilibiliNavPage.PLAYER -> "播放"
                        }
                    },
                    onSelect = switchTab,
                    compact = true,
                    modifier = Modifier.widthIn(
                        min = if (compactWindow) 144.dp else 168.dp,
                        max = if (compactWindow) 168.dp else 196.dp,
                    ),
                    testTagFor = { "bilibili-tab-${it.name.lowercase()}" },
                )

                if (showCapture) {
                    BilibiliIconButton(
                        icon = MilkIcons.SnipExtract,
                        label = if (capturedFrame != null) "退出框选截图" else "框选截图",
                        active = capturedFrame != null || capturingFrame,
                        tag = "bilibili-snip",
                        enabled = !capturingFrame && webError == null,
                        onClick = enterSnip,
                    )
                }
                BilibiliIconButton(
                    icon = MilkIcons.Close,
                    label = "关闭播放器",
                    active = false,
                    tag = "bilibili-close",
                    onClick = dismissWindow,
                )
            }

            // 内容主体区：根据当前原生页切换，且在截图态覆盖冻结帧框选层
            Box(Modifier.fillMaxWidth().weight(1f)) {
                when (state.activePage) {
                    BilibiliNavPage.SEARCH -> {
                        BilibiliSearchPage(
                            compact = compactWindow,
                            query = state.searchQuery,
                            order = state.searchOrder,
                            items = state.searchItems,
                            loading = searchLoading || resolvingLink,
                            loadingMore = searchLoadingMore,
                            error = searchError,
                            hasSearched = state.searchHasSearched,
                            hasMore = state.searchPage < state.searchTotalPages,
                            onQueryChange = { q -> onStateChange { it.copy(searchQuery = q) } },
                            onSubmit = submitSearchOrLink,
                            onPaste = pasteAndRun,
                            onOrderChange = { nextOrder ->
                                if (nextOrder != state.searchOrder && state.submittedSearchQuery.isNotBlank()) {
                                    runSearch(state.submittedSearchQuery, 1, nextOrder)
                                }
                            },
                            onLoadMore = {
                                if (!searchLoading && !searchLoadingMore && state.searchPage < state.searchTotalPages) {
                                    runSearch(state.submittedSearchQuery, state.searchPage + 1, state.searchOrder)
                                }
                            },
                            onSelectVideo = { card ->
                                val ref = BilibiliVideoRef(
                                    bvid = card.bvid.takeIf { it.isNotBlank() },
                                    aid = card.aid.takeIf { it.isNotBlank() },
                                    page = 1,
                                )
                                openVideo(ref, BilibiliNavPage.SEARCH, card.title, card)
                            },
                        )
                    }

                    BilibiliNavPage.FAVORITES -> {
                        BilibiliLibraryPageContent(
                            selected = state.libraryPage,
                            library = library,
                            onSelectPage = { page -> onStateChange { it.copy(libraryPage = page) } },
                            onOpen = { video ->
                                openVideo(video.playbackRef, BilibiliNavPage.FAVORITES, video.title, video.asCard())
                            },
                            onRemove = { video ->
                                if (state.libraryPage == BilibiliLibraryPage.HISTORY) {
                                    writeLibrary("删除观看记录失败，请重试") { removeHistory(video.ref) }
                                } else {
                                    writeLibrary("取消收藏失败，请重试") { setFavorite(video, false) }
                                }
                            },
                        ) {
                            BilibiliFavoritesPage(
                                account = state.account,
                                browseUid = state.browseUid,
                                folders = state.favFolders,
                                selectedFolderId = state.selectedFolderId,
                                items = state.favItems,
                                loadingFolders = favLoadingFolders,
                                loadingItems = favLoadingItems,
                                loadingMore = favLoadingMore,
                                error = favError,
                                hasMore = state.favHasMore,
                                dataPort = dataPort,
                                onRefresh = refreshAccountAndFavorites,
                                onSelectFolder = { fid -> loadFavFolderVideos(fid, 1) },
                                onLoadMore = {
                                    val fid = state.selectedFolderId
                                    if (fid != null && !favLoadingMore && state.favHasMore) {
                                        loadFavFolderVideos(fid, state.favPage + 1)
                                    }
                                },
                                onBrowseUid = { uid ->
                                    onStateChange {
                                        it.copy(
                                            browseUid = uid,
                                            favFolders = emptyList(),
                                            selectedFolderId = null,
                                            favItems = emptyList(),
                                        )
                                    }
                                    loadFavFoldersForMid(uid)
                                },
                                onLoginSuccess = {
                                    favCheckedAccount = false
                                    refreshAccountAndFavorites()
                                    onToast("Bilibili 账号已登录")
                                },
                                onLogout = {
                                    favFoldersSeq++
                                    favVideosSeq++
                                    favLoadingFolders = false
                                    favLoadingItems = false
                                    favLoadingMore = false
                                    favError = null
                                    dataPort.logout()
                                    favCheckedAccount = true
                                    onStateChange {
                                        it.copy(
                                            account = null,
                                            browseUid = null,
                                            favFolders = emptyList(),
                                            selectedFolderId = null,
                                            favItems = emptyList(),
                                            favHasMore = false,
                                        )
                                    }
                                    onToast("已退出 Bilibili 登录")
                                },
                                onSelectVideo = { card ->
                                    val ref = BilibiliVideoRef(
                                        bvid = card.bvid.takeIf { it.isNotBlank() },
                                        aid = card.aid.takeIf { it.isNotBlank() },
                                        page = 1,
                                    )
                                    openVideo(ref, BilibiliNavPage.FAVORITES, card.title, card)
                                },
                            )
                        }
                    }

                    BilibiliNavPage.PLAYER -> Unit
                }

                val playerSelected = state.activePage == BilibiliNavPage.PLAYER
                val targetUrl = state.loadedUrl
                if (playerSelected || targetUrl != null) {
                    BilibiliPlaybackLayer(playerSelected) {
                        val currentVideo = state.libraryVideo()
                        val saved = currentVideo != null && library?.favorites.orEmpty().any {
                            it.ref.isSameVideo(currentVideo.ref)
                        }
                        if (targetUrl != null && capturedFrame == null) {
                            PlayerControlSubBar(
                                title = state.title,
                                showEpisodeArrows = widthDp >= 440.dp,
                                returnPage = state.returnPage,
                                detail = state.videoDetail,
                                currentBvid = state.videoRef?.bvid.orEmpty(),
                                currentPage = state.currentPage,
                                partsOpen = partsOpen,
                                favorite = saved,
                                canFavorite = currentVideo != null && library != null,
                                onBack = { switchTab(state.returnPage) },
                                onPrevPart = { stepPart(-1) },
                                onNextPart = { stepPart(1) },
                                onToggleParts = { partsOpen = !partsOpen },
                                onToggleFavorite = {
                                    currentVideo?.let { video ->
                                        writeLibrary("更新应用内收藏失败，请重试") { setFavorite(video, !saved) }
                                    }
                                },
                                onReload = reloadVideo,
                            )
                        }

                        Box(
                            Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .background(if (targetUrl != null) Color.Black else cs.surface),
                        ) {
                            if (targetUrl == null) {
                                BilibiliEmptyPlayerView(
                                    onGoSearch = { switchTab(BilibiliNavPage.SEARCH) },
                                    onGoFavorites = { switchTab(BilibiliNavPage.FAVORITES) },
                                    onPastePlay = pasteAndRun,
                                )
                            } else if (!rendererTerminated) {
                                key(reloadNonce) {
                                    BilibiliDesktopWebView(
                                        url = targetUrl,
                                        visible = state.open && playerSelected,
                                        libraryVideo = currentVideo,
                                        onPlayback = { video -> writeLibrary { recordPlayback(video) } },
                                        onVideoNavigation = { ref ->
                                            val current = latestState.videoRef
                                            if (current != null && current.isSameVideo(ref)) {
                                                onStateChange {
                                                    it.copy(
                                                        videoRef = current.copy(page = ref.page, startSec = ref.startSec),
                                                        currentPage = ref.page,
                                                        loadedUrl = BilibiliUrlParser.desktopVideoUrl(ref),
                                                    )
                                                }
                                            } else {
                                                openVideo(ref, BilibiliNavPage.PLAYER, null)
                                            }
                                        },
                                        onWebViewReady = { webViewRef = it },
                                        onWebViewReleased = { if (webViewRef === it) webViewRef = null },
                                        onProgress = { loadProgress = it },
                                        onError = { webError = it },
                                        onRendererTerminated = {
                                            exitFullscreen()
                                            webViewRef = null
                                            rendererTerminated = true
                                            webError = "播放器已中断，请重新加载"
                                        },
                                        onCustomViewShow = { view, callback ->
                                            if (latestState.open && latestState.activePage == BilibiliNavPage.PLAYER) {
                                                exitFullscreen()
                                                customFullscreenView = view to callback
                                            } else {
                                                callback.onCustomViewHidden()
                                            }
                                        },
                                        onCustomViewHide = { customFullscreenView = null },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }

                            customFullscreenView?.let { (fsView, _) ->
                                AndroidView(
                                    factory = {
                                        (fsView.parent as? ViewGroup)?.removeView(fsView)
                                        fsView
                                    },
                                    modifier = Modifier.fillMaxSize().background(Color.Black),
                                )
                            }

                            webError?.let { msg ->
                                Box(Modifier.fillMaxSize().background(cs.surface)) {
                                    BilibiliPageFeedback(
                                        message = msg,
                                        actionLabel = "重新加载",
                                        onAction = reloadVideo,
                                        icon = MilkIcons.WarningTriangle,
                                    )
                                }
                            }

                            val progressFraction by animateFloatAsState(
                                targetValue = (loadProgress / 100f).coerceIn(0.05f, 1f),
                                animationSpec = if (reduced) snap() else tween(MilkMotion.color, easing = MilkMotion.EaseOut),
                                label = "bilibiliLoadProgress",
                            )
                            if (loadProgress in 1..99 && targetUrl != null && webError == null) {
                                Box(
                                    Modifier
                                        .align(Alignment.TopStart)
                                        .fillMaxWidth(progressFraction)
                                        .height(2.dp)
                                        .background(cs.primary),
                                )
                            }

                            // 原生分P / 合集选集浮层（视频在底层不销毁）
                            val detail = state.videoDetail
                            val partsAvailable = detail != null && (detail.pages.size > 1 || detail.seasonEpisodes.size > 1)
                            androidx.compose.animation.AnimatedVisibility(
                                visible = partsOpen && partsAvailable,
                                enter = if (reduced) fadeIn(tween(MilkMotion.reduced))
                                else fadeIn(tween(MilkMotion.enter, easing = MilkMotion.EaseOut)) +
                                    slideInHorizontally(tween(MilkMotion.drawerEnter, easing = MilkMotion.EaseDrawer)) { it / 2 },
                                exit = if (reduced) fadeOut(tween(MilkMotion.reduced))
                                else fadeOut(tween(MilkMotion.exit, easing = MilkMotion.EaseOut)) +
                                    slideOutHorizontally(tween(MilkMotion.drawerExit, easing = MilkMotion.EaseDrawer)) { it / 2 },
                            ) {
                                detail?.let { currentDetail ->
                                    BilibiliPartsOverlay(
                                        detail = currentDetail,
                                        currentBvid = state.videoRef?.bvid.orEmpty(),
                                        currentPage = state.currentPage,
                                        onSelectPart = selectPart,
                                        onSelectEpisode = selectSeasonEpisode,
                                        onDismiss = { partsOpen = false },
                                    )
                                }
                            }
                        }
                    }
                }

                // 拖拽/缩放窗体期间屏蔽 WebView 抢手势
                if (isDragging || isResizing) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                awaitEachGesture { awaitFirstDown(requireUnconsumed = false) }
                            },
                    )
                }

                if (capturingFrame) {
                    Box(
                        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), color = Color.White, strokeWidth = 2.dp)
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
                        onCancel = { exitSnip(true) },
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
                        modifier = Modifier.align(Alignment.CenterStart).fillMaxHeight().width(8.dp),
                    )
                    EdgeResizeStrip(
                        handle = BilibiliResizeHandle.RIGHT,
                        tag = "bilibili-resize-right",
                        label = "拖拽右边调整宽度",
                        currentBounds = { latestBounds },
                        onActiveChange = { isResizing = it },
                        onTotalDelta = { start, dx, dy -> handleResize(start, BilibiliResizeHandle.RIGHT, dx, dy) },
                        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(8.dp),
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

@Composable
private fun BilibiliPlaybackLayer(selected: Boolean, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .layout { measurable, constraints ->
                // Keep the WebView composed while the native pages are displayed.
                val contentLayout = measurable.measure(constraints)
                layout(contentLayout.width, contentLayout.height) {
                    if (selected) contentLayout.place(0, 0)
                }
            }
            .testTag("bilibili-player-page"),
        content = content,
    )
}

@Composable
private fun PlayerControlSubBar(
    title: String,
    showEpisodeArrows: Boolean,
    returnPage: BilibiliNavPage,
    detail: BilibiliVideoDetail?,
    currentBvid: String,
    currentPage: Int,
    partsOpen: Boolean,
    favorite: Boolean,
    canFavorite: Boolean,
    onBack: () -> Unit,
    onPrevPart: () -> Unit,
    onNextPart: () -> Unit,
    onToggleParts: () -> Unit,
    onToggleFavorite: () -> Unit,
    onReload: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val hasMultiParts = (detail?.pages?.size ?: 0) > 1
    val hasSeason = (detail?.seasonEpisodes?.size ?: 0) > 1
    val showEpisodeControls = hasMultiParts || hasSeason

    val currentIndex = when {
        hasMultiParts -> detail!!.pages.indexOfFirst { it.page == currentPage }
        hasSeason -> detail!!.seasonEpisodes.indexOfFirst { it.bvid == currentBvid }
        else -> -1
    }
    val totalCount = when {
        hasMultiParts -> detail!!.pages.size
        hasSeason -> detail!!.seasonEpisodes.size
        else -> 0
    }
    val canPrev = currentIndex > 0
    val canNext = currentIndex in 0 until (totalCount - 1)

    val subtitle = when {
        hasMultiParts -> {
            val part = detail!!.pages.getOrNull(currentIndex)
            if (part != null) "P${part.page} · ${part.title}" else detail.author
        }
        detail != null -> listOfNotNull(
            detail.author.takeIf { it.isNotBlank() },
            detail.viewCountText.takeIf { it.isNotBlank() }?.let { "${it}播放" },
        ).joinToString(" · ")
        else -> ""
    }

    Row(
        Modifier
            .fillMaxWidth()
            .height(BilibiliSubBarHeight)
            .background(cs.surface)
            .padding(horizontal = MilkSpace.xxs)
            .testTag("bilibili-player-subbar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MilkSpace.xxs),
    ) {
        BilibiliIconButton(
            icon = MilkIcons.ArrowLeft,
            label = if (returnPage == BilibiliNavPage.FAVORITES) "返回视频库" else "返回搜索",
            active = false,
            tag = "bilibili-player-back",
            onClick = onBack,
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MilkText.rowTitle,
                color = cs.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MilkText.caption,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("bilibili-player-subtitle"),
                )
            }
        }
        if (showEpisodeControls) {
            if (showEpisodeArrows) {
                BilibiliIconButton(
                    icon = MilkIcons.ChevronLeft,
                    label = "上一集",
                    active = false,
                    enabled = canPrev,
                    tag = "bilibili-prev-part",
                    onClick = onPrevPart,
                )
            }
            val label = if (hasMultiParts) {
                "P$currentPage/$totalCount"
            } else {
                "合集 ${(currentIndex + 1).coerceAtLeast(1)}/$totalCount"
            }
            SmallTextChip(
                label = label,
                description = "选集，$label",
                icon = MilkIcons.ChevronDown,
                selected = partsOpen,
                tag = "bilibili-parts-toggle",
                onClick = onToggleParts,
            )
            if (showEpisodeArrows) {
                BilibiliIconButton(
                    icon = MilkIcons.ChevronRight,
                    label = "下一集",
                    active = false,
                    enabled = canNext,
                    tag = "bilibili-next-part",
                    onClick = onNextPart,
                )
            }
        }
        BilibiliIconButton(
            icon = MilkIcons.Star,
            label = if (favorite) "取消应用内收藏" else "添加到应用内收藏",
            active = favorite,
            enabled = canFavorite,
            tag = "bilibili-toggle-local-favorite",
            onClick = onToggleFavorite,
        )
        BilibiliIconButton(
            icon = MilkIcons.Refresh,
            label = "重新加载视频",
            active = false,
            tag = "bilibili-reload",
            onClick = onReload,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BilibiliEmptyPlayerView(
    onGoSearch: () -> Unit,
    onGoFavorites: () -> Unit,
    onPastePlay: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(MilkSpace.md),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BilibiliPageSymbol(MilkIcons.Play)
        Spacer(Modifier.height(MilkSpace.sm))
        Text("尚未选择视频", style = MilkText.panelTitle, color = cs.onSurface)
        Spacer(Modifier.height(MilkSpace.md))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(MilkSpace.sm, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(MilkSpace.sm),
        ) {
            MilkButton(
                label = "搜索视频",
                size = MilkButtonSize.SMALL,
                onClick = onGoSearch,
                modifier = Modifier.testTag("bilibili-goto-search"),
            )
            MilkButton(
                label = "视频库",
                variant = MilkButtonVariant.SECONDARY,
                size = MilkButtonSize.SMALL,
                onClick = onGoFavorites,
                modifier = Modifier.testTag("bilibili-goto-favorites"),
            )
            MilkButton(
                label = "粘贴链接",
                variant = MilkButtonVariant.SECONDARY,
                size = MilkButtonSize.SMALL,
                onClick = onPastePlay,
                modifier = Modifier.testTag("bilibili-paste-play"),
            )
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
internal fun BilibiliIconButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    tag: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    MilkIconButton(
        imageVector = icon,
        contentDescription = label,
        onClick = onClick,
        enabled = enabled,
        selected = active,
        iconSize = 18.dp,
        visualSize = 34.dp,
        touchSize = 48.dp,
        modifier = Modifier.testTag(tag),
    )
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
        Canvas(Modifier.padding(horizontal = 8.dp).size(10.dp)) {
            val stroke = 1.4.dp.toPx()
            if (isRight) {
                drawLine(gripColor, Offset(size.width * 0.25f, size.height), Offset(size.width, size.height * 0.25f), stroke, StrokeCap.Round)
                drawLine(gripColor, Offset(size.width * 0.65f, size.height), Offset(size.width, size.height * 0.65f), stroke, StrokeCap.Round)
            } else {
                drawLine(gripColor, Offset(size.width * 0.75f, size.height), Offset(0f, size.height * 0.25f), stroke, StrokeCap.Round)
                drawLine(gripColor, Offset(size.width * 0.35f, size.height), Offset(0f, size.height * 0.65f), stroke, StrokeCap.Round)
            }
        }
    }
}

/**
 * 纯净嵌入式视频播放器容器：
 * 仅允许加载 player.bilibili.com，主动拦截跳往 m.bilibili.com / www.bilibili.com / bilibili:// 的外链，
 * 杜绝观看过程中误触弹出「下载 App」或逃逸到 B站原生网页。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun BilibiliDesktopWebView(
    url: String,
    visible: Boolean,
    libraryVideo: BilibiliSavedVideo?,
    onPlayback: (BilibiliSavedVideo) -> Unit,
    onVideoNavigation: (BilibiliVideoRef) -> Unit,
    onWebViewReady: (WebView) -> Unit,
    onWebViewReleased: (WebView) -> Unit,
    onProgress: (Int) -> Unit,
    onError: (String?) -> Unit,
    onRendererTerminated: () -> Unit,
    onCustomViewShow: (View, WebChromeClient.CustomViewCallback) -> Unit,
    onCustomViewHide: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestOnProgress by rememberUpdatedState(onProgress)
    val latestOnVideoNavigation by rememberUpdatedState(onVideoNavigation)
    val latestOnError by rememberUpdatedState(onError)
    val latestOnRendererTerminated by rememberUpdatedState(onRendererTerminated)
    val latestOnCustomShow by rememberUpdatedState(onCustomViewShow)
    val latestOnCustomHide by rememberUpdatedState(onCustomViewHide)
    val latestVisible by rememberUpdatedState(visible)
    val loadedUrlRef = remember { arrayOfNulls<String>(1) }
    var playbackView by remember { mutableStateOf<WebView?>(null) }
    BilibiliWatchHistory(playbackView, url, visible, libraryVideo, onPlayback)

    fun loadTarget(view: WebView, targetUrl: String) {
        loadedUrlRef[0] = targetUrl
        view.loadUrl(targetUrl)
    }

    AndroidView(
        modifier = modifier.testTag("bilibili-webview"),
        factory = { context ->
            val touchGestures = context.assets.open(BILIBILI_TOUCH_GESTURES_ASSET)
                .bufferedReader().use { it.readText() }
            val desktopScripts = "$DESKTOP_PLAYER_LAYOUT_JS\n$touchGestures"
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
                    val chromeVersion = Regex("Chrome/[0-9.]+")
                    val engine = chromeVersion.find(userAgentString)?.value
                    userAgentString = engine?.let { chromeVersion.replace(BilibiliUrlParser.DESKTOP_USER_AGENT, it) }
                        ?: BilibiliUrlParser.DESKTOP_USER_AGENT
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
                        return if (request.isForMainFrame) {
                            BilibiliUrlParser.desktopVideoRef(nextUrl) == null
                        } else {
                            !BilibiliUrlParser.isAllowedNavigationUrl(nextUrl)
                        }
                    }

                    override fun onPageCommitVisible(view: WebView, url: String?) {
                        applyDesktopLayout(view, url)
                    }

                    override fun onPageFinished(view: WebView, url: String?) {
                        applyDesktopLayout(view, url)
                    }

                    override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                        val actual = BilibiliUrlParser.desktopVideoRef(url) ?: return
                        val expected = BilibiliUrlParser.desktopVideoRef(loadedUrlRef[0])
                        if (expected == null || actual.displayId != expected.displayId || actual.page != expected.page) {
                            loadedUrlRef[0] = BilibiliUrlParser.desktopVideoUrl(actual)
                            latestOnVideoNavigation(actual)
                        }
                    }

                    private fun applyDesktopLayout(view: WebView, url: String?) {
                        if (BilibiliUrlParser.desktopVideoRef(url) != null) {
                            view.evaluateJavascript(
                                "$desktopScripts\n$DESKTOP_PLAYER_VISIBILITY_JS($latestVisible);",
                                null,
                            )
                        }
                    }

                    override fun onReceivedError(
                        view: WebView,
                        request: WebResourceRequest,
                        error: WebResourceError,
                    ) {
                        if (request.isForMainFrame) {
                            latestOnError("视频加载失败，请检查网络连接")
                        }
                    }

                    override fun onReceivedHttpError(
                        view: WebView,
                        request: WebResourceRequest,
                        errorResponse: WebResourceResponse,
                    ) {
                        if (request.isForMainFrame) {
                            latestOnError("B 站暂时无法加载此视频（${errorResponse.statusCode}）")
                        }
                    }

                    override fun onRenderProcessGone(
                        view: WebView,
                        detail: RenderProcessGoneDetail,
                    ): Boolean {
                        latestOnRendererTerminated()
                        return true
                    }
                }
                webChromeClient = object : WebChromeClient() {
                    override fun getDefaultVideoPoster(): Bitmap =
                        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)

                    override fun onProgressChanged(view: WebView, newProgress: Int) {
                        latestOnProgress(newProgress)
                    }

                    override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                        if (view != null && callback != null) latestOnCustomShow(view, callback)
                    }

                    override fun onHideCustomView() {
                        latestOnCustomHide()
                    }
                }
                onWebViewReady(this)
                playbackView = this
                loadTarget(this, url)
            }
        },
        update = { view ->
            val targetVisibility = if (visible) View.VISIBLE else View.INVISIBLE
            if (view.visibility != targetVisibility) {
                view.evaluateJavascript("$DESKTOP_PLAYER_VISIBILITY_JS($visible);", null)
                view.visibility = targetVisibility
            }
            if (loadedUrlRef[0] != url) {
                loadTarget(view, url)
            }
        },
        onRelease = { view ->
            onWebViewReleased(view)
            runCatching {
                view.evaluateJavascript(BilibiliCapture.PAUSE_ALL_MEDIA_JS, null)
                view.onPause()
                view.stopLoading()
                view.loadUrl("about:blank")
                view.removeAllViews()
            }
            view.destroy()
        },
    )
}

/**
 * 播放器内框选截图遮罩：
 * 按原始宽高比居中展示冻结视频帧，支持拖出选框、拖四角精调、拖框内平移，以及一键整帧/插入笔记/存卡片/问 AI。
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

            val cs = MaterialTheme.colorScheme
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
                        drawCircle(cs.primary, radius = radius, center = pt, style = Stroke(strokeW))
                    }
                }
            }
        }

        val cs = MaterialTheme.colorScheme
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .clip(PillShape)
                .background(OverlaySurfaceLight)
                .border(1.dp, OverlayBorderDark, PillShape)
                .alpha(if (busy) 0.45f else 1f)
                .softClickable(enabled = !busy, onClick = onCancel)
                .semantics { role = Role.Button }
                .defaultMinSize(minHeight = 40.dp)
                .padding(horizontal = 12.dp)
                .testTag("bilibili-snip-cancel"),
            contentAlignment = Alignment.Center,
        ) {
            Text("取消", style = MilkText.label, color = OverlayText)
        }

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
                    .border(1.dp, OverlayBorderDark, RoundedCornerShape(MilkRadius.xs))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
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
                        .border(1.dp, OverlayBorderDark, RoundedCornerShape(MilkRadius.sm))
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
                SnipPillButton(label = "截取整帧", tag = "bilibili-snip-full", enabled = !busy, onClick = onFullFrame)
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
                SnipPillButton(label = "重选", tag = "bilibili-snip-reset", enabled = !busy, onClick = onReset)
                SnipPillButton(label = "整帧", tag = "bilibili-snip-full", enabled = !busy, onClick = onFullFrame)
                SnipPillButton(label = "存卡片", tag = "bilibili-snip-card", enabled = !busy, onClick = onSaveCard)
                SnipPillButton(label = "问 AI", tag = "bilibili-snip-ai", enabled = !busy, onClick = onSendAi)
                Box(
                    Modifier
                        .clip(PillShape)
                        .background(cs.primary)
                        .alpha(if (busy) 0.6f else 1f)
                        .softClickable(enabled = !busy, onClick = onInsert)
                        .semantics { role = Role.Button }
                        .defaultMinSize(minHeight = 40.dp)
                        .padding(horizontal = 14.dp)
                        .testTag("bilibili-snip-insert"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (busy) "处理中…" else "插入笔记",
                        style = MilkText.label,
                        color = cs.onPrimary,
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
            .alpha(if (enabled) 1f else 0.45f)
            .softClickable(enabled = enabled, onClick = onClick)
            .semantics { role = Role.Button }
            .defaultMinSize(minHeight = 40.dp)
            .padding(horizontal = 11.dp)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MilkText.label, color = OverlayText)
    }
}
