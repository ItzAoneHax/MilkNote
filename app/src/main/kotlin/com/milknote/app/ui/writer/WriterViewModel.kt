package com.milknote.app.ui.writer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.milknote.agent.DiagramInsertRequest
import com.milknote.agent.FunctionGraphSpec
import com.milknote.agent.GraphCrop
import com.milknote.agent.Intents
import com.milknote.agent.MiniSvgSanitizer
import com.milknote.agent.NotebookWorkspacePort
import com.milknote.agent.PageDimensions
import com.milknote.agent.PageElementSummary
import com.milknote.agent.PageInfo
import com.milknote.agent.PageRef
import com.milknote.agent.Rect4
import com.milknote.app.agent.AgentBridge
import com.milknote.app.agent.PageRenderer
import com.milknote.app.graph.FunctionGraphAsset
import com.milknote.app.graph.FunctionGraphRenderer
import com.milknote.app.agent.WorkspaceElementSummaries
import com.milknote.app.agent.WorkspaceElementTimestamps
import com.milknote.app.di.ServiceLocator
import com.milknote.app.diagram.DiagramAsset
import com.milknote.app.diagram.MiniSvgRenderer
import com.milknote.app.ui.settings.AppSettings
import com.milknote.app.ui.settings.AppSettingsStore
import com.milknote.ink.input.InkAction
import com.milknote.ink.input.InkController
import com.milknote.ink.model.AnnotationCard
import com.milknote.ink.model.CardTextStyle
import com.milknote.ink.model.ImageElement
import com.milknote.ink.model.InkPoint
import com.milknote.ink.model.InkTool
import com.milknote.ink.model.LassoContent
import com.milknote.ink.model.LassoMode
import com.milknote.ink.model.MediaElement
import com.milknote.ink.model.PageImageKind
import com.milknote.ink.model.PageInkState
import com.milknote.ink.model.PressureGamma
import com.milknote.ink.model.Stroke
import com.milknote.ink.model.StrokeGeom
import com.milknote.ink.model.ToolConfig
import com.milknote.ink.render.AnnotationCardRenderer
import com.milknote.notes.model.NoteCard
import com.milknote.notes.model.NotebookMeta
import com.milknote.notes.model.NotebookPage
import com.milknote.notes.storage.PageInsertPosition
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 书写页 UI 状态 */
data class WriterUiState(
    val notebook: NotebookMeta? = null,
    val pages: List<NotebookPage> = emptyList(),
    val currentPageId: String = "p0001",
    val openTabs: List<NotebookMeta> = emptyList(),
    val splitEnabled: Boolean = false,
    val splitNotebook: NotebookMeta? = null,
    val splitPages: List<NotebookPage> = emptyList(),
    val splitPageId: String = "p0001",
    val pageMarkdown: String = "",
    val toolSettings: WriterToolSettings = WriterToolSettings(),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val lassoArmed: Boolean = false,          // 套索模式(等待圈选)
    val lassoMode: LassoMode = LassoMode.FREEHAND,
    val lassoFilters: Set<LassoContent> = LassoContent.entries.toSet(),
    val selectionCount: Int = 0,              // 混合选中元素数(>0 显示变换菜单)
    val selectionBox: StrokeGeom.Box? = null, // 当前选区(页坐标,含预览)
    val selectionCanMoveUp: Boolean = false,
    val selectionCanMoveDown: Boolean = false,
    val selectionSnapEnabled: Boolean = true,
    val frontBufferEnabled: Boolean = false,  // 前置缓冲出墨(设置)
    val snip: SnipUiState = SnipUiState(),    // ④ 框选模式(AGENT-BACKEND §4.2)
    val bilibili: BilibiliPlayerUiState = BilibiliPlayerUiState(),
) {
    val tool: ToolConfig get() = toolSettings.current
    val currentPageIndex: Int get() = pages.indexOfFirst { it.pageId == currentPageId }
    val canPreviousPage: Boolean get() = currentPageIndex > 0
    val canNextPage: Boolean get() = currentPageIndex >= 0 && currentPageIndex < pages.lastIndex
    val splitPageIndex: Int get() = splitPages.indexOfFirst { it.pageId == splitPageId }
}

/** ④ 框选状态:IDLE → FROZEN(拖选中)→ CONFIRMED(松开待发) */
data class SnipUiState(
    val phase: SnipPhase = SnipPhase.IDLE,
    val rect: Rect4? = null,                  // 视口坐标(overlay 与画布同 bounds)
    val intent: Intents.Id = Intents.Id.EXPLAIN,  // 意图条当前选中(默认讲解)
    val drawerWasOpen: Boolean = false,       // 进入框选前抽屉是否已开
    val attachOnly: Boolean = false,          // 只加入附件、不立即发送(输入框附件菜单进入)
)

enum class SnipPhase { IDLE, FROZEN, CONFIRMED }

/** 轻提示 */
data class Toast(val text: String)

/** 一页的完整内容快照(切页/删除/导出/端口共用,避免四元组)。 */
private data class PageSnapshot(
    val strokes: List<Stroke>,
    val cards: List<AnnotationCard>,
    val images: List<ImageElement>,
    val media: List<MediaElement>,
    /** 已擦除笔迹(工区时间戳 includeErased 用;载入时由日志重建) */
    val removed: List<Stroke> = emptyList(),
) {
    companion object {
        /** 只在主线程对控制器取平面列表(后台只做几何计算) */
        fun of(page: PageInkState): PageSnapshot = PageSnapshot(
            strokes = page.strokes.toList(),
            cards = page.cards.toList(),
            images = page.images.toList(),
            media = page.media.toList(),
            removed = page.removedStrokes(),
        )
    }
}

