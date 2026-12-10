package com.milknote.app.ui.agent

import com.milknote.app.agent.LearningAttempt
import com.milknote.app.agent.LearningLesson
import com.milknote.app.agent.LearningScore
import com.milknote.app.agent.LearningState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** milklesson:解析、store 合并、进度推导与门控。 */
class LessonDslTest {

    private val source = """
        - [x] 1.1 集合的基本知识 | 已通过阶段考核
        - [ ] 1.2.1 无限集的度量问题 | 约8分钟
        - [ ] 1.2.2 自然数的集合定义 | 约5分钟
        ::: gate quiz="set-exam-2" pass="80"
        开始第04讲：无限集的度量问题
        :::
    """.trimIndent()

    @Test
    fun `解析讲次与门控`() {
        val doc = LessonDsl.parse(source, "第一章 集合论", "discrete-1", 30)
        assertEquals("第一章 集合论", doc.title)
        assertEquals("discrete-1", doc.courseId)
        assertEquals(3, doc.items.size)
        assertTrue(doc.items.first().done)
        assertEquals(8, doc.items[1].minutes)
        assertEquals("set-exam-2", doc.gate?.quizId)
        assertEquals(80, doc.gate?.passScore)
        assertEquals("开始第04讲：无限集的度量问题", doc.gate?.label)
    }

    @Test
    fun `没有讲次时使用显式进度并给 warning`() {
        val doc = LessonDsl.parse("", "空课程", "c", 30)
        assertEquals(30, doc.declaredProgress)
        assertTrue(doc.issues.any { it.message.contains("没有讲次") })
    }

    @Test
    fun `store 状态优先并推导进度`() {
        val doc = LessonDsl.parse(source, "第一章", "discrete-1", 30)
        val state = LearningState(
            courseId = "discrete-1",
            lessons = listOf(
                LearningLesson("1.1", "集合", "store 已完成", done = true),
                LearningLesson("1.2.1", "无限集", "store 进行中", done = true),
                LearningLesson("1.2.2", "自然数", "store 待学习", done = false),
            ),
            progress = 10,
        )
        val view = LessonDsl.merge(doc, state)
        assertEquals(67, view.progress)
        assertTrue(view.items[1].done)
        assertEquals("store 进行中", view.items[1].status)
        assertFalse(view.items[2].done)
    }

    @Test
    fun `门控没有 attempt 时禁用`() {
        val doc = LessonDsl.parse(source, "第一章", "c", 0)
        val view = LessonDsl.merge(doc, LearningState("c"))
        val gate = view.gate
        assertNotNull(gate)
        assertFalse(gate!!.unlocked)
        assertTrue(gate.reason.contains("set-exam-2"))
    }

    @Test
    fun `门控达到通过线才解锁`() {
        val doc = LessonDsl.parse(source, "第一章", "c", 0)
        val passed = LearningState(
            courseId = "c",
            attempts = listOf(LearningAttempt("set-exam-2", 82, 100, modules = mapOf("集合" to LearningScore(8, 10)))),
        )
        val gate = LessonDsl.merge(doc, passed).gate
        assertNotNull(gate)
        assertTrue(gate!!.unlocked)
        assertTrue(gate.reason.contains("82/100"))

        val failed = passed.copy(attempts = listOf(LearningAttempt("set-exam-2", 79, 100)))
        assertFalse(LessonDsl.merge(doc, failed).gate!!.unlocked)
    }

    @Test
    fun `坏 gate 缺少 quiz 是 error`() {
        val doc = LessonDsl.parse(
            "- [ ] 1.1 集合\n::: gate pass=\"80\"\n开始\n:::",
            "坏课程",
            "c",
            0,
        )
        assertTrue(doc.issues.any { it.severity == LessonSeverity.ERROR && it.message.contains("quiz") })
    }
}
