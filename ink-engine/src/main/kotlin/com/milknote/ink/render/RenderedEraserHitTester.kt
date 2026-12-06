package com.milknote.ink.render

import android.graphics.Matrix
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Region
import android.util.LruCache
import com.milknote.ink.input.EraserHitTester
import com.milknote.ink.model.InkPoint
import com.milknote.ink.model.InkTool
import com.milknote.ink.model.Stroke
import com.milknote.ink.model.StrokeGeom
import java.util.IdentityHashMap
import kotlin.math.hypot

/** Uses the same filled outline as the canvas, including dash gaps and hollow shapes. */
internal class RenderedEraserHitTester(private val mmToPx: Float) : EraserHitTester {
    private val broadBounds = IdentityHashMap<Stroke, StrokeGeom.Box>()
    private val outlines = object : LruCache<String, Outline>(OUTLINE_CACHE_POINTS) {
        override fun sizeOf(key: String, value: Outline): Int =
            value.stroke.points.size.coerceAtMost(OUTLINE_CACHE_POINTS - 32) + 32
    }
    private val sweep = Path()
    private val overlap = Path()
    private val sweepBounds = RectF()
    private val sweepRegion = Region()
    private val localInkRegion = Region()
    private val overlapRegion = Region()
    private val rasterScale = Matrix().apply { setScale(RASTER_SCALE, RASTER_SCALE) }
    private val rasterPath = Path()
    private val rasterBounds = RectF()
    private val rasterClipBounds = Rect()
    private val rasterClip = Region()

    private class Outline(val stroke: Stroke, val path: Path) {
        val bounds = RectF().also { path.computeBounds(it, true) }
        var region: Region? = null
    }

    override fun sweep(from: InkPoint, to: InkPoint, radius: Float): (Stroke) -> Boolean {
        sweep.rewind()
        sweep.addCircle(from.x, from.y, radius, Path.Direction.CW)
        val dx = to.x - from.x
        val dy = to.y - from.y
        val length = hypot(dx, dy)
        if (length > 0f) {
            val nx = -dy / length * radius
            val ny = dx / length * radius
            sweep.addCircle(to.x, to.y, radius, Path.Direction.CW)
            // Match the circles' winding so the connecting rectangle stays filled.
            sweep.moveTo(from.x - nx, from.y - ny)
            sweep.lineTo(to.x - nx, to.y - ny)
            sweep.lineTo(to.x + nx, to.y + ny)
            sweep.lineTo(from.x + nx, from.y + ny)
            sweep.close()
        }
        val bounds = StrokeGeom.segmentBounds(from, to).expand(radius)
        sweepBounds.set(bounds.l, bounds.t, bounds.r, bounds.b)
        var sweepRasterized = false
        return matches@{ stroke ->
            val broad = broadBounds.getOrPut(stroke) {
                // Include the widest rendered marks (highlighter, arrowheads, and stamps).
                StrokeGeom.bounds(stroke).expand(maxOf(32f, stroke.baseWidthMm * mmToPx * 2.5f))
            }
            if (!bounds.intersects(broad)) return@matches false
            val outline = outlines.get(stroke.id)?.takeIf { it.stroke === stroke }
                ?: Outline(stroke, StrokeRenderer.buildPath(stroke, mmToPx)).also { outlines.put(stroke.id, it) }
            val rect = outline.bounds
            if (!RectF.intersects(rect, sweepBounds)) return@matches false
            if (stroke.points.size <= VECTOR_POINT_LIMIT &&
                stroke.tool != InkTool.DOODLE && stroke.tool != InkTool.DASHED_LINE
            ) {
                return@matches overlap.op(outline.path, sweep, Path.Op.INTERSECT) && !overlap.isEmpty
            }

            // Path.op intersects all of the outline's curves with each other too. Long pen
            // strokes contain overlapping nib marks, so the cost can grow steeply with
            // their length. Scan-convert the same fill at subpixel precision.
            if (!sweepRasterized) {
                rasterize(sweep, sweepBounds, sweepRegion)
                sweepRasterized = true
            }
            val inkRegion = outline.region ?: if (rect.width() <= CACHEABLE_SPAN && rect.height() <= CACHEABLE_SPAN) {
                Region().also {
                    rasterize(outline.path, rect, it)
                    outline.region = it
                }
            } else {
                // A page-spanning stroke only needs coverage where this sweep could hit it.
                rasterBounds.setIntersect(rect, sweepBounds)
                rasterize(outline.path, rasterBounds, localInkRegion)
                localInkRegion
            }
            overlapRegion.op(inkRegion, sweepRegion, Region.Op.INTERSECT)
        }
    }

    private fun rasterize(path: Path, bounds: RectF, result: Region) {
        rasterBounds.set(bounds)
        rasterScale.mapRect(rasterBounds)
        rasterBounds.roundOut(rasterClipBounds)
        rasterClip.set(rasterClipBounds)
        path.transform(rasterScale, rasterPath)
        result.setPath(rasterPath, rasterClip)
    }

    private companion object {
        const val VECTOR_POINT_LIMIT = 24
        const val RASTER_SCALE = 8f
        const val CACHEABLE_SPAN = 1024f
        const val OUTLINE_CACHE_POINTS = 32_768
    }
}
