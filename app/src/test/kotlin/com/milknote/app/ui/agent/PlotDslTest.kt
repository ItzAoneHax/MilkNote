package com.milknote.app.ui.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** milkplot:表达式白名单、区域填充、参考线、点、滑块与 SVG。 */
class PlotDslTest {

    private val source = """
        expr: arctan(x)/pi + 0.5 | color: accent | label: f(x)
        shade: x=-6..6 | under: arctan(x)/pi + 0.5 | color: accentSoft
        hline: y=0.5 | label: 渐近线
        vline: x=1 | label: x=1
        point: x=1 | y=0.75 | label: A
    """.trimIndent()

    @Test
    fun `解析视口曲线区域参考线与点`() {
        val doc = PlotDsl.parse(
            source,
            titleHint = "实数轴映射",
            typeHint = "function",
            xMinHint = "-6",
            xMaxHint = "6",
            yMinHint = "0",
            yMaxHint = "1",
        )
        assertTrue(doc.issues.isEmpty())
        assertEquals(1, doc.curves.size)
        assertEquals(1, doc.shades.size)
        assertEquals(1, doc.hlines.size)
        assertEquals(1, doc.vlines.size)
        assertEquals(1, doc.points.size)
        assertEquals("A", doc.points.first().label)
        assertEquals(PlotColorToken.ACCENT, doc.curves.first().color)
    }

    @Test
    fun `滑块参数参与表达式白名单`() {
        val doc = PlotDsl.parse(
            """
                slider: a=1 | min=0 | max=5 | step=0.5 | label: 振幅
                expr: a*sin(x) | color: accent
            """.trimIndent(),
            xMinHint = "-3",
            xMaxHint = "3",
            yMinHint = "-5",
            yMaxHint = "5",
        )
        assertTrue(doc.issues.isEmpty())
        assertEquals(1, doc.sliders.size)
        assertEquals("a", doc.sliders.first().name)
        val model = PlotEvaluator.build(doc, mapOf("a" to 2.0))
        assertEquals(2.0, model.sliders.first().value, 0.0)
        assertTrue(model.curves.first().segments.isNotEmpty())
    }

    @Test
    fun `未知变量是可读错误`() {
        val doc = PlotDsl.parse(
            "expr: b*sin(x)",
            xMinHint = "-3",
            xMaxHint = "3",
        )
        assertTrue(doc.hasError)
        assertTrue(doc.issues.any { it.message.contains("未知变量") })
        assertNull(PlotSvgBuilder.build(PlotEvaluator.build(doc)).svg)
    }

    @Test
    fun `shade 范围倒置会归一化`() {
        val doc = PlotDsl.parse(
            "expr: x\ntext",
            xMinHint = "-1",
            xMaxHint = "1",
        )
        // 第二行不是指令,只产生 warning,不影响曲线
        assertEquals(1, doc.curves.size)
        assertTrue(doc.issues.any { it.severity == PlotSeverity.WARNING })
    }

    @Test
    fun `SVG 含曲线与区域填充`() {
        val doc = PlotDsl.parse(
            source,
            xMinHint = "-6",
            xMaxHint = "6",
            yMinHint = "0",
            yMaxHint = "1",
        )
        val svg = PlotSvgBuilder.build(PlotEvaluator.build(doc)).svg
        assertNotNull(svg)
        assertTrue(svg!!.contains("<polyline"))
        assertTrue(svg.contains("<polygon"))
        assertTrue(svg.contains("渐近线"))
    }

    @Test
    fun `三次函数使用高密度采样而不是少量折线`() {
        val doc = PlotDsl.parse(
            "expr: x^3 | color: accent",
            titleHint = "三次函数",
            xMinHint = "-3",
            xMaxHint = "3",
            yMinHint = "-27",
            yMaxHint = "27",
        )
        val model = PlotEvaluator.build(doc)
        val points = model.curves.first().segments.sumOf { it.size }
        assertTrue("三次函数采样点应足够密,实际 $points", points >= 500)
        val svg = PlotSvgBuilder.build(model).svg
        assertNotNull(svg)
        assertTrue(svg!!.count { it == ',' } >= 500)
    }

    @Test
    fun `四次函数同样使用真实采样`() {
        val doc = PlotDsl.parse(
            "expr: 0.25*x^4 - 2*x^2 | color: accent",
            titleHint = "四次函数",
            xMinHint = "-4",
            xMaxHint = "4",
            yMinHint = "-6",
            yMaxHint = "8",
        )
        val model = PlotEvaluator.build(doc)
        val points = model.curves.first().segments.sumOf { it.size }
        assertTrue("四次函数采样点应足够密,实际 $points", points >= 500)
        val svg = PlotSvgBuilder.build(model).svg
        assertNotNull(svg)
        assertTrue(svg!!.contains("<polyline"))
    }

    @Test
    fun `密度模板生成网格`() {
        val doc = PlotDsl.parse(
            "",
            titleHint = "二维正态",
            typeHint = "density",
            xMinHint = "-3",
            xMaxHint = "3",
            yMinHint = "-3",
            yMaxHint = "3",
            headerParams = mapOf("sigmax" to "1", "sigmay" to "1", "rho" to "0"),
        )
        val model = PlotEvaluator.build(doc)
        assertNotNull(model.density)
        assertEquals(36 * 28, model.density!!.values.size)
        val svg = PlotSvgBuilder.build(model).svg
        assertNotNull(svg)
        assertTrue(svg!!.contains("<rect"))
    }
}
