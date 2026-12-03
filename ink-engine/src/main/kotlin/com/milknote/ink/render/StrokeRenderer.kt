package com.milknote.ink.render

import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.milknote.ink.model.InkPoint
import com.milknote.ink.model.InkTool
import com.milknote.ink.model.PressureGamma
import com.milknote.ink.model.Stroke
import com.milknote.ink.model.isPen
import com.milknote.ink.model.isShape
import kotlin.math.hypot

/**
 * 变宽笔迹渲染:逐点法线偏移构成闭合轮廓(上边前进 + 下边回退),
 * 压感经 S-γ 曲线映射宽度,显示宽度做 8ms EMA 平滑。
 * 荧光笔:恒宽 ×4 基准、低不透明度(alpha 由画笔侧控制)。
 * 形状(RECT/OVAL/LINE,两点 Stroke):恒定线宽轮廓(填充路径,调用方无需区分画笔样式)。
 */
object StrokeRenderer {

    const val HIGHLIGHT_WIDTH_MULTIPLIER = 4f

    /** 每点显示半径(px);荧光笔恒宽 */
    fun radii(stroke: Stroke, mmToPx: Float, gamma: PressureGamma = stroke.pressureGamma): FloatArray {
        val pts = stroke.points
        val out = FloatArray(pts.size)
        if (pts.isEmpty()) return out
        if (stroke.tool == InkTool.HIGHLIGHTER) {
            val r = stroke.baseWidthMm * HIGHLIGHT_WIDTH_MULTIPLIER * mmToPx / 2f
            java.util.Arrays.fill(out, r)
            return out
        }
        if (stroke.tool.isShape) {
            java.util.Arrays.fill(out, stroke.baseWidthMm * mmToPx / 2f)
            return out
        }
        val widths = StrokeWidth(stroke.tool, stroke.baseWidthMm, mmToPx, gamma, stroke.contactTaper)
        val taper = PenTaper.forStroke(stroke, stroke.baseWidthMm * mmToPx)
        for (i in pts.indices) {
            out[i] = widths.radius(pts[i]) * (taper?.scaleAt(i) ?: 1f)
        }
        return out
    }

    /** 构建填充路径。空/单点退化为圆点;形状工具走 [buildShapePath]。 */
    fun buildPath(stroke: Stroke, mmToPx: Float, gamma: PressureGamma = stroke.pressureGamma): Path {
        if (stroke.tool.isPen) {
            val baseWidth = stroke.baseWidthMm * mmToPx
            val trace = PenTrace(stroke.tool, stroke.baseWidthMm, mmToPx, gamma, stroke.contactTaper)
            val taper = PenTaper.forStroke(stroke, baseWidth)
            return Path().also { path ->
                stroke.points.forEachIndexed { index, point ->
                    val start = if (taper != null && index == taper.firstIndex) taper.startFraction else 0f
                    trace.append(path, point, taper?.scaleAt(index) ?: 1f, start)
                }
            }
        }
        if (stroke.tool.isShape) return buildShapePath(stroke, mmToPx)
        if (stroke.tool == InkTool.DOODLE) return buildDoodlePath(stroke, mmToPx)
        val pts = stroke.points
        val path = Path()
        if (pts.isEmpty()) return path
        val r = radii(stroke, mmToPx, gamma)
        if (pts.size == 1) {
            path.addCircle(pts[0].x, pts[0].y, r[0].coerceAtLeast(0.4f), Path.Direction.CW)
            return path
        }
        // 上侧前进
        for (i in 0 until pts.size) {
            val (ox, oy) = offset(i, pts, r, left = true)
            if (i == 0) path.moveTo(pts[0].x + ox, pts[0].y + oy) else path.lineTo(pts[i].x + ox, pts[i].y + oy)
        }
        // 下侧回退
        for (i in pts.size - 1 downTo 0) {
            val (ox, oy) = offset(i, pts, r, left = false)
            path.lineTo(pts[i].x + ox, pts[i].y + oy)
        }
        path.close()
        return path
    }

