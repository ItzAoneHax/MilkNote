package com.milknote.app.ui.agent

import com.milknote.app.agent.LearningAttempt
import com.milknote.app.agent.LearningScore
import com.milknote.app.agent.LearningState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 2 综合 fixture:一条消息里同时出现课程、交互、测验、学情、绘图、卡片与推导链,
 * 全部解析/计算/渲染源可生成(不依赖模拟器)。
 */
class Phase2FixtureTest {

    private val fixture = """
        ```milklesson title="第一章 集合论" course="discrete-1" progress="30"
        - [x] 1.1 集合的基本知识 | 已通过阶段考核
        - [ ] 1.2.1 无限集的度量问题 | 约8分钟
        - [ ] 1.2.2 自然数的集合定义 | 约5分钟
        - [ ] 1.3 集合的基本计数技术 | 下一阶段
        ::: gate quiz="set-exam-2" pass="80"
        开始第04讲：无限集的度量问题
        :::
        ```

        ```milkinteractive type="pigeonhole" title="鸽笼原理模拟器" pigeons="4" holes="3"
        ```

        ```milkinteractive type="mapping" title="自然数到平方数" target="square" limit="5"
        ```

        ```milkquiz id="set-exam-2" title="集合小测" total="20" mode="exam" pass="80" course="discrete-1" module="集合论"
        ### 1. [单选][10分] 下列哪个是空集?
        A. {∅}
        B. ∅
        ::: answer
        B
        :::
        ::: knowledge 集合, 空集
        :::
        ### 2. [判断][10分] 任何集合都是自身的子集。
        ::: answer
        正确
        :::
        ::: knowledge 幂集
        :::
        ```

        ```milkstats title="集合小测报告" course="discrete-1" quiz="set-exam-2" show="score,grid,types,modules,trend,weakness"
        ```

        ```milkplot type="function" title="实数轴映射到 (0,1)" xMin="-6" xMax="6" yMin="0" yMax="1"
        expr: arctan(x)/pi + 0.5 | color: accent | label: f(x)
        shade: x=-6..6 | under: arctan(x)/pi + 0.5 | color: accentSoft
        hline: y=0.5 | label: 渐近线
        point: x=1 | y=0.75 | label: A
        ```

        ```milkcards title="环和与环积" columns="2"
        ::: card title="上次相关题目" tone="error"
        计算错误
        :::
        ::: card title="本次相关题目" tone="success"
        3/3 正确
        :::
        ```

        ```milkderivation title="等价命题链"
        A ⊆ A
        <> 幂集定义
        A ∈ P(A)
        => 以上命题全部恒成立
        ```
    """.trimIndent()

    @Test
    fun `fixture 每个块都能解析并生成页面模型`() {
        val blocks = MarkdownLite.parse(fixture)
        val lesson = blocks.filterIsInstance<MarkdownLite.Block.Lesson>().single()
        val interactive = blocks.filterIsInstance<MarkdownLite.Block.Interactive>()
        val quiz = blocks.filterIsInstance<MarkdownLite.Block.Quiz>().single()
        val stats = blocks.filterIsInstance<MarkdownLite.Block.Stats>().single()
        val plot = blocks.filterIsInstance<MarkdownLite.Block.Plot>().single()
        val cards = blocks.filterIsInstance<MarkdownLite.Block.Cards>().single()
        val derivation = blocks.filterIsInstance<MarkdownLite.Block.Derivation>().single()
        assertEquals(2, interactive.size)

        val lessonDoc = LessonDsl.parse(lesson.source, lesson.title, lesson.course, lesson.progress)
        val passed = LearningState(
            courseId = "discrete-1",
            lessons = emptyList(),
            attempts = listOf(
                LearningAttempt(
                    quizId = "set-exam-2",
                    score = 80,
                    maxScore = 100,
                    questionCount = 2,
                    wrong = emptyList(),
                    modules = mapOf("集合" to LearningScore(1, 1), "幂集" to LearningScore(1, 1)),
                    types = mapOf("单选" to LearningScore(1, 1), "判断" to LearningScore(1, 1)),
                ),
            ),
        )
        val lessonView = LessonDsl.merge(lessonDoc, passed)
        assertTrue(lessonView.gate!!.unlocked)

        val pigeon = interactive.first { it.type == "pigeonhole" }
        val pigeonModel = InteractiveEngine.build(
            InteractiveDsl.parse(pigeon.source, pigeon.type, pigeon.title, pigeon.params),
        )
        assertTrue(pigeonModel is InteractiveResult.Ready)
        assertEquals(2, (pigeonModel as InteractiveResult.Ready).model.let {
            (it as PigeonholeModel).ceiling
        })

        val quizDoc = QuizDsl.parse(
            quiz.source, quiz.title, quiz.total, quiz.mode, quiz.pass, quiz.course, quiz.quizId, quiz.module,
        )
        assertEquals(2, quizDoc.questions.size)
        assertTrue(quizDoc.passed(80))
        assertEquals("集合", quizDoc.moduleOf(quizDoc.questions[0]))

        val statsDoc = StatsDsl.parse(stats.source, stats.title, stats.course, stats.quiz, stats.show)
        val report = StatsDsl.build(statsDoc, passed)
        assertTrue(report.hasData)
        assertEquals(80, report.score)
        assertEquals(2, report.grid.size)

        val plotDoc = PlotDsl.parse(
            plot.source, plot.title, plot.type, plot.xMin, plot.xMax, plot.yMin, plot.yMax, plot.params,
        )
        val plotModel = PlotEvaluator.build(plotDoc)
        val svg = PlotSvgBuilder.build(plotModel).svg
        assertNotNull(svg)
        assertTrue(svg!!.contains("渐近线"))

        val cardsDoc = CardsDsl.parseCards(cards.source, cards.title, cards.columns)
        assertEquals(2, cardsDoc.cards.size)
        val derivationDoc = CardsDsl.parseDerivation(derivation.source, derivation.title)
        assertEquals(4, derivationDoc.steps.size)
    }
}
