package com.milknote.app.ui.writer

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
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
import androidx.compose.ui.test.click
import com.milknote.agent.FunctionGraphSpec
import com.milknote.app.ui.theme.MilkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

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
    fun `预览拖拽平移视口而轻点不改变视口`() {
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
        assertEquals("轻点不应改变视口", before, viewportState())

        preview.performTouchInput {
            swipe(
                start = center,
                end = center + Offset(120f, 0f),
                durationMillis = 320,
            )
        }
        rule.waitUntil(5_000) { runCatching { viewportState() != before }.getOrDefault(false) }
        val released = viewportState()
        assertTrue(released.startsWith("viewport:"))
        assertNotEquals(before, released)
        // 松手后旧图的临时 translation 必须保留,直到对应新 preview 完成。
        assertTrue("release 后应保留 pan translation 等待新预览: $released", released.contains("pending:true"))
        assertFalse("release 后不应立刻把 translation 归零: $released", released.contains("pan:0.0,0.0"))
        rule.waitUntil(5_000) {
            runCatching { viewportState().contains("pending:false") }.getOrDefault(false)
        }
        assertTrue("新预览就绪后 translation 归零: ${viewportState()}", viewportState().contains("pan:0.0,0.0"))
    }

    private fun waitForEditorReady() {
        rule.waitUntil(6_000) {
            runCatching { inputState().startsWith("ready") }.getOrDefault(false)
        }
    }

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
