package com.milknote.app.ui.agent

import com.milknote.agent.MiniSvgNode
import com.milknote.agent.MiniSvgSanitizer
import com.milknote.agent.MiniSvgViewBox
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 图表 SVG 生成结果必须能被 MiniSvgSanitizer 接受,且文字不越界。 */
class MiniChartSvgBuilderTest {

    private fun chart(source: String, type: String = "bar", yMin: String? = null, yMax: String? = null): ChartDocument =
        ChartDsl.parse(source, "测试图表", type, yMin, yMax)

    @Test
    fun `柱状图生成轴刻度标签且全部在画布内`() {
        val result = MiniChartSvgBuilder.build(
            chart("甲 | 80\n乙 | 92\n丙 | 100", yMin = "0", yMax = "100"),
        )
        val svg = result.svg
        assertNotNull(svg)
        assertNull(result.error)
        assertTrue(svg!!.contains("<line"))
        assertTrue(svg.contains("<rect"))
        assertTrue(svg.contains("<text"))
        assertFalse(svg.contains("<script"))
        assertFalse(svg.contains("<style"))
        assertFalse(svg.contains("<foreignObject"))

        val validation = MiniSvgSanitizer.sanitize(svg)
        assertTrue(validation.errors.toString(), validation.ok)
        assertTextInside(validation.document!!.children, validation.document!!.viewBox)
        assertTrue(svg.contains(">100<"))
    }

    @Test
    fun `折线图生成折线与数据点`() {
        val result = MiniChartSvgBuilder.build(chart("一月 | -5\n二月 | 10\n三月 | 3", type = "line"))
        val svg = result.svg
        assertNotNull(svg)
        assertTrue(svg!!.contains("<polyline"))
        assertTrue(svg.contains("<circle"))
        val validation = MiniSvgSanitizer.sanitize(svg)
        assertTrue(validation.errors.toString(), validation.ok)
        assertTextInside(validation.document!!.children, validation.document!!.viewBox)
    }

    @Test
    fun `空数据与非法轴范围不生成 SVG`() {
        val empty = MiniChartSvgBuilder.build(chart(""))
        assertNull(empty.svg)
        assertNotNull(empty.error)

        val inverted = MiniChartSvgBuilder.build(chart("甲 | 1", yMin = "10", yMax = "0"))
        assertNull(inverted.svg)
        assertNotNull(inverted.error)
    }

    @Test
    fun `长标签截断后仍在画布内`() {
        val label = "这是一个非常非常长的标签名称用来验证截断"
        val result = MiniChartSvgBuilder.build(chart("$label | 42"))
        val svg = result.svg
        assertNotNull(svg)
        assertFalse(svg!!.contains(label))
        val validation = MiniSvgSanitizer.sanitize(svg)
        assertTrue(validation.ok)
        assertTextInside(validation.document!!.children, validation.document!!.viewBox)
    }

    @Test
    fun `饼图生成扇形与图例`() {
        val doc = ChartDsl.parse("甲 | 60\n乙 | 40", "占比", "pie")
        val result = MiniChartSvgBuilder.build(doc)
        assertNotNull(result.svg)
        assertTrue(result.svg!!.contains("<path"))
        assertTrue(result.svg!!.contains("60"))
        assertTrue(MiniSvgSanitizer.sanitize(result.svg).ok)
    }

    @Test
    fun `面积图生成填充多边形`() {
        val doc = ChartDsl.parse("一月 | 10\n二月 | 20\n三月 | 15", "面积", "area")
        val result = MiniChartSvgBuilder.build(doc)
        assertNotNull(result.svg)
        assertTrue(result.svg!!.contains("<polygon"))
        assertTrue(result.svg.contains("<polyline"))
    }

    @Test
    fun `堆叠图生成系列矩形`() {
        val doc = ChartDsl.parse(
            "A | 1 | 2\nB | 2 | 1",
            "堆叠",
            "stacked",
            seriesHint = "甲,乙",
        )
        val result = MiniChartSvgBuilder.build(doc)
        assertNotNull(result.svg)
        assertTrue(result.svg!!.contains("<rect"))
        assertTrue(result.svg.contains("甲"))
        assertTrue(MiniSvgSanitizer.sanitize(result.svg).ok)
    }

    @Test
    fun `参考线与标注进入 SVG`() {
        val doc = ChartDsl.parse(
            "A | 60\nB | 90",
            "参考线",
            "bar",
            referenceHint = "80",
            referenceLabelHint = "及格线",
        )
        val result = MiniChartSvgBuilder.build(doc)
        assertNotNull(result.svg)
        assertTrue(result.svg!!.contains("及格线"))
        assertTrue(result.svg.contains("stroke-dasharray"))
    }

    private fun assertTextInside(nodes: List<MiniSvgNode>, viewBox: MiniSvgViewBox) {
        nodes.forEach { node ->
            if (node is MiniSvgNode.Element) {
                if (node.tag == "text") {
                    val x = node.attributes["x"]?.toFloatOrNull() ?: 0f
                    val y = node.attributes["y"]?.toFloatOrNull() ?: 0f
                    assertTrue(
                        "text x 越界:$x,范围 ${viewBox.minX}..${viewBox.maxX}",
                        x >= viewBox.minX && x <= viewBox.maxX,
                    )
                    assertTrue(
                        "text y 越界:$y,范围 ${viewBox.minY}..${viewBox.maxY}",
                        y >= viewBox.minY && y <= viewBox.maxY,
                    )
                }
                assertTextInside(node.children, viewBox)
            }
        }
    }
}
