package com.milknote.app.ui.agent

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.milknote.app.agent.LearningAttempt
import com.milknote.app.agent.LearningLesson
import com.milknote.app.agent.LearningScore
import com.milknote.app.agent.LearningState
import com.milknote.app.agent.LearningStore
import com.milknote.app.ui.theme.MilkTheme
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** 课程/学情/交互/绘图卡的真实 Compose 行为与窄屏布局。 */
class LearningCardsTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val root: File = Files.createTempDirectory("learning-cards").toFile()
    private val store = LearningStore(
        appFilesDir = { root },
        notebookDir = { null },
        clock = { 10L },
    )

    private val lessonSource = """
        - [x] 1.1 集合的基本知识 | 已完成
        - [ ] 1.2 无限集的度量问题 | 约8分钟
        ::: gate quiz="exam-1" pass="80"
        开始第05讲
        :::
    """.trimIndent()

    private val statsSource = ""

    @After
    fun cleanup() {
        root.deleteRecursively()
    }

    @Test
    fun `课程门控未通过时禁用且显示原因`() {
        rule.setContent {
            MilkTheme {
                LessonCard(
                    block = MarkdownLite.Block.Lesson(lessonSource, "第一章", "c", 50),
                    notebookId = null,
                    store = store,
                )
            }
        }
        rule.onNodeWithText("未解锁").assertIsNotEnabled()
        rule.onNodeWithText("完成「exam-1」并达到 80% 后解锁", substring = true).assertExists()
        rule.onNodeWithText("50%").assertExists()
    }

    @Test
    fun `提交通过后门控解锁`() {
        var started: LessonGateView? = null
        store.recordAttempt(
            "c",
            LearningAttempt(
                quizId = "exam-1",
                score = 85,
                maxScore = 100,
                modules = mapOf("集合" to LearningScore(8, 10)),
            ),
            null,
        )
        rule.setContent {
            MilkTheme {
                LessonCard(
                    block = MarkdownLite.Block.Lesson(lessonSource, "第一章", "c", 50),
                    notebookId = null,
                    store = store,
                    onGate = { started = it },
                )
            }
        }
        rule.waitUntil(5_000) { rule.onAllNodesWithText("开始").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("开始").assertIsEnabled().performClick()
        rule.runOnIdle { assertTrue(started?.label == "开始第05讲" && started?.unlocked == true) }
        rule.onNodeWithText("已通过：85/100").assertExists()
    }

    @Test
    fun `学情卡空态`() {
        rule.setContent {
            MilkTheme {
                StatsCard(
                    block = MarkdownLite.Block.Stats(statsSource, "报告", "c", "exam-1", "score,grid"),
                    notebookId = null,
                    store = store,
                )
            }
        }
        rule.onNodeWithText("暂无作答记录").assertExists()
    }

    @Test
    fun `学情卡显示分数与逐题网格`() {
        store.recordAttempt(
            "c",
            LearningAttempt(
                quizId = "exam-1",
                score = 80,
                maxScore = 100,
                questionCount = 4,
                wrong = listOf(3),
                modules = mapOf("集合" to LearningScore(3, 4)),
            ),
            null,
        )
        rule.setContent {
            MilkTheme {
                StatsCard(
                    block = MarkdownLite.Block.Stats(statsSource, "报告", "c", "exam-1", "score,grid"),
                    notebookId = null,
                    store = store,
                )
            }
        }
        rule.onAllNodesWithText("80").onFirst().assertExists()
        rule.onNodeWithContentDescription("第3题 错误").assertExists()
    }

    @Test
    fun `鸽笼实验步进重算`() {
        rule.setContent {
            MilkTheme {
                InteractiveCard(
                    MarkdownLite.Block.Interactive(
                        source = "",
                        title = "鸽笼原理",
                        type = "pigeonhole",
                        params = mapOf("pigeons" to "4", "holes" to "3"),
                    ),
                )
            }
        }
        repeat(4) { rule.onNodeWithText("放一只").performClick() }
        rule.onNodeWithText("已放入 4/4", substring = true).assertExists()
        rule.onNodeWithText("结论：", substring = true).assertExists()
    }

    @Test
    fun `绘图卡滑块与插入按钮可见`() {
        rule.setContent {
            MilkTheme {
                PlotCard(
                    block = MarkdownLite.Block.Plot(
                        source = """
                            slider: a=1 | min=0 | max=5 | step=0.5 | label: 振幅
                            expr: a*sin(x) | color: accent
                            point: x=1 | y=0 | label: A
                        """.trimIndent(),
                        title = "正弦族",
                        type = "function",
                        xMin = "-3",
                        xMax = "3",
                        yMin = "-5",
                        yMax = "5",
                    ),
                    onInsert = { _, _ -> },
                )
            }
        }
        rule.onNodeWithText("正弦族").assertExists()
        rule.onNodeWithText("振幅 = 1", substring = true).assertExists()
        rule.onNodeWithText("插入当前页").assertIsEnabled()
    }

    @Test
    fun `360dp 窄屏下四张新卡不崩溃`() {
        rule.setContent {
            MilkTheme(darkTheme = true) {
                Box(Modifier.width(360.dp)) {
                    Column {
                        LessonCard(
                            block = MarkdownLite.Block.Lesson(lessonSource, "第一章", "c", 50),
                            notebookId = null,
                            store = store,
                        )
                        StatsCard(
                            block = MarkdownLite.Block.Stats(statsSource, "报告", "c", "exam-1", "score,grid"),
                            notebookId = null,
                            store = store,
                        )
                        InteractiveCard(
                            MarkdownLite.Block.Interactive(
                                source = "",
                                title = "切片",
                                type = "natural_numbers",
                                params = mapOf("max" to "5", "current" to "3"),
                            ),
                        )
                        PlotCard(
                            block = MarkdownLite.Block.Plot(
                                source = "expr: arctan(x)/pi + 0.5 | color: accent",
                                title = "映射",
                                type = "function",
                                xMin = "-6",
                                xMax = "6",
                                yMin = "0",
                                yMax = "1",
                            ),
                        )
                    }
                }
            }
        }
        rule.onNodeWithText("第一章").assertExists()
        rule.onNodeWithText("报告").assertExists()
        rule.onNodeWithText("切片").assertExists()
        rule.onNodeWithText("映射").assertExists()
        assertTrue(true)
    }
}
