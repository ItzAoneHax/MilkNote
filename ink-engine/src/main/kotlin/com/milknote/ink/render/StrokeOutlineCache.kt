package com.milknote.ink.render

import android.graphics.Path
import com.milknote.ink.model.Stroke
import java.util.IdentityHashMap

/**
 * A commit, erase preview or selection change re-records the page picture.
 * Reuse immutable page-space geometry. Editing a stroke replaces the Stroke
 * object even when its id is unchanged. Avoid hashing its entire point list.
 */
internal class StrokeOutlineCache(private val mmToPx: Float) {
    private val paths = IdentityHashMap<Stroke, Path>()
    private val current = IdentityHashMap<Stroke, Boolean>()
    private var points = 0

    fun retain(strokes: List<Stroke>) {
        if (paths.isEmpty()) return
        current.clear()
        strokes.forEach { if (paths.containsKey(it)) current[it] = true }
        val iterator = paths.keys.iterator()
        while (iterator.hasNext()) {
            val stroke = iterator.next()
            if (!current.containsKey(stroke)) {
                points -= stroke.points.size
                iterator.remove()
            }
        }
        current.clear()
    }

    fun path(stroke: Stroke): Path {
        paths[stroke]?.let { return it }
        val path = StrokeRenderer.buildPath(stroke, mmToPx)
        // Keep a bounded working set per pane without evicting every entry
        // on every pass through a dense page larger than the budget.
        if (paths.size < 1536 && points + stroke.points.size <= 40_000) {
            paths[stroke] = path
            points += stroke.points.size
        }
        return path
    }

    fun clear() {
        paths.clear()
        points = 0
    }
}