class WriterViewModel(
    private val settingsStore: AppSettingsStore = ServiceLocator.appSettings,
) : ViewModel() {

    private val repo = ServiceLocator.repository

    /**
     * 控制器当前承载的页(落盘归属用):变更回调按「载入时捕获的页」写盘,
     * 切页会取消未完成的 pointer,避免把笔迹写到另一页。
     */
    private var mainPageId: String = ""
    private var splitPageId: String = ""
    private var splitNotebookId: String = ""

    /** 每次进入书写页新建(书架→书写);跨页存活于本对象内 */
    val controller = InkController().apply {
        onDrawingChange = { change ->
            val nb = notebookId
            val page = mainPageId
            if (nb.isNotEmpty() && page.isNotEmpty()) {
                // 按页持久化一次:整次变更作为单条日志进写队列(画面 + 撤销/重做可重放)
                repo.appendDrawingChange(nb, page, change)
                mirrorMainPaneToDuplicateSplit()
                scheduleFlush(PageRef(nb, page))
            }
        }
        addInvalidator { syncToolbarState() }
        onEraserUsed = ::revertEraserAfterStroke
    }

    private val _state = MutableStateFlow(WriterUiState())
    val state: StateFlow<WriterUiState> = _state

    /** Agent 工作区端口(页管理 / 画布元素;registerAgentBridge 注册到 [AgentBridge]) */
    private val workspacePort = WriterWorkspacePort()

    /** 页缩略图 */
    val thumbs = MutableStateFlow<Map<String, ImageBitmap>>(emptyMap())

    val toasts = MutableSharedFlow<Toast>(extraBufferCapacity = 4)

    private var notebookId: String = ""
    private var thumbJob: Job? = null
    private var pageSwitchJob: Job? = null
    private var pendingPageId: String? = null
    /** 打开笔记本 / 分屏笔记本的在途任务与请求序号(只允许最新一次请求的结果生效) */
    @Volatile private var openJob: Job? = null
    private var openRequestSeq = 0L
    private var openRequestNotebookId: String? = null
    @Volatile private var splitOpenJob: Job? = null
    private var splitOpenRequestSeq = 0L
    private var splitOpenRequestKey: String? = null
    /** 进入「框选加入附件」前的草稿文字(openDrawer 会清空输入框) */
    private var draftTextBeforeSnip: String? = null

    init {
        registerAgentBridge()
    }

    // ---- Agent 桥(渲染源 / 批注落点 / 整章页序;AGENT-BACKEND §2.1 装配) ----

    private fun registerAgentBridge() {
        AgentBridge.pageProvider = { page -> pageDataSnapshot(page) }
        ServiceLocator.agentSnipSource.pagesListProvider = { nb ->
            repo.listPages(nb).map { PageRef(nb, it.pageId) }
        }
        AgentBridge.annotationInserter = { page, anchor, text, latex, cardWidth ->
            insertAnnotationCard(page, anchor, text, latex, cardWidth)
        }
        AgentBridge.workspaceHandler = workspacePort
    }

    override fun onCleared() {
        // 书写页销毁后 agent 不再持有已失效的控制器(工具调用应回退到磁盘或返回未接入)
        if (AgentBridge.workspaceHandler === workspacePort) AgentBridge.workspaceHandler = null
        super.onCleared()
    }

    /**
     * Agent 渲染快照:只服务内存里已打开的当前页(与书写同帧,含图片与纸样);
     * 其余页返回 null,由 [PageRenderer] 用单次 `repo.loadDrawing` 统一读取,
     * 不再按层分别读 pb/ann/img/media 造成跨层不一致。
     */
    private suspend fun pageDataSnapshot(page: PageRef): AgentBridge.PageData? {
        val nb = _state.value.notebook?.takeIf { it.id == page.notebookId } ?: return null
        val snapshot = withContext(Dispatchers.Main.immediate) {
            if (isCurrentPageOpen(page)) PageSnapshot.of(controller.page) else null
        } ?: return null
        val spec = nb.pageSpec(page.pageId)
        return AgentBridge.PageData(
            strokes = snapshot.strokes,
            cards = snapshot.cards,
            paper = spec.paper,
            pageSize = nb.pageSize,
            orientation = nb.orientation,
            images = snapshot.images,
            media = snapshot.media,
            imageDir = repo.notebookDir(nb.id).absolutePath,
            paperColor = spec.paperColor,
            pageWidthMm = spec.widthMm,
            pageHeightMm = spec.heightMm,
        )
    }

    /** 批注插入(§9 锚定:选区正下方 → 右缘批注列 → 页底追加;进撤销栈) */
    private suspend fun insertAnnotationCard(
        page: PageRef,
        anchor: Rect4?,
        text: String,
        latex: Boolean,
        cardWidth: Float,
    ): String? = withContext(Dispatchers.Main) {
        if (page.notebookId != notebookId || page.pageId != _state.value.currentPageId) return@withContext null
        val nb = _state.value.notebook ?: return@withContext null
        val (pageW, pageH) = nb.pageMm(page.pageId, PageRenderer.MM_TO_PX)
        val width = if (cardWidth > 0f) cardWidth else AnnotationCardRenderer.cardWidthDefault(pageW)
        val id = UUID.randomUUID().toString().substring(0, 8)
        val y = anchor?.let { it.b + 24f } ?: 24f
        val x = anchor?.let { (it.l + it.r) / 2 - width / 2 }?.coerceIn(8f, pageW - width - 8f)
            ?: (pageW - width - 16f)     // 无锚:右缘批注列
        val card = AnnotationCard(
            id = id,
            x = x,
            y = minOf(y, pageH * 0.8f),
            width = width,
            kind = if (latex) AnnotationCard.Kind.LATEX else AnnotationCard.Kind.TEXT,
            text = text,
            createdAt = System.currentTimeMillis(),
        )
        controller.addAnnotationCard(card)   // 进撤销栈;落盘经变更日志
        refreshThumbOf(page.pageId)
        id
    }

    /**
     * Agent 工作区端口(AGENT-BACKEND 页管理 / 画布工具):
     * 已打开的页(当前页 / 可编辑分屏页)走内存控制器(撤销栈 + 缩略图 + 同帧时间戳);
     * 其余页把该页载入临时控制器,用既有 InkOp 语义改动后按单条日志落盘 ——
     * 与书写路径共用同一份 Journal,不再整表重写 sidecar。
     */
    private inner class WriterWorkspacePort : NotebookWorkspacePort {

        override suspend fun listPages(notebookId: String): List<PageInfo> = withContext(Dispatchers.IO) {
            val current = mainPageId
            repo.listPages(notebookId).mapIndexed { index, page ->
                PageInfo(
                    pageId = page.pageId,
                    index = index + 1,
                    isCurrent = notebookId == this@WriterViewModel.notebookId && page.pageId == current,
                )
            }
        }

        override suspend fun pageDimensions(page: PageRef): PageDimensions? = withContext(Dispatchers.IO) {
            val meta = repo.getNotebook(page.notebookId) ?: return@withContext null
            val (width, height) = meta.pageMm(page.pageId, PageRenderer.MM_TO_PX)
            PageDimensions(width, height)
        }

        override suspend fun addPage(
            notebookId: String,
            position: String,
            anchorPageId: String?,
            switchTo: Boolean,
        ): PageInfo? {
            val insert = when (position.lowercase()) {
                "before" -> PageInsertPosition.BEFORE
                "end" -> PageInsertPosition.END
                else -> PageInsertPosition.AFTER
            }
            val pageId = withContext(Dispatchers.IO) { repo.insertPage(notebookId, insert, anchorPageId) }
            val pages = withContext(Dispatchers.IO) { repo.listPages(notebookId) }
            val active = isActiveNotebook(notebookId)
            if (active) {
                if (switchTo) {
                    openPageOnMain(pageId)
                } else {
                    withContext(Dispatchers.Main) { setNotebookPages(pages) }
                    refreshThumb(PageRef(notebookId, pageId))
                }
            }
            val index = pages.indexOfFirst { it.pageId == pageId } + 1
            val isCurrent = active && mainPageId == pageId
            return PageInfo(pageId, index.coerceAtLeast(1), isCurrent)
        }

        override suspend fun deletePage(notebookId: String, pageId: String): Boolean {
            val before = withContext(Dispatchers.IO) { repo.listPages(notebookId) }
            val fallback = pageIdAfterDelete(before, pageId)
            if (!withContext(Dispatchers.IO) { repo.deletePage(notebookId, pageId) }) return false
            var pages = withContext(Dispatchers.IO) { repo.listPages(notebookId) }
            if (pages.isEmpty()) {
                // 与页内删除语义一致:删空后补一张空白页,避免书写页落到无页状态
                withContext(Dispatchers.IO) { repo.newPage(notebookId) }
                pages = withContext(Dispatchers.IO) { repo.listPages(notebookId) }
            }
            if (!isActiveNotebook(notebookId)) return true
            val currentBefore = mainPageId.ifEmpty { _state.value.currentPageId }
            val currentMissing = pages.none { it.pageId == currentBefore }
            val target = if (currentMissing) {
                fallback?.takeIf { id -> pages.any { it.pageId == id } } ?: pages.first().pageId
            } else {
                currentBefore
            }
            if (currentMissing) {
                val loaded = withContext(Dispatchers.IO) {
                    repo.loadDrawing(notebookId, target)
                }
                withContext(Dispatchers.Main) {
                    if (controller.drawing) controller.cancelStroke()
                    controller.loadDrawing(loaded)
                    mainPageId = target
                    setNotebookPages(pages, target)
                    mirrorMainPaneToDuplicateSplit()
                    bindAgent(notebookId, target)
                }
            } else {
                withContext(Dispatchers.Main) { setNotebookPages(pages) }
            }
            withContext(Dispatchers.Main) {
                thumbRequests.remove(pageId)
                thumbs.value = thumbs.value - pageId
            }
            fillMissingThumbs()
            return true
        }

        override suspend fun insertMarkdownCard(
            page: PageRef,
            markdown: String,
            xPx: Float,
            yPx: Float,
            widthPx: Float,
        ): String? {
            val card = AnnotationCard(
                id = UUID.randomUUID().toString().substring(0, 8),
                x = xPx,
                y = yPx,
                width = widthPx.coerceAtLeast(80f),
                kind = AnnotationCard.Kind.MARKDOWN,
                text = markdown,
                createdAt = System.currentTimeMillis(),
            )
            val inserted = when {
                isCurrentPageOpen(page) -> withContext(Dispatchers.Main) {
                    controller.addAnnotationCard(card)
                    true
                }
                isSplitPageOpen(page) -> withContext(Dispatchers.Main) {
                    splitController.addAnnotationCard(card)
                    true
                }
                else -> editOffscreenPage(page) {
                    it.addAnnotationCard(card)
                    true
                } ?: false
            }
            if (!inserted) return null
            refreshThumb(page)
            return card.id
        }

        override suspend fun insertFunctionGraph(
            page: PageRef,
            spec: FunctionGraphSpec,
            xPx: Float,
            yPx: Float,
            widthPx: Float,
        ): String? = insertFunctionGraphInternal(
            page = page,
            spec = spec,
            crop = null,
            placement = GraphPlacement(xPx, yPx, widthPx),
        )

        override suspend fun insertDiagram(page: PageRef, request: DiagramInsertRequest): String? {
            val style = if (request.style.equals("ink", ignoreCase = true)) "ink" else "print"
            val validation = withContext(Dispatchers.Default) {
                MiniSvgSanitizer.sanitize(request.svg)
            }
            val document = validation.document ?: return null
            val normalized = validation.normalizedSvg ?: return null
            val rendered = withContext(Dispatchers.Default) {
                runCatching {
                    MiniSvgRenderer.render(document, style, MiniSvgRenderer.DEFAULT_LONG_EDGE_PX)
                }.getOrNull()
            } ?: return null
            return insertPngAsImage(
                page = page,
                png = rendered.png,
                box = { pageW, pageH ->
                    var width = request.widthPx
                        ?.takeIf { it.isFinite() && it > 0f }
                        ?.coerceIn(minOf(40f, pageW), pageW) ?: (pageW * 0.55f)
                    var height = width * rendered.heightPx / rendered.widthPx
                    val maxHeight = pageH * 0.86f
                    if (height > maxHeight) {
                        width *= maxHeight / height
                        height = maxHeight
                    }
                    val x = (request.xPx?.takeIf { it.isFinite() } ?: (pageW * 0.08f))
                        .coerceIn(0f, (pageW - width).coerceAtLeast(0f))
                    val y = (request.yPx?.takeIf { it.isFinite() } ?: (pageH * 0.12f))
                        .coerceIn(0f, (pageH - height).coerceAtLeast(0f))
                    ImageBox(x, y, width, height)
                },
                saveAsset = { imagesDir, png ->
                    DiagramAsset.save(
                        imagesDir = imagesDir,
                        png = png,
                        svg = normalized,
                        title = request.title,
                        style = style,
                        widthPx = rendered.widthPx,
                        heightPx = rendered.heightPx,
                    )
                },
            )
        }

        override suspend fun listElements(page: PageRef): List<PageElementSummary> {
            val dims = pageDimensions(page) ?: return emptyList()
            val snapshot = capturePageSnapshot(page) ?: return emptyList()
            // 卡片高度要跑文本排版(含 Markdown 富渲染),放默认线程避免阻塞主线程
            return withContext(Dispatchers.Default) {
                WorkspaceElementSummaries.of(
                    snapshot.strokes, snapshot.cards, snapshot.images, snapshot.media,
                    dims.widthPx, dims.heightPx,
                )
            }
        }

        override suspend fun elementTimestamps(
            page: PageRef,
            rect: Rect4,
            includeErased: Boolean,
        ) = capturePageSnapshot(page)?.let { snapshot ->
            // 主线程只取平面列表与已删除笔迹,几何(卡片排版等)在后台
            withContext(Dispatchers.Default) {
                WorkspaceElementTimestamps.of(
                    snapshot.strokes, snapshot.cards, snapshot.images, snapshot.media,
                    rect, if (includeErased) snapshot.removed else emptyList(),
                )
            }
        }

        override suspend fun moveElement(
            page: PageRef,
            elementId: String,
            elementKind: String?,
            targetX: Float?,
            targetY: Float?,
            dx: Float?,
            dy: Float?,
        ): Boolean {
            if (targetX == null && targetY == null && dx == null && dy == null) return false
            val kind = WorkspaceElementSummaries.parseKind(elementKind)
            val moved = when {
                isCurrentPageOpen(page) -> withContext(Dispatchers.Main) {
                    controller.moveElementById(kind, elementId, targetX, targetY, dx, dy)
                }
                isSplitPageOpen(page) -> withContext(Dispatchers.Main) {
                    splitController.moveElementById(kind, elementId, targetX, targetY, dx, dy)
                }
                else -> editOffscreenPage(page) {
                    it.moveElementById(kind, elementId, targetX, targetY, dx, dy)
                } ?: false
            }
            if (moved) refreshThumb(page)
            return moved
        }

        override suspend fun deleteElement(page: PageRef, elementId: String, elementKind: String?): Boolean {
            val kind = WorkspaceElementSummaries.parseKind(elementKind)
            val deleted = when {
                isCurrentPageOpen(page) -> withContext(Dispatchers.Main) {
                    controller.deleteElementById(kind, elementId)
                }
                isSplitPageOpen(page) -> withContext(Dispatchers.Main) {
                    splitController.deleteElementById(kind, elementId)
                }
                else -> editOffscreenPage(page) { it.deleteElementById(kind, elementId) } ?: false
            }
            if (deleted) refreshThumb(page)
            return deleted
        }

        private fun isActiveNotebook(target: String): Boolean =
            target == this@WriterViewModel.notebookId && _state.value.notebook != null
    }

    // ---- 页面载入 / 同页双窗格 ----

    private fun isCurrentPageOpen(page: PageRef): Boolean =
        notebookId.isNotEmpty() && page.notebookId == notebookId && page.pageId == mainPageId

    /** 分屏页可编辑(同页重复窗格只读,操作一律回到主窗格控制器) */
    private fun isSplitPageOpen(page: PageRef): Boolean =
        _state.value.splitEnabled && !isDuplicateSplitPane() &&
            page.notebookId == splitNotebookId && page.pageId == splitPageId

    /** 分屏与主窗格显示同一本同一页:该重复窗格只读,避免两个撤销栈互相覆盖 */
    private fun isDuplicateSplitPane(): Boolean {
        val st = _state.value
        return st.splitEnabled && notebookId.isNotEmpty() &&
            st.splitNotebook?.id == notebookId && splitPageId == mainPageId
    }

    /** 主窗格完成变更后把权威状态(画面 + 两栈)复制给同页重复窗格,保证撤销对象一致 */
    private fun mirrorMainPaneToDuplicateSplit() {
        if (!isDuplicateSplitPane()) return
        if (splitController.drawing) return
        splitController.loadDrawing(controller.page)
    }

    /** 该页的平面列表:已打开的页取同帧内存,其余页用单次 loadDrawing 读盘(null = 页不存在) */
    private suspend fun capturePageSnapshot(page: PageRef, knownPage: Boolean = false): PageSnapshot? {
        // 归属判断和复制必须在同一帧，避免后台请求等到主线程时已经翻页。
        return withContext(Dispatchers.Main.immediate) {
            when {
                isCurrentPageOpen(page) -> PageSnapshot.of(controller.page)
                isSplitPageOpen(page) -> PageSnapshot.of(splitController.page)
                else -> null
            }
        } ?: withContext(Dispatchers.IO) {
            if (!knownPage && repo.listPages(page.notebookId).none { it.pageId == page.pageId }) null
            else PageSnapshot.of(repo.loadDrawing(page.notebookId, page.pageId))
        }
    }

    /**
     * 离屏页编辑:同一页载入临时控制器 → 既有 InkOp 语义改动 → 每条变更按单条日志落盘。
     * 返回 null = 页不存在;否则返回 [block] 结果。
     */
    private suspend fun <T> editOffscreenPage(page: PageRef, block: (InkController) -> T): T? =
        withContext(Dispatchers.Default) {
            val drawing = withContext(Dispatchers.IO) {
                if (repo.listPages(page.notebookId).none { it.pageId == page.pageId }) null
                else repo.loadDrawing(page.notebookId, page.pageId)
            } ?: return@withContext null
            val journal = InkController().apply { loadDrawing(drawing) }
            journal.onDrawingChange = { change ->
                repo.appendDrawingChange(page.notebookId, page.pageId, change)
            }
            block(journal)
        }

    private data class GraphPlacement(val xPx: Float, val yPx: Float, val widthPx: Float)

    /** 页面内的最终像素框(已夹在页面范围内) */
    private data class ImageBox(val x: Float, val y: Float, val width: Float, val height: Float)

    /**
     * 函数图像插入:渲染(可裁剪)→ 共用「PNG → 内容寻址资产 → ImageElement → 撤销栈」链路。
     * 用户入口走居中默认尺寸,AI 工具走明确 x/y/width。
     */
    private suspend fun insertFunctionGraphInternal(
        page: PageRef,
        spec: FunctionGraphSpec,
        crop: GraphCrop?,
        placement: GraphPlacement?,
    ): String? {
        if (crop != null && runCatching { com.milknote.agent.FunctionGraph.validateCrop(crop) }.isFailure) {
            return null
        }
        val bitmap = withContext(Dispatchers.Default) {
            FunctionGraphRenderer.render(spec, 1200, 800, crop)
        }
        val png = FunctionGraphRenderer.pngBytes(bitmap)
        val imgW = bitmap.width.coerceAtLeast(1)
        val imgH = bitmap.height.coerceAtLeast(1)
        bitmap.recycle()
        return insertPngAsImage(
            page = page,
            png = png,
            box = { pageW, pageH ->
                if (placement != null) {
                    var width = placement.widthPx.coerceIn(40f, pageW)
                    val rawHeight = width * imgH / imgW
                    if (rawHeight > pageH) width *= pageH / rawHeight
                    val height = (width * imgH / imgW).coerceAtMost(pageH)
                    val x = placement.xPx.coerceIn(0f, (pageW - width).coerceAtLeast(0f))
                    val y = placement.yPx.coerceIn(0f, (pageH - height).coerceAtLeast(0f))
                    ImageBox(x, y, width, height)
                } else {
                    val scale = minOf(pageW * 0.82f / imgW, pageH * 0.55f / imgH, 1f)
                    val width = (imgW * scale).coerceAtLeast(minOf(40f, pageW))
                    val height = (imgH * scale).coerceAtLeast(1f)
                    ImageBox((pageW - width) / 2f, (pageH - height) / 2f, width, height)
                }
            },
            saveAsset = { imagesDir, bytes -> FunctionGraphAsset.savePng(imagesDir, bytes) },
        )
    }

    /**
     * 示意图插入共用链路的一部分:内容寻址存图 → ImageElement → 当前/分屏/离屏 → 缩略图。
     * 渲染与布局由调用方决定,这里只负责资产与页面元素,保证与函数图同一套撤销语义。
     */
    private suspend fun insertPngAsImage(
        page: PageRef,
        png: ByteArray,
        box: (pageW: Float, pageH: Float) -> ImageBox,
        saveAsset: suspend (imagesDir: File, png: ByteArray) -> String,
    ): String? {
        val nb = withContext(Dispatchers.IO) { repo.getNotebook(page.notebookId) } ?: return null
        val pages = withContext(Dispatchers.IO) { repo.listPages(page.notebookId) }
        if (pages.none { it.pageId == page.pageId }) return null
        val (pageW, pageH) = nb.pageMm(page.pageId, PageRenderer.MM_TO_PX)
        val rel = withContext(Dispatchers.IO) {
            runCatching {
                saveAsset(File(repo.notebookDir(page.notebookId), "images"), png)
            }.getOrNull()
        } ?: return null
        val placed = box(pageW, pageH)
        val image = ImageElement(
            id = UUID.randomUUID().toString().substring(0, 12),
            src = rel,
            x = placed.x,
            y = placed.y,
            width = placed.width.coerceAtLeast(1f),
            height = placed.height.coerceAtLeast(1f),
            createdAt = System.currentTimeMillis(),
        )
        val inserted = insertImageElementToPage(page, image)
        if (!inserted) return null
        return image.id
    }

    /** 当前/分屏走对应控制器(撤销栈),其余页走离屏 Journal;成功后刷新缩略图 */
    private suspend fun insertImageElementToPage(page: PageRef, image: ImageElement): Boolean {
        val inserted = when {
            isCurrentPageOpen(page) -> withContext(Dispatchers.Main) {
                controller.addImageElement(image)
                true
            }
            isSplitPageOpen(page) -> withContext(Dispatchers.Main) {
                splitController.addImageElement(image)
                true
            }
            else -> editOffscreenPage(page) {
                it.addImageElement(image)
                true
            } ?: false
        }
        if (inserted) refreshThumb(page)
        return inserted
    }

    /** 手动插入文字框:沿用批注卡的拖动、撤销、落盘与导出链路。 */
    fun createTextCard(text: String, style: CardTextStyle = CardTextStyle()) {
        val nb = _state.value.notebook ?: return
        val pageId = _state.value.currentPageId
        val (pageW, pageH) = nb.pageMm(pageId, PageRenderer.MM_TO_PX)
        val width = AnnotationCardRenderer.cardWidthDefault(pageW)
        val card = AnnotationCard(
            id = UUID.randomUUID().toString().substring(0, 8),
            x = (pageW - width) / 2f,
            y = pageH * 0.28f,
            width = width,
            kind = AnnotationCard.Kind.TEXT,
            text = text,
            textStyle = style,
            createdAt = System.currentTimeMillis(),
        )
        controller.addAnnotationCard(card)
        viewModelScope.launch { refreshThumbOf(pageId) }
    }

    fun selectedTextCard(): AnnotationCard? = controller.selectedAnnotationCard()

    /** 单选正好是音视频元素时返回(选中条播放入口);否则 null。 */
    fun selectedMedia(): MediaElement? = controller.selectedMedia()

    fun updateTextCard(card: AnnotationCard, text: String, style: CardTextStyle) {
        if (controller.updateAnnotationCard(card.copy(text = text, textStyle = style))) {
            viewModelScope.launch { refreshThumbOf(_state.value.currentPageId) }
        }
    }

    /** 卡片库回插：切到指定页后，文字与图片都走现有 InkOp/撤销/持久化链路。 */
    fun insertLibraryCard(card: NoteCard, pageId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            // 书架/卡片页会「open 后立刻插卡」:等打开请求落定再读页
            awaitOpenSettled()
            if (notebookId.isEmpty()) return@launch
            if (_state.value.pages.none { it.pageId == pageId }) {
                withContext(Dispatchers.Main) { toast("插入失败：目标页面不存在") }
                return@launch
            }
            if (_state.value.currentPageId != pageId) openPageOnMain(pageId)
            val nb = _state.value.notebook ?: return@launch
            val (pageW, pageH) = nb.pageMm(pageId, PageRenderer.MM_TO_PX)
            var copiedImage: ImageElement? = null
            card.imageSrc?.let { relative ->
                val cardsRoot = File(ServiceLocator.appContext.filesDir, "cards")
                val source = File(cardsRoot, relative)
                if (source.canonicalFile.toPath().startsWith(cardsRoot.canonicalFile.toPath()) && source.isFile) {
                    val imageDir = File(repo.notebookDir(notebookId), "images").apply { mkdirs() }
                    val target = File(imageDir, "card-${UUID.randomUUID()}.${source.extension.ifBlank { "png" }}")
                    source.copyTo(target, overwrite = false)
                    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(target.absolutePath, options)
                    if (options.outWidth > 0 && options.outHeight > 0) {
                        val scale = minOf(pageW * 0.6f / options.outWidth, pageH * 0.55f / options.outHeight, 1f)
                        copiedImage = ImageElement(
                            id = UUID.randomUUID().toString().substring(0, 12), src = "images/${target.name}",
                            x = (pageW - options.outWidth * scale) / 2f, y = pageH * 0.22f,
                            width = options.outWidth * scale, height = options.outHeight * scale,
                            createdAt = System.currentTimeMillis(),
                        )
                    }
                }
            }
            withContext(Dispatchers.Main) {
                val text = listOf(card.title, card.body).filter { it.isNotBlank() }.joinToString("\n\n")
                if (text.isNotBlank()) {
                    val width = AnnotationCardRenderer.cardWidthDefault(pageW)
                    controller.addAnnotationCard(AnnotationCard(
                        id = UUID.randomUUID().toString().substring(0, 12),
                        x = (pageW - width) / 2f, y = pageH * 0.18f, width = width,
                        text = text, createdAt = System.currentTimeMillis(),
                    ))
                }
                copiedImage?.let { controller.addImageElement(it) }
                refreshThumbOf(pageId)
                toast("已插入到 $pageId")
            }
        }
    }

    /** 形状使用两点 Stroke,撤销/擦除/套索与 proto 沿用普通笔迹路径。 */
    fun addShape(config: ShapeConfig, start: Pair<Float, Float>, end: Pair<Float, Float>) {
        val now = System.currentTimeMillis()
        val previous = controller.tool
        controller.tool = previous.copy(tool = config.tool, color = config.color, baseWidthMm = config.widthMm)
        controller.beginStroke(InkPoint(start.first, start.second, 1f, 0f, 0f, now))
        controller.extendStroke(listOf(InkPoint(end.first, end.second, 1f, 0f, 0f, now + 1)))
        controller.endStroke()
        controller.tool = previous
        viewModelScope.launch { refreshThumbOf(_state.value.currentPageId) }
    }

    /** 将相册图片复制进笔记本资产目录,再作为页面元素插入,避免 content Uri 授权过期。 */
    fun insertImage(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            // 书架「打开并插图」会在 open 之后立即调用:等打开请求落定
            awaitOpenSettled()
            val nb = _state.value.notebook ?: return@launch
            val pageId = _state.value.currentPageId
            val dir = File(repo.notebookDir(notebookId), "images").apply { mkdirs() }
            val digest = MessageDigest.getInstance("SHA-256")
            val tmp = File(dir, "${UUID.randomUUID()}.tmp")
            val copied = runCatching {
                ServiceLocator.appContext.contentResolver.openInputStream(uri)?.use { input ->
                    tmp.outputStream().buffered().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            digest.update(buffer, 0, count)
                            output.write(buffer, 0, count)
                        }
                    }
                } ?: error("无法读取图片")
            }
            if (copied.isFailure) {
                tmp.delete()
                toast("插图失败:无法读取图片")
                return@launch
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }.substring(0, 24)
            val ext = when (ServiceLocator.appContext.contentResolver.getType(uri)) {
                "image/png" -> "png"
                "image/webp" -> "webp"
                else -> "jpg"
            }
            val target = File(dir, "$hash.$ext")
            if (target.exists()) tmp.delete() else if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true); tmp.delete()
            }
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(target.absolutePath, options)
            if (options.outWidth <= 0 || options.outHeight <= 0) {
                toast("插图失败:图片格式不支持")
                return@launch
            }
            runCatching {
                val library = File(ServiceLocator.appContext.filesDir, "materials/images").apply { mkdirs() }
                target.copyTo(File(library, target.name), overwrite = true)
            }
            val (pageW, pageH) = nb.pageMm(pageId, PageRenderer.MM_TO_PX)
            val scale = minOf(pageW * 0.55f / options.outWidth, pageH * 0.55f / options.outHeight, 1f)
            val width = options.outWidth * scale
            val height = options.outHeight * scale
            val image = ImageElement(
                id = UUID.randomUUID().toString().substring(0, 12),
                src = "images/${target.name}",
                x = (pageW - width) / 2f,
                y = (pageH - height) / 2f,
                width = width,
                height = height,
                createdAt = System.currentTimeMillis(),
            )
            withContext(Dispatchers.Main) {
                controller.addImageElement(image)
                refreshThumbOf(pageId)
                toast("已插入图片")
            }
        }
    }

    /**
     * 用户函数图像面板入口:整图或有框选时插入选区,与 AI 工具共用渲染/资产/ImageElement 链路。
     * [onResult] 在主线程回调;成功后面板据此关闭。
     */
    fun insertFunctionGraph(
        spec: FunctionGraphSpec,
        crop: GraphCrop? = null,
        onResult: (Boolean) -> Unit = {},
    ) {
        val page = PageRef(notebookId, _state.value.currentPageId)
        if (page.notebookId.isEmpty() || page.pageId.isEmpty()) {
            onResult(false)
            return
        }
        viewModelScope.launch {
            val id = insertFunctionGraphInternal(page, spec, crop, placement = null)
            withContext(Dispatchers.Main) {
                if (id != null) toast("已将函数图像加入笔记") else toast("插入函数图像失败")
                onResult(id != null)
            }
        }
    }

    // ---- 内置 Bilibili 悬浮播放器 ----

    fun toggleBilibiliPlayer() {
        _state.value = _state.value.copy(
            bilibili = _state.value.bilibili.copy(open = !_state.value.bilibili.open),
        )
    }

    fun closeBilibiliPlayer() {
        if (!_state.value.bilibili.open) return
        _state.value = _state.value.copy(
            bilibili = _state.value.bilibili.copy(open = false),
        )
    }

    fun updateBilibiliState(transform: (BilibiliPlayerUiState) -> BilibiliPlayerUiState) {
        _state.value = _state.value.copy(bilibili = transform(_state.value.bilibili))
    }

    /** 将 Bilibili 视频框选截图保存至当前笔记本 images/ 并作为可撤销 ImageElement 插入当前页。 */
    fun insertCapturedBitmap(
        bitmap: Bitmap,
        onResult: (Boolean) -> Unit = {},
    ) {
        val page = PageRef(notebookId, _state.value.currentPageId)
        val nb = _state.value.notebook
        if (page.notebookId.isEmpty() || page.pageId.isEmpty() || nb == null) {
            bitmap.recycle()
            toast("插入截图失败：当前未打开笔记页")
            onResult(false)
            return
        }
        viewModelScope.launch {
            val imgW = bitmap.width.coerceAtLeast(1)
            val imgH = bitmap.height.coerceAtLeast(1)
            val png = withContext(Dispatchers.Default) {
                try {
                    BilibiliCapture.encodePng(bitmap)
                } finally {
                    bitmap.recycle()
                }
            }
            val rel = withContext(Dispatchers.IO) {
                BilibiliCapture.saveCapturePng(File(repo.notebookDir(page.notebookId), "images"), png)
            }
            val (pageW, pageH) = nb.pageMm(page.pageId, PageRenderer.MM_TO_PX)
            val scale = minOf(pageW * 0.65f / imgW, pageH * 0.50f / imgH, 1f)
            val width = (imgW * scale).coerceAtLeast(minOf(48f, pageW))
            val height = (imgH * scale).coerceAtLeast(1f)
            val image = ImageElement(
                id = UUID.randomUUID().toString().substring(0, 12),
                src = rel,
                x = (pageW - width) / 2f,
                y = (pageH - height) / 2f,
                width = width,
                height = height,
                createdAt = System.currentTimeMillis(),
            )
            val inserted = insertImageElementToPage(page, image)
            withContext(Dispatchers.Main) {
                if (inserted) toast("已将视频截图插入笔记") else toast("插入视频截图失败")
                onResult(inserted)
            }
        }
    }

    /** 将 Bilibili 视频框选截图存为知识卡片。 */
    fun saveCapturedBitmapAsCard(
        bitmap: Bitmap,
        videoTitle: String,
        onResult: (Boolean) -> Unit = {},
    ) {
        val nb = _state.value.notebook
        val pageId = _state.value.currentPageId
        viewModelScope.launch {
            val saved = runCatching {
                val png = withContext(Dispatchers.Default) {
                    try {
                        BilibiliCapture.encodePng(bitmap)
                    } finally {
                        bitmap.recycle()
                    }
                }
                withContext(Dispatchers.IO) {
                    val dir = File(ServiceLocator.appContext.filesDir, "cards/assets").apply { mkdirs() }
                    val file = File(dir, "bili-${UUID.randomUUID()}.png")
                    file.writeBytes(png)
                    val now = System.currentTimeMillis()
                    val cleanTitle = videoTitle.trim().take(36).ifBlank { "B站视频截图" }
                    ServiceLocator.cardRepository.upsert(
                        NoteCard(
                            id = UUID.randomUUID().toString().substring(0, 12),
                            title = cleanTitle,
                            body = "",
                            imageSrc = "assets/${file.name}",
                            sourceNotebookId = nb?.id,
                            sourcePageId = pageId.takeIf { it.isNotEmpty() },
                            createdAt = now,
                            updatedAt = now,
                        ),
                    )
                }
            }
            withContext(Dispatchers.Main) {
                toast(if (saved.isSuccess) "已保存截图到卡片" else "保存卡片失败")
                onResult(saved.isSuccess)
            }
        }
    }

    /** 将 Bilibili 视频框选截图附加到右侧 AI 教师草稿并展开抽屉。 */
    fun sendCapturedBitmapToAi(
        bitmap: Bitmap,
        onResult: (Boolean) -> Unit = {},
    ) {
        val nb = _state.value.notebook
        val pageId = _state.value.currentPageId
        if (nb == null || pageId.isEmpty()) {
            bitmap.recycle()
            toast("发送失败：当前未打开笔记页")
            onResult(false)
            return
        }
        viewModelScope.launch {
            val widthPx = bitmap.width
            val heightPx = bitmap.height
            val png = withContext(Dispatchers.Default) {
                try {
                    BilibiliCapture.encodePng(bitmap)
                } finally {
                    bitmap.recycle()
                }
            }
            withContext(Dispatchers.Main) {
                val agent = ServiceLocator.agentController
                val ref = PageRef(nb.id, pageId)
                agent.bindPage(ref)
                if (!agent.state.value.drawerOpen) {
                    agent.openDrawer(ref, async = true)
                }
                val name = agent.addSystemImageAttachment(
                    png = png,
                    jpeg = false,
                    widthPx = widthPx,
                    heightPx = heightPx,
                    logicalName = "bilibili_snip.png",
                    mentionName = "视频截图",
                )
                val ok = name != null
                toast(if (ok) "已将视频截图加入 AI 附件" else "加入 AI 附件失败")
                onResult(ok)
            }
        }
    }

    /** 本地素材库中的图片/胶带/贴纸复制到当前笔记本，再进入统一 ImageElement 链路。 */
    fun insertMaterialFile(source: File, kind: PageImageKind) {
        viewModelScope.launch(Dispatchers.IO) { insertMaterialFileInternal(source, kind) }
    }

    fun insertMaterial(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val dir = File(ServiceLocator.appContext.filesDir, "materials/images").apply { mkdirs() }
            val target = File(dir, "image-${UUID.randomUUID()}.img")
            val ok = runCatching {
                ServiceLocator.appContext.contentResolver.openInputStream(uri)?.use { input ->
                    target.outputStream().buffered().use { input.copyTo(it) }
                } ?: error("无法读取图片")
            }.isSuccess
            if (ok) insertMaterialFileInternal(target, PageImageKind.IMAGE)
            else toast("素材导入失败：无法读取图片")
        }
    }

    fun insertBuiltinMaterial(kind: PageImageKind, variant: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            val dir = File(ServiceLocator.appContext.filesDir, "materials/builtin").apply { mkdirs() }
            val file = File(dir, "${kind.name.lowercase()}-$variant.png")
            if (!file.exists()) {
                val tape = kind == PageImageKind.TAPE
                val bitmap = Bitmap.createBitmap(if (tape) 320 else 220, if (tape) 120 else 220, Bitmap.Config.ARGB_8888)
                val canvas = android.graphics.Canvas(bitmap)
                val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                val colors = listOf(0xCC3B5BEC.toInt(), 0xCCD2483C.toInt(), 0xCC2E9E6B.toInt(), 0xCCD98E04.toInt())
                paint.color = colors[variant.mod(colors.size)]
                if (tape) {
                    canvas.save()
                    canvas.rotate(-5f, 160f, 60f)
                    canvas.drawRoundRect(8f, 18f, 312f, 102f, 12f, 12f, paint)
                    paint.color = 0x55FFFFFF
                    for (x in 20..300 step 34) canvas.drawLine(x.toFloat(), 22f, x - 24f, 98f, paint)
                    canvas.restore()
                } else {
                    val path = android.graphics.Path()
                    val cx = 110f; val cy = 110f
                    for (i in 0 until 10) {
                        val radius = if (i % 2 == 0) 88f else 40f
                        val angle = -Math.PI / 2 + i * Math.PI / 5
                        val x = cx + radius * kotlin.math.cos(angle).toFloat()
                        val y = cy + radius * kotlin.math.sin(angle).toFloat()
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    path.close(); canvas.drawPath(path, paint)
                    paint.color = 0xCCFFFFFF.toInt()
                    canvas.drawCircle(82f, 102f, 8f, paint); canvas.drawCircle(138f, 102f, 8f, paint)
                }
                file.outputStream().buffered().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()
            }
            insertMaterialFileInternal(file, kind)
        }
    }

    private suspend fun insertMaterialFileInternal(source: File, kind: PageImageKind) {
        val nb = _state.value.notebook ?: return
        val pageId = _state.value.currentPageId
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(source.absolutePath, options)
        if (options.outWidth <= 0 || options.outHeight <= 0) {
            withContext(Dispatchers.Main) { toast("素材格式不支持") }
            return
        }
        val dir = File(repo.notebookDir(notebookId), "images/materials").apply { mkdirs() }
        val target = File(dir, "${UUID.randomUUID()}.${if (source.extension == "png") "png" else "img"}")
        source.copyTo(target, overwrite = false)
        val (pageW, pageH) = nb.pageMm(pageId, PageRenderer.MM_TO_PX)
        val scale = minOf(pageW * 0.45f / options.outWidth, pageH * 0.35f / options.outHeight, 1f)
        val image = ImageElement(
            id = UUID.randomUUID().toString().substring(0, 12), src = "images/materials/${target.name}",
            x = (pageW - options.outWidth * scale) / 2f, y = (pageH - options.outHeight * scale) / 2f,
            width = options.outWidth * scale, height = options.outHeight * scale,
            kind = kind, createdAt = System.currentTimeMillis(),
        )
        withContext(Dispatchers.Main) {
            controller.addImageElement(image)
            refreshThumbOf(pageId)
            toast("已插入${when (kind) { PageImageKind.TAPE -> "胶带"; PageImageKind.STICKER -> "贴纸"; else -> "图片" }}")
        }
    }

    /** 视频经 SAF 选择后复制进 notebook media 目录,再作为可选中/变换/导出的媒体元素插入。 */
    fun insertVideo(uri: Uri) {
        if (notebookId.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val nb = _state.value.notebook ?: return@launch
            val pageId = _state.value.currentPageId
            val imported = MediaImport.copyVideo(
                ServiceLocator.appContext, uri, repo.mediaDir(notebookId),
            )
            if (imported == null) {
                withContext(Dispatchers.Main) { toast("插入视频失败:无法读取该文件") }
                return@launch
            }
            val (pageW, pageH) = nb.pageMm(pageId, PageRenderer.MM_TO_PX)
            val element = MediaImport.videoElement(pageW, pageH, imported, System.currentTimeMillis())
            withContext(Dispatchers.Main) {
                controller.addMediaElement(element)
                refreshThumbOf(pageId)
                toast("已插入视频")
            }
        }
    }

    /** 停止录音后的 m4a → notebook media 目录,插入为音频元素(时长探测失败用录音计时兜底)。 */
    fun insertRecordedAudio(tempFile: File, elapsedMs: Long) {
        if (notebookId.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val nb = _state.value.notebook ?: return@launch
            val pageId = _state.value.currentPageId
            val imported = MediaImport.importRecordedAudio(tempFile, repo.mediaDir(notebookId), elapsedMs)
            if (imported == null) {
                withContext(Dispatchers.Main) { toast("保存录音失败") }
                return@launch
            }
            val (pageW, pageH) = nb.pageMm(pageId, PageRenderer.MM_TO_PX)
            val element = MediaImport.audioElement(pageW, pageH, imported, System.currentTimeMillis())
            withContext(Dispatchers.Main) {
                controller.addMediaElement(element)
                refreshThumbOf(pageId)
                toast("已插入录音")
            }
        }
    }

    /** 笔动作(笔键手势路由结果;按住修饰类由视图直接处理,不经过这里) */
    fun onPenAction(action: InkAction) {
        when (action) {
            InkAction.TOGGLE_ERASER -> toggleEraser()
            InkAction.UNDO -> controller.undo()
            InkAction.REDO -> controller.redo()
            InkAction.NEW_PAGE -> newPage()
            InkAction.LASO -> toggleLasso()
            InkAction.SNIP -> toggleSnip()          // 笔键长按 = 框选(DESIGN-V0 §4.1 主路径)
            InkAction.TEMP_ERASER -> controller.armOneShotEraser() // 改绑到单击类触发:下一笔临时为橡皮
        }
    }

    // ---- 套索选择 ----

    fun toggleLasso() {
        if (controller.lassoArmed) controller.disarmLasso() else controller.armLasso()
    }

    fun setLassoMode(mode: LassoMode) = updateWriterPreferences { it.copy(lassoMode = mode) }

    fun toggleLassoFilter(filter: LassoContent) {
        val enabled = filter !in _state.value.toolSettings.lassoFilters
        updateWriterPreferences { settings ->
            val filters = settings.lassoFilters
            val updated = if (enabled) filters + filter else filters - filter
            settings.copy(lassoFilters = updated.ifEmpty { LassoContent.entries.toSet() })
        }
    }

    fun deleteSelection() = controller.deleteSelection() // 落盘经变更日志镜像

    fun clearSelection() = controller.clearSelection()

    fun reorderSelection(up: Boolean) = controller.reorderSelection(up)

    fun toggleSelectionSnap() = controller.toggleSelectionSnap()

    /** 将混合选区的当前包围盒作为图片附件，沿用默认讲解意图直接发送。 */
    fun sendSelectionToAgent() {
        val box = controller.selectionSnapshot()?.box?.expand(12f) ?: return
        val nb = _state.value.notebook ?: return
        val pageId = _state.value.currentPageId
        viewModelScope.launch {
            val agent = ServiceLocator.agentController
            agent.bindPage(PageRef(nb.id, pageId))
            val name = agent.addSnip(Rect4(box.l, box.t, box.r, box.b))
            if (name == null) toast("发送失败:选区渲染不可用")
            else agent.sendWithIntent(Intents.Id.EXPLAIN)
        }
    }

    // ---- ④ 框选截图(AGENT-BACKEND §4.2) ----

    /** 进入框选模式(冻结画布):套索/选中态先退出,避免多模式并存 */
    fun enterSnip() {
        controller.disarmLasso()
        controller.clearSelection()
        _state.value = _state.value.copy(
            snip = SnipUiState(
                phase = SnipPhase.FROZEN,
                drawerWasOpen = ServiceLocator.agentController.state.value.drawerOpen,
            ),
        )
    }

    /**
     * 从输入框附件菜单进入「框选加入附件」:先收起抽屉让画布完全露出,
     * 框选结束后不再自动发送,只把选区挂到附件栏(并由开关决定是否自动 @)。
     */
    fun enterSnipForAttachment() {
        controller.disarmLasso()
        controller.clearSelection()
        val agent = ServiceLocator.agentController
        val wasOpen = agent.state.value.drawerOpen
        draftTextBeforeSnip = agent.state.value.draftText
        if (wasOpen) agent.closeDrawer()
        _state.value = _state.value.copy(
            snip = SnipUiState(
                phase = SnipPhase.FROZEN,
                drawerWasOpen = wasOpen,
                attachOnly = true,
            ),
        )
    }

    fun exitSnip() {
        val s = _state.value.snip
        _state.value = _state.value.copy(snip = SnipUiState())
        if (s.attachOnly && s.drawerWasOpen) restoreDrawerAfterSnip()
        draftTextBeforeSnip = null
    }

    /** 附件模式的选区落地:加进草稿附件与附件栏,不触发发送 */
    fun snipAttachOnly(viewToPage: (Float, Float) -> Pair<Float, Float>) {
        val s = _state.value.snip
        val rect = s.rect ?: return exitSnip()
        val nb = _state.value.notebook ?: return exitSnip()
        val pageId = _state.value.currentPageId
        val reopen = s.drawerWasOpen
        _state.value = _state.value.copy(snip = SnipUiState())
        viewModelScope.launch {
            val agent = ServiceLocator.agentController
            agent.bindPage(PageRef(nb.id, pageId))
            if (reopen) restoreDrawerAfterSnip()
            val rectPage = rect.normalized().let {
                val (l, t) = viewToPage(it.l, it.t)
                val (r, b) = viewToPage(it.r, it.b)
                Rect4(l, t, r, b)
            }
            val name = agent.addSnip(rectPage)
            draftTextBeforeSnip = null
            if (name == null) toast("框选失败:页面渲染不可用")
        }
    }

    /** 重新打开抽屉并恢复进入框选前的草稿文字(openDrawer 会清空输入框) */
    private fun restoreDrawerAfterSnip() {
        val nb = _state.value.notebook ?: return
        val pageId = _state.value.currentPageId
        if (pageId.isEmpty()) return
        val agent = ServiceLocator.agentController
        agent.openDrawer(PageRef(nb.id, pageId), async = true)
        draftTextBeforeSnip?.let { agent.setDraftText(it) }
    }

    private fun toggleSnip() {
        if (_state.value.snip.phase == SnipPhase.IDLE) enterSnip() else exitSnip()
    }

    /** 拖选中(视口坐标矩形) */
    fun snipDrag(rect: Rect4) {
        _state.value = _state.value.copy(snip = _state.value.snip.copy(phase = SnipPhase.FROZEN, rect = rect))
    }

    /** 松开:<48px 视为误触不确认(§4.2 minSize) */
    fun snipRelease() {
        val s = _state.value.snip
        val r = s.rect ?: return exitSnip()
        if (r.width < 48f || r.height < 48f) return exitSnip()
        _state.value = _state.value.copy(snip = s.copy(phase = SnipPhase.CONFIRMED))
    }

    fun snipRectChanged(rect: Rect4) {
        _state.value = _state.value.copy(snip = _state.value.snip.copy(rect = rect, phase = SnipPhase.FROZEN))
    }

    /** 拖动被系统取消(pointerCancel):清空未确认选区,留在 FROZEN 供重试(不执行任何动作) */
    fun snipResetDrag() {
        val s = _state.value.snip
        if (s.phase == SnipPhase.FROZEN) {
            _state.value = _state.value.copy(snip = s.copy(rect = null))
        }
    }

    /** 全页:选区扩为整页(页坐标矩形,由视图换算传入) */
    fun snipFullPage(pageRect: Rect4) {
        _state.value = _state.value.copy(snip = _state.value.snip.copy(rect = pageRect, phase = SnipPhase.CONFIRMED))
    }

    fun snipPickIntent(intent: Intents.Id) {
        _state.value = _state.value.copy(snip = _state.value.snip.copy(intent = intent))
    }

    /** 发送 ↵:选区(视口坐标)→ 页坐标 → Agent 草稿附件 → 意图发送(§2.2 链路) */
    fun snipSend(viewToPage: (Float, Float) -> Pair<Float, Float>) {
        val s = _state.value.snip
        val r = s.rect ?: return exitSnip()
        val nb = _state.value.notebook ?: return
        val pageId = _state.value.currentPageId
        exitSnip()
        viewModelScope.launch {
            val agent = ServiceLocator.agentController
            agent.bindPage(PageRef(nb.id, pageId))
            val rectPage = r.normalized().let {
                val (l, t) = viewToPage(it.l, it.t)
                val (rr, b) = viewToPage(it.r, it.b)
                Rect4(l, t, rr, b)
            }
            val name = agent.addSnip(rectPage)
            if (name == null) {
                toast("框选失败:页面渲染不可用")
            } else {
                agent.sendWithIntent(s.intent)
            }
        }
    }

    /** 摘取保存为独立卡片：位图复制到 cards/assets，不依赖 Agent 或外部服务。 */
    fun snipSaveCard(viewToPage: (Float, Float) -> Pair<Float, Float>) {
        val s = _state.value.snip
        val r = s.rect ?: return
        val nb = _state.value.notebook ?: return
        val pageId = _state.value.currentPageId
        val rect = r.normalized().let {
            val (l, t) = viewToPage(it.l, it.t)
            val (rr, b) = viewToPage(it.r, it.b)
            Rect4(l, t, rr, b)
        }
        exitSnip()
        viewModelScope.launch(Dispatchers.IO) {
            val saved = runCatching {
                val bitmap = PageRenderer.render(PageRef(nb.id, pageId), rect) ?: error("选区渲染不可用")
                val dir = File(ServiceLocator.appContext.filesDir, "cards/assets").apply { mkdirs() }
                val file = File(dir, "${UUID.randomUUID()}.png")
                file.outputStream().buffered().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                val now = System.currentTimeMillis()
                ServiceLocator.cardRepository.upsert(NoteCard(
                    id = UUID.randomUUID().toString().substring(0, 12),
                    title = "页面摘取 $pageId", body = "", imageSrc = "assets/${file.name}",
                    sourceNotebookId = nb.id, sourcePageId = pageId, createdAt = now, updatedAt = now,
                ))
            }
            withContext(Dispatchers.Main) {
                toast(if (saved.isSuccess) "已保存到卡片" else "保存卡片失败：${saved.exceptionOrNull()?.message}")
            }
        }
    }

    // ---- 打开/切页 ----

    /** 双开分屏右侧独立控制器(支持对照阅读与直接手写批注;同页重复窗格只读) */
    val splitController = InkController().apply {
        onEraserUsed = ::revertEraserAfterStroke
        onDrawingChange = { change ->
            val nb = splitNotebookId
            val page = splitPageId
            // 同页重复窗格只读,状态由主窗格整体镜像;这里再兜一次底避免双写
            if (nb.isNotEmpty() && page.isNotEmpty() && !isDuplicateSplitPane()) {
                repo.appendDrawingChange(nb, page, change)
                scheduleFlush(PageRef(nb, page))
            }
        }
    }

    private var splitPageSwitchJob: Job? = null
    private var pendingSplitPageId: String? = null

    /** 设置快照(open() 整体重建 UiState 时保留,避免清掉已生效的设置) */
    @Volatile private var frontBufferFlag = false

    fun open(nbId: String, asSplit: Boolean = false) {
        if (asSplit && notebookId.isNotEmpty() && notebookId != nbId) {
            openSplitNotebookAsync(nbId)
            return
        }
        if (notebookId == nbId && _state.value.notebook != null) {
            // 已是当前本:作废在途打开,避免旧结果回写当前页
            cancelPendingOpen()
            if (asSplit && !_state.value.splitEnabled) toggleSplit()
            return
        }
        openNotebookAsync(nbId, asSplit)
    }

    /** 丢弃在途的打开请求(结果不再回写) */
    private fun cancelPendingOpen() {
        openJob?.cancel()
        openRequestSeq++
        openRequestNotebookId = null
    }

    /** 后台协程等待打开请求落定(主线程不调用;书架「打开并插图/插卡」依赖) */
    private suspend fun awaitOpenSettled() {
        while (true) {
            val job = openJob
            if (job == null || !job.isActive) return
            job.join()
        }
    }

    /**
     * 打开笔记本:目录列举 / 页序 / 首末页 / 日志回放全部在 IO 线程完成,
     * 主线程只做 state 替换与 `loadDrawing(快照)`(纯内存拷贝,不再阻塞 UI)。
     * 请求序号做 latest-wins:快速 open / 切标签时旧结果不会覆盖最新页。
     */
    private fun openNotebookAsync(nbId: String, asSplit: Boolean) {
        if (openRequestNotebookId == nbId && openJob?.isActive == true) return
        val seq = ++openRequestSeq
        openRequestNotebookId = nbId
        pageSwitchJob?.cancel()
        splitPageSwitchJob?.cancel()
        pendingPageId = null
        pendingSplitPageId = null
        openJob?.cancel()
        openJob = viewModelScope.launch(Dispatchers.IO) {
            val allLive = repo.listNotebooks(includeTrashed = false)
            val nb = allLive.firstOrNull { it.id == nbId } ?: return@launch
            repo.markOpened(nbId)
            val pages = repo.listPages(nbId)
            val cur = pages.lastOrNull()?.pageId ?: repo.newPage(nbId)
            val md = repo.loadPageMarkdown(nbId, cur)
            val drawing = repo.loadDrawing(nbId, cur)
            withContext(Dispatchers.Main) {
                // 旧请求直接丢弃:不覆盖最新页,也不留下它未完成打开的标签
                if (seq != openRequestSeq) return@withContext
                openRequestNotebookId = null
                thumbJob?.cancel()
                thumbRequests.clear()
                thumbs.value = emptyMap()
                notebookId = nbId
                val tabIds = (_state.value.openTabs.map { it.id } + nbId).distinct()
                val resolvedTabs = tabIds.mapNotNull { id -> allLive.firstOrNull { it.id == id } }
                    .ifEmpty { listOf(nb) }
                _state.value = _state.value.copy(
                    notebook = nb,
                    pages = pages,
                    currentPageId = cur,
                    openTabs = resolvedTabs,
                    pageMarkdown = md,
                    frontBufferEnabled = frontBufferFlag,
                )
                if (controller.drawing) controller.cancelStroke()
                controller.loadDrawing(drawing)
                mainPageId = cur
                bindAgent(nb.id, cur)
                fillMissingThumbs()
                if (asSplit) toggleSplit() else mirrorMainPaneToDuplicateSplit()
            }
        }
    }

    fun closeTab(tabId: String) {
        val remaining = _state.value.openTabs.filter { it.id != tabId }
        if (remaining.isEmpty()) return
        _state.value = _state.value.copy(openTabs = remaining)
        if (notebookId == tabId) {
            // 不提前清空 notebookId:异步打开期间当前页仍可书写,变更必须继续归属原页;
            // 新页载入完成时由 openNotebookAsync 在应用块里原子切换归属。
            cancelPendingOpen()
            open(remaining.first().id)
        }
    }

    fun toggleSplit(targetNbId: String? = null) {
        val st = _state.value
        if (st.splitEnabled && targetNbId == null) {
            splitOpenJob?.cancel()
            splitOpenRequestSeq++
            splitOpenRequestKey = null
            splitPageSwitchJob?.cancel()
            pendingSplitPageId = null
            _state.value = st.copy(splitEnabled = false)
            return
        }
        openSplitNotebookAsync(targetNbId)
    }

    /**
     * 打开分屏笔记本:候选解析、页序与日志回放同样在后台;latest-wins 保证
     * 快速 split / 连续切换分屏本时旧结果不覆盖最新。
     */
    private fun openSplitNotebookAsync(targetNbId: String?) {
        val requestKey = targetNbId.orEmpty()
        if (splitOpenRequestKey == requestKey && splitOpenJob?.isActive == true) return
        val seq = ++splitOpenRequestSeq
        splitOpenRequestKey = requestKey
        splitPageSwitchJob?.cancel()
        pendingSplitPageId = null
        splitOpenJob?.cancel()
        splitOpenJob = viewModelScope.launch(Dispatchers.IO) {
            val st = _state.value
            val allLive = repo.listNotebooks(includeTrashed = false)
            val candidate = when {
                targetNbId != null -> allLive.firstOrNull { it.id == targetNbId }
                st.splitNotebook != null && st.splitNotebook.id != notebookId ->
                    allLive.firstOrNull { it.id == st.splitNotebook.id }
                else -> st.openTabs.firstOrNull { it.id != notebookId }?.let { tab ->
                    allLive.firstOrNull { it.id == tab.id }
                } ?: allLive.firstOrNull { it.id != notebookId }
                ?: st.notebook?.let { main -> allLive.firstOrNull { it.id == main.id } }
            } ?: return@launch
            val pages = repo.listPages(candidate.id)
            val cur = pages.firstOrNull()?.pageId ?: repo.newPage(candidate.id)
            val drawing = repo.loadDrawing(candidate.id, cur)
            withContext(Dispatchers.Main) {
                if (seq != splitOpenRequestSeq) return@withContext
                splitOpenRequestKey = null
                val tabIds = (_state.value.openTabs.map { it.id } + candidate.id).distinct()
                val tabs = tabIds.mapNotNull { id -> allLive.firstOrNull { it.id == id } }
                splitController.tool = _state.value.toolSettings.effective
                if (splitController.drawing) splitController.cancelStroke()
                splitController.loadDrawing(drawing)
                splitNotebookId = candidate.id
                splitPageId = cur
                _state.value = _state.value.copy(
                    openTabs = tabs,
                    splitEnabled = true,
                    splitNotebook = candidate,
                    splitPages = pages,
                    splitPageId = cur,
                )
                mirrorMainPaneToDuplicateSplit()
            }
        }
    }

    fun stepSplitPage(delta: Int) {
        val st = _state.value
        val splitNb = st.splitNotebook ?: return
        // 连续翻页以上一次待载入页为基准,避免快速点击反复落到同一页
        val basePageId = pendingSplitPageId ?: st.splitPageId
        val nextId = adjacentPageId(st.splitPages, basePageId, delta) ?: return
        if (nextId == pendingSplitPageId) return
        // 连续翻页只认最后一次:旧任务在应用前比对目标页,避免回退到上一页
        pendingSplitPageId = nextId
        splitPageSwitchJob?.cancel()
        splitPageSwitchJob = viewModelScope.launch(Dispatchers.IO) {
            val nbId = splitNb.id
            val drawing = if (repo.listPages(nbId).any { it.pageId == nextId }) {
                repo.loadDrawing(nbId, nextId)
            } else {
                null
            }
            withContext(Dispatchers.Main) {
                if (pendingSplitPageId != nextId) return@withContext
                pendingSplitPageId = null
                if (drawing == null) return@withContext
                if (_state.value.splitNotebook?.id != nbId) return@withContext
                if (splitController.drawing) splitController.cancelStroke()
                splitController.loadDrawing(drawing)
                splitNotebookId = nbId
                splitPageId = nextId
                _state.value = _state.value.copy(splitPageId = nextId)
                mirrorMainPaneToDuplicateSplit()
            }
        }
    }

    fun updatePageMarkdown(markdown: String) {
        val nbId = notebookId.takeIf { it.isNotEmpty() } ?: return
        val pageId = _state.value.currentPageId
        _state.value = _state.value.copy(pageMarkdown = markdown)
        viewModelScope.launch(Dispatchers.IO) {
            repo.savePageMarkdown(nbId, pageId, markdown)
        }
    }

    fun saveMarkdownAsCard() {
        val md = _state.value.pageMarkdown.trim()
        if (md.isBlank()) {
            toast("当前页伴随 Markdown 为空")
            return
        }
        saveTextAsCard(md)
    }

    /** 把一段文本(伴随 Markdown / Agent 回答)存为知识卡片:首个标题行为卡片名,#标签 自动提取 */
    fun saveTextAsCard(text: String) {
        val nb = _state.value.notebook ?: return
        val pageId = _state.value.currentPageId
        val body = text.trim()
        if (body.isBlank()) {
            toast("没有可保存的内容")
            return
        }
        val title = body.lineSequence().firstOrNull { it.isNotBlank() }
            ?.trimStart('#', ' ', '*')?.trim()?.takeIf { it.isNotBlank() } ?: "摘录 · $pageId"
        val tags = Regex("#([^\\s#<]+)").findAll(body).map { it.groupValues[1] }.distinct().toList()
        viewModelScope.launch(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            ServiceLocator.cardRepository.upsert(
                NoteCard(
                    id = UUID.randomUUID().toString().substring(0, 12),
                    title = title,
                    body = body,
                    tags = tags,
                    color = nb.coverColor,
                    sourceNotebookId = nb.id,
                    sourcePageId = pageId,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            withContext(Dispatchers.Main) { toast("已存入卡片") }
        }
    }

    fun setPagePaper(paper: String? = null, paperColor: String? = null) {
        val state = _state.value
        val notebook = state.notebook ?: return
        val pageId = state.currentPageId
        val spec = notebook.pageSpec(pageId)
        val updated = spec.copy(paper = paper ?: spec.paper, paperColor = paperColor ?: spec.paperColor)
        if (updated == spec) return

        repo.updatePageSpec(notebook.id, pageId, updated)
        val updatedNotebook = notebook.copy(pageSpecs = notebook.pageSpecs + (pageId to updated))
        _state.value = state.copy(
            notebook = updatedNotebook,
            splitNotebook = if (state.splitNotebook?.id == notebook.id) updatedNotebook else state.splitNotebook,
        )
        viewModelScope.launch { refreshThumbOf(pageId) }
    }

    /**
     * 大纲(页序/标题/首条批注):全量读盘移到 IO,结果经 [outline] 推给 UI;
     * 保留上次结果,只有换笔记本时才清空,避免刷新期间闪空。
     */
    private val _outline = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    val outline: StateFlow<List<Pair<String, String>>> = _outline
    private var outlineJob: Job? = null
    private var outlineRequestSeq = 0L
    private var outlineNotebookId: String = ""

    /** 页序 / 当前页 / 伴随 Markdown 变化时由书写页触发(后台执行,过期结果丢弃) */
    fun refreshOutline() {
        val nbId = notebookId
        if (nbId.isEmpty()) {
            outlineRequestSeq++
            outlineJob?.cancel()
            outlineNotebookId = ""
            _outline.value = emptyList()
            return
        }
        if (outlineNotebookId != nbId) {
            outlineNotebookId = nbId
            _outline.value = emptyList()
        }
        val seq = ++outlineRequestSeq
        val pages = _state.value.pages.map { it.pageId }
        val current = mainPageId
        val currentMarkdown = _state.value.pageMarkdown
        outlineJob?.cancel()
        outlineJob = viewModelScope.launch(Dispatchers.IO) {
            val currentCards = withContext(Dispatchers.Main) { controller.annotationCards() }
            val entries = pages.mapIndexed { idx, pageId ->
                val md = if (pageId == current) currentMarkdown else repo.loadPageMarkdown(nbId, pageId)
                val heading = md.lineSequence()
                    .map { it.trim() }
                    .firstOrNull { it.startsWith("#") }
                    ?.trimStart('#', ' ')
                    ?.takeIf { it.isNotBlank() }
                    ?: (if (pageId == current) currentCards else repo.loadAnnotations(nbId, pageId))
                        .firstOrNull()?.text?.lineSequence()?.firstOrNull()?.take(24)
                    ?: "第 ${idx + 1} 页"
                pageId to heading
            }
            withContext(Dispatchers.Main) {
                if (seq != outlineRequestSeq || notebookId != nbId) return@withContext
                _outline.value = entries
            }
        }
    }

    private fun bindAgent(nbId: String, pageId: String) {
        ServiceLocator.agentController.bindPage(PageRef(nbId, pageId))
    }

    /** 分屏查看同一本时同步页序。副窗原页被删除则跟随主窗，保持只读镜像。 */
    private fun setNotebookPages(
        pages: List<NotebookPage>,
        currentPageId: String = _state.value.currentPageId,
        markdown: String = _state.value.pageMarkdown,
    ) {
        val state = _state.value
        val shared = state.splitEnabled && state.splitNotebook?.id == notebookId
        val removed = shared && pages.none { it.pageId == state.splitPageId }
        if (removed) {
            splitPageSwitchJob?.cancel()
            pendingSplitPageId = null
            if (splitController.drawing) splitController.cancelStroke()
            splitPageId = currentPageId
        }
        _state.value = state.copy(
            pages = pages,
            currentPageId = currentPageId,
            pageMarkdown = markdown,
            splitPages = if (shared) pages else state.splitPages,
            splitPageId = if (removed) currentPageId else state.splitPageId,
        )
        if (removed) mirrorMainPaneToDuplicateSplit()
    }

    fun switchPage(pageId: String) {
        val st = _state.value
        if (st.pages.none { it.pageId == pageId } || pageId == pendingPageId) return
        if (pageId == st.currentPageId) {
            pageSwitchJob?.cancel()
            pendingPageId = null
            return
        }
        pendingPageId = pageId
        pageSwitchJob?.cancel()
        pageSwitchJob = viewModelScope.launch(Dispatchers.IO) {
            val nb = notebookId
            val drawing = if (repo.listPages(nb).any { it.pageId == pageId }) {
                repo.loadDrawing(nb, pageId)
            } else {
                null
            }
            val md = repo.loadPageMarkdown(nb, pageId)
            withContext(Dispatchers.Main) {
                if (pendingPageId != pageId) return@withContext
                if (notebookId != nb) return@withContext   // 打开别的本后,旧切页结果作废
                pendingPageId = null
                if (drawing == null) return@withContext
                _state.value = _state.value.copy(currentPageId = pageId, pageMarkdown = md)
                // 切页丢弃未完成的 pointer,避免它的 commit 归属到新页
                if (controller.drawing) controller.cancelStroke()
                controller.loadDrawing(drawing)
                mainPageId = pageId
                mirrorMainPaneToDuplicateSplit()
                bindAgent(nb, pageId)
            }
        }
    }

    fun previousPage() = stepPage(-1)

    fun nextPage() = stepPage(1)

    private fun stepPage(delta: Int) {
        val st = _state.value
        val basePageId = pendingPageId ?: st.currentPageId
        adjacentPageId(st.pages, basePageId, delta)?.let(::switchPage)
    }

    private var appendJob: Job? = null

    /** 末页滑动只提交一次，等新页载入后才允许下一次追加。 */
    fun appendPageAtEnd() {
        val st = _state.value
        val notebook = notebookId
        if (notebook.isEmpty() || appendJob?.isActive == true || pendingPageId != null) return
        if (st.pages.lastOrNull()?.pageId != st.currentPageId) return
        appendJob = viewModelScope.launch {
            try {
                val (id, pages) = withContext(Dispatchers.IO) {
                    val id = repo.insertPage(notebook, PageInsertPosition.END, st.currentPageId)
                    id to repo.listPages(notebook)
                }
                if (notebook != notebookId || openRequestNotebookId != null) return@launch
                val current = _state.value
                setNotebookPages(pages)
                if (current.currentPageId == st.currentPageId && pendingPageId == null) switchPage(id)
                refreshThumb(PageRef(notebook, id))
            } catch (_: java.io.IOException) {
                if (notebook == notebookId) toast("无法新建页面")
            }
        }
    }

    /** 页面重排(千本缩略图长按拖拽):落盘 pageOrder 后按新序刷新列表与缩略图。 */
    fun movePage(pageId: String, toIndex: Int) {
        val nb = notebookId.takeIf { it.isNotEmpty() } ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val order = repo.reorderPage(nb, pageId, toIndex)
            val pages = repo.listPages(nb)
            withContext(Dispatchers.Main) {
                if (notebookId != nb) return@withContext
                if (order == null) {
                    toast("移动失败:页面不存在")
                } else {
                    setNotebookPages(pages)
                    toast("已移动到第 ${(toIndex.coerceAtLeast(0)) + 1} 页")
                }
            }
        }
    }

    /** 追加空白页(工具栏/笔键快捷入口)。 */
    fun newPage() = insertPage(PageInsertPosition.END, _state.value.currentPageId)

    /**
     * 新建空白页并切过去:位置相对 [anchorPageId],纸张沿用笔记本元数据,
     * 不实现「替换页面」(无数据模型支持,宁可暂缺也不伪造)。
     */
    fun insertPage(position: PageInsertPosition, anchorPageId: String? = _state.value.currentPageId) {
        val nb = notebookId.takeIf { it.isNotEmpty() } ?: return
        pageSwitchJob?.cancel()
        pendingPageId = null
        viewModelScope.launch(Dispatchers.IO) {
            val newPageId = repo.insertPage(nb, position, anchorPageId)
            openPageOnMain(newPageId, nb)
        }
    }

    /** 复制页面(pb/ann/img + 共享图片资产引用)并切到副本。 */
    fun duplicatePage(pageId: String) {
        if (notebookId.isEmpty()) return
        pageSwitchJob?.cancel()
        pendingPageId = null
        viewModelScope.launch(Dispatchers.IO) {
            val copyId = repo.duplicatePage(notebookId, pageId)
            if (copyId == null) {
                withContext(Dispatchers.Main) { toast("复制失败:页面不存在") }
                return@launch
            }
            openPageOnMain(copyId)
            withContext(Dispatchers.Main) { toast("已复制页面 $pageId") }
        }
    }

    /**
     * 清除页面内容。当前页走 InkController 的 Batch 撤销栈;离屏页把该页载入临时控制器,
     * 同样作为可撤销批次写进同一份 Journal —— 打开该页后仍能撤销恢复。
     */
    fun clearPage(pageId: String) {
        if (pageId == mainPageId) {
            val cleared = controller.clearPageContent()
            if (cleared) {
                toast("已清除当前页,可撤销")
                viewModelScope.launch { refreshThumbOf(pageId) }
            } else {
                toast("当前页已是空白")
            }
            return
        }
        if (notebookId.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val splitPage = PageRef(notebookId, pageId)
            val cleared = if (isSplitPageOpen(splitPage)) {
                withContext(Dispatchers.Main) { splitController.clearPageContent() }
            } else {
                editOffscreenPage(splitPage) { it.clearPageContent() }
            }
            withContext(Dispatchers.Main) {
                when (cleared) {
                    null -> toast("页面 $pageId 不存在")
                    true -> toast("已清除页面 $pageId,可打开该页撤销")
                    false -> toast("页面 $pageId 已是空白")
                }
            }
            if (cleared == true) {
                refreshThumb(splitPage)
            }
        }
    }

    /**
     * 删除页面文件与 sidecar(图片资产文件保留)。没有封面页语义,允许删除任意页;
     * 若删到一本空本则补一张空白页,避免书写页落到无页状态(删除不可撤销)。
     */
    fun deletePage(pageId: String) {
        if (notebookId.isEmpty()) return
        pageSwitchJob?.cancel()
        pendingPageId = null
        viewModelScope.launch(Dispatchers.IO) {
            val before = repo.listPages(notebookId)
            val fallback = pageIdAfterDelete(before, pageId)
            if (!repo.deletePage(notebookId, pageId)) {
                withContext(Dispatchers.Main) { toast("删除失败:页面不存在") }
                return@launch
            }
            var pages = repo.listPages(notebookId)
            if (pages.isEmpty()) {
                repo.newPage(notebookId)
                pages = repo.listPages(notebookId)
            }
            val currentBefore = _state.value.currentPageId
            val currentMissing = pages.none { it.pageId == currentBefore }
            val target = if (currentMissing) {
                fallback?.takeIf { id -> pages.any { it.pageId == id } } ?: pages.first().pageId
            } else {
                currentBefore
            }
            val targetDrawing = if (currentMissing) repo.loadDrawing(notebookId, target) else null
            withContext(Dispatchers.Main) {
                setNotebookPages(pages, target)
                if (targetDrawing != null) {
                    if (controller.drawing) controller.cancelStroke()
                    controller.loadDrawing(targetDrawing)
                    mainPageId = target
                    mirrorMainPaneToDuplicateSplit()
                    bindAgent(notebookId, target)
                }
                thumbRequests.remove(pageId)
                thumbs.value = thumbs.value - pageId
                toast("已删除页面 $pageId")
            }
            fillMissingThumbs()
        }
    }

    /** IO 线程读页 → 主线程替换页状态与控制器(页面管理共用;调用方可在任意线程) */
    private suspend fun openPageOnMain(pageId: String, nb: String = notebookId) = withContext(Dispatchers.IO) {
        val pages = repo.listPages(nb)
        val drawing = repo.loadDrawing(nb, pageId)
        val md = repo.loadPageMarkdown(nb, pageId)
        withContext(Dispatchers.Main) {
            if (notebookId != nb) return@withContext   // 期间已切本:旧结果作废
            setNotebookPages(pages, pageId, md)
            if (controller.drawing) controller.cancelStroke()
            controller.loadDrawing(drawing)
            mainPageId = pageId
            mirrorMainPaneToDuplicateSplit()
            bindAgent(nb, pageId)
        }
        fillMissingThumbs()
    }

    fun rotateCurrentPage() {
        val nb = _state.value.notebook ?: return
        val pageId = _state.value.currentPageId
        val spec = nb.pageSpec(pageId)
        controller.rotateAllContent(spec.widthMm * PageRenderer.MM_TO_PX, spec.heightMm * PageRenderer.MM_TO_PX)
        val rotated = spec.copy(widthMm = spec.heightMm, heightMm = spec.widthMm)
        repo.updatePageSpec(notebookId, pageId, rotated)
        _state.value = _state.value.copy(
            notebook = nb.copy(pageSpecs = nb.pageSpecs + (pageId to rotated)),
        )
        viewModelScope.launch { refreshThumbOf(pageId) }
        toast("当前页已顺时针旋转 90°")
    }

    // ---- 工具 ----

    fun setTool(tool: InkTool) = applyToolSettings(_state.value.toolSettings.selectTool(tool))

    fun toggleEraser() = applyToolSettings(_state.value.toolSettings.toggleEraser())

    private fun revertEraserAfterStroke() {
        if (_state.value.toolSettings.eraserTemporary) toggleEraser()
    }

    fun setColor(color: Long) = updateCurrentPen { it.selectColor(color) }

    fun setPaletteColor(index: Int, color: Long) = updateCurrentPen { it.updatePaletteColor(index, color) }

    fun setWidth(mm: Float) = updateCurrentPen { it.selectWidth(mm) }

    fun setWidthPresets(tool: InkTool, widths: List<Float>) =
        updateWriterPreferences { it.editWidthPresets(tool, widths) }

    fun setWriterDock(dock: MinorDock) {
        ServiceLocator.appScope.launch(Dispatchers.Main.immediate) {
            try {
                settingsStore.setWriterDock(dock)
            } catch (_: java.io.IOException) {
                toast("笔匣位置保存失败，请重试")
            }
        }
    }

    private fun updateCurrentPen(transform: (WriterToolSettings) -> WriterToolSettings) {
        val tool = _state.value.toolSettings.currentTool
        updateWriterPreferences { transform(it.selectTool(tool)) }
    }

    private var pendingWriterWrites = 0

    private fun updateWriterPreferences(transform: (WriterToolSettings) -> WriterToolSettings) {
        applyToolSettings(transform(_state.value.toolSettings))
        pendingWriterWrites++
        ServiceLocator.appScope.launch(Dispatchers.Main.immediate) {
            try {
                settingsStore.updateWriterTools(transform)
            } catch (_: java.io.IOException) {
                toast("工具设置保存失败，请重试")
            } finally {
                pendingWriterWrites--
            }
            if (pendingWriterWrites == 0) {
                val saved = try { settingsStore.flow.first() } catch (_: java.io.IOException) { null }
                if (saved != null && pendingWriterWrites == 0) restoreWriterPreferences(saved)
            }
        }
    }

    fun selectEraserPreset(id: String) {
        setTool(InkTool.ERASER)
        updateEraserPresets { it.select(id) }
    }

    fun saveEraserPreset(id: String?, diameterMm: Float) = updateEraserPresets { it.save(id, diameterMm) }

    fun equipEraserPreset(id: String, equipped: Boolean) = updateEraserPresets { it.equip(id, equipped) }

    fun deleteEraserPreset(id: String) = updateEraserPresets { it.delete(id) }

    private fun updateEraserPresets(transform: (EraserPresets) -> EraserPresets) {
        ServiceLocator.appScope.launch(Dispatchers.Main.immediate) {
            try {
                settingsStore.updateEraserPresets { transform(EraserPresets.decode(it)).encode() }
            } catch (_: java.io.IOException) {
                toast("橡皮预设保存失败，请重试")
            }
        }
    }

    /** 橡皮内容开关(千本 P019);切换时保持临时橡皮态不跳笔 */
    fun setEraserTargets(tools: Set<InkTool>, enabled: Boolean) =
        updateWriterPreferences { it.setEraserTargets(tools, enabled) }

    fun setEraserAutoRevert(enabled: Boolean) =
        updateWriterPreferences { it.setEraserAutoRevert(enabled) }

    /** 当前笔压感档(千本钢笔「笔尖」/画笔「压感灵敏度」) */
    fun setPenGamma(gamma: PressureGamma) = updateCurrentPen { it.selectPressureGamma(gamma) }

    // ---- 笔盒收藏(DESIGN-V2 pop-pen):当前书写笔的 工具/墨色/粗细 一键收藏,DataStore 持久化 ----

    val penPresets = MutableStateFlow<List<PenPreset>>(emptyList())

    fun saveCurrentPenPreset() {
        val t = _state.value.tool
        if (t.tool !in writingTools) {
            toast("只有书写笔可以收藏到笔盒")
            return
        }
        val preset = PenPreset(
            id = t.tool.id + t.color + t.baseWidthMm,
            name = "${penLabel(t.tool)} · #${"%06X".format(0xFFFFFFL and t.color)} · ${"%.1f".format(t.baseWidthMm)}mm",
            tool = t.tool, color = t.color, widthMm = t.baseWidthMm,
        )
        ServiceLocator.appScope.launch(Dispatchers.Main.immediate) {
            var added = false
            if (persistPenPresets { presets ->
                    added = presets.none { it.id == preset.id }
                    if (added) presets + preset else presets
                }) {
                toast(if (added) "已收藏到笔盒" else "这支笔已在笔盒中")
            }
        }
    }

    fun applyPenPreset(p: PenPreset) =
        updateWriterPreferences { it.selectTool(p.tool).selectColor(p.color).selectWidth(p.widthMm) }

    fun deletePenPreset(id: String) {
        ServiceLocator.appScope.launch(Dispatchers.Main.immediate) {
            persistPenPresets { presets -> presets.filter { it.id != id } }
        }
    }

    fun clearPenPresets() {
        ServiceLocator.appScope.launch(Dispatchers.Main.immediate) { persistPenPresets { emptyList() } }
    }

    private suspend fun persistPenPresets(transform: (List<PenPreset>) -> List<PenPreset>): Boolean {
        return try {
            settingsStore.updatePenPresets { PenPresets.encode(transform(PenPresets.decode(it))) }
            true
        } catch (_: java.io.IOException) {
            toast("笔盒保存失败，请重试")
            false
        }
    }

    private fun penLabel(tool: InkTool): String = when (tool) {
        InkTool.PEN -> "钢笔"
        InkTool.BALL -> "圆珠笔"
        InkTool.HIGHLIGHTER -> "荧光笔"
        else -> "图案笔"
    }

    private fun applyToolSettings(settings: WriterToolSettings) {
        controller.eraserWidthMm = settings.eraserWidthMm
        controller.eraserTargets = settings.eraserTargets
        controller.eraserAutoRevert = settings.eraserAutoRevert
        controller.tool = settings.effective
        splitController.eraserWidthMm = settings.eraserWidthMm
        splitController.eraserTargets = settings.eraserTargets
        splitController.eraserAutoRevert = settings.eraserAutoRevert
        splitController.tool = settings.effective
        if (controller.lassoMode != settings.lassoMode) controller.setLassoMode(settings.lassoMode)
        if (controller.lassoFilters != settings.lassoFilters) controller.setLassoFilters(settings.lassoFilters)
        _state.value = _state.value.copy(
            toolSettings = settings,
            lassoMode = settings.lassoMode,
            lassoFilters = settings.lassoFilters,
        )
    }

    fun undo() { controller.undo() }
    fun redo() { controller.redo() }

    // ---- 持久化(变更整次进单条日志队列;300ms 防抖刷缩略图与元数据) ----

    private val flushJobs = mutableMapOf<PageRef, Job>()

    private fun scheduleFlush(page: PageRef) {
        // 两个窗格或连续翻页可以各自有未刷新的内容，不能用后一次落笔取消前一页的任务。
        flushJobs.remove(page)?.cancel()
        flushJobs[page] = viewModelScope.launch {
            delay(300)
            flushJobs.remove(page)
            withContext(Dispatchers.IO) { repo.touchUpdatedAt(page.notebookId) }
            refreshThumb(page)
        }
    }

    private fun syncToolbarState() {
        val selection = controller.selectionSnapshot()
        _state.value = _state.value.copy(
            canUndo = controller.page.canUndo,
            canRedo = controller.page.canRedo,
            lassoArmed = controller.lassoArmed,
            lassoMode = controller.lassoMode,
            lassoFilters = controller.lassoFiltersSnapshot(),
            selectionCount = selection?.count ?: 0,
            selectionBox = selection?.box,
            selectionCanMoveUp = selection?.canMoveUp ?: false,
            selectionCanMoveDown = selection?.canMoveDown ?: false,
            selectionSnapEnabled = selection?.snapEnabled ?: true,
        )
    }

    // ---- 缩略图 ----

    /** 主线程登记请求。单页编辑优先于打开笔记时较早发出的同页渲染。 */
    private val thumbRequests = mutableMapOf<String, Any>()

    private fun fillMissingThumbs() {
        viewModelScope.launch {
            thumbJob?.cancel()
            thumbJob?.join()
            val state = _state.value
            val nbId = state.notebook?.id ?: return@launch
            thumbJob = launch {
                // 按页释放回放结果，避免长笔记同时保留所有笔迹和撤销栈。
                for (page in state.pages) {
                    if (page.pageId !in thumbs.value && page.pageId !in thumbRequests) {
                        refreshThumb(PageRef(nbId, page.pageId))
                    }
                }
            }
        }
    }

    private suspend fun refreshThumbOf(pageId: String) = refreshThumb(PageRef(notebookId, pageId))

    private suspend fun refreshThumb(page: PageRef) = withContext(Dispatchers.Main.immediate) {
        val state = _state.value
        val nb = state.notebook?.takeIf { it.id == page.notebookId } ?: return@withContext
        val id = page.pageId
        if (state.pages.none { it.pageId == id }) return@withContext
        val token = Any()
        thumbRequests[id] = token
        try {
            val spec = nb.pageSpec(id)
            val snapshot = capturePageSnapshot(page, knownPage = true) ?: return@withContext
            val bmp = withContext(Dispatchers.Default) {
                renderPageThumb(
                    snapshot.strokes, snapshot.cards, spec.paper, nb.pageSize, nb.orientation,
                    images = snapshot.images, media = snapshot.media,
                    imageDir = repo.notebookDir(nb.id).absolutePath,
                    paperColor = spec.paperColor, pageWidthMm = spec.widthMm, pageHeightMm = spec.heightMm,
                )
            }
            if (thumbRequests[id] === token && notebookId == nb.id && _state.value.pages.any { it.pageId == id }) {
                thumbs.value = thumbs.value + (id to bmp)
            }
        } finally {
            if (thumbRequests[id] === token) thumbRequests.remove(id)
        }
    }

    fun toast(text: String) {
        toasts.tryEmit(Toast(text))
    }

    // ---- 导出 ----

    fun exportPng(onDone: (String) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val pageId = _state.value.currentPageId
            val nb = _state.value.notebook ?: return@launch
            val spec = nb.pageSpec(pageId)
            val drawing = repo.loadDrawing(notebookId, pageId)
            val data = AgentBridge.PageData(
                drawing.strokes, drawing.cards,
                spec.paper, nb.pageSize, nb.orientation,
                images = drawing.images,
                media = drawing.media,
                imageDir = repo.notebookDir(notebookId).absolutePath,
                paperColor = spec.paperColor, pageWidthMm = spec.widthMm, pageHeightMm = spec.heightMm,
            )
            val bmp = PageRenderer.renderFull(data)
            val uri = PageExporter.savePng(ServiceLocator.appContext, bmp, "${nb.name}-$pageId")
            withContext(Dispatchers.Main) { onDone(uri) }
        }
    }

    fun exportPdf(onDone: (String) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val nb = _state.value.notebook ?: return@launch
            val drawings = repo.listPages(notebookId).associate { page ->
                page.pageId to repo.loadDrawing(notebookId, page.pageId)
            }
            val pages = drawings.map { (pageId, drawing) -> Triple(pageId, drawing.strokes, drawing.cards) }
            val uri = PageExporter.savePdf(
                ServiceLocator.appContext, pages, nb.paper, nb.name,
                nb.pageSize, nb.orientation,
                imageDir = repo.notebookDir(notebookId).absolutePath,
                imagesOf = { pageId -> drawings[pageId]?.images ?: emptyList() },
                mediaOf = { pageId -> drawings[pageId]?.media ?: emptyList() },
                pageSpecOf = { pageId -> nb.pageSpec(pageId) },
            )
            withContext(Dispatchers.Main) { onDone(uri) }
        }
    }

    /**
     * 设置流订阅:必须放在类末尾的 init —— `Dispatchers.Main.immediate` 下首个值会同步回放,
     * 此时 `splitController` / `frontBufferFlag` / `penPresets` 等必须已完成初始化(否则 NPE)。
     */
    init {
        // 设置 → 压感曲线档(笔宽是样式,换档即时生效)/ 前置缓冲开关
        viewModelScope.launch {
            settingsStore.flow.collect { s ->
                frontBufferFlag = s.frontBufferInk
                if (pendingWriterWrites == 0) restoreWriterPreferences(s)
                _state.value = _state.value.copy(
                    frontBufferEnabled = s.frontBufferInk,
                )
                penPresets.value = PenPresets.decode(s.penPresets)
            }
        }
    }

    private fun restoreWriterPreferences(saved: AppSettings) {
        val current = _state.value.toolSettings
        val settings = saved.writerTools.withPressureGamma(saved.pressureGamma).copy(
            currentTool = current.currentTool,
            eraserTemporary = current.eraserTemporary,
            eraserPresets = EraserPresets.decode(saved.eraserPresets),
        )
        if (settings != current) applyToolSettings(settings)
    }
}

// ---------- 页面 → 位图(缩略图与全量导出共用路径;含批注卡) ----------

internal fun renderPageThumb(
    strokes: List<Stroke>,
    cards: List<AnnotationCard>,
    paper: String,
    pageSize: String = "A4",
    orientation: String = "portrait",
    images: List<ImageElement> = emptyList(),
    media: List<MediaElement> = emptyList(),
    imageDir: String? = null,
    paperColor: String = "#FAF9F5",
    pageWidthMm: Float? = null,
    pageHeightMm: Float? = null,
    widthPx: Int = 132,
): ImageBitmap {
    val data = AgentBridge.PageData(
        strokes, cards, paper, pageSize, orientation, images = images, media = media, imageDir = imageDir,
        paperColor = paperColor, pageWidthMm = pageWidthMm, pageHeightMm = pageHeightMm,
    )
    val (pageW, pageH) = PageRenderer.pageDimsPx(data)
    val w = widthPx.coerceAtLeast(32)
    val bmp = Bitmap.createBitmap(w, (pageH / pageW * w).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    val scale = w / pageW
    canvas.scale(scale, scale)
    PageRenderer.drawAll(
        canvas,
        data,
        pageW, pageH, clip = null,
    )
    return bmp.asImageBitmap()
}

