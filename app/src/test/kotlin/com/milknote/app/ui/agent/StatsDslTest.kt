package com.milknote.app.ui.agent

import com.milknote.app.agent.LearningAttempt
import com.milknote.app.agent.LearningScore
import com.milknote.app.agent.LearningState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** milkstats:空态、最近一次、模块/趋势/薄弱点与 show 过滤。 */
class StatsDslTest {

    private fun state(): LearningState = LearningState(
        courseId = "discrete-1",
        attempts = listOf(
            LearningAttempt(
                quizId = "exam-2",
                score = 60,
                maxScore = 100,
                questionCount = 10,
                wrong = listOf(2, 5),
                unanswered = listOf(8),
                modules = mapOf(
                    "集合" to LearningScore(4, 5),
                    "双射" to LearningScore(1, 3),
                ),
                types = mapOf(
                    "单选" to LearningScore(5, 7),
                    "填空" to LearningScore(2, 3),
                ),
            ),
            LearningAttempt(
                quizId = "exam-2",
                score = 80,
                maxScore = 100,
                questionCount = 10,
                wrong = listOf(4),
                modules = mapOf(
                    "集合" to LearningScore(5, 5),
                    "双射" to LearningScore(2, 3),
                ),
                types = mapOf("单选" to LearningScore(6, 7), "填空" to LearningScore(2, 3)),
            ),
        ),
    )

    @Test
    fun `没有记录时是空态`() {
        val doc = StatsDsl.parse("", "报告", "c", "q")
        val report = StatsDsl.build(doc, null)
        assertFalse(report.hasData)
        assertTrue(report.grid.isEmpty())
        assertTrue(report.trend.isEmpty())
    }

    @Test
    fun `最近一次成绩与较上次变化`() {
        val doc = StatsDsl.parse("", "报告", "discrete-1", "exam-2")
        val report = StatsDsl.build(doc, state())
        assertTrue(report.hasData)
        assertEquals(80, report.score)
        assertEquals(100, report.maxScore)
        assertEquals(20, report.delta)
        assertEquals(2, report.attempts)
        assertEquals(2, report.trend.size)
    }

    @Test
    fun `逐题网格标记错题与未答`() {
        val doc = StatsDsl.parse("", "报告", "discrete-1", "exam-2")
        val report = StatsDsl.build(doc, state())
        assertEquals(10, report.grid.size)
        assertEquals(StatsGridState.CORRECT, report.grid[0].state)
        assertEquals(StatsGridState.WRONG, report.grid[3].state)
        assertEquals(StatsGridState.CORRECT, report.grid[1].state)
        assertEquals(StatsGridState.CORRECT, report.grid[2].state)
    }

    @Test
    fun `模块正确率与薄弱点`() {
        val doc = StatsDsl.parse("", "报告", "discrete-1", "exam-2")
        val report = StatsDsl.build(doc, state())
        val module = report.modules.first { it.name == "双射" }
        assertEquals(2, module.correct)
        assertEquals(3, module.total)
        assertEquals(2f / 3f, module.accuracy, 0.001f)
        assertTrue(report.weakModules.isEmpty()) // 66% 高于 60% 阈值
    }

    @Test
    fun `show 只解析已知项并忽略未知项`() {
        val doc = StatsDsl.parse(
            "show: score, grid, unknown",
            "报告",
            "c",
            "q",
        )
        assertTrue(StatsSection.SCORE in doc.show)
        assertTrue(StatsSection.GRID in doc.show)
        assertTrue(doc.issues.any { it.message.contains("unknown") })
    }

    @Test
    fun `quiz 为空时使用全部 attempts`() {
        val doc = StatsDsl.parse("", "报告", "discrete-1", "")
        val report = StatsDsl.build(doc, state())
        assertTrue(report.hasData)
        assertEquals(80, report.score)
        assertTrue(doc.issues.any { it.message.contains("最近一次") })
    }
}
