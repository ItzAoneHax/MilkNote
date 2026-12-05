package com.milknote.app.ui.writer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import com.milknote.app.di.ServiceLocator
import com.milknote.app.ui.cards.CardsViewModel
import com.milknote.app.ui.theme.MilkTheme
import com.milknote.ink.model.CardTextStyle
import com.milknote.ink.model.InkTool
import com.milknote.notes.model.NoteCard
import com.milknote.notes.model.NotebookPage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** 第二代书写页 chrome:精简顶栏 + 居中悬浮笔匣(工具与当前工具内容同在笔匣内) */
class WriterChromeScrollTest {
    @get:Rule
    val rule = createComposeRule()

    @androidx.compose.runtime.Composable
    private fun dockContent(
        selectedTool: WriterMajorTool,
        onTool: (WriterMajorTool) -> Unit,
        onWidth: (Float) -> Unit,
        maxWidth: Dp = 1100.dp,
        presets: EraserPresets = EraserPresets.defaults,
        onEraserPreset: (String) -> Unit = { id -> onWidth(presets.equipped.first { it.id == id }.diameterMm) },
    ) {
        WriterMinorToolbar(
            state = WriterUiState(toolSettings = WriterToolSettings(eraserPresets = presets)),
            selectedTool = selectedTool,
            textStyle = CardTextStyle(),
            shapeTool = InkTool.RECT, shapeColor = 0xFF23221E, shapeWidth = 0.7f,
            dock = MinorDock.TOP, maxWidth = maxWidth,
            onUndo = {}, onRedo = {}, onCollapse = {},
            onTool = onTool,
            onColor = {}, onWidth = onWidth, onEraserPreset = onEraserPreset,
            onLassoMode = {}, onLassoFilter = {},
            onLassoSettings = {}, onImage = {}, onTextEditor = {}, onTextStyle = {},
            onShapeTool = {}, onShapeColor = {}, onShapeWidth = {}, onStartShape = {},
            onSnip = {}, onTape = {}, onMaterials = {}, onTune = {},
        )
    }

    @Test
    fun compactEraserKeepsDiametersInlineAndOffersSettingsInMore() {
        var presets by mutableStateOf(EraserPresets.defaults.save(null, 7.4f))
        var dark by mutableStateOf(false)
        rule.setContent {
            MilkTheme(darkTheme = dark) {
                Box(Modifier.width(340.dp).height(130.dp)) {
                    dockContent(WriterMajorTool.ERASER, onTool = {}, onWidth = {}, maxWidth = 340.dp,
                        presets = presets, onEraserPreset = { presets = presets.select(it) })
                }
            }
        }
        fun circleWidth(index: Int, color: Color): Int {
            val pixels = rule.onNodeWithTag("writer-eraser-width-$index").captureToImage().toPixelMap()
            val centerY = pixels.height / 2
            assertEquals("Preset $index should use a solid fill", color, pixels[pixels.width / 2, centerY])
            return (0 until pixels.width).count { pixels[it, centerY] == color }
        }

        rule.onNodeWithTag("writer-major-tool-more").performClick()
        rule.onNodeWithText("橡皮设置").performScrollTo().assertIsDisplayed().performClick()
        rule.onNodeWithTag("writer-eraser-width-1").assertIsDisplayed().assertIsSelected()
        rule.onNodeWithText("5 mm").assertDoesNotExist()
        rule.onNodeWithContentDescription("橡皮直径 7.4 mm").assertDoesNotExist()
        val unselectedGray = Color(0xFF707070)
        val small = circleWidth(0, unselectedGray)
        val medium = circleWidth(1, Color.Black)
        val large = circleWidth(2, unselectedGray)
        assertTrue("Circle diameters follow presets", small < medium && medium < large)
        rule.onNodeWithTag("writer-eraser-width-2").assertIsDisplayed().performClick().assertIsSelected()
        rule.runOnIdle { dark = true }
        assertTrue(circleWidth(1, unselectedGray) < circleWidth(2, Color.Black))
    }

