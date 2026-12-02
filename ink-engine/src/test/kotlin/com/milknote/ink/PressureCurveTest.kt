package com.milknote.ink

import com.milknote.ink.input.PressureCurve
import com.milknote.ink.input.InkController
import com.milknote.ink.model.InkPoint
import com.milknote.ink.model.InkTool
import com.milknote.ink.model.PressureGamma
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 压感映射规范(PEN-ADAPTATION §3.4) */
class PressureCurveTest {

    @Test fun newSamplesReplaceThePredictionEvenIfThereIsNoNextPrediction() {
        val controller = InkController()
        val first = InkPoint(0f, 0f, 0.2f, 0f, 0f, 0L)
        val actual = first.copy(x = 4f, timeMs = 4L)
        controller.beginStroke(first)
        controller.predict(listOf(first.copy(x = 10f, timeMs = 8L)))
        controller.extendStroke(listOf(actual))
        assertEquals(listOf(first, actual), controller.activeSnapshot()!!.points)
        assertEquals(listOf(first, actual), controller.endStroke()!!.points)
    }

    @Test fun standardPenRespondsToLightPressureWithoutAnAbruptMiddle() {
        fun response(p: Float) = PressureCurve.curve(p, PressureGamma.STANDARD)
        assertTrue(response(0.15f) >= 0.09f)
        assertTrue(response(0.6f) - response(0.4f) < 0.27f)
        assertEquals(0.5f, response(0.5f), 0.0001f)
    }

    @Test fun `死区与饱和`() {
        assertEquals(0f, PressureCurve.normalize(0f), 1e-6f)
        assertEquals(0f, PressureCurve.normalize(0.019f), 1e-6f)
        assertEquals(0f, PressureCurve.normalize(-0.5f), 1e-6f)   // 越界防御
        assertEquals(1f, PressureCurve.normalize(0.99f), 1e-6f)
        assertEquals(1f, PressureCurve.normalize(1.5f), 1e-6f)    // 个别设备 >1
        assertTrue(PressureCurve.normalize(0.5f) in 0.01f..0.99f)
    }

    @Test fun `曲线单调递增且端点闭合`() {
        for (gamma in PressureGamma.entries) {
            var prev = -1f
            var p = 0f
            while (p <= 1.0001f) {
                val v = PressureCurve.curve(p, gamma)
                assertTrue("gamma=${gamma} p=$p v=$v prev=$prev", v >= prev - 1e-6f)
                prev = v
                p += 0.05f
            }
            assertEquals(0f, PressureCurve.curve(0f, gamma), 1e-6f)
            assertEquals(1f, PressureCurve.curve(1f, gamma), 1e-6f)
        }
    }

    @Test fun handwritingWidthsStayNearTheSelectedNibAcrossPressurePresets() {
        for (gamma in PressureGamma.entries) {
            fun pen(p: Float) = PressureCurve.widthRatio(InkTool.PEN, p, gamma)
            assertEquals(0.70f, pen(0f), 1e-5f)
            assertEquals(1.30f, pen(1f), 1e-5f)
            assertTrue(pen(0.25f) >= 0.75f)
            assertTrue(pen(0.85f) <= 1.28f)
            assertEquals(0.80f, PressureCurve.widthRatio(InkTool.BALL, 0f, gamma), 1e-5f)
            assertEquals(1f, PressureCurve.widthRatio(InkTool.BALL, 1f, gamma), 1e-5f)
        }
        fun standardMm(p: Float) = 0.7f * PressureCurve.widthRatio(InkTool.PEN, p, PressureGamma.STANDARD)
        assertEquals(0.57f, standardMm(0.25f), 0.005f)
        assertEquals(0.70f, standardMm(0.50f), 0.005f)
        assertEquals(0.87f, standardMm(0.85f), 0.005f)
    }

    @Test fun `荧光笔恒宽 圆珠压感弱`() {
        for (p in listOf(0.05f, 0.5f, 0.95f)) {
            assertEquals(1f, PressureCurve.widthRatio(InkTool.HIGHLIGHTER, p, PressureGamma.STANDARD), 1e-6f)
        }
        // 圆珠:轻/重比应显著小于钢笔
        val penSpan = PressureCurve.widthRatio(InkTool.PEN, 1f, PressureGamma.STANDARD) -
            PressureCurve.widthRatio(InkTool.PEN, 0f, PressureGamma.STANDARD)
        val ballSpan = PressureCurve.widthRatio(InkTool.BALL, 1f, PressureGamma.STANDARD) -
            PressureCurve.widthRatio(InkTool.BALL, 0f, PressureGamma.STANDARD)
        assertTrue(ballSpan < penSpan)
    }

    @Test fun `灵敏档低压力即出粗`() {
        val soft = PressureCurve.curve(0.3f, PressureGamma.SOFT)
        val std = PressureCurve.curve(0.3f, PressureGamma.STANDARD)
        val sens = PressureCurve.curve(0.3f, PressureGamma.SENSITIVE)
        assertTrue(soft < std && std < sens)
    }
}
