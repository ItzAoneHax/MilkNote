package com.milknote.app.ui.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** milkchart 数据解析与轴范围校验(纯 JVM)。 */
class ChartDslTest {

    @Test
    fun `柱状图正常数据`() {
        val doc = ChartDsl.parse(
            source = """
                集合基础 | 80
                专项强化 | 80
                运算卷一 | 80
                运算卷二 | 100
            """.trimIndent(),
            fallbackTitle = "历次成绩",
            typeHint = "bar",
            yMinHint = "0",
            yMaxHint = "100",
        )
        assertEquals("历次成绩", doc.title)
        assertEquals(ChartType.BAR, doc.type)
        assertEquals(4, doc.points.size)
        assertEquals(ChartPoint("运算卷二", 100f), doc.points.last())
        assertEquals(0f, doc.yMin)
        assertEquals(100f, doc.yMax)
        assertTrue(doc.issues.isEmpty())
    }

    @Test
    fun `折线图与负值`() {
        val doc = ChartDsl.parse(
            "一月 | -5\n二月 | 10\n三月 | 3",
            typeHint = "line",
        )
        assertEquals(ChartType.LINE, doc.type)
        assertEquals(-5f, doc.minValue)
        assertEquals(10f, doc.maxValue)
        assertTrue(doc.issues.isEmpty())
    }

    @Test
    fun `坏行只忽略该行并给 warning`() {
        val doc = ChartDsl.parse("甲 | 1\n这一行没有分隔符\n乙 | 不是数字\n丙 | 3")
        assertEquals(2, doc.points.size)
        assertEquals(listOf("甲", "丙"), doc.points.map { it.label })
        assertTrue(doc.issues.count { it.severity == ChartSeverity.WARNING } >= 2)
        assertTrue(!doc.hasError)
    }

    @Test
    fun `空数据是 error`() {
        val doc = ChartDsl.parse("说明文字\n\n")
        assertTrue(doc.points.isEmpty())
        assertTrue(doc.hasError)
        assertTrue(doc.issues.any { it.message.contains("没有可用数据") })
    }

    @Test
    fun `轴范围倒置与未知类型是 error`() {
        val inverted = ChartDsl.parse("甲 | 1", yMinHint = "100", yMaxHint = "0")
        assertTrue(inverted.hasError)
        assertTrue(inverted.issues.any { it.message.contains("yMin") })

        val unknown = ChartDsl.parse("甲 | 1", typeHint = "radar")
        assertTrue(unknown.hasError)
        assertEquals(ChartType.BAR, unknown.type)
    }

    @Test
    fun `标签可含空格与竖线`() {
        val doc = ChartDsl.parse("第一次 月考 | 88\nA|B 组 | 92")
        assertEquals(listOf("第一次 月考", "A|B 组"), doc.points.map { it.label })
        assertEquals(listOf(88f, 92f), doc.points.map { it.value })
        assertNull(doc.issues.firstOrNull { it.severity == ChartSeverity.ERROR })
        assertNotNull(doc.points.first())
    }
}
