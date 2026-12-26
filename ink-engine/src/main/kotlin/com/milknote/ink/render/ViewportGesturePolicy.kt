package com.milknote.ink.render

import kotlin.math.abs

/** 缩放收指后的短暂平移冷却；使用 uptime 时间戳，不调度延迟任务。 */
internal class ZoomEndDebounce(private val durationMs: Long = 120L) {
    private var suppressPanUntil = Long.MIN_VALUE

    fun onScaleEnd(nowMs: Long) {
        suppressPanUntil = nowMs + durationMs
    }

    fun shouldSuppressPan(nowMs: Long): Boolean = nowMs < suppressPanUntil

    fun reset() {
        suppressPanUntil = Long.MIN_VALUE
    }
}

internal enum class PageEdge { LEFT, RIGHT }
internal enum class PageTurn { PREVIOUS, NEXT }

internal fun pageEdgeAt(x: Float, width: Float, edgeSize: Float): PageEdge? = when {
    width <= 0f -> null
    x <= edgeSize -> PageEdge.LEFT
    x >= width - edgeSize -> PageEdge.RIGHT
    else -> null
}

/** 只接受从左右边缘向纸内、横向占主导且达到指定位移的手势。 */
internal fun edgeSwipeTurn(
    edge: PageEdge,
    startX: Float,
    startY: Float,
    endX: Float,
    endY: Float,
    minimumDistance: Float,
): PageTurn? {
    val dx = endX - startX
    val dy = endY - startY
    if (abs(dx) < minimumDistance || abs(dx) < 1.8f * abs(dy)) return null
    return when (edge) {
        PageEdge.LEFT -> if (dx > 0f) PageTurn.PREVIOUS else null
        PageEdge.RIGHT -> if (dx < 0f) PageTurn.NEXT else null
    }
}

/** A single finger owns a single gesture. Once panning starts, it cannot become a turn. */
internal class PageSwipe(private val density: Float, private val slop: Float) {
    private var originX = 0f
    private var originY = 0f
    private var previous = false
    private var next = false
    private var threshold = 0f
    private var append = false
    val appending: Boolean get() = append
    private var edge: PageEdge? = null
    var progress = 0f
        private set

    fun start(x: Float, y: Float, width: Float, allowPrevious: Boolean, allowNext: Boolean, appendAtEnd: Boolean) {
        reset()
        originX = x
        originY = y
        previous = allowPrevious
        next = allowNext || appendAtEnd
        append = appendAtEnd && !allowNext
        threshold = (width * 0.16f).coerceIn(64f * density, 112f * density)
            .coerceAtMost(width * 0.35f).coerceAtLeast(2f * slop)
    }

    /** Positive progress points to the previous page. Negative points to the next. */
    fun consume(x: Float, y: Float): Boolean {
        if (!previous && !next) return false
        val dx = x - originX
        val dy = y - originY
        if (edge == null) {
            if (maxOf(abs(dx), abs(dy)) <= slop) return true
            edge = when {
                dx > 0f && previous -> PageEdge.LEFT
                dx < 0f && next -> PageEdge.RIGHT
                else -> null
            }
        }
        val side = edge
        if (side == null || edgeSwipeTurn(side, originX, originY, x, y, 0f) == null) {
            reset()
            return false
        }
        val distance = if (side == PageEdge.RIGHT && append) threshold * 1.4f else threshold
        progress = (dx / distance).coerceIn(-1f, 1f)
        return true
    }

    fun release(x: Float, y: Float): PageTurn? {
        val turn = if (consume(x, y) && abs(progress) >= 1f) {
            if (progress > 0f) PageTurn.PREVIOUS else PageTurn.NEXT
        } else null
        reset()
        return turn
    }

    fun reset() {
        previous = false
        next = false
        append = false
        edge = null
        progress = 0f
    }
}