    private fun buildDoodlePath(stroke: Stroke, mmToPx: Float): Path {
        val path = Path()
        val radius = (stroke.baseWidthMm * mmToPx).coerceIn(2f, 18f)
        var previous: InkPoint? = null
        var remaining = 0f
        for (point in stroke.points) {
            val prev = previous
            if (prev == null) {
                addDoodleStamp(path, point.x, point.y, radius)
            } else {
                val distance = hypot(point.x - prev.x, point.y - prev.y)
                if (distance >= remaining) {
                    addDoodleStamp(path, point.x, point.y, radius)
                    remaining = radius * 2.4f
                } else remaining -= distance
            }
            previous = point
        }
        return path
    }

    private fun addDoodleStamp(path: Path, x: Float, y: Float, radius: Float) {
        path.addCircle(x, y, radius * 0.42f, Path.Direction.CW)
        for (i in 0 until 5) {
            val angle = i * Math.PI * 2 / 5
            path.addCircle(
                x + kotlin.math.cos(angle).toFloat() * radius * 0.75f,
                y + kotlin.math.sin(angle).toFloat() * radius * 0.75f,
                radius * 0.34f, Path.Direction.CW,
            )
        }
    }

    /**
     * 形状轮廓(两点 = 起点终点;线宽 = baseWidthMm × mmToPx,恒定无压感):
     * - LINE:线段四边形(平头端帽)
     * - RECT:外框 − 内框(内缩一线宽),EVEN_ODD 成环;过小实心退化
     * - OVAL:外椭圆 − 内椭圆,同上
     * 全部为闭合填充路径,与既有 FILL 画笔路径兼容。
     */
    fun buildShapePath(stroke: Stroke, mmToPx: Float): Path {
        val pts = stroke.points
        val path = Path()
        if (pts.isEmpty()) return path
        val a = pts.first()
        val b = pts.last()
        val half = (stroke.baseWidthMm * mmToPx) / 2f
        when (stroke.tool) {
            InkTool.LINE -> {
                val dx = b.x - a.x; val dy = b.y - a.y
                val len = hypot(dx, dy)
                if (len < 1e-4f) {
                    path.addCircle(a.x, a.y, half.coerceAtLeast(0.4f), Path.Direction.CW)
                    return path
                }
                val nx = -dy / len * half
                val ny = dx / len * half
                path.moveTo(a.x + nx, a.y + ny)
                path.lineTo(b.x + nx, b.y + ny)
                path.lineTo(b.x - nx, b.y - ny)
                path.lineTo(a.x - nx, a.y - ny)
                path.close()
            }
            InkTool.RECT -> {
                val l = minOf(a.x, b.x); val t = minOf(a.y, b.y)
                val r = maxOf(a.x, b.x); val bo = maxOf(a.y, b.y)
                val inset = half * 2f
                if (r - l <= inset + 0.8f || bo - t <= inset + 0.8f) {
                    path.addRect(l, t, r, bo, Path.Direction.CW)   // 过小:实心退化
                    return path
                }
                path.setFillType(Path.FillType.EVEN_ODD)
                path.addRect(l, t, r, bo, Path.Direction.CW)
                path.addRect(l + inset, t + inset, r - inset, bo - inset, Path.Direction.CW)
            }
            InkTool.OVAL -> {
                val l = minOf(a.x, b.x); val t = minOf(a.y, b.y)
                val r = maxOf(a.x, b.x); val bo = maxOf(a.y, b.y)
                val rect = RectF(l, t, r, bo)
                val inset = half * 2f
                if (r - l <= inset + 0.8f || bo - t <= inset + 0.8f) {
                    path.addOval(rect, Path.Direction.CW)          // 过小:实心退化
                    return path
                }
                path.setFillType(Path.FillType.EVEN_ODD)
                path.addOval(rect, Path.Direction.CW)
                path.addOval(RectF(l + inset, t + inset, r - inset, bo - inset), Path.Direction.CW)
            }
            InkTool.DASHED_LINE -> addDashedLine(path, a, b, half)
            InkTool.ARROW -> {
                addSegment(path, a, b, half)
                val angle = kotlin.math.atan2(b.y - a.y, b.x - a.x)
                val head = hypot(b.x - a.x, b.y - a.y).coerceAtMost(60f).coerceAtLeast(half * 8f) * 0.45f
                val leftX = b.x - head * kotlin.math.cos(angle - 0.55f).toFloat()
                val leftY = b.y - head * kotlin.math.sin(angle - 0.55f).toFloat()
                val rightX = b.x - head * kotlin.math.cos(angle + 0.55f).toFloat()
                val rightY = b.y - head * kotlin.math.sin(angle + 0.55f).toFloat()
                path.moveTo(b.x, b.y); path.lineTo(leftX, leftY); path.lineTo(rightX, rightY); path.close()
            }
            InkTool.TRIANGLE, InkTool.STAR, InkTool.POLYGON -> {
                val points = com.milknote.ink.model.StrokeGeom.polyline(stroke)
                for (i in 1 until points.size) addSegment(path, points[i - 1], points[i], half)
            }
            InkTool.SHAPE_PATH -> {
                if (pts.size == 1) {
                    path.addCircle(a.x, a.y, half.coerceAtLeast(0.4f), Path.Direction.CW)
                    return path
                }
                val centerline = Path().apply {
                    moveTo(a.x, a.y)
                    for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                    if (a.x == b.x && a.y == b.y) close()
                }
                Paint().apply {
                    style = Paint.Style.STROKE
                    strokeWidth = half * 2f
                    strokeJoin = Paint.Join.ROUND
                    strokeCap = Paint.Cap.ROUND
                }.getFillPath(centerline, path)
            }
            else -> {}
        }
        return path
    }

