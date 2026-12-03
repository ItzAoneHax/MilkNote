package com.milknote.ink

import com.milknote.ink.input.InkController
import com.milknote.ink.input.PenHoldAction
import com.milknote.ink.input.PenHoldFitter
import com.milknote.ink.model.InkPoint
import com.milknote.ink.model.InkTool
import com.milknote.ink.model.ToolConfig
import com.milknote.ink.serialize.ProtoInk
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class PenHoldFitTest {
    @Test
    fun recognizesAllSixActionsFromImperfectStrokes() {
        val openArc = curve(0.15, 2.8, 66f, 66f)
        val circle = curve(0.0, 2 * PI, 48f, 46f)
        val ellipse = curve(1.1, 1.1 + 2 * PI, 73f, 36f)
        val rotatedRectangle = polygon(50f to 0f, 101f to 2f, 99f to 63f, -2f to 60f, 2f to 1f, 49f to 0f)
            .map { it.copy(x = it.x * 0.8f - it.y * 0.6f, y = it.x * 0.6f + it.y * 0.8f) }
        val triangle = polygon(5f to 0f, 104f to 22f, 27f to 67f, 5f to 2f)
        val arrow = polygon(0f to 100f, 45f to 98f, 110f to 100f, 85f to 84f, 109f to 99f, 83f to 117f)
        val line = polygon(0f to 3f, 20f to 1f, 52f to 4f, 105f to 0f)

        mapOf(
            PenHoldAction.LINE to line, PenHoldAction.ARC to openArc, PenHoldAction.ARROW to arrow,
            PenHoldAction.OVAL to circle, PenHoldAction.RECTANGLE to rotatedRectangle, PenHoldAction.TRIANGLE to triangle,
        ).forEach { (expected, input) ->
            assertEquals(expected.name, expected, PenHoldFitter.fit(input, 32f)?.action)
            assertEquals(expected.name, expected, PenHoldFitter.fit(input.map { it.copy(x = it.x * 2, y = it.y * 2) }, 64f)?.action)
            if (expected != PenHoldAction.ARROW) {
                assertEquals(expected.name, expected, PenHoldFitter.fit(input.reversed(), 32f)?.action)
            }
        }
        assertEquals(PenHoldAction.OVAL, PenHoldFitter.fit(ellipse, 32f)?.action)
    }

    @Test
    fun leavesSmallMarksHooksAndRepeatedPathsAsHandwriting() {
        val examples = listOf(
            polygon(5f to 10f, 5.5f to 10.5f, 5f to 10f),
            polygon(0f to 0f, 15f to 3f),
            polygon(0f to 0f, 45f to 0f, 49f to 17f),
            polygon(0f to 0f, 55f to 18f, 81f to 0f, 95f to 20f),
            polygon(0f to 0f, 100f to 0f, 4f to 0f, 101f to 0f),
            curve(0.0, 4 * PI, 50f, 40f),
        )
        examples.forEach { assertNull(PenHoldFitter.fit(it, 32f)?.action) }
    }

    @Test
    fun disabledFittingAndResumingKeepTheRawStroke() {
        val ink = InkController()
        val input = curve(0.0, PI, 60f, 60f)
        ink.beginStroke(input.first(), ToolConfig(), null, stylus = true)
        ink.extendStroke(input.drop(1))
        assertFalse(ink.previewPenHold(PenHoldAction.defaults - PenHoldAction.ARC, input.size, 32f))
        assertEquals(input, ink.activeSnapshot()?.points)
        assertTrue(ink.previewPenHold(setOf(PenHoldAction.ARC), input.size, 32f))
        assertEquals(InkTool.SHAPE_PATH, ink.activeSnapshot()?.tool)
        ink.resumePenStroke()
        assertEquals(input, ink.endStroke()?.points)
    }

    @Test
    fun fittedOutlineRoundTripsWithItsInkStyle() {
        val ink = InkController()
        val input = curve(0.0, 2 * PI, 60f, 46f)
        val style = ToolConfig(tool = InkTool.BALL, color = 0xFFBB2020L, baseWidthMm = 1.1f)
        ink.beginStroke(input.first(), style, null, stylus = true)
        ink.extendStroke(input.drop(1))
        assertTrue(ink.previewPenHold(setOf(PenHoldAction.OVAL), input.size, 32f))
        val fitted = checkNotNull(ink.endStroke())
        assertEquals(InkTool.SHAPE_PATH, fitted.tool)
        assertEquals(style.color, fitted.color)
        assertEquals(style.baseWidthMm, fitted.baseWidthMm, 0f)
        val output = ByteArrayOutputStream()
        ProtoInk.writeRecord(output, ProtoInk.recordOf(fitted))
        assertEquals(listOf(fitted), ProtoInk.readPage(output.toByteArray().inputStream()))
    }

    private fun polygon(vararg vertices: Pair<Float, Float>): List<InkPoint> =
        vertices.mapIndexed { index, (x, y) -> InkPoint(x, y, 0.55f, 0f, 0f, index * 8L) }

    private fun curve(start: Double, end: Double, rx: Float, ry: Float): List<InkPoint> =
        (0..160).map { i ->
            val t = start + (end - start) * i / 160
            val wobble = sin(11 * t) * 1.2
            val x = ((rx + wobble) * cos(t)).toFloat()
            val y = ((ry + wobble) * sin(t)).toFloat()
            InkPoint(x * 0.8f - y * 0.6f, x * 0.6f + y * 0.8f, 0.5f, 0f, 0f, i * 8L)
        }
}
