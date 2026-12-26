package com.milknote.ink.render

import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Picture
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.os.SystemClock
import android.util.AttributeSet
import android.view.InputDevice
import android.view.MotionEvent
import android.view.SurfaceView
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import androidx.graphics.lowlatency.CanvasFrontBufferedRenderer
import com.milknote.ink.input.InkAction
import com.milknote.ink.input.InkController
import com.milknote.ink.input.PenHoldAction
import com.milknote.ink.input.StylusLift
import com.milknote.ink.input.SelectionHandle
import com.milknote.ink.model.ElementGeom
import com.milknote.ink.model.InkPoint
import com.milknote.ink.model.InkTool
import com.milknote.ink.model.isPen
import com.milknote.ink.model.isPdfBackdrop
import com.milknote.ink.model.PageElement
import com.milknote.ink.model.Stroke
import com.milknote.ink.model.StrokeGeom
import com.milknote.ink.model.ToolConfig
import com.milknote.ink.model.orderedElements
import kotlin.math.hypot

private const val PEN_HOLD_DELAY_MS = 500L

/**
 * 书写纸面(PEN-ADAPTATION 通路①挂点:「Compose 外层 AndroidView」)。
 *
 * - 笔(STYLUS)书写:批次点展开 + 免缓冲派发 + MotionPredictor 预测尾巴
 * - 双路径出墨(DESIGN-V0 §3.1):
 *   - Canvas 路径(默认):活动笔迹每帧重绘,笔抬后进 Picture 缓存
 *   - 前置缓冲路径(frontBufferEnabled,实验性):活动笔迹增量走
 *     CanvasFrontBufferedRenderer(GL 前置缓冲,<10ms 出墨目标),笔抬后 commit 进
 *     Picture 缓存;初始化失败或关闭时自动回退 Canvas 路径,行为与默认完全一致
 * - 倒置笔(TOOL_TYPE_ERASER)自动切橡皮;副键按住书写 = 临时橡皮(holdActionProvider)
 * - 套索选择(PEN-ADAPTATION §4.4):lassoArmed/按住修饰 → 圈选 → 选中集可拖动/删除
 * - 手指仅导航:单指平移 / 双指捏合缩放(防误掌在 device-mi 拦截器先行;
 *   无笔环境单指=书写/圈选/拖动,保证无笔设备可用)
 * - inputInterceptor:device-mi PenInputPort 首览(吞掉被拒事件/按键修饰模式)
 */
