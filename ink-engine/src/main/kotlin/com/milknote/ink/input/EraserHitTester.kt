package com.milknote.ink.input

import com.milknote.ink.model.InkPoint
import com.milknote.ink.model.Stroke

internal fun interface EraserHitTester {
    fun sweep(from: InkPoint, to: InkPoint, radius: Float): (Stroke) -> Boolean
}
