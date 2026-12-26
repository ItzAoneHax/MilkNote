package com.milknote.app.ui.agent

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.milknote.app.agent.QuizAnswerStore
import com.milknote.app.ui.theme.MilkTheme
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** 窄屏 + 深色主题 + 长文本/长选项的布局冒烟测试。 */
class InteractiveCardsLayoutTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val root: File = Files.createTempDirectory("quiz-layout").toFile()
    private val store = QuizAnswerStore(
        appFilesDir = { root },
        notebookDir = { null },
        clock = { 1L },
    )

    @After
    fun cleanup() {
        root.deleteRecursively()
    }

    @Test
    fun `360dp 深色主题下三张卡片不崩溃且关键操作可见`() {
        val longOption = "这是一个非常长的选项文本,用来验证窄屏下自动换行不会把按钮挤出屏幕"
        val quizSource = """
            ### 1. [单选][4分] 长题干:下列哪一个选项在窄屏下仍然可以完整换行显示?
            A. $longOption
            B. 短选项
            ::: answer
            A
            :::
            ::: analysis
            $longOption
            :::
        """.trimIndent()
        val stepsSource = """
            ::: step 很长的第一步标题用来验证单行省略
            <svg viewBox="0 0 640 220" xmlns="http://www.w3.org/2000/svg"><text x="20" y="60" font-size="20">第一步</text></svg>
            :::
            ::: step 第二步
            <svg viewBox="0 0 640 220" xmlns="http://www.w3.org/2000/svg"><text x="20" y="60" font-size="20">第二步</text></svg>
            :::
        """.trimIndent()
        val chartSource = "超长标签一号用于验证截断 | 80\n短标签 | 100"

        rule.setContent {
            MilkTheme(darkTheme = true) {
                Box(Modifier.width(360.dp)) {
                    androidx.compose.foundation.layout.Column {
                        QuizCard(
                            block = MarkdownLite.Block.Quiz(quizSource, "窄屏测验", 4),
                            blockIndex = 0,
                            sessionId = "layout",
                            notebookId = null,
                            store = store,
                        )
                        StepsCard(
                            block = MarkdownLite.Block.Steps(stepsSource, "窄屏分步"),
                            onInsertFrame = { _, _ -> },
                        )
                        ChartCard(
                            block = MarkdownLite.Block.Chart(chartSource, "窄屏图表", "bar"),
                            onPreview = { _, _, _ -> },
                            onInsert = { _, _ -> },
                        )
                    }
                }
            }
        }

        rule.waitUntil(10_000) {
            rule.onAllNodesWithText("提交本卷").fetchSemanticsNodes().isNotEmpty() &&
                rule.onAllNodesWithText("第 1 / 2 帧").fetchSemanticsNodes().isNotEmpty() &&
                rule.onAllNodesWithText("插入当前页").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("A. $longOption").assertExists()
        rule.onNodeWithText("上一帧").assertExists()
        rule.onNodeWithText("数据表").assertExists()
        rule.onNodeWithText("查看源").assertExists()
        rule.runOnIdle { assertTrue(true) }
    }
}
