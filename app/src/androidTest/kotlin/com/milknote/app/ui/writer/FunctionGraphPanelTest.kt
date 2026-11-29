package com.milknote.app.ui.writer

import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.ui.test.click
import com.milknote.agent.FunctionGraph
import com.milknote.agent.FunctionGraphSpec
import com.milknote.app.ui.theme.MilkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.roundToInt

class FunctionGraphPanelTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `面板打开后可插入默认函数图像并关闭`() {
        var inserted: FunctionGraphSpec? = null
        var dismissed = false
        rule.setContent {
            MilkTheme {
                FunctionGraphPanel(
                    onDismiss = { dismissed = true },
                    onInsert = { spec, crop, done ->
                        inserted = spec
                        assertTrue(crop == null)
                        done(true)
                    },
                )
            }
        }
        rule.onNodeWithTag("function-graph-panel").assertIsDisplayed()
        rule.onNodeWithTag("function-graph-input").assertIsDisplayed()
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(300)
        rule.waitForIdle()
        rule.onNodeWithTag("function-graph-insert").assertIsEnabled().performClick()
        rule.waitUntil(5_000) { dismissed }
        assertNotNull(inserted)
        assertEquals(1, inserted!!.curves.size)
    }

    @Test
    fun `添加曲线-颜色与框选仍可用`() {
        rule.setContent {
            MilkTheme {
                FunctionGraphPanel(onDismiss = {}, onInsert = { _, _, _ -> })
            }
        }
        rule.onNodeWithTag("function-graph-add").performClick()
        rule.onNodeWithTag("function-graph-row-1").assertIsDisplayed()
        rule.onNodeWithTag("function-graph-color-3").performClick()
        rule.onNodeWithTag("function-graph-crop").performClick()
        val preview = rule.onNodeWithTag("function-graph-preview").performScrollTo()
        preview.assertIsDisplayed()
        preview.performTouchInput {
            swipe(
                start = Offset(width * 0.2f, height * 0.2f),
                end = Offset(width * 0.7f, height * 0.7f),
                durationMillis = 320,
            )
        }
        rule.onNodeWithText("已选择区域", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `删除第1行不会误删选中的第2行且输入区同步`() {
        rule.setContent {
            MilkTheme {
                FunctionGraphPanel(onDismiss = {}, onInsert = { _, _, _ -> })
            }
        }
        // 初始第 1 行 x^2;添加后第 2 行 x 并自动选中。
        rule.onNodeWithTag("function-graph-add").performClick()
        rule.onNodeWithTag("function-graph-row-1").assertIsDisplayed()
        rule.onNodeWithTag("function-graph-remove-0").performClick()
        rule.onNodeWithTag("function-graph-row-1").assertDoesNotExist()
        rule.onNodeWithTag("function-graph-row-0").assertIsDisplayed()
        waitForEditorReady()
        rule.onNodeWithTag("function-graph-input").assertTextEquals("x")
    }

    @Test
    fun `MathQuill 就绪后可聚焦且符号按钮在编辑器内生效`() {
        rule.setContent {
            MilkTheme {
                FunctionGraphPanel(onDismiss = {}, onInsert = { _, _, _ -> })
            }
        }
        waitForEditorReady()
        rule.onNodeWithTag("function-graph-input").performTouchInput { click(center) }
        rule.waitUntil(5_000) {
            runCatching { inputState().contains("focused") && inputState().contains("caret") }
                .getOrDefault(false)
        }

        rule.waitUntil(5_000) {
            runCatching {
                rule.onNodeWithTag("function-graph-key-fraction").assertIsEnabled()
                true
            }.getOrDefault(false)
        }
        val before = inputText()
        rule.onNodeWithTag("function-graph-key-fraction").performScrollTo().assertIsDisplayed().performTouchInput { click(center) }
        rule.waitForIdle()
        try {
            rule.waitUntil(5_000) {
                runCatching { inputText() != before && inputText().contains("\\frac") }
                    .getOrDefault(false)
            }
        } catch (e: Throwable) {
            throw AssertionError(
                "fraction not inserted: before=$before state=${inputState()} after=${inputText()} viewport=${viewportState()}",
                e,
            )
        }

        rule.onNodeWithTag("function-graph-key-pi").performScrollTo().assertIsDisplayed().performTouchInput { click(center) }
        rule.waitUntil(5_000) {
            runCatching { inputText().contains("\\pi") }.getOrDefault(false)
        }

        val beforeDelete = inputText()
        rule.onNodeWithTag("function-graph-key-delete").performScrollTo().assertIsDisplayed().performTouchInput { click(center) }
        rule.waitUntil(5_000) {
            runCatching { inputText() != beforeDelete }.getOrDefault(false)
        }
        rule.onNodeWithTag("function-graph-key-left").performScrollTo().assertIsDisplayed().performTouchInput { click(center) }
        rule.onNodeWithTag("function-graph-key-right").performScrollTo().assertIsDisplayed().performTouchInput { click(center) }
        rule.onNodeWithTag("function-graph-key-pi").performScrollTo().assertIsDisplayed().performTouchInput { click(center) }
        rule.waitUntil(5_000) {
            runCatching { inputText().contains("\\pi") }.getOrDefault(false)
        }

        clickSymbol("function-graph-key-sqrt", "\\sqrt")
        val beforeSquare = inputText()
        val caretsBefore = beforeSquare.count { it == '^' }
        rule.onNodeWithTag("function-graph-key-square")
            .performScrollTo()
            .assertIsDisplayed()
            .performTouchInput { click(center) }
        try {
            rule.waitUntil(5_000) {
                runCatching { inputText().count { it == '^' } > caretsBefore }.getOrDefault(false)
            }
        } catch (e: Throwable) {
            throw AssertionError("square not inserted: before='$beforeSquare' after='${inputText()}'", e)
        }
        assertTrue("平方应生成上标", inputText().contains("^2"))
        clickSymbol("function-graph-key-parens", "(")
        clickSymbol("function-graph-key-sin", "\\sin")
        clickSymbol("function-graph-key-cos", "\\cos")
        clickSymbol("function-graph-key-tan", "\\tan")
        clickSymbol("function-graph-key-ln", "\\ln")
        clickSymbol("function-graph-key-log", "\\log")
        clickSymbol("function-graph-key-abs", "|")
    }

    private fun clickSymbol(tag: String, expected: String) {
        val before = inputText()
        rule.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().performTouchInput { click(center) }
        try {
            rule.waitUntil(5_000) {
                runCatching { inputText() != before && inputText().contains(expected) }.getOrDefault(false)
            }
        } catch (e: Throwable) {
            throw AssertionError("symbol $tag expected '$expected' before='$before' after='${inputText()}'", e)
        }
    }

    @Test
    fun `真实 Android 输入通道可输入 x`() {
        rule.setContent {
            MilkTheme {
                FunctionGraphPanel(onDismiss = {}, onInsert = { _, _, _ -> })
            }
        }
        waitForEditorReady()
        rule.onNodeWithTag("function-graph-input").performTouchInput { click(center) }
        rule.waitUntil(5_000) {
            runCatching { inputState().contains("focused") }.getOrDefault(false)
        }
        val before = inputText().count { it == 'x' }
        // `input text` 走 shell:读完输出才代表命令结束;负载高的模拟器上偶发丢字,补一次仍须真实生效。
        var applied = false
        for (attempt in 0 until 2) {
            runCatching {
                val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation
                    .executeShellCommand("input text x")
                ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes() }
            }
            applied = runCatching {
                rule.waitUntil(5_000) {
                    runCatching { inputText().count { it == 'x' } > before }.getOrDefault(false)
                }
                true
            }.getOrDefault(false)
            if (applied) break
        }
        if (!applied) {
            throw AssertionError(
                "real android input x not applied: before=$before after='${inputText()}' state=${inputState()}",
            )
        }
    }

    @Test
    fun `单指拖动预览时视口不变且交还面板滚动`() {
        rule.setContent {
            MilkTheme {
                FunctionGraphPanel(onDismiss = {}, onInsert = { _, _, _ -> })
            }
        }
        val preview = rule.onNodeWithTag("function-graph-preview").performScrollTo()
        preview.assertIsDisplayed()
        val before = viewportState()

        preview.performTouchInput { click(center) }
        rule.waitForIdle()
        assertEquals("轻点不应改变视口", before.substringBefore("|panning"), viewportState().substringBefore("|panning"))
        assertFalse("轻点不应进入平移", viewportState().contains("panning:true"))

        val scrollBefore = scrollValue()
        assertTrue("预览滚入可视区后应仍有可滚动余量: $scrollBefore", scrollBefore > 0f)
        // 单指向下拖:内容向上滚,预览跟随面板移动,视口必须保持不变。
        preview.performTouchInput {
            swipe(
                start = center,
                end = center + Offset(0f, 220f),
                durationMillis = 320,
            )
        }
        rule.waitForIdle()
        assertEquals(
            "单指拖动不得平移视口",
            before.substringBefore("|panning"),
            viewportState().substringBefore("|panning"),
        )
        assertFalse("单指拖动不应进入平移", viewportState().contains("panning:true"))
        assertTrue(
            "单指拖动应滚动外层内容: $scrollBefore -> ${scrollValue()}",
            scrollValue() < scrollBefore,
        )
    }

    @Test
    fun `双指拖动改视口并在平移中持续重绘`() {
        rule.setContent {
            MilkTheme {
                FunctionGraphPanel(onDismiss = {}, onInsert = { _, _, _ -> })
            }
        }
        val preview = rule.onNodeWithTag("function-graph-preview").performScrollTo()
        preview.assertIsDisplayed()
        rule.waitUntil(5_000) {
            runCatching { renderCount(viewportState()) > 0 }.getOrDefault(false)
        }
        val before = viewportState()
        val panRendersBefore = panRenderCount(before)

        preview.performTouchInput {
            down(0, center + Offset(-40f, 0f))
            down(1, center + Offset(40f, 0f))
            advanceEventTime(16)
            moveTo(0, center + Offset(-10f, 0f))
            moveTo(1, center + Offset(70f, 0f))
            advanceEventTime(16)
            moveTo(0, center + Offset(40f, 0f))
            moveTo(1, center + Offset(120f, 0f))
        }
        try {
            rule.waitUntil(6_000) {
                runCatching { panRenderCount(viewportState()) > panRendersBefore }.getOrDefault(false)
            }
        } catch (e: Throwable) {
            throw AssertionError(
                "双指平移期间应产生新预览: before=$before now=${viewportState()}",
                e,
            )
        }
        val during = viewportState()
        assertTrue("双指拖动中应在平移状态: $during", during.contains("panning:true"))
        assertNotEquals(
            "双指拖动应改变视口",
            before.substringBefore("|panning"),
            during.substringBefore("|panning"),
        )

        // 抬起一指立即结束平移,不把半途状态留给外层。
        preview.performTouchInput { up(0) }
        rule.waitUntil(5_000) {
            runCatching { !viewportState().contains("panning:true") }.getOrDefault(false)
        }
        val released = viewportState()
        assertNotEquals(
            "抬起一指后视口保持双指结果",
            before.substringBefore("|panning"),
            released.substringBefore("|panning"),
        )
        preview.performTouchInput { up(1) }
        // 松手后输出完整分辨率,渲染计数继续增加。
        val rendersOnRelease = renderCount(released)
        rule.waitUntil(5_000) {
            runCatching { renderCount(viewportState()) > rendersOnRelease }.getOrDefault(false)
        }
    }

    @Test
    fun `窄屏下六个颜色命中区不重叠不越界且仍可选中`() {
        var picked: Long? = null
        val rowColors = mutableStateOf(listOf(FunctionGraph.colorAt(0)))
        rule.setContent {
            MilkTheme {
                Box(
                    Modifier
                        .width(276.dp)
                        .testTag("function-graph-color-container"),
                ) {
                    FunctionGraphColorRow(
                        colors = rowColors.value,
                        selected = 0,
                        onSelect = { color ->
                            picked = color
                            rowColors.value = listOf(color)
                        },
                    )
                }
            }
        }
        val container = rule.onNodeWithTag("function-graph-color-container")
            .fetchSemanticsNode().boundsInRoot
        val dots = (0 until FunctionGraph.palette.size).map { index ->
            rule.onNodeWithTag("function-graph-color-$index").fetchSemanticsNode().boundsInRoot
        }
        val hitSize = with(rule.density) { 44.dp.toPx() }
        dots.forEachIndexed { index, rect ->
            assertTrue("颜色 $index 命中区应保留 44dp: ${rect.width}", rect.width >= hitSize - 1f)
            assertTrue(
                "颜色 $index 超出容器: $rect / $container",
                rect.left >= container.left - 0.5f && rect.right <= container.right + 0.5f,
            )
        }
        for (i in dots.indices) {
            for (j in i + 1 until dots.size) {
                assertFalse(
                    "颜色命中区重叠: $i=${dots[i]} $j=${dots[j]}",
                    dots[i].overlaps(dots[j]),
                )
            }
        }
        val rows = dots.map { it.top.roundToInt() }.distinct()
        assertTrue("最多两行,实际 ${rows.size} 行: $rows", rows.size <= 2)
        assertTrue("6 颗颜色应全部渲染", dots.size == 6)

        rule.onNodeWithTag("function-graph-color-3").performClick()
        assertEquals(FunctionGraph.colorAt(3), picked)
        rule.onNodeWithTag("function-graph-color-3")
            .fetchSemanticsNode()
            .config[SemanticsProperties.ContentDescription]
            .let { assertTrue("点击后应标为当前颜色: $it", it.any { d -> d.contains("当前颜色") }) }
    }

    private fun waitForEditorReady() {
        rule.waitUntil(6_000) {
            runCatching { inputState().startsWith("ready") }.getOrDefault(false)
        }
    }

    private fun scrollValue(): Float =
        rule.onNodeWithTag("function-graph-content")
            .fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange]
            .value()

    private fun renderCount(state: String): Int =
        state.substringAfter("|renders:").substringBefore('|').toInt()

    private fun panRenderCount(state: String): Int =
        state.substringAfter("|panRenders:").substringBefore('|').toInt()

    private fun inputState(): String =
        rule.onNodeWithTag("function-graph-input")
            .fetchSemanticsNode()
            .config[SemanticsProperties.StateDescription]

    private fun inputText(): String =
        rule.onNodeWithTag("function-graph-input")
            .fetchSemanticsNode()
            .config[SemanticsProperties.Text]
            .joinToString("") { it.text }

    private fun viewportState(): String =
        rule.onNodeWithTag("function-graph-preview")
            .fetchSemanticsNode()
            .config[SemanticsProperties.StateDescription]
}
