package com.milknote.ink.input

import com.milknote.ink.model.InkPoint
import com.milknote.ink.model.InkTool
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

internal data class PenHoldFit(val action: PenHoldAction, val tool: InkTool, val points: List<InkPoint>)

/** Recognizes one deliberate stroke, using arc-length samples so pen speed does not bias the fit. */
internal object PenHoldFitter {
    fun fit(raw: List<InkPoint>, minimumSize: Float): PenHoldFit? {
        if (raw.size < 2) return null
        val points = resample(raw, minimumSize * 0.025f)
        if (points.size < 2) return null
        val extent = hypot(points.maxOf { it.x } - points.minOf { it.x }, points.maxOf { it.y } - points.minOf { it.y })
        if (extent < minimumSize) return null

        val start = points.first()
        val end = points.last()
        val chord = (end - start).length
        val shape = if (chord <= extent * 0.18f) {
            val ring = points.dropLast(1) + start
            polygon(ring, extent) ?: oval(ring, minimumSize)
        } else {
            line(points, minimumSize) ?: arrow(points, extent) ?: arc(points, minimumSize)
        } ?: return null
        val tool = when (shape.first) {
            PenHoldAction.LINE -> InkTool.LINE
            PenHoldAction.ARROW -> InkTool.ARROW
            else -> InkTool.SHAPE_PATH
        }
        return PenHoldFit(shape.first, tool, shape.second.map { raw.first().copy(x = it.x, y = it.y) })
    }

    private fun line(points: List<Vec>, minimumSize: Float): Pair<PenHoldAction, List<Vec>>? {
        val start = points.first()
        val end = points.last()
        val length = (end - start).length
        if (length < minimumSize || pathLength(points) > length * 1.12f) return null
        val tolerance = length * 0.047f
        if (points.any { distanceToSegment(it, start, end) > tolerance }) return null
        return PenHoldAction.LINE to listOf(start, end)
    }

    private fun arrow(points: List<Vec>, extent: Float): Pair<PenHoldAction, List<Vec>>? {
        val vertices = simplify(points, extent * 0.045f)
        if (vertices.size != 5) return null
        val (start, tip, firstWing, retracedTip, secondWing) = vertices
        val shaft = tip - start
        val length = shaft.length
        if (length < extent * 0.85f || (tip - retracedTip).length > length * 0.09f) return null
        val axis = shaft / length
        val wings = listOf(firstWing - tip, secondWing - tip)
        if (wings.any { wing ->
                val back = -(wing dot axis) / length
                val across = abs(wing cross axis) / length
                back !in 0.09f..0.45f || across !in 0.045f..0.28f || across / back !in 0.32f..1.8f
            } || (wings[0] cross axis) * (wings[1] cross axis) >= 0f
        ) return null
        return PenHoldAction.ARROW to listOf(start, tip)
    }

    private fun polygon(ring: List<Vec>, extent: Float): Pair<PenHoldAction, List<Vec>>? {
        // Split the loop before simplification so it also works with the seam halfway along an edge.
        val start = ring.first()
        val split = ring.indices.maxBy { (ring[it] - start).length }
        val tolerance = extent * 0.04f
        val vertices = (simplify(ring.subList(0, split + 1), tolerance).dropLast(1) +
            simplify(ring.subList(split, ring.size), tolerance).dropLast(1)).toMutableList()
        if (vertices.size >= 4 && distanceToSegment(vertices.first(), vertices.last(), vertices[1]) <= tolerance) {
            vertices.removeAt(0)
        }
        if (vertices.size !in 3..4) return null
        val edges = vertices.indices.map { vertices[(it + 1) % vertices.size] - vertices[it] }
        if (edges.any { it.length < extent * 0.17f }) return null
        val angles = edges.indices.map { (edges[it] / edges[it].length) to (edges[(it + 1) % edges.size] / edges[(it + 1) % edges.size].length) }
        val turns = angles.map { (a, b) -> a cross b }
        if (!turns.all { it > 0.30f } && !turns.all { it < -0.30f }) return null
        if (edges.size == 3) return PenHoldAction.TRIANGLE to (vertices + vertices.first())
        if (angles.any { (a, b) -> abs(a dot b) > 0.32f }) return null

        // Average opposite edges to retain the drawn rotation, then make the corners orthogonal.
        val longSide = edges.indices.maxBy { edges[it].length }
        val direction = edges[longSide] - edges[(longSide + 2) % 4]
        val axis = direction / direction.length
        val normal = axis.normal
        val x = vertices.map { it dot axis }
        val y = vertices.map { it dot normal }
        val left = x.min(); val right = x.max()
        val top = y.min(); val bottom = y.max()
        val corner = axis * left + normal * top
        return PenHoldAction.RECTANGLE to listOf(corner, axis * right + normal * top,
            axis * right + normal * bottom, axis * left + normal * bottom, corner)
    }

