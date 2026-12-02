package com.milknote.ink.render

import android.graphics.Path
import android.graphics.RectF
import com.milknote.ink.input.EraserHitTester
import com.milknote.ink.model.InkPoint
import com.milknote.ink.model.Stroke
import com.milknote.ink.model.StrokeGeom
import java.util.IdentityHashMap
import kotlin.math.hypot

/** Uses the same filled outline as the canvas, including dash gaps and hollow shapes. */
internal class RenderedEraserHitTester(private val mmToPx: Float) : EraserHitTester {
    private val broadBounds = IdentityHashMap<Stroke, StrokeGeom.Box>()
    private val outlines = IdentityHashMap<Stroke, Outline>()
    private val sweep = Path()
    private val overlap = Path()

    private data class Outline(val path: Path, val bounds: RectF)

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
        return matches@{ stroke ->
            val broad = broadBounds.getOrPut(stroke) {
                // Include the widest rendered marks (highlighter, arrowheads, and stamps).
                StrokeGeom.bounds(stroke).expand(maxOf(32f, stroke.baseWidthMm * mmToPx * 2.5f))
            }
            if (!bounds.intersects(broad)) return@matches false
            val outline = outlines.getOrPut(stroke) {
                val path = StrokeRenderer.buildPath(stroke, mmToPx)
                Outline(path, RectF().also { path.computeBounds(it, true) })
            }
            val rect = outline.bounds
            rect.intersects(bounds.l, bounds.t, bounds.r, bounds.b) &&
                overlap.op(outline.path, sweep, Path.Op.INTERSECT) && !overlap.isEmpty
        }
    }
}
