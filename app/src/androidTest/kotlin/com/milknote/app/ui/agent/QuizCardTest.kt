package com.milknote.app.ui.agent

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.milknote.app.agent.QuizAnswerStore
import com.milknote.app.ui.theme.MilkTheme
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** 测验卡真实 Compose 行为:作答、判题、解析、得分、重做与状态恢复。 */
class QuizCardTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val root: File = Files.createTempDirectory("quiz-card").toFile()
    private val store = QuizAnswerStore(
        appFilesDir = { root },
        notebookDir = { null },
        clock = { 1L },
    )

    private val source = """
        ### 1. [单选][2分] 单选题干
        A. 甲一
        B. 乙一
        ::: answer
        A
        :::
        ::: analysis
        单选解析
        :::
        ::: knowledge 知识点甲
        :::

        ### 2. [多选][3分] 多选题干
        A. 甲二
        B. 乙二
        C. 丙二
        ::: answer
        A,B
        :::

        ### 3. [判断][1分] 判断题干
        ::: answer
        正确
        :::
    """.trimIndent()

    @After
    fun cleanup() {
        root.deleteRecursively()
    }

    @Test
    fun `作答提交后显示对错解析得分并支持重做`() {
        var summaries = 0
        rule.setContent {
            MilkTheme {
                QuizCard(
                    block = MarkdownLite.Block.Quiz(source, "自测", 6),
                    blockIndex = 0,
                    sessionId = "session",
                    notebookId = null,
                    store = store,
                    onSubmitSummary = { summaries++ },
                )
            }
        }

        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("提交本卷").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("A. 甲一").performClick()
        rule.onNodeWithText("A. 甲二").performClick()
        rule.onNodeWithText("B. 乙二").performClick()
        rule.onNodeWithText("正确").performClick()
        rule.onNodeWithText("提交本卷").assertIsEnabled().performClick()

        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("得分 6/6").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("解析:单选解析").assertExists()
        rule.onNodeWithText("正确答案:A. 甲一").assertExists()
        rule.onNodeWithText("重做").assertExists()
        rule.runOnIdle { assertTrue(summaries == 1) }

        rule.onNodeWithText("重做").performClick()
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("满分 6").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("提交本卷").assertIsNotEnabled()
        rule.onNodeWithText("A. 甲一").performClick()
        rule.onNodeWithText("提交本卷").assertIsEnabled()
    }

    @Test
    fun `重新组合后从存储恢复已提交状态`() {
        var instance by mutableIntStateOf(0)
        rule.setContent {
            MilkTheme {
                key(instance) {
                    QuizCard(
                        block = MarkdownLite.Block.Quiz(source, "自测", 6),
                        blockIndex = 0,
                        sessionId = "restore",
                        notebookId = null,
                        store = store,
                    )
                }
            }
        }

        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("提交本卷").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("A. 甲一").performClick()
        rule.onNodeWithText("A. 甲二").performClick()
        rule.onNodeWithText("B. 乙二").performClick()
        rule.onNodeWithText("正确").performClick()
        rule.onNodeWithText("提交本卷").performClick()

        val key = store.keyFor("restore", 0, source)
        val file = File(root, "agent/quizzes/$key.json")
        rule.waitUntil(5_000) {
            file.isFile && file.readText().contains("\"submitted\":true")
        }
        rule.runOnIdle { instance++ }
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("得分 6/6").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("重做").assertExists()
    }

    @Test
    fun `选项中的公式走富文本且未作答提示在按钮下方`() {
        val formulaSource = """
            ### 1. [单选][2分] 与 ${'$'}x${'$'} 轴的交点
            A. 与 ${'$'}x${'$'} 轴交于 ${'$'}(-1,0)${'$'}
            B. 最小值为 ${'$'}4${'$'}
            ::: answer
            A
            :::
        """.trimIndent()
        rule.setContent {
            MilkTheme {
                QuizCard(
                    block = MarkdownLite.Block.Quiz(formulaSource, "公式题", 2),
                    blockIndex = 0,
                    sessionId = "formula",
                    notebookId = null,
                    store = store,
                )
            }
        }

        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("提交本卷").fetchSemanticsNodes().isNotEmpty()
        }
        // 原始 $...$ 不应再作为普通文本出现
        rule.onAllNodesWithText("\$x\$", substring = true).assertCountEquals(0)
        rule.onAllNodesWithText("\$(-1,0)\$", substring = true).assertCountEquals(0)

        val submit = rule.onNodeWithText("提交本卷").getUnclippedBoundsInRoot()
        val hint = rule.onNodeWithText("未作答按错处理").getUnclippedBoundsInRoot()
        assertTrue("提示应在按钮下方", hint.top >= submit.bottom - 1.dp)
    }

    @Test
    fun `坏题显示警告且不阻塞其余题`() {
        val broken = """
            ### 1. [单选][2分] 缺答案
            A. 甲
            B. 乙
            :::
            ### 2. [判断][2分] 正常
            ::: answer
            错误
            :::
        """.trimIndent()
        rule.setContent {
            MilkTheme {
                QuizCard(
                    block = MarkdownLite.Block.Quiz(broken, "坏题", 4),
                    blockIndex = 0,
                    sessionId = "broken",
                    notebookId = null,
                    store = store,
                )
            }
        }

        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("本题未计分", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("错误").performClick()
        rule.onNodeWithText("提交本卷").performClick()
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("得分 2/2").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("提交本卷").assertDoesNotExist()
        rule.onNodeWithText("重做").assertExists()
    }
}