    private fun oval(ring: List<Vec>, minimumSize: Float): Pair<PenHoldAction, List<Vec>>? {
        val points = ring.dropLast(1)
        val mean = points.reduce(Vec::plus) / points.size.toFloat()
        val centered = points.map { it - mean }
        val xxMinusYy = centered.sumOf { (it.x * it.x - it.y * it.y).toDouble() }
        val twoXy = centered.sumOf { (2f * it.x * it.y).toDouble() }
        val angle = (atan2(twoXy, xxMinusYy) / 2).toFloat()
        val axis = Vec(cos(angle), sin(angle))
        val normal = axis.normal
        val x = centered.map { it dot axis }
        val y = centered.map { it dot normal }
        val midX = (x.max() + x.min()) / 2f; val midY = (y.max() + y.min()) / 2f
        val rx = x.max() - midX; val ry = y.max() - midY
        if (minOf(rx, ry) < minimumSize * 0.28f || minOf(rx, ry) < maxOf(rx, ry) * 0.28f) return null
        val normalized = points.indices.map { Vec((x[it] - midX) / rx, (y[it] - midY) / ry) }
        val errors = normalized.map { abs(it.length - 1f) }
        if (errors.max() > 0.24f || errors.average() > 0.105) return null
        val angles = normalized.map { it.angle }
        val sweep = sweep(angles + angles.first()) ?: return null
        if (abs(sweep) !in 6.0f..6.6f) return null

        val nearCircle = minOf(rx, ry) >= maxOf(rx, ry) * 0.9f
        val fittedRx = if (nearCircle) (rx + ry) / 2f else rx
        val fittedRy = if (nearCircle) fittedRx else ry
        val center = mean + axis * midX + normal * midY
        val outline = (0 until 64).map {
            val t = it * (2 * PI / 64).toFloat()
            center + axis * (cos(t) * fittedRx) + normal * (sin(t) * fittedRy)
        }
        return PenHoldAction.OVAL to (outline + outline.first())
    }

    private fun arc(points: List<Vec>, minimumSize: Float): Pair<PenHoldAction, List<Vec>>? {
        val start = points.first()
        val end = points.last()
        val chord = end - start
        val length = chord.length
        if (length < minimumSize) return null
        val axis = chord / length
        val normal = axis.normal
        val offset = points.map { it - start }
        val apex = offset.maxBy { abs(it dot normal) }
        val height = apex dot normal
        val projection = apex dot axis
        if (abs(height) < length * 0.095f || projection / length !in 0.24f..0.76f) return null
        val center = axis * (length / 2f) + normal * ((apex dot apex) - projection * length) / (2f * height)
        val radius = center.length
        val maxError = abs(height) * 0.25f
        if (offset.any { abs((it - center).length - radius) > maxError }) return null
        val angles = offset.map { (it - center).angle }
        val turn = sweep(angles) ?: return null
        if (abs(turn) !in 0.73f..3.65f) return null
        return PenHoldAction.ARC to (0..48).map {
            val t = angles.first() + turn * it / 48f
            start + center + Vec(cos(t), sin(t)) * radius
        }
    }

    /** Reject paths that double back even if their samples lie on the desired outline. */
    private fun sweep(angles: List<Float>): Float? {
        val revol = (2 * PI).toFloat()
        val turns = angles.zipWithNext { a, b ->
            (b - a + 1.5f * revol) % revol - revol / 2f
        }
        val signed = turns.sum()
        return signed.takeIf { turns.sumOf { abs(it).toDouble() } - abs(signed) <= 0.42 }
    }

    private fun simplify(points: List<Vec>, tolerance: Float): List<Vec> {
        if (points.size <= 2) return points
        val start = points.first()
        val end = points.last()
        val split = (1 until points.lastIndex).maxBy { distanceToSegment(points[it], start, end) }
        if (distanceToSegment(points[split], start, end) <= tolerance) return listOf(start, end)
        return simplify(points.subList(0, split + 1), tolerance).dropLast(1) +
            simplify(points.subList(split, points.size), tolerance)
    }

    private fun resample(raw: List<InkPoint>, noiseFloor: Float): List<Vec> {
        val points = mutableListOf(Vec(raw.first().x, raw.first().y))
        for (i in 1 until raw.size) {
            val point = Vec(raw[i].x, raw[i].y)
            if ((point - points.last()).length >= noiseFloor) points.add(point)
        }
        val length = pathLength(points)
        if (length == 0f) return points
        var segment = 1
        var passed = 0f
        var segmentLength = (points[1] - points[0]).length
        return (0..72).map { index ->
            val distance = length * index / 72f
            while (segment < points.lastIndex && distance > passed + segmentLength) {
                passed += segmentLength
                segment++
                segmentLength = (points[segment] - points[segment - 1]).length
            }
            val fraction = ((distance - passed) / segmentLength).coerceIn(0f, 1f)
            points[segment - 1] + (points[segment] - points[segment - 1]) * fraction
        }
    }

    private fun pathLength(points: List<Vec>): Float =
        points.zipWithNext().sumOf { (a, b) -> (b - a).length.toDouble() }.toFloat()

    private fun distanceToSegment(p: Vec, a: Vec, b: Vec): Float {
        val edge = b - a
        val lengthSquared = edge dot edge
        if (lengthSquared == 0f) return (p - a).length
        val t = (((p - a) dot edge) / lengthSquared).coerceIn(0f, 1f)
        return (p - a - edge * t).length
    }

    private data class Vec(val x: Float, val y: Float) {
        val length get() = hypot(x, y)
        val angle get() = atan2(y, x)
        val normal get() = Vec(-y, x)
        operator fun plus(other: Vec) = Vec(x + other.x, y + other.y)
        operator fun minus(other: Vec) = Vec(x - other.x, y - other.y)
        operator fun times(factor: Float) = Vec(x * factor, y * factor)
        operator fun div(factor: Float) = Vec(x / factor, y / factor)
        infix fun dot(other: Vec) = x * other.x + y * other.y
        infix fun cross(other: Vec) = x * other.y - y * other.x
    }
}