    @Test
    fun selectedColorKeepsInkCenterAndSeparatesItFromTheFixedRing() {
        var active by mutableStateOf(false)
        var dark by mutableStateOf(false)
        val red = Color(0xFFEE2222)
        rule.setContent {
            MilkTheme(darkTheme = dark) {
                Box(Modifier.background(if (dark) Color.DarkGray else Color.White)) {
                    InkColorDot(0xFFEE2222, "红墨", active) { active = !active }
                }
            }
        }
        val dot = rule.onNodeWithContentDescription("红墨")
        fun centerLine(): List<Color> {
            val pixels = dot.captureToImage().toPixelMap()
            return (pixels.width / 2 until pixels.width).map { pixels[it, pixels.height / 2] }
        }
        val idle = centerLine()
        dot.performClick().assertIsSelected()
        for (darkTheme in listOf(false, true)) {
            rule.runOnIdle { dark = darkTheme }
            val selected = centerLine()
            val inkRadius = selected.takeWhile { it == red }.size
            val ring = selected.indexOf(Color.Black)
            assertTrue("Solid ink core shrinks", inkRadius > 0 && inkRadius < idle.takeWhile { it == red }.size)
            assertTrue("Visible space between ink and black ring", ring - inkRadius >= 2)
            assertTrue("Gap contrasts with both ink and ring", selected[(inkRadius + ring) / 2].green > 0.55f)
            assertTrue("Swatch bounds do not move", kotlin.math.abs(selected.indexOfLast { it == Color.Black } -
                idle.indexOfLast { it != Color.White }) <= 2)
        }
    }

    @Test
    fun penPaletteSelectsThenEditsTheEighthColorAndKeepsDoneVisible() {
        var settings by mutableStateOf(WriterToolSettings())
        var edited = -1
        rule.setContent {
            MilkTheme {
                PenSettingsDialog(InkTool.PEN, settings, onDismiss = {}, onWidth = {},
                    onSelectColor = { settings = settings.selectColor(it) }, onColorDetail = { edited = it })
            }
        }
        rule.onNodeWithText("完成").assertIsDisplayed()
        val last = rule.onNodeWithContentDescription("颜色 8").performScrollTo()
        last.performClick().assertIsSelected()
        rule.runOnIdle { assertEquals(-1, edited) }
        last.performClick()
        rule.runOnIdle { assertEquals(7, edited) }
        rule.onNodeWithText("完成").assertIsDisplayed()
    }

