package com.milknote.app.ui.writer

import android.graphics.Bitmap
import android.graphics.Canvas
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
import androidx.compose.ui.test.assertIsSelected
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
import com.milknote.agent.GraphCrop
import com.milknote.agent.GraphViewport
import com.milknote.app.graph.FunctionGraphRenderer
import com.milknote.app.graph.GraphPlot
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
        var insertedCrop: GraphCrop? = null
        rule.setContent {
            MilkTheme {
                FunctionGraphPanel(onDismiss = {}, onInsert = { _, crop, done ->
                    insertedCrop = crop
                    done(true)
                })
            }
        }
        rule.onNodeWithTag("function-graph-add").performClick()
        rule.onNodeWithTag("function-graph-row-1").assertIsDisplayed()
        rule.onNodeWithTag("function-graph-color-3").performClick()
        rule.onNodeWithTag("function-graph-crop").performScrollTo().assertIsDisplayed()
            .performTouchInput { click(center) }
            .assertTextEquals("拖拽框选")
        val preview = rule.onNodeWithTag("function-graph-preview").performScrollTo()
        preview.assertIsDisplayed()
        val before = viewportState().substringBefore('|')
        preview.performTouchInput {
            swipe(
                start = center - Offset(width * 0.15f, height * 0.15f),
                end = center + Offset(width * 0.15f, height * 0.15f),
                durationMillis = 320,
            )
        }
        assertEquals(before, viewportState().substringBefore('|'))
        rule.onNodeWithText("已选择区域", substring = true).performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("function-graph-insert").performClick()
        rule.runOnIdle { assertNotNull(insertedCrop) }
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
    fun `默认函数可单指平移且面板不滚动`() {
        rule.setContent {
            MilkTheme {
                FunctionGraphPanel(onDismiss = {}, onInsert = { _, _, _ -> })
            }
        }
        val preview = rule.onNodeWithTag("function-graph-preview").performScrollTo()
        preview.assertIsDisplayed()
        rule.waitUntil(5_000) { renderCount(viewportState()) > 0 }
        val before = viewportState()
        val size = preview.fetchSemanticsNode().size
        val contentHeight = rule.onNodeWithTag("function-graph-content").fetchSemanticsNode().size.height
        assertTrue("图外应保留可滚动的区域", size.height < contentHeight)
        val expectedRaster = "${size.width}x${size.height}"
        assertEquals("预览应按实际像素尺寸渲染", expectedRaster, rasterSize(before))

        preview.performTouchInput { click(center) }
        rule.waitForIdle()
        assertEquals("轻点不应改变视口", before.substringBefore("|panning"), viewportState().substringBefore("|panning"))
        assertFalse("轻点不应进入平移", viewportState().contains("panning:true"))

        val scrollBefore = scrollValue()
        preview.performTouchInput {
            down(center)
            advanceEventTime(16)
            moveTo(0, center + Offset(20f, 30f))
            advanceEventTime(16)
            moveTo(0, center + Offset(40f, 60f))
        }
        val during = viewportState()
        assertTrue(
            "单指拖动应改变视口并保持平移状态: before=$before now=$during",
            before.substringBefore('|') != during.substringBefore('|') && during.contains("panning:true"),
        )
        assertEquals("图内拖动应保持面板位置", scrollBefore, scrollValue(), 0f)
        rule.waitUntil(5_000) { panRenderCount(viewportState()) > panRenderCount(before) }
        assertEquals("拖动期间应维持实际像素尺寸", expectedRaster, rasterSize(viewportState()))

        val rendersDuringDrag = renderCount(viewportState())
        preview.performTouchInput { up() }
        rule.waitUntil(5_000) {
            val released = viewportState()
            !released.contains("panning:true") && renderCount(released) > rendersDuringDrag
        }
        assertEquals(during.substringBefore('|'), viewportState().substringBefore('|'))
        assertEquals(expectedRaster, rasterSize(viewportState()))

        val heading = rule.onNodeWithText("预览").performScrollTo().assertIsDisplayed()
        val beforeOutsideDrag = scrollValue()
        heading.performTouchInput {
            swipe(start = center, end = center + Offset(0f, height * 3f), durationMillis = 320)
        }
        assertTrue("图外拖动应滚动面板", scrollValue() < beforeOutsideDrag)
        assertEquals(during.substringBefore('|'), viewportState().substringBefore('|'))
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
            updatePointerTo(0, center + Offset(-10f, 0f))
            updatePointerTo(1, center + Offset(70f, 0f))
            move()
            updatePointerTo(0, center + Offset(40f, 0f))
            updatePointerTo(1, center + Offset(120f, 0f))
            move()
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
        val (xMin, xMax, yMin, yMax) = viewportValues(during)
        assertEquals(20.0, xMax - xMin, 0.001)
        assertEquals(14.0, yMax - yMin, 0.001)

        // 抬起一指时，剩余手指保持平移手势，视口不能跳动。
        preview.performTouchInput { up(0) }
        val oneFingerLeft = viewportState()
        assertTrue(oneFingerLeft.contains("panning:true"))
        assertEquals(during.substringBefore('|'), oneFingerLeft.substringBefore('|'))

        preview.performTouchInput { up(1) }
        rule.waitUntil(5_000) {
            runCatching { !viewportState().contains("panning:true") }.getOrDefault(false)
        }
        assertEquals(during.substringBefore('|'), viewportState().substringBefore('|'))
    }

    @Test
    fun `点选读取最近曲线函数值并可清除`() {
        rule.setContent {
            MilkTheme { FunctionGraphPanel(onDismiss = {}, onInsert = { _, _, _ -> }) }
        }
        rule.onNodeWithTag("function-graph-add").performClick()
        val preview = rule.onNodeWithTag("function-graph-preview").performScrollTo().assertIsDisplayed()
        rule.waitUntil(5_000) { renderCount(viewportState()) > 0 }
        val size = preview.fetchSemanticsNode().size
        val plot = GraphPlot(GraphViewport(), size.width.toFloat(), size.height.toFloat())
        val readout = rule.onNodeWithTag("function-graph-point-value")
        val viewport = viewportState().substringBefore('|')

        preview.performTouchInput { click(Offset(plot.pixelX(2.0), plot.pixelY(4.0))) }
        val first = readout.assertIsDisplayed().fetchSemanticsNode().config[SemanticsProperties.Text].single().text
        assertTrue(first.startsWith("曲线 1"))
        assertEquals(2.0, first.substringAfter("x = ").substringBefore("  ·").toDouble(), 0.001)
        assertEquals(4.0, first.substringAfter("y = ").toDouble(), 0.001)
        val renders = renderCount(viewportState())

        preview.performTouchInput { click(Offset(plot.pixelX(2.0), plot.pixelY(2.0))) }
        val second = readout.assertIsDisplayed().fetchSemanticsNode().config[SemanticsProperties.Text].single().text
        assertTrue(second.startsWith("曲线 2"))
        assertEquals(2.0, second.substringAfter("y = ").toDouble(), 0.001)
        assertEquals(viewport, viewportState().substringBefore('|'))
        assertEquals(renders, renderCount(viewportState()))
        rule.onNodeWithText("清除取值").performScrollTo().performClick()
        readout.assertDoesNotExist()
    }

    @Test
    fun `向量预览保留同尺寸位图的像素`() {
        val spec = FunctionGraph.build(listOf("sin(2*x)", "1/x", "sqrt(x)", "x^2"))
        val bitmap = FunctionGraphRenderer.render(spec, 1080, 720)
        val preview = Bitmap.createBitmap(1080, 720, Bitmap.Config.ARGB_8888)
        try {
            Canvas(preview).drawPicture(FunctionGraphRenderer.recordPreview(spec, 1080, 720))
            assertTrue("预览应保留网格、线条、刻度和图例", bitmap.sameAs(preview))
        } finally {
            bitmap.recycle()
            preview.recycle()
        }
    }

    @Test
    fun `双指张开和捏合围绕触点中心缩放并持续重绘`() {
        rule.setContent {
            MilkTheme {
                FunctionGraphPanel(onDismiss = {}, onInsert = { _, _, _ -> })
            }
        }
        val preview = rule.onNodeWithTag("function-graph-preview").performScrollTo().assertIsDisplayed()
        rule.waitUntil(5_000) { renderCount(viewportState()) > 0 }
        val before = viewportState()
        val size = preview.fetchSemanticsNode().size
        val focus = Offset(size.width * 0.65f, size.height * 0.40f)
        val initialRadius = Offset(size.width * 0.08f, 0f)
        val expandedRadius = initialRadius * 2f
        val scrollBefore = scrollValue()
        preview.performTouchInput {
            down(0, focus - initialRadius)
            down(1, focus + initialRadius)
            updatePointerTo(0, focus - expandedRadius)
            updatePointerTo(1, focus + expandedRadius)
            move()
        }
        rule.waitUntil(5_000) { panRenderCount(viewportState()) > panRenderCount(before) }
        val enlarged = viewportState()
        assertEquals(rasterSize(before), rasterSize(enlarged))
        assertEquals(scrollBefore, scrollValue(), 0f)

        val plot = FunctionGraphRenderer.plotBounds(size.width.toFloat(), size.height.toFloat())
        val anchorX = (focus.x - plot.left) / plot.width()
        val anchorY = (plot.bottom - focus.y) / plot.height()
        val (xMin, xMax, yMin, yMax) = viewportValues(enlarged)
        val initial = GraphViewport()
        assertEquals(10.0, xMax - xMin, 0.001)
        assertEquals(7.0, yMax - yMin, 0.001)
        assertEquals(initial.xMin + 20.0 * anchorX, xMin + (xMax - xMin) * anchorX, 0.001)
        assertEquals(initial.yMin + 14.0 * anchorY, yMin + (yMax - yMin) * anchorY, 0.001)

        preview.performTouchInput {
            updatePointerTo(0, focus - initialRadius)
            updatePointerTo(1, focus + initialRadius)
            move()
        }
        rule.waitUntil(5_000) { panRenderCount(viewportState()) > panRenderCount(enlarged) }
        val restored = viewportState()
        viewportValues(before).zip(viewportValues(restored)).forEach { (expected, actual) ->
            assertEquals(expected, actual, 0.001)
        }
        preview.performTouchInput {
            up(0)
            up(1)
        }
        assertEquals(restored.substringBefore('|'), viewportState().substringBefore('|'))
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
        rule.onNodeWithTag("function-graph-color-3").assertIsSelected()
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

    private fun rasterSize(state: String): String = state.substringAfter("|raster:")

    private fun viewportValues(state: String): List<Double> =
        state.substringAfter("viewport:").substringBefore('|').split(',').map(String::toDouble)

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
