package com.milknote.app.ui.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** milkquiz 解析、判题与降级口径(纯 JVM)。 */
class QuizDslTest {

    private val fullSource = """
        ### 1. [单选][4分] 下列哪个集合与自然数集合不等势?
        A. 整数集合
        B. 有理数集合
        C. 素数集合
        D. 无理数集合
        ::: answer
        D
        :::
        ::: analysis
        整数、有理数、素数集合都是可数无限集;无理数集合不可数。
        :::
        ::: knowledge 可数集, 不可数集
        :::

        ### 2. [多选][4分] 下列哪些集合是可数集?
        A. 整数集合
        B. 有理数集合
        C. 无理数集合
        D. 素数集合
        ::: answer
        A,B,D
        :::

        ### 3. [判断][2分] 无限集合一定与自然数集合等势。
        ::: answer
        错误
        :::

        ### 4. [填空][4分] 与自然数集合等势的集合的基数记作 ____。
        ::: answer
        ℵ0
        :::
    """.trimIndent()

    @Test
    fun `四类题型与分值解析`() {
        val doc = QuizDsl.parse(fullSource, "1.2 综合自测", declaredTotal = 20)

        assertEquals("1.2 综合自测", doc.title)
        assertEquals(4, doc.questions.size)
        assertEquals(listOf(4, 4, 2, 4), doc.questions.map { it.score })
        assertEquals(14, doc.maxScore)
        assertEquals(QuizKind.SINGLE, doc.questions[0].kind)
        assertEquals(QuizKind.MULTIPLE, doc.questions[1].kind)
        assertEquals(QuizKind.TRUE_FALSE, doc.questions[2].kind)
        assertEquals(QuizKind.FILL, doc.questions[3].kind)

        assertEquals(setOf("D"), doc.questions[0].answerLabels)
        assertEquals(setOf("A", "B", "D"), doc.questions[1].answerLabels)
        assertEquals("错误", doc.questions[2].answer)
        assertEquals(listOf("ℵ0"), doc.questions[3].answerAlternatives)
        assertEquals(listOf("可数集", "不可数集"), doc.questions[0].knowledge)
        assertNotNull(doc.questions[0].analysis)

        assertTrue("标注总分与题目合计不一致应给 warning", doc.issues.any {
            it.severity == QuizSeverity.WARNING && it.message.contains("不一致")
        })
        assertFalse(doc.hasError)
    }

    @Test
    fun `判题要求完全一致且填空归一化`() {
        val doc = QuizDsl.parse(fullSource, declaredTotal = 20)
        val answers = mapOf(
            1 to QuizAnswer.Choice(setOf("D")),
            2 to QuizAnswer.Choice(setOf("A", "B", "D")),
            3 to QuizAnswer.Choice(setOf("错误")),
            4 to QuizAnswer.Text("  ℵ0 "),
        )
        val result = QuizDsl.grade(doc, answers)
        assertEquals(14, result.score)
        assertEquals(14, result.maxScore)
        assertEquals(listOf(1, 2, 3, 4), result.correct)
        assertTrue(result.wrong.isEmpty())

        val partial = QuizDsl.grade(
            doc,
            mapOf(2 to QuizAnswer.Choice(setOf("A", "B"))),
        )
        assertEquals(0, partial.score)
        assertEquals(listOf(2), partial.wrong)
        assertEquals(listOf(1, 3, 4), partial.unanswered)
    }

    @Test
    fun `填空忽略全角空格与大小写`() {
        assertEquals("abc 12", QuizDsl.normalizeFillAnswer("  ＡＢＣ\u3000 １２  "))
        assertEquals("正确。", QuizDsl.normalizeFillAnswer("  正确。"))
    }

    @Test
    fun `坏题降级但不丢弃题号与题干`() {
        val source = """
            ### 1. [单选][4分] 缺少答案
            A. 甲
            B. 乙
            :::
            ### 2. [多选][2分] 正常题
            A. 甲
            B. 乙
            ::: answer
            A,B
            :::
        """.trimIndent()
        val doc = QuizDsl.parse(source, declaredTotal = 6)
        assertEquals(2, doc.questions.size)
        assertNotNull(doc.questions[0].error)
        assertEquals("缺少答案", doc.questions[0].stem)
        assertNull(doc.questions[1].error)
        assertTrue(doc.issues.any { it.severity == QuizSeverity.ERROR })
        assertEquals(2, doc.maxScore)
        assertEquals(1, doc.invalidCount)
    }

    @Test
    fun `缺省分值按总分均分`() {
        val source = """
            ### 1. [单选] 甲
            A. 一
            B. 二
            ::: answer
            A
            :::
            ### 2. [单选] 乙
            A. 一
            B. 二
            ::: answer
            B
            :::
        """.trimIndent()
        val doc = QuizDsl.parse(source, declaredTotal = 10)
        assertEquals(listOf(5, 5), doc.questions.map { it.score })
        assertEquals(10, doc.maxScore)
    }

    @Test
    fun `空测验给可读错误`() {
        val doc = QuizDsl.parse("只有一些说明文字", "空测验")
        assertTrue(doc.questions.isEmpty())
        assertTrue(doc.hasError)
        assertTrue(doc.issues.any { it.message.contains("没有题目") })
    }

    @Test
    fun `整卷模式与通过线模块`() {
        val source = """
            ### 1. [单选][50分] 集合题
            A. 甲
            B. 乙
            ::: answer
            A
            :::
            ::: knowledge 集合, 幂集
            :::
            ### 2. [单选][50分] 函数题
            A. 甲
            B. 乙
            ::: answer
            B
            :::
        """.trimIndent()
        val doc = QuizDsl.parse(
            source,
            fallbackTitle = "整卷",
            modeHint = "exam",
            passHint = 80,
            courseHint = "discrete-1",
            quizIdHint = "exam-2",
            moduleHint = "集合论",
        )
        assertEquals(QuizMode.EXAM, doc.mode)
        assertEquals(80, doc.passScore)
        assertEquals("discrete-1", doc.courseId)
        assertEquals("exam-2", doc.quizId)
        assertEquals("集合论", doc.moduleOf(doc.questions[1]))
        assertEquals("集合", doc.moduleOf(doc.questions[0]))
        assertTrue(doc.passed(80))
        assertTrue(!doc.passed(70))
        assertEquals(80, doc.scorePercent(80))
    }

    @Test
    fun `整卷缺少 id 给 warning`() {
        val doc = QuizDsl.parse(
            "### 1. [单选][10分] 题\nA. 甲\nB. 乙\n::: answer\nA\n:::",
            modeHint = "exam",
        )
        assertTrue(doc.mode == QuizMode.EXAM)
        assertTrue(doc.issues.any { it.message.contains("缺少 id") })
    }
}
