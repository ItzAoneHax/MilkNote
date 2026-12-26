package com.milknote.app.ui.agent

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.milknote.agent.DataAnalysis
import com.milknote.agent.ToolTrace
import com.milknote.agent.UserQuestion
import com.milknote.app.agent.FlashcardStore
import com.milknote.app.agent.QuizAnswerStore
import com.milknote.app.ui.theme.MilkTheme
import java.io.File
import java.nio.file.Files
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class StudyToolsUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val temp = Files.createTempDirectory("milk-study").toFile()
    private val store = FlashcardStore(QuizAnswerStore({ temp }, { null }))
    private val deck = MarkdownLite.Block.Cards(
        source = """
            ::: card title="偶函数的图像关于什么对称？"
            关于 y 轴对称。
            :::
            ::: card title="奇函数呢？"
            关于原点对称。
            :::
        """.trimIndent(),
        title = "函数的奇偶性",
        flashcards = true,
    )
    private val plot = MarkdownLite.Block.Plot(
        source = "slider: a=1 | min=0 | max=5 | step=0.5 | label: 斜率\n" +
            "expr: a*x | label: f(x)\nexpr: 1/x | label: g(x) | color: red",
        title = "两条曲线", xMin = "-2", xMax = "2", yMin = "-4", yMax = "4",
    )

    @After fun cleanup() { temp.deleteRecursively() }

    @Test
    fun questionIsReachableInShortWindowAndNoAnswerIsPreselected() {
        val request = UserQuestion("按哪部分出题？", listOf("第一章", "第二章", "整本"))
        val submitted = mutableListOf<String?>()
        var stopped = false
        rule.setContent {
            MilkTheme(textScale = 1.2f) {
                Box(Modifier.width(316.dp).height(186.dp)) {
                    QuestionComposer(request, { submitted.add(it) }, { stopped = true })
                }
            }
        }
        rule.onNodeWithText("继续").assertIsNotEnabled()
        rule.onNodeWithText("第二章").performScrollTo().performClick().assertIsSelected()
        rule.onNodeWithText("继续").assertIsDisplayed().performClick()
        rule.onNode(hasSetTextAction()).performScrollTo().performTextInput("第二章的练习题")
        rule.onNodeWithText("继续").performClick()
        rule.onNodeWithText("跳过").performClick()
        rule.onNodeWithContentDescription("停止生成").performClick()
        rule.runOnIdle {
            assertEquals(listOf("第二章", "第二章的练习题", null), submitted)
            assertTrue(stopped)
        }
    }

    @Test
    fun reviewMissedCardsResumeUndoAndRestart() {
        var epoch by mutableIntStateOf(0)
        rule.setContent {
            MilkTheme {
                Box(Modifier.width(340.dp)) {
                    key(epoch) { FlashcardDeck(deck, null, "s1", "msg1", 0, store) }
                }
            }
        }
        waitFor("查看答案")
        rule.onNodeWithText("关于 y 轴对称。").assertDoesNotExist()
        rule.onNodeWithText("查看答案").performClick()
        rule.onNodeWithText("关于 y 轴对称。").assertIsDisplayed()
        rule.onNodeWithText("再练").performClick()
        waitFor("撤销评分")
        rule.onNodeWithText("奇函数呢？").assertIsDisplayed()
        rule.onNodeWithText("查看答案").performClick()
        rule.onNodeWithText("记住了").performClick()
        waitFor("撤销评分")
        rule.runOnIdle { epoch++ }
        waitFor("查看答案")
        rule.onNodeWithText("已掌握 1/2").assertIsDisplayed()
        rule.onNodeWithText("偶函数的图像关于什么对称？").assertIsDisplayed()
        rule.onNodeWithText("查看答案").performClick()
        rule.onNodeWithText("记住了").performClick()
        waitFor("再来一轮")
        rule.onNodeWithText("撤销评分").performClick()
        rule.onNodeWithText("已掌握 1/2").assertExists()
        rule.onNodeWithText("查看答案").performClick()
        waitFor("记住了")
        rule.onNodeWithText("记住了").performClick()
        waitFor("再来一轮")
        rule.onNodeWithText("再来一轮").performClick()
        rule.onNodeWithText("已掌握 0/2").assertExists()
    }

    @Test
    fun ordinaryCardsStackWithoutCoveringEachOther() {
        rule.setContent {
            MilkTheme(textScale = 1.15f) {
                Box(Modifier.width(318.dp)) { CardsCard(deck.copy(flashcards = false)) }
            }
        }
        val first = rule.onNodeWithText("关于 y 轴对称。").getUnclippedBoundsInRoot()
        val second = rule.onNodeWithText("奇函数呢？").getUnclippedBoundsInRoot()
        assertTrue(first.bottom < second.top)
    }

    @Test
    fun probeTracksActualFunctionParameterAndUndefinedValues() {
        rule.setContent {
            MilkTheme(darkTheme = true) {
                Column(Modifier.width(380.dp).verticalScroll(rememberScrollState())) { PlotCard(plot) }
            }
        }
        rule.onNodeWithContentDescription("函数图读数").performTouchInput { click(center) }
        rule.onNodeWithText("g(x) = 未定义").assertExists()
        rule.onNodeWithContentDescription("读数位置").performSemanticsAction(SemanticsActions.SetProgress) { it(.75f) }
        rule.onNodeWithText("x = 1").assertExists()
        rule.onNodeWithText("g(x) = 1").assertExists()
        rule.onNodeWithContentDescription("斜率 滑块").performSemanticsAction(SemanticsActions.SetProgress) { it(.32f) }
        rule.onNodeWithText("f(x) = 1.5").assertExists()
        rule.onNodeWithText("重置").performScrollTo().performClick()
        rule.onNodeWithText("f(x) = 1").assertExists()
        rule.onNodeWithText("读数").performScrollTo().performClick()
        rule.onNodeWithContentDescription("读数位置").assertDoesNotExist()
    }

    private fun trace(call: String, done: Int) = ToolTrace(call, "update_plan", "任务进度",
        """{"steps":["整理样本","拟合直线","核对结果"],"completed":$done}""", ToolTrace.Status.DONE)

    private fun analysis() = ToolTrace("a", "analyze_data", "数据分析",
        """{"x":[1,2,3,4],"y":[3,5,7,9]}""", ToolTrace.Status.DONE, resultSummary = "4 组配对数据",
        output = Json.encodeToString(DataAnalysis.of(listOf(1.0,2.0,3.0,4.0), listOf(3.0,5.0,7.0,9.0))))

    @Test
    fun latestPlanReplacesEarlierPlanAndAnalysisRetainsSamples() {
        rule.setContent {
            MilkTheme {
                Column(Modifier.width(340.dp).verticalScroll(rememberScrollState())) {
                    StudyToolResults(listOf(trace("p1", 0), analysis(), trace("p2", 2)))
                }
            }
        }
        rule.onAllNodesWithText("任务进度").assertCountEquals(1)
        rule.onNodeWithText("2/3").assertExists()
        rule.onNodeWithText("y = 2x + 1").assertExists()
        rule.onNodeWithText("样本").performScrollTo().performClick()
        rule.onNodeWithText("9").assertExists()
        rule.onNodeWithText("导出 CSV").assertExists()
        rule.onNodeWithText("统计").performScrollTo().performClick()
        rule.onNodeWithText("均值").assertExists()
    }

    @Test
    fun workspaceAcrossLightAndDark() {
        var mode by mutableIntStateOf(0)
        val question = UserQuestion("接下来想练习哪一部分？", listOf("图像与性质", "求交点"))
        rule.setContent {
            MilkTheme(darkTheme = mode == 1, textScale = if (mode == 1) 1.12f else 1f) {
                Row(
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(22.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
                ) {
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                        PlotCard(plot)
                    }
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        FlashcardDeck(deck, null, "s", "m", 0, store)
                        QuestionComposer(question, {}, {})
                    }
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        StudyToolResults(listOf(trace("p", 2), analysis()))
                    }
                }
            }
        }
        waitFor("查看答案")
        rule.onNodeWithText("查看答案").performClick()
        rule.onNodeWithText("图像与性质").performClick()
        rule.onNodeWithText("读数").performClick()
        rule.onNodeWithContentDescription("读数位置").performSemanticsAction(SemanticsActions.SetProgress) { it(.75f) }
        rule.onNodeWithText("关于 y 轴对称。").assertExists()
        rule.onNodeWithText("图像与性质").assertIsSelected()
        capture("study-light")
        rule.runOnIdle { mode = 1 }
        rule.onNodeWithText("图像与性质").assertIsSelected()
        capture("study-dark")
    }

    private fun waitFor(label: String) {
        rule.waitUntil(5000) { rule.onAllNodes(hasText(label) and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("studyCapture") != "true") return
        rule.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val dir = File(instrumentation.targetContext.getExternalFilesDir(null), "study-check").apply { mkdirs() }
        val image = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        try {
            File(dir, "$name.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            image.recycle()
        }
    }
}
