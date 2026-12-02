package com.milknote.ink.model

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** 笔迹几何:包围盒 + 相交测试(整笔划橡皮擦除用) */
object StrokeGeom {

    data class Box(val l: Float, val t: Float, val r: Float, val b: Float) {
        fun expand(pad: Float) = Box(l - pad, t - pad, r + pad, b + pad)
        fun contains(x: Float, y: Float) = x in l..r && y in t..b
        fun intersects(o: Box) = !(o.l > r || o.r < l || o.t > b || o.b < t)
    }

    fun bounds(s: Stroke): Box {
        var l = Float.MAX_VALUE; var t = Float.MAX_VALUE
        var r = -Float.MAX_VALUE; var b = -Float.MAX_VALUE
        for (p in s.points) {
            if (p.x < l) l = p.x; if (p.x > r) r = p.x
            if (p.y < t) t = p.y; if (p.y > b) b = p.y
        }
        if (s.points.isEmpty()) return Box(0f, 0f, 0f, 0f)
        return Box(l, t, r, b)
    }

    /**
     * 笔迹展开为几何折线:普通笔迹 = 采样点;形状(RECT/OVAL/LINE,两点 Stroke)=
     * 可见轮廓 —— RECT 四边(闭合)、OVAL 椭圆 32 采样(闭合)、LINE 线段。
     * 擦除/套索命中按可见轮廓判定(图形引擎 §形状兼容)。
     */
    fun polyline(s: Stroke): List<InkPoint> {
        if (!s.tool.isShape) return s.points
        if (s.points.isEmpty()) return s.points
        val a = s.points.first()
        val b = s.points.last()
        val t0 = a.timeMs
        return when (s.tool) {
            InkTool.LINE, InkTool.DASHED_LINE -> listOf(a, b)
            InkTool.ARROW -> {
                val angle = kotlin.math.atan2(b.y - a.y, b.x - a.x)
                val head = hypot(b.x - a.x, b.y - a.y).coerceAtMost(48f).coerceAtLeast(12f) * 0.35f
                val wing1 = pt(b.x - head * cos(angle - 0.55f).toFloat(), b.y - head * sin(angle - 0.55f).toFloat(), t0 + 1)
                val wing2 = pt(b.x - head * cos(angle + 0.55f).toFloat(), b.y - head * sin(angle + 0.55f).toFloat(), t0 + 2)
                listOf(a, b, wing1, b, wing2)
            }
            InkTool.TRIANGLE -> {
                val l = minOf(a.x, b.x); val r = maxOf(a.x, b.x)
                val t = minOf(a.y, b.y); val bo = maxOf(a.y, b.y)
                listOf(pt((l + r) / 2f, t, t0), pt(r, bo, t0 + 1), pt(l, bo, t0 + 2), pt((l + r) / 2f, t, t0 + 3))
            }
            InkTool.STAR, InkTool.POLYGON -> {
                val cx = (a.x + b.x) / 2f; val cy = (a.y + b.y) / 2f
                val rx = kotlin.math.abs(b.x - a.x) / 2f; val ry = kotlin.math.abs(b.y - a.y) / 2f
                val count = if (s.tool == InkTool.STAR) 10 else 6
                (0..count).map { i ->
                    val step = i % count
                    val radius = if (s.tool == InkTool.STAR && step % 2 == 1) 0.45f else 1f
                    val angle = -Math.PI / 2 + step * 2 * Math.PI / count
                    pt(cx + rx * radius * cos(angle).toFloat(), cy + ry * radius * sin(angle).toFloat(), t0 + i.toLong())
                }
            }
            InkTool.RECT -> {
                val l = minOf(a.x, b.x); val t = minOf(a.y, b.y)
                val r = maxOf(a.x, b.x); val bo = maxOf(a.y, b.y)
                listOf(
                    pt(l, t, t0), pt(r, t, t0 + 1), pt(r, bo, t0 + 2),
                    pt(l, bo, t0 + 3), pt(l, t, t0 + 4),   // 闭合
                )
            }
            InkTool.OVAL -> {
                val l = minOf(a.x, b.x); val t = minOf(a.y, b.y)
                val r = maxOf(a.x, b.x); val bo = maxOf(a.y, b.y)
                val cx = (l + r) / 2f; val cy = (t + bo) / 2f
                val rx = (r - l) / 2f; val ry = (bo - t) / 2f
                val n = 32
                (0..n).map { i ->
                    val ang = (i % n) * (2.0 * Math.PI / n)
                    pt(cx + rx * cos(ang).toFloat(), cy + ry * sin(ang).toFloat(), t0 + i.toLong())
                }
            }
            else -> s.points
        }
    }

