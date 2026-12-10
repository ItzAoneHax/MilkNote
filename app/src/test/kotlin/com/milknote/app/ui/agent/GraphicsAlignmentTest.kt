package com.milknote.app.ui.agent

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 图形位置审计:点、曲线、参考线、柱/折线/饼图必须共用同一套坐标映射,
 * 越界值贴绘图区边缘,不能画到标题或刻度上。
 */
class GraphicsAlignmentTest {

    private fun elements(svg: String, tag: String): List<Map<String, String>> =
        Regex("<$tag\\b([^>]*)>").findAll(svg).map { match ->
            Regex("([A-Za-z][A-Za-z0-9:_-]*)\\s*=\\s*\"([^\"]*)\"").findAll(match.groupValues[1])
                .associate { it.groupValues[1] to it.groupValues[2] }
        }.toList()

    private fun hasElement(
        svg: String,
        tag: String,
        vararg attrs: Pair<String, String>,
    ): Boolean = elements(svg, tag).any { element ->
        attrs.all { (key, value) -> element[key] == value }
    }

    private fun plotSvg(source: String): String {
        val doc = PlotDsl.parse(
            source,
            xMinHint = "-1",
            xMaxHint = "1",
            yMinHint = "0",
            yMaxHint = "1",
        )
        val result = PlotSvgBuilder.build(PlotEvaluator.build(doc))
        return result.svg ?: error("plot svg failed: ${result.error}")
    }

    @Test
    fun `plot 曲线点与参考线共用同一坐标`() {
        val svg = plotSvg(
            """
                expr: 0.5 | color: accent
                hline: y=0.5 | label: 中线
                vline: x=0 | label: 中轴
                point: x=0 | y=0.5 | label: P
            """.trimIndent(),
        )
        // 视口 -1..1 / 0..1: x=0 -> 338, y=0.5 -> 192
        assertTrue(hasElement(svg, "circle", "cx" to "338", "cy" to "192", "r" to "5"))
        assertTrue(hasElement(svg, "line", "x1" to "56", "y1" to "192", "x2" to "620", "y2" to "192"))
        assertTrue(hasElement(svg, "line", "x1" to "338", "y1" to "28", "x2" to "338", "y2" to "356"))
        assertTrue(svg.contains("338,192"))
    }

    @Test
    fun `plot 越界点贴边而不进入标题区`() {
        val svg = plotSvg(
            """
                expr: x
                point: x=5 | y=2 | label: 越界
            """.trimIndent(),
        )
        // x=5 超过 xMax=1 -> 620;y=2 超过 yMax=1 -> 28
        assertTrue(hasElement(svg, "circle", "cx" to "620", "cy" to "28", "r" to "5"))
        assertTrue(!svg.contains("cx=\"640\""))
        assertTrue(!svg.contains("cy=\"8\""))
    }

    @Test
    fun `柱状图柱顶与 y 轴刻度对齐`() {
        val doc = ChartDsl.parse(
            "低 | 0\n高 | 100",
            "柱状对齐",
            "bar",
            yMinHint = "0",
            yMaxHint = "100",
        )
        val svg = MiniChartSvgBuilder.build(doc).svg ?: error("bar svg failed")
        // plotTop=72, slot=272, 第二个柱 cx=480, barWidth=64 -> x=448
        assertTrue(hasElement(svg, "rect", "x" to "448", "y" to "72", "height" to "268"))
        assertTrue(hasElement(svg, "line", "y1" to "72", "y2" to "72"))
    }

    @Test
    fun `折线图端点与参考线位置一致`() {
        val doc = ChartDsl.parse(
            "低 | 0\n高 | 100",
            "折线对齐",
            "line",
            yMinHint = "0",
            yMaxHint = "100",
            referenceHint = "80",
        )
        val svg = MiniChartSvgBuilder.build(doc).svg ?: error("line svg failed")
        assertTrue(svg.contains("208,340"))
        assertTrue(svg.contains("480,72"))
        // y=80 -> 340 - 0.8 * 268 = 125.6
        assertTrue(hasElement(svg, "line", "y1" to "125.6", "y2" to "125.6"))
    }

    @Test
    fun `堆叠柱按累计高度对齐`() {
        val doc = ChartDsl.parse(
            "甲 | 1 | 2\n乙 | 3 | 4",
            "堆叠对齐",
            "stacked",
            yMinHint = "0",
            yMaxHint = "10",
            seriesHint = "系列一,系列二",
        )
        val svg = MiniChartSvgBuilder.build(doc).svg ?: error("stacked svg failed")
        // y=1 -> 313.2 (height 26.8);y=3 -> 259.6 (height 53.6)
        assertTrue(hasElement(svg, "rect", "x" to "174", "y" to "313.2", "height" to "26.8"))
        assertTrue(hasElement(svg, "rect", "x" to "174", "y" to "259.6", "height" to "53.6"))
    }

    @Test
    fun `饼图圆心与首片起点固定`() {
        val doc = ChartDsl.parse("甲 | 60\n乙 | 40", "饼图", "pie")
        val svg = MiniChartSvgBuilder.build(doc).svg ?: error("pie svg failed")
        // center (250,200), radius 120, 起始角 -90° -> (250,80)
        assertTrue(svg.contains("M 250 200 L 250 80"))
        assertTrue(svg.contains("A 120 120"))
    }
}