    @Test
    fun eraserTargetRowTogglesAndProtectsLastGroup() {
        var settings by mutableStateOf(WriterToolSettings(eraserTargets = setOf(InkTool.PEN, InkTool.HIGHLIGHTER)))
        rule.setContent {
            MilkTheme {
                PenSettingsDialog(InkTool.ERASER, settings, onDismiss = {}, onWidth = {}, onSelectColor = {},
                    onColorDetail = {}, onEraseTargets = { tools, enabled -> settings = settings.setEraserTargets(tools, enabled) })
            }
        }
        rule.onNodeWithText("擦除画笔").performScrollTo().performClick()
        rule.runOnIdle { assertEquals(setOf(InkTool.HIGHLIGHTER), settings.eraserTargets) }
        rule.onNodeWithTag("writer-eraser-target-highlighter").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun eraserPresetEditorUsesBothNumericInputAndSlider() {
        var presets by mutableStateOf(EraserPresets.defaults)
        rule.setContent {
            MilkTheme {
                PenSettingsDialog(
                    tool = InkTool.ERASER, settings = WriterToolSettings(eraserPresets = presets),
                    onDismiss = {}, onWidth = {}, onSelectColor = {}, onColorDetail = {},
                    onSaveEraserPreset = { id, diameter -> presets = presets.save(id, diameter) },
                )
            }
        }
        rule.onNodeWithTag("writer-eraser-add").performClick()
        rule.onNode(hasSetTextAction(), useUnmergedTree = true).performTextClearance()
        rule.onNode(hasSetTextAction(), useUnmergedTree = true).performTextInput("7.4")
        rule.onNodeWithText("保存").performClick()
        rule.runOnIdle { assertEquals(7.4f, presets.all.last().diameterMm) }

        rule.onNodeWithTag("writer-eraser-edit-${presets.all.last().id}").performClick()
        rule.onNodeWithTag("writer-eraser-diameter-slider").performSemanticsAction(SemanticsActions.SetProgress) { it(8.6f) }
        rule.onNodeWithText("保存").performClick()
        rule.runOnIdle { assertEquals(8.6f, presets.all.last().diameterMm) }
    }

    @Test
    fun dock_showsCoreToolsInlineAndSwitchesBetweenPenAndLaser() {
        var clicked: WriterMajorTool? = null
        rule.setContent {
            MilkTheme {
                Box(Modifier.width(1100.dp).height(60.dp)) {
                    dockContent(WriterMajorTool.BRUSH, onTool = { clicked = it }, onWidth = {})
                }
            }
        }
        // 常驻六工具无需滚动即可见;溢出工具(套索/图片/文本…)收进「更多工具」菜单
        rule.onNodeWithTag("writer-major-tool-laser").assertIsDisplayed().performClick()
        assertEquals(WriterMajorTool.LASER, clicked)
        rule.onNodeWithTag("writer-major-tool-brush").assertIsDisplayed().performClick()
        assertEquals(WriterMajorTool.BRUSH, clicked)
        rule.onNodeWithTag("writer-major-tool-lasso").assertDoesNotExist()
        rule.onNodeWithTag("writer-major-tool-more").assertIsDisplayed()
        rule.onNodeWithTag("writer-snip").assertIsDisplayed()
    }

    @Test
    fun dock_content_showsWidthsAndColors_andResetsForEraser() {
        var selectedColor = 0L
        var selectedWidth = 0f
        var selectedTool by mutableStateOf(WriterMajorTool.BRUSH)
        rule.setContent {
            MilkTheme {
                Box(Modifier.width(1100.dp).height(120.dp)) {
                    dockContent(selectedTool, onTool = {}, onWidth = { selectedWidth = it })
                }
            }
        }
        // 颜色回调在 dockContent 中固定为空,这里只验证粗细与橡皮档位切换
        rule.onNodeWithTag("writer-minor-width-2").assertIsDisplayed().performClick()
        assertEquals(1.2f, selectedWidth)
        rule.onNodeWithTag("writer-minor-color-2").assertIsDisplayed()
        rule.runOnUiThread { selectedTool = WriterMajorTool.ERASER }
        rule.waitForIdle()
        rule.onNodeWithTag("writer-eraser-width-0").assertIsDisplayed().performClick()
        assertEquals(2f, selectedWidth)
    }

    @Test
    fun pageRail_swipesToTwelfthPageAndBack() {
        val pages = (1..12).map { NotebookPage("nb", "p%04d".format(it), 0L) }
        val switches = mutableListOf<String>()
        rule.setContent {
            MilkTheme {
                Box(Modifier.width(248.dp).height(500.dp)) {
                    WriterPageRail(
                        state = WriterUiState(pages = pages, currentPageId = "p0001"),
                        thumbs = emptyMap(), onSwitch = { switches += it }, onNewPage = {},
                        onDuplicatePage = {}, onClearPage = {}, onDeletePage = {},
                        onPrevious = {}, onNext = {}, onShowSnippets = {},
                    )
                }
            }
        }
        rule.onNodeWithTag("writer-page-p0012").assertDoesNotExist()
        repeat(6) { rule.onNodeWithTag("writer-page-rail").performTouchInput { swipeUp() } }
        rule.onNodeWithTag("writer-page-p0012").assertIsDisplayed().performClick()
        assertEquals("p0012", switches.last())
        repeat(7) { rule.onNodeWithTag("writer-page-rail").performTouchInput { swipeDown() } }
        rule.onNodeWithTag("writer-page-p0001").assertIsDisplayed().performClick()
        assertEquals("p0001", switches.last())
    }

    @Test
    fun snippetRail_scrollsFiltersSearchesAndInsertsRealCards() {
        val prefix = "instrument-snippet-${System.currentTimeMillis()}"
        val ids = (0 until 12).map { "$prefix-$it" }
        runBlocking {
            ids.forEachIndexed { index, id ->
                ServiceLocator.cardRepository.upsert(
                    NoteCard(id = id, title = "滚动卡片 $index", body = "needle-$index", color = "#3B5BEC"),
                )
            }
        }
        var inserted: NoteCard? = null
        try {
            val vm = CardsViewModel()
            rule.setContent {
                MilkTheme {
                    Box(Modifier.width(248.dp).height(500.dp)) {
                        WriterSnippetRail(
                            vm = vm,
                            currentNotebookId = "nb-test",
                            currentPageId = "p0001",
                            onInsert = { inserted = it },
                        )
                    }
                }
            }
            rule.waitUntil(timeoutMillis = 5000) {
                rule.onAllNodesWithTag("writer-snippet-card-${ids[0]}").fetchSemanticsNodes().isNotEmpty()
            }
            rule.onNodeWithTag("writer-snippet-card-${ids[9]}").assertDoesNotExist()
            repeat(10) { rule.onNodeWithTag("writer-snippet-list").performTouchInput { swipeUp() } }
            rule.onNodeWithTag("writer-snippet-insert-${ids[9]}").assertIsDisplayed().performClick()
            assertEquals(ids[9], inserted?.id)

            rule.onNodeWithContentDescription("搜索摘取卡片").performTextInput("needle-0")
            rule.waitUntil(timeoutMillis = 5000) {
                rule.onAllNodesWithTag("writer-snippet-card-${ids[0]}").fetchSemanticsNodes().isNotEmpty()
            }
            rule.onNodeWithTag("writer-snippet-card-${ids[0]}").assertIsDisplayed()
            rule.onNodeWithTag("writer-snippet-card-${ids[1]}").assertDoesNotExist()
            rule.onNodeWithContentDescription("搜索摘取卡片").performTextClearance()
            repeat(10) { rule.onNodeWithTag("writer-snippet-colors").performTouchInput { swipeLeft() } }
            rule.onNodeWithTag("writer-snippet-color-#2C8CC8").assertIsDisplayed().performClick()
            rule.onNodeWithTag("writer-snippet-empty").assertIsDisplayed()
        } finally {
            runBlocking { ids.forEach { ServiceLocator.cardRepository.delete(it) } }
        }
    }

    @Test
    fun shapePanel_scrollsToBottomAction() {
        var started = false
        rule.setContent {
            MilkTheme {
                ShapeSettingsDialog(
                    initialTool = InkTool.RECT,
                    initialColor = 0xFF23221E,
                    initialWidth = 0.7f,
                    onDismiss = {},
                    onStart = { started = true },
                )
            }
        }
        rule.onNodeWithTag("writer-floating-panel").assertIsDisplayed()
        repeat(3) { rule.onNodeWithTag("writer-panel-scroll").performTouchInput { swipeUp() } }
        rule.onNodeWithText("开始绘制").assertIsDisplayed().performClick()
        assertTrue(started)
    }

    @Test
    fun readingMode_showsExitPillAndRestoresDockOnTap() {
        val vm = WriterViewModel()
        val cardsVm = CardsViewModel()
        rule.setContent {
            MilkTheme {
                Box(Modifier.width(1100.dp).height(700.dp)) {
                    WriterScreen(
                        vm = vm,
                        cardsVm = cardsVm,
                        dark = false,
                        onBack = {},
                        onOpenDiagnostics = {},
                    )
                }
            }
        }
        rule.onNodeWithTag("writer-major-tool-reading").assertIsDisplayed().performClick()
        rule.onNodeWithTag("writer-major-tool-reading").assertDoesNotExist()
        rule.onNodeWithTag("writer-exit-reading").assertIsDisplayed().performClick()
        rule.onNodeWithTag("writer-exit-reading").assertDoesNotExist()
        rule.onNodeWithTag("writer-major-tool-brush").assertIsDisplayed()
    }
}