    private fun addSegment(path: Path, a: InkPoint, b: InkPoint, half: Float) {
        val dx = b.x - a.x; val dy = b.y - a.y
        val len = hypot(dx, dy)
        if (len < 0.001f) {
            path.addCircle(a.x, a.y, half.coerceAtLeast(0.4f), Path.Direction.CW)
            return
        }
        val nx = -dy / len * half; val ny = dx / len * half
        path.moveTo(a.x + nx, a.y + ny)
        path.lineTo(b.x + nx, b.y + ny)
        path.lineTo(b.x - nx, b.y - ny)
        path.lineTo(a.x - nx, a.y - ny)
        path.close()
    }

    private fun addDashedLine(path: Path, a: InkPoint, b: InkPoint, half: Float) {
        val dx = b.x - a.x; val dy = b.y - a.y
        val length = hypot(dx, dy)
        if (length < 0.001f) return
        val dash = (half * 6f).coerceAtLeast(8f)
        val gap = (half * 4f).coerceAtLeast(5f)
        var distance = 0f
        while (distance < length) {
            val end = (distance + dash).coerceAtMost(length)
            val startPoint = InkPoint(a.x + dx * distance / length, a.y + dy * distance / length, 1f, 0f, 0f, 0L)
            val endPoint = InkPoint(a.x + dx * end / length, a.y + dy * end / length, 1f, 0f, 0f, 0L)
            addSegment(path, startPoint, endPoint, half)
            distance += dash + gap
        }
    }

    /** i 点的法向偏移(±半径);端点取邻段方向 */
    private fun offset(i: Int, pts: List<InkPoint>, r: FloatArray, left: Boolean): Pair<Float, Float> {
        val dx: Float; val dy: Float
        when {
            i == 0 -> { dx = pts[1].x - pts[0].x; dy = pts[1].y - pts[0].y }
            i == pts.size - 1 -> { dx = pts[i].x - pts[i - 1].x; dy = pts[i].y - pts[i - 1].y }
            else -> { dx = pts[i + 1].x - pts[i - 1].x; dy = pts[i + 1].y - pts[i - 1].y }
        }
        val len = hypot(dx, dy)
        val sign = if (left) 1f else -1f
        if (len < 1e-4f) return 0f to -r[i] * sign
        return (-dy / len * r[i] * sign) to (dx / len * r[i] * sign)
    }
}