    private fun pt(x: Float, y: Float, t: Long) = InkPoint(x, y, 0f, 0f, 0f, t)

    /** 无渲染器时，按目标折线与扫过的圆形笔尖判定。 */
    fun intersects(target: Stroke, eraser: Stroke): Boolean {
        val radius = eraser.baseWidthMm * MM_TO_PX / 2f
        return eraser.points.indices.any { i ->
            intersects(target, eraser.points[(i - 1).coerceAtLeast(0)], eraser.points[i], radius)
        }
    }

    internal fun intersects(target: Stroke, from: InkPoint, to: InkPoint, radius: Float): Boolean {
        val reach = radius + target.baseWidthMm * MM_TO_PX / 2f
        if (!segmentBounds(from, to).expand(reach + 32f).intersects(bounds(target))) return false
        val points = polyline(target)
        val limit = reach * reach
        return points.indices.any { i ->
            val a = points[(i - 1).coerceAtLeast(0)]
            val b = points[i]
            segIntersects(a.x, a.y, b.x, b.y, from.x, from.y, to.x, to.y) ||
                pointSegmentDistanceSquared(a, from, to) <= limit ||
                pointSegmentDistanceSquared(b, from, to) <= limit ||
                pointSegmentDistanceSquared(from, a, b) <= limit ||
                pointSegmentDistanceSquared(to, a, b) <= limit
        }
    }

    internal fun segmentBounds(a: InkPoint, b: InkPoint) =
        Box(minOf(a.x, b.x), minOf(a.y, b.y), maxOf(a.x, b.x), maxOf(a.y, b.y))

    /** 纸面坐标中一毫米对应的像素数，视口缩放前。 */
    const val MM_TO_PX = 5.67f

    private fun pointSegmentDistanceSquared(p: InkPoint, a: InkPoint, b: InkPoint): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val lengthSquared = dx * dx + dy * dy
        val t = if (lengthSquared == 0f) 0f else
            (((p.x - a.x) * dx + (p.y - a.y) * dy) / lengthSquared).coerceIn(0f, 1f)
        val x = p.x - (a.x + t * dx)
        val y = p.y - (a.y + t * dy)
        return x * x + y * y
    }

    private fun segIntersects(x1: Float, y1: Float, x2: Float, y2: Float,
                              x3: Float, y3: Float, x4: Float, y4: Float): Boolean {
        val d = (x2 - x1) * (y4 - y3) - (y2 - y1) * (x4 - x3)
        if (kotlin.math.abs(d) < 1e-9f) return false
        val t = ((x3 - x1) * (y4 - y3) - (y3 - y1) * (x4 - x3)) / d
        val u = ((x3 - x1) * (y2 - y1) - (y3 - y1) * (x2 - x1)) / d
        return t in 0f..1f && u in 0f..1f
    }
}

/**
 * 套索命中(PEN-ADAPTATION §4.4 主键单击默认动作):
 * 圈选笔迹 = **全部采样点**落在闭合圈选路径内的 stroke(完全包围语义,可预期、可测试);
 * 点在多边形内用射线法(支持凹多边形)。
 */
object LassoGeom {

    /** 点是否在闭合多边形内(射线法;少于 3 点不构成区域) */
    fun contains(polygon: List<InkPoint>, x: Float, y: Float): Boolean {
        if (polygon.size < 3) return false
        var inside = false
        var j = polygon.size - 1
        for (i in polygon.indices) {
            val a = polygon[j]
            val b = polygon[i]
            if ((b.y > y) != (a.y > y)) {
                val t = (y - a.y) / (b.y - a.y)
                if (x < a.x + t * (b.x - a.x)) inside = !inside
            }
            j = i
        }
        return inside
    }

    /** stroke 是否被圈选捕获:非空且所有几何点(形状 = 可见轮廓采样)均在路径内 */
    fun captures(polygon: List<InkPoint>, stroke: Stroke): Boolean {
        val pts = StrokeGeom.polyline(stroke)
        return pts.isNotEmpty() && pts.all { contains(polygon, it.x, it.y) }
    }
}
