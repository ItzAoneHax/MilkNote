package com.milknote.app.ui.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** milksteps 多帧抽取与逐帧错误隔离(纯 JVM)。 */
class StepsDslTest {

    @Test
    fun `多帧与标题解析`() {
        val source = """
            ::: step 第 1 组
            <svg viewBox="0 0 640 220" xmlns="http://www.w3.org/2000/svg">
              <text x="20" y="40">自然数</text>
            </svg>
            :::
            ::: step 第 2 组
            <svg viewBox="0 0 640 220" xmlns="http://www.w3.org/2000/svg">
              <text x="20" y="40">正偶数</text>
            </svg>
            :::
        """.trimIndent()
        val doc = StepsDsl.parse(source, "一一对应")

        assertEquals("一一对应", doc.title)
        assertEquals(2, doc.frames.size)
        assertEquals(listOf("第 1 组", "第 2 组"), doc.frames.map { it.title })
        assertTrue(doc.frames[0].svg.startsWith("<svg"))
        assertTrue(doc.frames[0].svg.contains("自然数"))
        assertTrue(doc.issues.isEmpty())
        assertEquals(2, doc.renderableCount)
    }

    @Test
    fun `缺 SVG 与多 SVG 只坏单帧`() {
        val source = """
            ::: step 正常
            <svg viewBox="0 0 10 10"><text x="1" y="5">A</text></svg>
            :::
            ::: step 缺图
            这里只有文字
            :::
            ::: step 两张图
            <svg viewBox="0 0 10 10"><text x="1" y="5">B</text></svg>
            <svg viewBox="0 0 10 10"><text x="1" y="5">C</text></svg>
            :::
        """.trimIndent()
        val doc = StepsDsl.parse(source)

        assertEquals(3, doc.frames.size)
        assertNull(doc.frames[0].error)
        assertNotNull(doc.frames[1].error)
        assertTrue(doc.frames[1].error!!.contains("缺少"))
        assertNotNull(doc.frames[2].error)
        assertTrue(doc.frames[2].error!!.contains("只能包含一个"))
        assertEquals(1, doc.renderableCount)
    }

    @Test
    fun `未闭合帧保留内容并记 warning`() {
        val source = """
            ::: step 半截
            <svg viewBox="0 0 10 10"><text x="1" y="5">A</text></svg>
        """.trimIndent()
        val doc = StepsDsl.parse(source)

        assertEquals(1, doc.frames.size)
        assertEquals(1, doc.renderableCount)
        assertTrue(doc.issues.any { it.severity == StepsSeverity.WARNING })
    }

    @Test
    fun `没有 step 时给可读错误`() {
        val doc = StepsDsl.parse("<svg viewBox=\"0 0 10 10\"/>")
        assertTrue(doc.frames.isEmpty())
        assertTrue(doc.hasError)
        assertTrue(doc.issues.any { it.message.contains("没有找到") })
    }
}