class InkSurfaceView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    var controller: InkController? = null
        set(value) {
            if (field === value) return
            stopNavigation()
            resetPenHold()
            cancelFrontStroke()
            clearSpecialInput(field, cancel = true)
            field?.removeInvalidator(invalidator)
            field?.resumePenStroke()
            field = value
            value?.addInvalidator(invalidator)
            value?.cardHeightProvider = { card ->
                AnnotationCardRenderer.cardHeight(card, card.id in expandedCards)
            }
            value?.pageBoundsProvider = { StrokeGeom.Box(0f, 0f, pageWidthPx, pageHeightPx) }
            committedKey = Long.MIN_VALUE
            postInvalidateOnAnimation()
        }

    private val invalidator = {
        if (controller?.drawing != true) resetPenHold()
        postInvalidateOnAnimation()
    }

    var penHoldActions: Set<PenHoldAction> = PenHoldAction.defaults
        set(value) {
            if (field == value) return
            field = value
            resetPenHold()
            controller?.resumePenStroke()
        }

    /** device-mi 首览拦截:返回 true = 消费(事件不再进入本视图) */
    var inputInterceptor: ((MotionEvent) -> Boolean)? = null

    /**
     * 按住修饰查询(落笔瞬间同步调用):主/副键按住书写时由 device-mi 返回
     * LASO(套索圈选)/ TEMP_ERASER(临时橡皮)/ null(正常书写)。
     */
    var holdActionProvider: (() -> InkAction?)? = null

    /** 视口缩放/平移后同步 Compose 选区菜单位置。 */
    var onViewportChanged: (() -> Unit)? = null

    val zoomPercent get() = viewport.percent
    var onZoomChanged: ((Int) -> Unit)? = null
    var onPagePull: ((progress: Float) -> Unit)? = null

    /** 整页时单指横滑，放大后需先移至水平边界再单独横滑。 */
    var onPreviousPage: (() -> Unit)? = null
    var onNextPage: (() -> Unit)? = null

    /** 末页继续左滑可追加一页，需比普通翻页滑得更远。 */
    var onNextPageAtEnd: (() -> Unit)? = null
    var canTurnPrevious: Boolean = false
    var canTurnNext: Boolean = false

    /** 纸张模板:dot | line | grid | blank */
    var paperStyle: String = "dot"
        set(value) { if (field != value) { field = value; committedKey = Long.MIN_VALUE; invalidate() } }

    /**
     * 图片元素根目录(笔记本 `<id>.milk` 目录;ImageElement.src 为其相对路径)。
     * 切换笔记本(目录变更)时重建缓存:解码缓存全量失效 + 已提交层重绘。
     */
    var imageDir: java.io.File? = null
        set(value) {
            if (field == value) return
            field = value
            ImageElementRenderer.clearCache()
            committedKey = Long.MIN_VALUE
            invalidate()
        }

    /** 页面底色用于书写画布与纸纹配色。 */
    var paperColor: Int = 0xFFFFFFFF.toInt()
        set(value) { if (field != value) { field = value; committedKey = Long.MIN_VALUE; invalidate() } }
    var backdropColor: Int = 0xFFEFEFF2.toInt()
        set(value) { if (field != value) { field = value; invalidate() } }
    var editorDarkPaperColor: Int? = null
        set(value) { if (field != value) { field = value; invalidate() } }
    var editorPaperPatternOpacity: Float = 1f
        set(value) { if (field != value) { field = value; invalidate() } }
    var preservePdfInkColors: Boolean = false
        set(value) { if (field != value) { field = value; committedKey = Long.MIN_VALUE; invalidate() } }
    var paperFrameColor: Int = 0x1A18191B          // 纸面细边

    /**
     * 暗色纸面:显示层整体换色(纸/点阵/视口/光标/套索)。
     * 笔迹颜色是数据(DESIGN-V0 §6.1),存储不变——暗色下墨黑/红/蓝按 [displayColor] 映射为浅色显示,
     * 导出与缩略图恒走浅色纸,不受影响。
     */
    var darkTheme: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            applyPaperTheme()
            committedKey = Long.MIN_VALUE
            invalidate()
        }

    // ---- 页面几何(逻辑页 mm @ 5.67px/mm ≈ 144dpi;尺寸/方向由笔记本元数据注入) ----
    val mmToPx: Float = StrokeGeom.MM_TO_PX
    var pageWidthPx: Float = 210f * mmToPx
        private set
    var pageHeightPx: Float = 297f * mmToPx
        private set

    /** 纸张尺寸(px,已含方向);默认 A4 竖向(旧笔记本几何不变) */
    fun setPageSizePx(w: Float, h: Float) {
        if (!w.isFinite() || !h.isFinite() || w <= 0f || h <= 0f) return
        if (w == pageWidthPx && h == pageHeightPx) return
        pageWidthPx = w
        pageHeightPx = h
        committedKey = Long.MIN_VALUE
        stopNavigation()
        viewport.resize(width.toFloat(), height.toFloat(), w, h)
        viewport.fitPage()
        viewportChanged()
    }

    private val viewport = PageViewport()
    private var notebookKey: String? = null
    private var pageKey: String? = null
    private val recentViews = LinkedHashMap<String, PageViewport.Position>()

    /** 切页中止旧手势，每个窗格只缓存最近 32 页的缩放和中心位置。 */
    fun bindPage(notebookId: String, pageId: String, w: Float, h: Float) {
        if (notebookId == notebookKey && pageId == pageKey) {
            if (w != pageWidthPx || h != pageHeightPx) recentViews.remove(pageId)
            setPageSizePx(w, h)
            return
        }
        val sameBook = notebookId == notebookKey
        val current = viewport.position()
        if (!sameBook) recentViews.clear()
        else if (width > 0 && height > 0) {
            pageKey?.let { recentViews[it] = current }
            if (recentViews.size > 32) recentViews.remove(recentViews.keys.first())
        }
        stopNavigation()
        resetPenHold()
        cancelFrontStroke()
        clearSpecialInput(controller, cancel = true)
        inkPointerId = MotionEvent.INVALID_POINTER_ID
        fingerDrawing = false
        notebookKey = notebookId
        pageKey = pageId
        committedKey = Long.MIN_VALUE
        setPageSizePx(w, h)
        viewport.enterPage(recentViews.remove(pageId), if (sameBook) current.factor else 1f)
        viewportChanged()
    }
    private val zoom get() = viewport.scale
    private val panX get() = viewport.left
    private val panY get() = viewport.top

    // 已提交笔迹缓存，由页面和选区版本决定。
    private var committed: Picture = Picture()
    private val outlines = StrokeOutlineCache(mmToPx)
    private var committedKey: Long = Long.MIN_VALUE

    /** 本会话是否见过笔(DESIGN-V0 §3.4:TYPE_STYLUS 存在时手指只导航;无笔时单指=合法书写,双指=缩放) */
    private var stylusSeen = false
    private var fingerDrawing = false
    private var inkPointerId = MotionEvent.INVALID_POINTER_ID
    private var penHoldAnchor: InkPoint? = null
    private var penHoldPointCount = 0
    private var penHoldDueAt = 0L
    private val previewPenHold = Runnable(::checkPenHold)

    /**
     * 蓝牙笔已连接(GATT 电量有来源)——即便笔尚未碰过屏,也视为「有笔」:
     * 手指只导航不书写(已连笔场景下防手掌/手指误写)。
     */
    var penConnected: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (value) stylusSeen = true
        }

    /** 阅读/手型工具：只平移与缩放，不产生笔迹或套索。 */
    var readingMode: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            stopNavigation()
            if (value) {
                clearSpecialInput(controller, cancel = true)
                cancelInk(controller)
            }
        }

    // 套索/拖动输入状态(数据在 controller,这里只记路由)
    private var selectionPointerId = MotionEvent.INVALID_POINTER_ID
    private var lassoStrokeActive = false
    private var dragActive = false
    private var dragAnchorX = 0f
    private var dragAnchorY = 0f
    private var transformActive: SelectionHandle? = null
    private var transformStartDistance = 1f
    private var transformStartAngle = 0f

    // 批注卡交互:拖动 + 点按展开/收起(展开态是显示层状态,不落库)
    private var cardDragActive = false
    private var cardAnchorX = 0f
    private var cardAnchorY = 0f
    private var cardDownId: String? = null      // 按下时的卡(UP 未移动 → 切换展开)
    private var cardDownAt = 0L
    private val expandedCards = HashSet<String>()

    // 图片交互:命中即拖动(拖动预览由 controller 偏移承载,抬起落 Batch op)
    private var imageDragActive = false
    private var imageAnchorX = 0f
    private var imageAnchorY = 0f

    // 轨迹预测(androidx.input MotionEventPredictor;不可用时静默降级)
    private val predictor: androidx.input.motionprediction.MotionEventPredictor? = try {
        androidx.input.motionprediction.MotionEventPredictor.newInstance(this)
    } catch (_: Throwable) { null }

    // 手势导航
    private val zoomEndDebounce = ZoomEndDebounce()
    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val pageSwipe = PageSwipe(density, touchSlop)
    private var lastPanX = 0f
    private var lastPanY = 0f
    private var lastSpan = 0f
    private var navigationActive = false
    private var lastZoomPercent = 100

    // ---------------- 前置缓冲出墨(DESIGN-V0 §3.1 双路径) ----------------

    /** 前置缓冲渲染开关(默认关;开启失败自动回退 Canvas 路径) */
    var frontBufferEnabled: Boolean
        get() = frontWanted
        set(value) {
            if (value == frontWanted) return
            frontWanted = value
            if (value) attachFrontRenderer() else detachFrontRenderer()
            postInvalidateOnAnimation()
        }

    private var frontWanted = false
    private var fbr: CanvasFrontBufferedRenderer<FrontSegment>? = null
    private val frontCallback = FrontInkCallback()

    private var frontTrace: PenTrace? = null
    private var frontColor: Int = 0
    private var pendingCommit: Runnable? = null

    /** 前置缓冲覆盖层:半透明合成在纸面之上(z-order 须在 attach 前设置) */
    private val frontSurface: SurfaceView = SurfaceView(context).apply {
        setZOrderOnTop(true)
        holder.setFormat(PixelFormat.TRANSLUCENT)
        visibility = GONE
    }

    init {
        setWillNotDraw(false) // ViewGroup 默认跳过 onDraw,显式开启
        addView(
            frontSurface,
            FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
        )
    }

    /** Immutable page-space path and its viewport transform at input time. */
    private data class FrontSegment(
        val path: Path, val color: Int, val zoom: Float, val panX: Float, val panY: Float,
        val pageWidth: Float, val pageHeight: Float,
    )

    private class FrontInkCallback : CanvasFrontBufferedRenderer.Callback<FrontSegment> {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var clearPaint: Paint? = null

        override fun onDrawFrontBufferedLayer(
            canvas: Canvas, bufferWidth: Int, bufferHeight: Int, param: FrontSegment,
        ) {
            canvas.save()
            canvas.translate(param.panX, param.panY)
            canvas.scale(param.zoom, param.zoom)
            canvas.clipRect(0f, 0f, param.pageWidth, param.pageHeight)
            paint.color = param.color
            canvas.drawPath(param.path, paint)
            canvas.restore()
        }

        override fun onDrawMultiBufferedLayer(
            canvas: Canvas,
            bufferWidth: Int,
            bufferHeight: Int,
            params: Collection<FrontSegment>,
        ) {
            // 注意:这是 FBR 自己的缓冲画布(非 Compose interop),按缓冲尺寸显式清透明
            val p = clearPaint ?: Paint().apply {
                style = Paint.Style.FILL
                color = 0
                xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            }.also { clearPaint = it }
            canvas.drawRect(0f, 0f, bufferWidth.toFloat(), bufferHeight.toFloat(), p)
        }
    }

    private fun attachFrontRenderer() {
        if (fbr != null) return
        // 等到 attach + 有尺寸再建(AndroidView update 可能早于布局)
        if (!isAttachedToWindow || width <= 0 || height <= 0) return
        runCatching {
            fbr = CanvasFrontBufferedRenderer(frontSurface, frontCallback)
            frontSurface.visibility = VISIBLE
        }.onFailure {
            fbr = null
            frontSurface.visibility = GONE
        }
    }

    private fun detachFrontRenderer() {
        cancelPendingCommit()
        runCatching { fbr?.release(true) }
        fbr = null
        frontTrace = null
        frontSurface.visibility = GONE
    }

    /** 落笔:先落地上一笔的延迟 commit(渲染队列有序,新段不会被清) */
    private fun flushPendingCommit() {
        val r = pendingCommit
        if (r != null) {
            removeCallbacks(r)
            pendingCommit = null
            runCatching { fbr?.commit() }
        }
    }

    /**
     * 抬笔:commit 延后两帧——先让 View 层把已提交笔迹画进 Picture,
     * 再清前置缓冲,避免同帧清空造成的抬笔闪烁。
     */
    private fun scheduleFrontCommit() {
        val r = fbr ?: return
        val runnable = object : Runnable {
            override fun run() {
                if (pendingCommit !== this) return
                pendingCommit = null
                runCatching { r.commit() }
            }
        }
        pendingCommit?.let(::removeCallbacks)
        pendingCommit = runnable
        postOnAnimation { postOnAnimation(runnable) }
    }

    private fun cancelPendingCommit() {
        pendingCommit?.let(::removeCallbacks)
        pendingCommit = null
    }

    private fun cancelFrontStroke() {
        frontTrace = null
        cancelPendingCommit()
        runCatching { fbr?.cancel() }
    }

    private fun pushFrontBatch(points: List<InkPoint>) {
        val trace = frontTrace ?: return
        val path = Path()
        points.forEach { trace.append(path, it) }
        fbr?.renderFrontBufferedLayer(FrontSegment(path, frontColor, zoom, panX, panY, pageWidthPx, pageHeightPx))
    }

    private fun beginFrontStroke(batch: List<InkPoint>, c: InkController) {
        if (fbr == null) return
        flushPendingCommit()
        // Incremental compositing is exact for opaque ink. Translucent ink and shapes
        // use the replaceable Canvas preview so overlapping batches never darken.
        val tool = c.activeTool
        frontColor = displayColor(tool.color, darkTheme && !hasPdfBackdrop(c)).toInt()
        if (!tool.tool.isPen || android.graphics.Color.alpha(frontColor) != 255) return
        frontTrace = PenTrace(tool.tool, tool.baseWidthMm, mmToPx, tool.pressureGamma, c.contactTaper)
        pushFrontBatch(batch)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // 免缓冲派发常开(API30+,一次性,针对笔源)—— PEN-ADAPTATION §3.3
        runCatching { requestUnbufferedDispatch(InputDevice.SOURCE_STYLUS) }
        if (frontWanted) attachFrontRenderer()
    }

    override fun onDetachedFromWindow() {
        stopNavigation()
        outlines.clear()
        if (penHoldAnchor != null) cancelInk(controller)
        detachFrontRenderer()
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        viewport.resize(w.toFloat(), h.toFloat(), pageWidthPx, pageHeightPx)
        stopNavigation()
        viewportChanged()
        if (frontWanted) attachFrontRenderer()
    }

    fun fitPage() {
        if (isWriting()) return
        stopNavigation()
        viewport.fitPage()
        viewportChanged()
    }

    /** Relative to whole-sheet fit, centered on the current writing position. */
    fun zoomToPercent(percent: Int) {
        if (isWriting()) return
        stopNavigation()
        viewport.zoomTo(percent / 100f)
        viewportChanged()
    }

    private var presetZoom: ValueAnimator? = null

    /** A finger or nib touching the sheet takes control at the displayed frame. */
    fun centerZoom(percent: Int, durationMs: Int, easing: TimeInterpolator) {
        if (isWriting() || selectionPointerId != MotionEvent.INVALID_POINTER_ID || navigationActive) return
        stopNavigation()
        val start = viewport.position()
        val target = percent / 100f
        if (durationMs <= 0 || !ValueAnimator.areAnimatorsEnabled()) {
            viewport.centerAt(start, target, 1f)
            viewportChanged()
            return
        }
        val anim = ValueAnimator.ofFloat(0f, 1f)
        presetZoom = anim
        anim.duration = durationMs.toLong()
        anim.interpolator = easing
        anim.addUpdateListener {
            viewport.centerAt(start, target, it.animatedFraction)
            viewportChanged()
            if (it.animatedFraction >= 1f) presetZoom = null
        }
        anim.start()
    }

    private fun viewportChanged() {
        if (lastZoomPercent != zoomPercent) {
            lastZoomPercent = zoomPercent
            onZoomChanged?.invoke(zoomPercent)
        }
        onViewportChanged?.invoke()
        invalidate()
    }

    private fun pageX(viewX: Float) = (viewX - panX) / zoom
    private fun pageY(viewY: Float) = (viewY - panY) / zoom

    // ---- 视口变换公开(④框选遮罩 overlay 与本视图同 bounds,坐标互通) ----

    /** 视口坐标 → 页坐标 */
    fun viewToPage(viewX: Float, viewY: Float): Pair<Float, Float> = pageX(viewX) to pageY(viewY)

    /** 页坐标 → 视口坐标 */
    fun pageToView(px: Float, py: Float): Pair<Float, Float> = (px * zoom + panX) to (py * zoom + panY)

    /** 页面矩形在视口中的投影(视口坐标;可能越出本视图 bounds) */
    fun pageBoundsView(): RectF = RectF(panX, panY, panX + pageWidthPx * zoom, panY + pageHeightPx * zoom)

    // ---------------- 输入 ----------------

    @SuppressLint("ClickableViewAccessibility")
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        // 通路:device-mi PenInputPort 首览(防误掌/按键/诊断流水)
        if (inputInterceptor?.invoke(event) == true) return true
        return super.dispatchTouchEvent(event)
    }

    override fun onHoverEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_MOVE, MotionEvent.ACTION_HOVER_ENTER -> {
                val tool = event.getToolType(0)
                if (tool == MotionEvent.TOOL_TYPE_STYLUS || tool == MotionEvent.TOOL_TYPE_ERASER) {
                    stylusSeen = true
                    return true
                }
            }
        }
        return super.onHoverEvent(event)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val c = controller
        when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_MOVE, MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_EXIT ->
                return onHoverEvent(event)
        }
        val pointerTool = event.getToolType(0)
        val inkIndex = event.findPointerIndex(inkPointerId)
        val selectionIndex = event.findPointerIndex(selectionPointerId)
        if (pointerTool == MotionEvent.TOOL_TYPE_STYLUS || pointerTool == MotionEvent.TOOL_TYPE_ERASER) {
            runCatching { predictor?.record(event) }
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (isWriting()) cancelInk(c)
                clearSpecialInput(c, cancel = true)
                resetPenHold()
                stopNavigation()
                zoomEndDebounce.reset()
                val tool = pointerTool
                if (readingMode) {
                    startNavigation(event)
                    return true
                }
                if (tool == MotionEvent.TOOL_TYPE_STYLUS || tool == MotionEvent.TOOL_TYPE_ERASER) {
                    stylusSeen = true
                    val raw = collectRaw(event)
                    if (routeSpecialDown(event, c, raw)) return true
                    beginInk(c, event.getPointerId(0), raw, inverted = tool == MotionEvent.TOOL_TYPE_ERASER)
                    return true
                }
                // 手指:控制柄/已选区/图片与文字点按优先;其他区域在连接笔后仅导航。
                if (routeSpecialDown(event, c, collectRaw(event))) {
                    return true
                }
                // 无笔时保留纸内单指书写；纸外留白和两侧窄带仍能导航。
                val edge = pageEdgeAt(event.x, width.toFloat(), 32f * density)
                val outside = pageX(event.x) !in 0f..pageWidthPx || pageY(event.y) !in 0f..pageHeightPx
                if (stylusSeen || c == null || edge != null || outside) {
                    startNavigation(event, if (stylusSeen || outside || c == null) null else edge)
                } else {
                    beginInk(c, event.getPointerId(0), collectRaw(event), fixed = true)
                }
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP -> {
                stopNavigation()
                val added = event.actionIndex
                val newTool = event.getToolType(added)
                val nibDown = event.actionMasked == MotionEvent.ACTION_POINTER_DOWN &&
                    (newTool == MotionEvent.TOOL_TYPE_STYLUS || newTool == MotionEvent.TOOL_TYPE_ERASER)
                // 接触顺序不决定所有权。套索和变换跟随最初的笔尖，掌缘增减不能中断它们。
                if (selectionIndex >= 0 && event.getToolType(selectionIndex) != MotionEvent.TOOL_TYPE_FINGER) {
                    if (event.actionMasked == MotionEvent.ACTION_POINTER_UP && selectionIndex == event.actionIndex) {
                        clearSpecialInput(c, cancel = event.flags and MotionEvent.FLAG_CANCELED != 0)
                    }
                    return true
                }
                if (fingerDrawing && event.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
                    cancelInk(c)   // 双指:取消手指书写,转入缩放
                }
                if (event.actionMasked == MotionEvent.ACTION_POINTER_UP && inkIndex == event.actionIndex && c?.drawing == true) {
                    finishInk(c, event, inkIndex)
                    return true
                }
                if (event.actionMasked == MotionEvent.ACTION_POINTER_DOWN) clearSpecialInput(c, cancel = true)
                if (cardDragActive && event.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
                    cardDragActive = false
                    cardDownId = null
                    c?.cancelCardDrag()
                }
                if (imageDragActive && event.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
                    imageDragActive = false
                    c?.cancelImageDrag()
                }
                if (nibDown && !readingMode && !isWriting()) {
                    stylusSeen = true
                    val raw = collectRaw(event, added)
                    if (!routeSpecialDown(event, c, raw, added)) {
                        beginInk(c, event.getPointerId(added), raw, inverted = newTool == MotionEvent.TOOL_TYPE_ERASER)
                    }
                    return true
                }
                // Palm contacts cannot pan, zoom or arm a turn while a stylus owns the stream.
                if (isWriting() || (0 until event.pointerCount).any { event.getToolType(it) != MotionEvent.TOOL_TYPE_FINGER }) return true
                if (event.actionMasked == MotionEvent.ACTION_POINTER_DOWN && event.pointerCount == 2) {
                    navigationActive = true
                    updatePinch(event)
                } else if (event.actionMasked == MotionEvent.ACTION_POINTER_UP && event.pointerCount == 2) {
                    navigationActive = true
                    zoomEndDebounce.onScaleEnd(event.eventTime)
                    val remaining = 1 - event.actionIndex
                    lastPanX = event.getX(remaining)
                    lastPanY = event.getY(remaining)
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (selectionPointerId != MotionEvent.INVALID_POINTER_ID && selectionIndex < 0) {
                    clearSpecialInput(c, cancel = true)
                    return true
                }
                when {
                    transformActive != null && c != null -> {
                        val t = c.selectionTransformSnapshot()
                        if (t != null) {
                            val px = pageX(event.getX(selectionIndex)); val py = pageY(event.getY(selectionIndex))
                            if (transformActive == SelectionHandle.ROTATE) {
                                val angle = ElementGeom.angleDeg(t.pivotX, t.pivotY, px, py)
                                c.moveSelectionTransform(1f, angle - transformStartAngle)
                            } else {
                                val distance = hypot(px - t.pivotX, py - t.pivotY)
                                c.moveSelectionTransform(
                                    distance / transformStartDistance.coerceAtLeast(1f),
                                    0f,
                                    10f * resources.displayMetrics.density / zoom,
                                )
                            }
                        }
                        return true
                    }
                    cardDragActive && c != null -> {
                        c.moveCardDrag(pageX(event.x) - cardAnchorX, pageY(event.y) - cardAnchorY)
                        return true
                    }
                    imageDragActive && c != null -> {
                        c.moveImageDrag(pageX(event.x) - imageAnchorX, pageY(event.y) - imageAnchorY)
                        return true
                    }
                    lassoStrokeActive && c != null -> {
                        val batch = collectRaw(event, selectionIndex).map(::toPage)
                        batch.forEach { c.extendLasso(it) }
                        return true
                    }
                    dragActive && c != null -> {
                        c.moveSelectionDrag(
                            pageX(event.getX(selectionIndex)) - dragAnchorX,
                            pageY(event.getY(selectionIndex)) - dragAnchorY,
                            10f * resources.displayMetrics.density / zoom,
                        )
                        return true
                    }
                    c?.drawing == true && inkIndex >= 0 -> {
                        val batch = writingPoints(event, inkIndex)
                        val tool = c.activeTool.tool
                        val tail = if (fingerDrawing || event.pointerCount > 1 || tool.isPen || tool == InkTool.ERASER) {
                            emptyList()
                        } else {
                            predictTail(event)
                        }
                        c.extendStroke(batch, tail)
                        if (movedPastPenHoldAnchor(batch)) {
                            c.resumePenStroke()
                            penHoldAnchor = batch.last()
                            penHoldPointCount = c.confirmedPoints?.size ?: 0
                            if (penHoldDueAt == 0L) postDelayed(previewPenHold, PEN_HOLD_DELAY_MS)
                            penHoldDueAt = SystemClock.uptimeMillis() + PEN_HOLD_DELAY_MS
                        }
                        pushFrontBatch(batch)
                    }
                    navigationActive && event.pointerCount == 2 -> updatePinch(event)
                    navigationActive && event.pointerCount == 1 -> moveNavigation(event)
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                when {
                    navigationActive -> {
                        val appending = pageSwipe.appending
                        val turn = if ((event.flags and MotionEvent.FLAG_CANCELED) == 0) {
                            pageSwipe.release(event.x, event.y)
                        } else null
                        stopNavigation()
                        when (turn) {
                            PageTurn.PREVIOUS -> if (canTurnPrevious) onPreviousPage?.invoke()
                            PageTurn.NEXT -> {
                                if (!appending && canTurnNext) onNextPage?.invoke()
                                else if (appending && !canTurnNext) onNextPageAtEnd?.invoke()
                            }
                            null -> Unit
                        }
                    }
                    selectionPointerId != MotionEvent.INVALID_POINTER_ID ->
                        clearSpecialInput(c, cancel = selectionIndex < 0 || event.flags and MotionEvent.FLAG_CANCELED != 0)
                    cardDragActive -> {
                        cardDragActive = false
                        // 未移动的短按 = 展开/收起卡
                        val downId = cardDownId
                        if (downId != null && event.eventTime - cardDownAt < 400 &&
                            c?.cardDragOffset()?.second == (0f to 0f)
                        ) {
                            if (!expandedCards.add(downId)) expandedCards.remove(downId)
                            c?.cancelCardDrag()
                            invalidate()
                        } else {
                            c?.endCardDrag()
                        }
                        cardDownId = null
                    }
                    imageDragActive -> {
                        imageDragActive = false
                        c?.endImageDrag()   // 未位移(<1px)在 controller 内视为无记录
                    }
                    c?.drawing == true && inkIndex == event.actionIndex -> finishInk(c, event, inkIndex)
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                resetPenHold()
                stopNavigation()
                clearSpecialInput(c, cancel = true)
                if (isWriting()) cancelInk(c)
                if (cardDragActive) {
                    cardDragActive = false
                    cardDownId = null
                    c?.cancelCardDrag()
                }
                if (imageDragActive) {
                    imageDragActive = false
                    c?.cancelImageDrag()
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun clearSpecialInput(c: InkController?, cancel: Boolean) {
        selectionPointerId = MotionEvent.INVALID_POINTER_ID
        if (transformActive != null) {
            transformActive = null
            if (cancel) c?.cancelSelectionTransform() else c?.endSelectionTransform()
        }
        if (lassoStrokeActive) {
            lassoStrokeActive = false
            if (cancel) c?.cancelLasso() else c?.endLasso()
        }
        if (dragActive) {
            dragActive = false
            if (cancel) c?.cancelSelectionDrag() else c?.endSelectionDrag()
        }
    }

    private fun startNavigation(event: MotionEvent, edge: PageEdge? = null) {
        navigationActive = true
        lastPanX = event.x
        lastPanY = event.y
        if (event.getToolType(0) != MotionEvent.TOOL_TYPE_FINGER) return
        val next = edge != PageEdge.LEFT && viewport.canStartTurn(previous = false)
        pageSwipe.start(
            event.x, event.y, width.toFloat(),
            allowPrevious = edge != PageEdge.RIGHT && viewport.canStartTurn(previous = true) && canTurnPrevious,
            allowNext = next && canTurnNext,
            appendAtEnd = next && !canTurnNext && onNextPageAtEnd != null,
        )
    }

    private fun stopNavigation() {
        presetZoom?.cancel()
        presetZoom = null
        if (navigationActive) onPagePull?.invoke(0f)
        navigationActive = false
        pageSwipe.reset()
        lastSpan = 0f
    }

    private fun moveNavigation(event: MotionEvent) {
        val dx = event.x - lastPanX
        val dy = event.y - lastPanY
        lastPanX = event.x
        lastPanY = event.y
        if (zoomEndDebounce.shouldSuppressPan(event.eventTime)) return
        val wasPulling = pageSwipe.progress != 0f
        if (pageSwipe.consume(event.x, event.y)) {
            onPagePull?.invoke(pageSwipe.progress)
        } else {
            if (wasPulling) onPagePull?.invoke(0f)
            if (viewport.pan(dx, dy)) viewportChanged()
        }
    }

    /** Track translation and scaling together. A pair moving in parallel pans at constant zoom. */
    private fun updatePinch(event: MotionEvent) {
        val x = (event.getX(0) + event.getX(1)) * 0.5f
        val y = (event.getY(0) + event.getY(1)) * 0.5f
        val span = hypot(event.getX(1) - event.getX(0), event.getY(1) - event.getY(0))
        if (lastSpan > 0f) {
            val ratio = if (minOf(lastSpan, span) >= touchSlop) span / lastSpan else 1f
            if (viewport.transform(lastPanX, lastPanY, x, y, ratio)) viewportChanged()
        }
        lastPanX = x
        lastPanY = y
        lastSpan = span
    }

    /**
     * 控制柄 → 套索 → 已选区 → 手指单选。普通书写时笔在图片/文字上直接写字，
     * 不再进入旧的独立拖动；手指点按图片/文字则选中并开启变换套件。
     */
    private fun routeSpecialDown(event: MotionEvent, c: InkController?, raw: List<InkPoint>, index: Int = 0): Boolean {
        if (c == null) return false
        val tool = event.getToolType(index)
        if (isEraserInput(c, tool)) return false
        val px = pageX(event.getX(index)); val py = pageY(event.getY(index))
        val handle = c.hitSelectionHandle(px, py, 24f * resources.displayMetrics.density / zoom, 48f * resources.displayMetrics.density / zoom)
        if (handle != null && c.beginSelectionTransform(handle)) {
            selectionPointerId = event.getPointerId(index)
            transformActive = handle
            val t = c.selectionTransformSnapshot()!!
            transformStartDistance = hypot(px - t.pivotX, py - t.pivotY).coerceAtLeast(1f)
            transformStartAngle = ElementGeom.angleDeg(t.pivotX, t.pivotY, px, py)
            return true
        }
        val hold = holdActionProvider?.invoke()
        if (c.lassoArmed || hold == InkAction.LASO) {
            c.beginLasso(toPage(raw.first()))
            selectionPointerId = event.getPointerId(index)
            lassoStrokeActive = true
            return true
        }
        val stylus = tool == MotionEvent.TOOL_TYPE_STYLUS || tool == MotionEvent.TOOL_TYPE_ERASER
        if (stylus) {
            val onCard = c.page.cards.any { AnnotationCardRenderer.hit(it, px, py, it.id in expandedCards) }
            val onImage = c.page.images.any { ImageElementRenderer.hit(it, px, py) }
            val onMedia = c.page.media.any { ElementGeom.contains(it, px, py) }
            if (onCard || onImage || onMedia) {
                c.clearSelection()
                return false
            }
        }
        if (c.hitSelection(px, py)) {
            c.beginSelectionDrag(px, py)
            selectionPointerId = event.getPointerId(index)
            dragActive = true
            dragAnchorX = px; dragAnchorY = py
            return true
        }
        if (!stylus && c.selectElementAt(px, py, skipPdfBackdrop = true) != null) {
            c.beginSelectionDrag(px, py)
            selectionPointerId = event.getPointerId(index)
            dragActive = true
            dragAnchorX = px; dragAnchorY = py
            return true
        }
        return false
    }

    private fun isEraserInput(c: InkController, toolType: Int): Boolean {
        if (toolType == MotionEvent.TOOL_TYPE_ERASER) return true
        val hold = holdActionProvider?.invoke()
        if (c.lassoArmed || hold == InkAction.LASO) return false
        return c.tool.tool == InkTool.ERASER || c.oneShotEraser || hold == InkAction.TEMP_ERASER
    }

    private fun beginInk(c: InkController?, pointerId: Int, raw: List<InkPoint>, fixed: Boolean = false, inverted: Boolean = false) {
        if (c == null) return
        inkPointerId = pointerId
        fingerDrawing = fixed
        // 工具覆盖:倒置橡皮 > 按住修饰(临时橡皮)> 一次性临时橡皮(改绑到单击类触发)
        val hold = holdActionProvider?.invoke()
        val override: ToolConfig? = when {
            inverted -> ToolConfig(tool = InkTool.ERASER, baseWidthMm = c.eraserWidthMm)
            hold == InkAction.TEMP_ERASER || c.consumeOneShotEraser() ->
                ToolConfig(tool = InkTool.ERASER, baseWidthMm = c.eraserWidthMm)
            else -> null
        }
        val batch = if (fixed) raw.map { fixedPressure(toPage(it)) } else raw.map(::toPage)
        val erasing = (override ?: c.tool).tool == InkTool.ERASER
        c.beginStroke(batch.first(), override, if (erasing) RenderedEraserHitTester(mmToPx) else null, stylus = !fixed)
        if (batch.size > 1) c.extendStroke(batch.subList(1, batch.size))
        if (c.contactTaper && penHoldActions.isNotEmpty()) penHoldAnchor = batch.last()
        beginFrontStroke(batch, c)
        postInvalidateOnAnimation()
    }

    private fun finishInk(c: InkController, event: MotionEvent, index: Int) {
        if ((event.flags and MotionEvent.FLAG_CANCELED) != 0) {
            cancelInk(c)
            return
        }
        val batch = writingPoints(event, index)
        val confirmed = c.confirmedPoints ?: return
        val history = batch.subList(0, batch.lastIndex)
        if (c.hasHeldShape && movedPastPenHoldAnchor(history)) c.resumePenStroke()
        resetPenHold()
        val keepRelease = !c.contactTaper || StylusLift.keepRelease(confirmed, history, batch.last())
        val accepted = if (keepRelease) batch else history
        if (accepted.isNotEmpty()) pushFrontBatch(accepted)
        c.extendStroke(accepted)
        c.endStroke()
        inkPointerId = MotionEvent.INVALID_POINTER_ID
        fingerDrawing = false
        if (frontTrace != null) {
            frontTrace = null
            scheduleFrontCommit()
        }
    }

    private fun cancelInk(c: InkController?) {
        resetPenHold()
        c?.cancelStroke()
        inkPointerId = MotionEvent.INVALID_POINTER_ID
        fingerDrawing = false
        cancelFrontStroke()
    }

    private fun movedPastPenHoldAnchor(batch: List<InkPoint>): Boolean {
        val anchor = penHoldAnchor ?: return false
        val slop = 3f * resources.displayMetrics.density / zoom
        return batch.any { hypot(it.x - anchor.x, it.y - anchor.y) > slop }
    }

    private fun checkPenHold() {
        if (penHoldAnchor == null) return
        val remaining = penHoldDueAt - SystemClock.uptimeMillis()
        if (remaining > 0L) {
            postDelayed(previewPenHold, remaining)
            return
        }
        penHoldDueAt = 0L
        val c = controller ?: return
        val minimumSize = maxOf(6f * mmToPx, 24f * resources.displayMetrics.density / zoom)
        if (c.previewPenHold(penHoldActions, penHoldPointCount, minimumSize) && frontTrace != null) {
            cancelFrontStroke()
        }
    }

    private fun resetPenHold() {
        if (penHoldAnchor == null) return
        removeCallbacks(previewPenHold)
        penHoldAnchor = null
        penHoldPointCount = 0
        penHoldDueAt = 0L
    }

    private fun isWriting(): Boolean = controller?.drawing == true

    /** 手指书写:固定压感(降级矩阵:手指 = 固定笔宽) */
    private fun fixedPressure(p: InkPoint) = p.copy(pressure = 0.5f)

    private fun toPage(p: InkPoint) = p.copy(x = pageX(p.x), y = pageY(p.y))

    /** 批次点展开(PEN-ADAPTATION §3.3):历史点 + 当前点,时间序(视口坐标) */
    private fun collectRaw(event: MotionEvent, pointer: Int = 0): List<InkPoint> {
        val out = ArrayList<InkPoint>(event.historySize + 1)
        for (h in 0 until event.historySize) {
            out.add(
                InkPoint(
                    event.getHistoricalX(pointer, h), event.getHistoricalY(pointer, h),
                    event.getHistoricalPressure(pointer, h).coerceIn(0f, 1f),
                    event.getHistoricalAxisValue(MotionEvent.AXIS_TILT, pointer, h),
                    event.getHistoricalAxisValue(MotionEvent.AXIS_ORIENTATION, pointer, h),
                    event.getHistoricalEventTime(h),
                )
            )
        }
        out.add(
            InkPoint(
                event.getX(pointer), event.getY(pointer),
                event.getPressure(pointer).coerceIn(0f, 1f),
                event.getAxisValue(MotionEvent.AXIS_TILT, pointer),
                event.getAxisValue(MotionEvent.AXIS_ORIENTATION, pointer),
                event.eventTime,
            )
        )
        return out
    }

    private fun predictTail(event: MotionEvent): List<InkPoint> {
        val predicted = runCatching { predictor?.predict() }.getOrNull() ?: return emptyList()
        return try {
            if (predicted.eventTime <= event.eventTime) emptyList() else listOf(
                InkPoint(pageX(predicted.x), pageY(predicted.y), predicted.pressure.coerceIn(0f, 1f),
                    0f, 0f, predicted.eventTime)
            )
        } finally {
            predicted.recycle()
        }
    }

    private fun writingPoints(event: MotionEvent, pointer: Int) = collectRaw(event, pointer).map {
        val p = toPage(it)
        if (fingerDrawing) fixedPressure(p) else p
    }

    // ---------------- 绘制 ----------------

    private val strokePaint = Paint()

    private val backdropPaint = Paint()

    private val paperPaint = Paint()
    private val paperShadowPaint = Paint().apply { color = 0x0D000000; style = Paint.Style.FILL }
    private val framePaint = Paint().apply { color = paperFrameColor; style = Paint.Style.STROKE; strokeWidth = 1f }
    private val eraserRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    /** 主题应用到纸面与选区。 */
    private fun applyPaperTheme() {
        if (darkTheme) {
            paperColor = 0xFF16171A.toInt()
            backdropColor = 0xFF0D0E10.toInt()
            paperFrameColor = 0x2EECEEF0
            framePaint.color = paperFrameColor
            lassoPaint.color = 0xFF5B92FF.toInt()
            selectionBoxPaint.color = 0xA65B92FF.toInt()
            selectionHaloPaint.color = 0x245B92FF
            selectionGuidePaint.color = 0xC25B92FF.toInt()
            selectionUnderlayPaint.color = 0x8A16171A.toInt()
            handleFillPaint.color = 0xFF1F2126.toInt()
            handleStrokePaint.color = 0xFF5B92FF.toInt()
            handleHaloPaint.color = 0x185B92FF
            handleDetailPaint.color = 0xB35B92FF.toInt()
        } else {
            paperColor = 0xFFFFFFFF.toInt()
            backdropColor = 0xFFEFEFF2.toInt()
            paperFrameColor = 0x1A18191B
            framePaint.color = paperFrameColor
            lassoPaint.color = 0xFF2563EB.toInt()
            selectionBoxPaint.color = 0xA62563EB.toInt()
            selectionHaloPaint.color = 0x242563EB
            selectionGuidePaint.color = 0xC22563EB.toInt()
            selectionUnderlayPaint.color = 0xB8FFFFFF.toInt()
            handleFillPaint.color = 0xFFFFFFFF.toInt()
            handleStrokePaint.color = 0xFF2563EB.toInt()
            handleHaloPaint.color = 0x102563EB
            handleDetailPaint.color = 0x992563EB.toInt()
        }
    }

    private fun hasPdfBackdrop(c: InkController?): Boolean =
        preservePdfInkColors && c?.page?.images?.any { it.isPdfBackdrop() } == true

    /** 显示色映射:暗色纸面下抬升深墨，PDF 原色底图使用墨色原值。 */
    private fun displayColor(c: Long, liftInk: Boolean): Long {
        if (!liftInk) return c
        when (c) {
            0xFF23221E -> return 0xFFE8E6E0
            0xFF18191B -> return 0xFFECEEF0
            0xFFD2483C -> return 0xFFE06558
            0xFF3B5BEC -> return 0xFF5B92FF
            0xFF2563EB -> return 0xFF5B92FF
        }
        val r = ((c shr 16) and 0xFF) / 255f
        val g = ((c shr 8) and 0xFF) / 255f
        val b = (c and 0xFF) / 255f
        val luminance = 0.2126f * r + 0.7152f * g + 0.0722f * b
        if (luminance >= 0.34f) return c
        val lift = ((0.34f - luminance) / 0.34f).coerceIn(0f, 1f) * 0.72f
        fun channel(v: Float): Long = ((v + (1f - v) * lift) * 255f).toInt().coerceIn(0, 255).toLong()
        return (c and 0xFF000000) or (channel(r) shl 16) or (channel(g) shl 8) or channel(b)
    }
    private val lassoPaint = Paint().apply {
        color = 0xFF2563EB.toInt(); style = Paint.Style.STROKE; isAntiAlias = true
    }
    private val selectionBoxPaint = Paint().apply {
        color = 0x802563EB.toInt(); style = Paint.Style.STROKE; isAntiAlias = true
    }
    private val selectionHaloPaint = Paint().apply {
        color = 0x242563EB; style = Paint.Style.FILL; isAntiAlias = true
    }
    private val selectionUnderlayPaint = Paint().apply {
        color = 0xB8FFFFFF.toInt(); style = Paint.Style.STROKE; isAntiAlias = true
    }
    private val handleFillPaint = Paint().apply {
        color = 0xFFFFFFFF.toInt(); style = Paint.Style.FILL; isAntiAlias = true
    }
    private val handleStrokePaint = Paint().apply {
        color = 0xFF2563EB.toInt(); style = Paint.Style.STROKE; isAntiAlias = true
        strokeCap = Paint.Cap.ROUND
    }
    private val handleShadowPaint = Paint().apply {
        color = 0x1418191B; style = Paint.Style.FILL; isAntiAlias = true
    }
    private val handleHaloPaint = Paint().apply {
        color = 0x102563EB; style = Paint.Style.FILL; isAntiAlias = true
    }
    private val handleDetailPaint = Paint().apply {
        color = 0x992563EB.toInt(); style = Paint.Style.FILL; isAntiAlias = true
    }
    private val selectionGuidePaint = Paint().apply {
        color = 0xB82563EB.toInt(); style = Paint.Style.STROKE; isAntiAlias = true
        strokeCap = Paint.Cap.ROUND
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val c = controller
        // 注意:Compose interop 传入的 canvas 不保证裁剪到自身 bounds,
        // 禁用 drawColor(整画布),必须按自身尺寸显式画矩形;且整体再裁剪一次
        // 到自身 bounds,杜绝任何绘制越界(顶栏/状态条)。
        canvas.save()
        canvas.clipRect(0f, 0f, width.toFloat(), height.toFloat())
        backdropPaint.reset()
        backdropPaint.color = backdropColor
        backdropPaint.style = Paint.Style.FILL
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), backdropPaint)

        // 纸页悬浮:极轻的 2px 偏移底影先落在桌面上,随后纸面填充盖住内叠部分,
        // 只在纸沿外侧留下一层柔和层次,让纯白纸从 #EFEFF2 桌面自然浮起(仅亮色)。
        if (!darkTheme) {
            val sx = panX + 2f
            val sy = panY + 2f
            canvas.drawRect(sx, sy, sx + pageWidthPx * zoom, sy + pageHeightPx * zoom, paperShadowPaint)
        }

        canvas.save()
        canvas.translate(panX, panY)
        canvas.scale(zoom, zoom)
        canvas.clipRect(0f, 0f, pageWidthPx, pageHeightPx)

        paperPaint.reset()
        val pdfBackdrop = darkTheme && hasPdfBackdrop(c)
        val editorPaper = when {
            pdfBackdrop -> android.graphics.Color.WHITE
            darkTheme -> editorDarkPaperColor ?: paperColor
            else -> paperColor
        }
        paperPaint.color = editorPaper
        paperPaint.style = Paint.Style.FILL
        canvas.drawRect(0f, 0f, pageWidthPx, pageHeightPx, paperPaint)
        PaperRenderer.draw(canvas, paperStyle, pageWidthPx, pageHeightPx, editorPaper, opacity = editorPaperPatternOpacity)

        val liftInk = darkTheme && !pdfBackdrop
        if (c != null) {
            val key = c.renderStamp
            if (key != committedKey) rebuildCommitted(c, key, liftInk)
        }
        if (c != null) canvas.drawPicture(committed)

        // 图片拖动预览:拖动中的图片不在 committed 缓存里(rebuildCommitted 已摘除),
        // 单独带偏移重画,跟随手指(页坐标偏移,随视口缩放生效)
        if (c != null) {
            val (imgDragId, imgDragOff) = c.imageDragOffset() ?: (null to (0f to 0f))
            if (imgDragId != null) {
                val img = c.page.images.firstOrNull { it.id == imgDragId }
                if (img != null) {
                    ImageElementRenderer.draw(canvas, img, imageDir, imgDragOff.first, imgDragOff.second)
                }
            }
        }

        // 旧独立卡片拖动仍由预览承载；普通卡片与图片/笔迹一起在 committed 中按全局层序绘制。
        if (c != null) {
            val (dragId, dragOff) = c.cardDragOffset() ?: (null to (0f to 0f))
            val card = c.page.cards.firstOrNull { it.id == dragId }
            if (card != null) {
                AnnotationCardRenderer.draw(canvas, card, darkTheme, card.id in expandedCards, dragOff.first, dragOff.second)
            }
        }

        if (c != null) {
            drawSelection(canvas, c, liftInk)
            drawSelectionGuides(canvas, c)
        }

        if (frontTrace != null && c?.drawing != true) cancelFrontStroke()
        if (frontTrace == null && c != null) drawActiveInk(canvas, c, liftInk)
        canvas.restore()

        // 以下屏幕空间元素裁剪到自身 bounds(interop canvas 不保证裁剪,防越界盖 chrome)
        canvas.save()
        canvas.clipRect(0f, 0f, width.toFloat(), height.toFloat())

        // 纸面细边(纸感优先:纸不可动)
        canvas.drawRect(panX, panY, panX + pageWidthPx * zoom, panY + pageHeightPx * zoom, framePaint)

        if (c != null && !readingMode) drawEraserContactRing(canvas, c)
        canvas.restore()
        canvas.restore() // 整体 bounds 裁剪(见 onDraw 开头)
    }

    private fun drawEraserContactRing(canvas: Canvas, c: InkController) {
        if (c.activeTool.tool != InkTool.ERASER) return
        val contact = c.confirmedPoints?.lastOrNull() ?: return
        canvas.clipRect(panX, panY, panX + pageWidthPx * zoom, panY + pageHeightPx * zoom)
        val x = contact.x * zoom + panX
        val y = contact.y * zoom + panY
        val radius = c.activeTool.baseWidthMm * mmToPx * zoom / 2f
        val density = resources.displayMetrics.density
        eraserRingPaint.color = 0xD9545862.toInt()
        eraserRingPaint.strokeWidth = minOf(2.2f * density, 1.25f * radius)
        canvas.drawCircle(x, y, radius, eraserRingPaint)
        eraserRingPaint.color = android.graphics.Color.WHITE
        eraserRingPaint.strokeWidth = minOf(1.3f * density, 0.75f * radius)
        canvas.drawCircle(x, y, radius, eraserRingPaint)
    }

    /** 已确认的页坐标轨迹，只为新到的采样构建轮廓。 */
    private var livePoints: List<InkPoint>? = null
    private var liveCount = 0
    private var liveTrace: PenTrace? = null
    private val livePath = Path()
    private fun drawActiveInk(canvas: Canvas, c: InkController, liftInk: Boolean) {
        val points = c.confirmedPoints
        if (points == null || !c.activeTool.tool.isPen || c.hasHeldShape) {
            livePoints = null
            liveTrace = null
            livePath.rewind()
            if (c.activeTool.tool != InkTool.ERASER) {
                c.activeSnapshot()?.let { canvas.drawPath(StrokeRenderer.buildPath(it, mmToPx), paintFor(it.color, it.tool, liftInk)) }
            }
            return
        }
        val tool = c.activeTool
        if (livePoints !== points) {
            livePoints = points
            liveCount = 0
            livePath.rewind()
            liveTrace = PenTrace(tool.tool, tool.baseWidthMm, mmToPx, tool.pressureGamma, c.contactTaper)
        }
        val trace = checkNotNull(liveTrace)
        while (liveCount < points.size) trace.append(livePath, points[liveCount++])
        canvas.drawPath(livePath, paintFor(tool.color, tool.tool, liftInk))
    }

    /** 选中元素统一应用组变换；控制柄在相同坐标系绘制，半径按视口和缩放补偿。 */
    private fun drawSelection(canvas: Canvas, c: InkController, liftInk: Boolean) {
        val t = c.selectionTransformSnapshot()
        if (t != null) {
            canvas.save()
            canvas.translate(t.dx, t.dy)
            canvas.rotate(t.rotationDeg, t.pivotX, t.pivotY)
            canvas.scale(t.scale, t.scale, t.pivotX, t.pivotY)
            for (element in c.page.orderedElements()) {
                if (!c.isSelected(element.ref)) continue
                drawElement(canvas, element, liftInk, halo = true)
            }
            val b = t.box
            val pad = 10f
            val visualScale = zoom * t.scale
            val density = resources.displayMetrics.density
            val left = b.l - pad; val top = b.t - pad
            val right = b.r + pad; val bottom = b.b + pad
            selectionUnderlayPaint.strokeWidth = 3f * density / visualScale
            canvas.drawRect(left, top, right, bottom, selectionUnderlayPaint)
            selectionBoxPaint.strokeWidth = 1.1f * density / visualScale
            selectionBoxPaint.pathEffect = DashPathEffect(floatArrayOf(8f / visualScale, 6f / visualScale), 0f)
            canvas.drawRect(left, top, right, bottom, selectionBoxPaint)

            val rotateX = (left + right) / 2f
            val rotateY = top - 48f * density / visualScale
            selectionBoxPaint.pathEffect = null
            selectionUnderlayPaint.strokeWidth = 3f * density / visualScale
            canvas.drawLine(rotateX, top, rotateX, rotateY, selectionUnderlayPaint)
            selectionBoxPaint.strokeWidth = 1.1f * density / visualScale
            canvas.drawLine(rotateX, top, rotateX, rotateY, selectionBoxPaint)

            handleStrokePaint.strokeWidth = 1.5f * density / visualScale
            val cornerRadius = 6.5f * density / visualScale
            listOf(left to top, right to top, right to bottom, left to bottom).forEach { (x, y) ->
                drawTransformHandle(canvas, x, y, cornerRadius, visualScale)
            }
            drawTransformHandle(
                canvas, rotateX, rotateY, 9f * density / visualScale, visualScale, rotation = true,
            )
            canvas.restore()
        }
        val loop = c.lassoLoopSnapshot()
        if (loop.isNotEmpty()) {
            val path = Path()
            loop.forEachIndexed { i, pt ->
                if (i == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
            }
            path.close()
            lassoPaint.strokeWidth = 2f / zoom
            lassoPaint.pathEffect = DashPathEffect(floatArrayOf(12f / zoom, 9f / zoom), 0f)
            canvas.drawPath(path, lassoPaint)
        }
    }

    private fun drawSelectionGuides(canvas: Canvas, c: InkController) {
        val guides = c.selectionGuidesSnapshot()
        if (guides.isEmpty()) return
        val visualScale = zoom
        val density = resources.displayMetrics.density
        selectionGuidePaint.strokeWidth = 1.15f * density / visualScale
        selectionGuidePaint.pathEffect = DashPathEffect(
            floatArrayOf(7f * density / visualScale, 5f * density / visualScale), 0f,
        )
        guides.forEach { guide ->
            if (guide.vertical) {
                canvas.drawLine(guide.position, guide.start, guide.position, guide.end, selectionGuidePaint)
            } else {
                canvas.drawLine(guide.start, guide.position, guide.end, guide.position, selectionGuidePaint)
            }
        }
        selectionGuidePaint.pathEffect = null
    }

    private fun drawTransformHandle(
        canvas: Canvas,
        x: Float,
        y: Float,
        radius: Float,
        visualScale: Float,
        rotation: Boolean = false,
    ) {
        val density = resources.displayMetrics.density
        canvas.drawCircle(x, y, radius + 3f * density / visualScale, handleHaloPaint)
        canvas.drawCircle(x, y + 1.2f * density / visualScale, radius + 0.8f * density / visualScale, handleShadowPaint)
        canvas.drawCircle(x, y, radius, handleFillPaint)
        canvas.drawCircle(x, y, radius, handleStrokePaint)
        if (rotation) {
            drawRotationGlyph(canvas, x, y, radius * 0.48f, visualScale)
        } else {
            canvas.drawCircle(x, y, 1.1f * density / visualScale, handleDetailPaint)
        }
    }

    /** 旋转钮内部的环形箭头；与选框共用当前页坐标和视觉缩放补偿。 */
    private fun drawRotationGlyph(canvas: Canvas, x: Float, y: Float, radius: Float, visualScale: Float) {
        val density = resources.displayMetrics.density
        handleStrokePaint.strokeWidth = 1.35f * density / visualScale
        canvas.drawArc(RectF(x - radius, y - radius, x + radius, y + radius), -60f, 285f, false, handleStrokePaint)
        val end = Math.toRadians(225.0)
        val ex = x + radius * kotlin.math.cos(end).toFloat()
        val ey = y + radius * kotlin.math.sin(end).toFloat()
        val wing = 2.6f * density / visualScale
        for (angle in listOf(20.0, 170.0)) {
            val rad = Math.toRadians(angle)
            canvas.drawLine(
                ex, ey,
                ex + wing * kotlin.math.cos(rad).toFloat(),
                ey + wing * kotlin.math.sin(rad).toFloat(),
                handleStrokePaint,
            )
        }
    }

    private fun drawElement(
        canvas: Canvas,
        element: PageElement,
        liftInk: Boolean,
        halo: Boolean = false,
    ) {
        when (element) {
            is PageElement.Image -> ImageElementRenderer.draw(
                canvas, element.value, imageDir, filterBitmap = preservePdfInkColors && element.value.isPdfBackdrop(),
            )
            is PageElement.Media -> MediaElementRenderer.draw(canvas, element.value)
            is PageElement.Ink -> {
                val path = outlines.path(element.value)
                if (halo) canvas.drawPath(path, selectionHaloPaint)
                canvas.drawPath(path, paintFor(element.value.color, element.value.tool, liftInk))
            }
            is PageElement.Card -> AnnotationCardRenderer.draw(
                canvas, element.value, darkTheme, element.value.id in expandedCards,
            )
        }
    }

    private fun rebuildCommitted(c: InkController, key: Long, liftInk: Boolean) {
        outlines.retain(c.page.strokes)
        val p = Picture()
        val canvas = p.beginRecording(kotlin.math.ceil(pageWidthPx).toInt(), kotlin.math.ceil(pageHeightPx).toInt())
        val imgDragId = c.draggingImageId()
        val cardDragId = c.cardDragOffset()?.first
        for (element in c.page.orderedElements()) {
            if (c.isSelected(element.ref)) continue
            if (element is PageElement.Ink && c.isErasedInPreview(element.value.id)) continue
            if (element is PageElement.Image && element.value.id == imgDragId) continue
            if (element is PageElement.Card && element.value.id == cardDragId) continue
            drawElement(canvas, element, liftInk)
        }
        p.endRecording()
        committed = p
        committedKey = key
    }

    private fun paintFor(color: Long, tool: InkTool, liftInk: Boolean = darkTheme): Paint = strokePaint.let {
        it.reset()
        it.color = displayColor(color, liftInk).toInt()
        it.isAntiAlias = true
        it.style = Paint.Style.FILL
        if (tool == InkTool.HIGHLIGHTER) it.alpha = (255 * 0.45f).toInt()
        it
    }

    // ---------------- 导出 ----------------

    /** 页面位图(纸+图片+全部已提交笔迹;目标宽 px,高等比) */
    fun snapshotBitmap(targetWidthPx: Int, withPaper: Boolean = true): Bitmap {
        val w = targetWidthPx
        val h = (pageHeightPx / pageWidthPx * w).toInt()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val sx = w / pageWidthPx
        canvas.scale(sx, sx)
        if (withPaper) {
            canvas.drawColor(paperColor)
            PaperRenderer.draw(canvas, paperStyle, pageWidthPx, pageHeightPx, paperColor)
        }
        val c = controller
        if (c != null) {
            for (element in c.page.orderedElements()) {
                when (element) {
                    is PageElement.Image -> ImageElementRenderer.draw(canvas, element.value, imageDir)
                    is PageElement.Media -> MediaElementRenderer.draw(canvas, element.value)
                    is PageElement.Ink -> canvas.drawPath(
                        StrokeRenderer.buildPath(element.value, mmToPx),
                        paintFor(element.value.color, element.value.tool),
                    )
                    is PageElement.Card -> AnnotationCardRenderer.draw(canvas, element.value, darkTheme, expanded = true)
                }
            }
        }
        return bmp
    }

    /** 当前页 stroke 数据(导出/切页时读取) */
    fun currentStrokes(): List<Stroke> =
        controller?.page?.strokes?.toList() ?: emptyList()
}
