package com.milknote.app.ui.writer

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.view.ViewConfiguration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.milknote.app.ui.settings.AppSettingsStore
import androidx.test.platform.app.InstrumentationRegistry
import com.milknote.app.di.ServiceLocator
import com.milknote.app.ui.bookshelf.DocumentImporter
import com.milknote.app.ui.cards.CardsViewModel
import com.milknote.app.ui.theme.MilkTheme
import com.milknote.ink.input.InkController
import com.milknote.ink.model.InkPoint
import com.milknote.ink.model.InkTool
import com.milknote.ink.model.ToolConfig
import com.milknote.ink.render.InkSurfaceView
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class WriterVisualUpgradeTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun writerKeepsDockControlsStableAcrossThemesDocksAndSplit() {
        val repo = ServiceLocator.repository
        val settings = ServiceLocator.appSettings
        val previousDock = runBlocking { settings.flow.first().writerDock }
        val notebook = repo.create("第一轮视觉验收 · 特别长的课堂笔记名称用于验证多文档标题的单行省略与紧凑布局", "#3B5BEC", "grid", "课堂笔记")
        val pdfName = "导入 PDF · 带细笔批注与荧光标记的课堂资料"
        val pdf = importSamplePdf(pdfName)
        val mode = mutableStateOf(0)
        val large = mutableStateOf(false)
        val preferences = File.createTempFile("writer-visual", ".preferences_pb", rule.activity.cacheDir)
        preferences.delete()
        val preferenceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val writerSettings = AppSettingsStore(PreferenceDataStoreFactory.create(scope = preferenceScope) { preferences })
        val vm = WriterViewModel(writerSettings)
        val cards = CardsViewModel()
        try {
            runBlocking { settings.setWriterDock(MinorDock.TOP) }
            rule.activity.runOnUiThread { vm.open(notebook.id) }
            rule.setContent {
                MilkTheme(darkTheme = mode.value != 0, pureBlack = mode.value == 2, textScale = if (large.value) 1.15f else 1f) {
                    Box(Modifier.fillMaxSize().testTag("writer-visual-root")) {
                        WriterScreen(vm, cards, dark = mode.value != 0, onBack = {}, onOpenDiagnostics = {})
                    }
                }
            }
            rule.waitUntil(10_000) { vm.state.value.notebook?.id == notebook.id }
            revealPrimary(0)
            rule.onNodeWithTag("writer-undo").assertIsNotEnabled()
            rule.runOnIdle { sampleInk(vm.controller, x = 400f, y = 350f) }
            rule.onNodeWithTag("writer-undo").performClick()
            revealPrimary(1)
            rule.onNodeWithTag("writer-redo").performClick()
            rule.onNodeWithTag("writer-zoom").assertIsDisplayed().performClick()
            waitForZoom(200)
            rule.onNodeWithText("200%").assertIsDisplayed()
            rule.onNodeWithTag("writer-zoom").performClick()
            waitForZoom(100)
            rule.onNodeWithText("100%").assertIsDisplayed()
            checkDockSqueezesWhenPageRailOpens()

            for (theme in 0..2) {
                for (largeText in listOf(false, true)) {
                    rule.runOnIdle { mode.value = theme; large.value = largeText }
                    for (dock in MinorDock.entries) {
                        runBlocking { settings.setWriterDock(dock) }
                        checkDock(dock)
                        if ((theme == 0 && !largeText) || (theme == 2 && largeText)) {
                            capture("writer-${theme}-${if (largeText) "large" else "standard"}-${dock.name.lowercase()}")
                        }
                    }
                }
            }

            checkSettingsThroughMore()
            runBlocking { settings.setWriterDock(MinorDock.TOP) }
            val directSplit = rule.onNodeWithTag("writer-split").isDisplayed()
            rule.onNodeWithTag("writer-more").performClick()
            val splitAction = rule.onNodeWithText("双开分屏")
            if (directSplit) {
                splitAction.assertDoesNotExist()
                InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                rule.onNodeWithTag("writer-split").performClick()
            } else {
                splitAction.performScrollTo().performClick()
            }
            rule.waitUntil(10_000) { vm.state.value.splitEnabled }
            if (vm.state.value.splitNotebook?.id != pdf.id) {
                rule.runOnIdle { vm.toggleSplit(pdf.id) }
                rule.waitUntil(10_000) { vm.state.value.splitNotebook?.id == pdf.id }
            }
            rule.onNodeWithTag("writer-split-zoom").assertIsDisplayed().performClick()
            waitForZoom(200, split = true)
            rule.onNodeWithText("100%").assertIsDisplayed()
            rule.onNodeWithTag("writer-split-zoom").performClick()
            waitForZoom(100, split = true)
            rule.runOnIdle { sampleInk(vm.splitController, x = 500f, y = 620f) }
            for (theme in 0..2) {
                for (largeText in listOf(false, true)) {
                    rule.runOnIdle { mode.value = theme; large.value = largeText }
                    for (dock in MinorDock.entries) {
                        runBlocking { settings.setWriterDock(dock) }
                        checkDock(dock)
                        if (dock == MinorDock.TOP && largeText) {
                            capture("split-${theme}-large")
                        }
                        if (dock == MinorDock.RIGHT && largeText) {
                            val zoomed = zoomPdfForNarrowCheck()
                            try {
                                assertRenderedPdfInk()
                            } finally {
                                capture("split-${theme}-large-right")
                            }
                            if (zoomed) rule.runOnIdle { splitPaper().fitPage() }
                        }
                    }
                }
            }
            rule.runOnIdle { vm.toggleSplit(notebook.id) }
            rule.waitUntil(10_000) { vm.state.value.splitNotebook?.id == notebook.id }
            rule.onNodeWithTag("writer-split-duplicate-readonly").assertIsDisplayed()
            runBlocking { settings.setWriterDock(MinorDock.TOP) }
            dragDockToBottom()
            rule.waitUntil(5_000) { runBlocking { writerSettings.flow.first().writerDock } == MinorDock.BOTTOM }
        } finally {
            preferenceScope.cancel()
            preferences.delete()
            runBlocking {
                settings.setWriterDock(previousDock)
                repo.delete(notebook.id)
                repo.delete(pdf.id)
            }
        }
    }

    private fun waitForZoom(percent: Int, split: Boolean = false) {
        rule.waitUntil(5_000) {
            rule.runOnUiThread {
                val sheets = findSurfaces(rule.activity.window.decorView)
                (if (split) sheets.last() else sheets.first()).zoomPercent == percent
            }
        }
    }

    @Test
    fun swipesKeepInkAndThumbnailsWithTheirPagesAndRespectTheLastPagePreference() {
        val repo = ServiceLocator.repository
        val settings = ServiceLocator.appSettings
        val saved = runBlocking { settings.flow.first() }
        val nb = repo.create("翻页", "#3B5BEC", "blank", "课堂笔记")
        val first = repo.listPages(nb.id).single().pageId
        val second = repo.newPage(nb.id)
        val vm = WriterViewModel()
        val cards = CardsViewModel()
        fun swipePage(next: Boolean, split: Boolean = false) {
            rule.onNodeWithTag(if (split) "writer-split-paper" else "writer-paper").performTouchInput {
                val left = Offset(14.dp.toPx(), center.y)
                val right = Offset(width - 14.dp.toPx(), center.y)
                swipe(if (next) right else left, if (next) left else right, 240)
            }
        }
        fun mainSheet() = findSurfaces(rule.activity.window.decorView).first()
        try {
            runBlocking {
                settings.setWriterDock(MinorDock.TOP)
                settings.setSwipeNewPage(false)
            }
            rule.runOnUiThread { vm.open(nb.id) }
            rule.setContent {
                MilkTheme(darkTheme = false) {
                    WriterScreen(vm, cards, dark = false, onBack = {}, onOpenDiagnostics = {})
                }
            }
            rule.waitUntil(10_000) { vm.state.value.currentPageId == second && vm.thumbs.value.size == 2 }
            val blank = vm.thumbs.value.getValue(second).asAndroidBitmap()
            rule.runOnIdle {
                assertTrue(mainSheet().onNextPageAtEnd == null)
                sampleInk(vm.controller, 400f, 380f)
                vm.previousPage()
            }
            rule.waitUntil(5_000) { vm.state.value.currentPageId == first }
            rule.runOnIdle { sampleInk(vm.controller, 720f, 1060f) }
            rule.waitUntil(5_000) {
                vm.thumbs.value.size == 2 && vm.thumbs.value.values.none { it.asAndroidBitmap().sameAs(blank) }
            }
            assertTrue(!vm.thumbs.value.getValue(first).asAndroidBitmap().sameAs(vm.thumbs.value.getValue(second).asAndroidBitmap()))
            swipePage(next = true)
            rule.waitUntil(5_000) { vm.state.value.currentPageId == second }
            rule.runOnIdle { assertEquals(6, vm.controller.page.strokes.size) }
            swipePage(next = true)
            rule.waitForIdle()
            assertEquals(2, repo.listPages(nb.id).size)
            swipePage(next = false)
            rule.waitUntil(5_000) { vm.state.value.currentPageId == first }
            rule.runOnIdle { assertEquals(6, vm.controller.page.strokes.size) }
            swipePage(next = true)
            rule.waitUntil(5_000) { vm.state.value.currentPageId == second }

            runBlocking { settings.setSwipeNewPage(true) }
            rule.waitUntil(5_000) { rule.runOnUiThread { mainSheet().onNextPageAtEnd != null } }
            swipePage(next = true)
            rule.waitUntil(5_000) { vm.state.value.currentPageIndex == 2 }
            rule.runOnIdle {
                assertTrue(vm.controller.page.strokes.isEmpty())
                vm.toggleSplit(nb.id)
            }
            rule.waitUntil(5_000) { vm.state.value.splitEnabled }
            swipePage(next = true, split = true)
            rule.waitUntil(5_000) { vm.state.value.splitPageId == second }
            rule.runOnIdle {
                assertEquals(2, vm.state.value.currentPageIndex)
                assertEquals(6, vm.splitController.page.strokes.size)
                repeat(4) { vm.appendPageAtEnd() }
            }
            rule.waitUntil(5_000) { vm.state.value.currentPageIndex == 3 }
            assertEquals(4, repo.listPages(nb.id).size)
            assertEquals(4, vm.state.value.splitPages.size)
        } finally {
            runBlocking {
                settings.setSwipeNewPage(saved.swipeNewPage)
                settings.setWriterDock(saved.writerDock)
            }
            repo.delete(nb.id)
        }
    }

    private fun checkDockSqueezesWhenPageRailOpens() {
        val dock = rule.onNodeWithTag("writer-dock")
        val railToggle = rule.onNodeWithTag("writer-page-toggle")
        val initial = dock.fetchSemanticsNode().boundsInRoot
        if (initial.width >= with(rule.density) { 1000.dp.toPx() }) return

        rule.mainClock.autoAdvance = false
        try {
            railToggle.performClick()
            val bounds = (1..18).map {
                rule.mainClock.advanceTimeByFrame()
                dock.fetchSemanticsNode().boundsInRoot
            }
            assertTrue("Dock should squeeze through intermediate widths",
                bounds.map { it.width }.distinct().size >= 3)
            assertTrue("Dock height must stay constant while it squeezes",
                bounds.all { it.height == initial.height })
            assertTrue("Dock must narrow as the rail opens",
                bounds.last().width < initial.width && bounds.zipWithNext().all { (before, after) -> after.width <= before.width })
            rule.mainClock.advanceTimeBy(400)
        } finally {
            rule.mainClock.autoAdvance = true
        }
        railToggle.performClick()
        rule.waitUntil(5_000) { dock.fetchSemanticsNode().boundsInRoot == initial }
    }

    private fun checkDock(dock: MinorDock) {
        val root = rule.onNodeWithTag("writer-visual-root").fetchSemanticsNode().boundsInRoot
        val dockNode = rule.onNodeWithTag("writer-dock")
        rule.waitUntil(5_000) {
            val bounds = dockNode.fetchSemanticsNode().boundsInRoot
            when (dock) {
                MinorDock.TOP -> bounds.width > bounds.height && bounds.center.y < root.center.y
                MinorDock.BOTTOM -> bounds.width > bounds.height && bounds.center.y > root.center.y
                MinorDock.LEFT -> bounds.height > bounds.width && bounds.center.x < root.center.x
                MinorDock.RIGHT -> bounds.height > bounds.width && bounds.center.x > root.center.x
            }
        }
        val bounds = dockNode.fetchSemanticsNode().boundsInRoot
        val brush = rule.onNodeWithTag("writer-major-tool-brush")
        val eraser = rule.onNodeWithTag("writer-major-tool-eraser")
        val highlighter = rule.onNodeWithTag("writer-major-tool-highlighter")
        revealPrimary(2)
        val brushPosition = brush.fetchSemanticsNode().boundsInRoot
        assertTrue("Brush target should be at least 48 dp", brushPosition.width >= with(rule.density) { 47.dp.toPx() })
        revealPrimary(3)
        highlighter.performClick().assertIsSelected()
        val width = rule.onNodeWithTag("writer-minor-width-0")
        if (!width.isDisplayed()) {
            rule.onNodeWithTag("writer-minor-tools").performScrollToNode(hasTestTag("writer-minor-width-0"))
        }
        width.assertIsDisplayed().performClick().assertIsSelected()
        revealPrimary(4)
        eraser.performClick().assertIsSelected()
        for (index in 0..2) {
            val tag = "writer-eraser-width-$index"
            val preset = rule.onNodeWithTag(tag)
            if (!preset.isDisplayed()) rule.onNodeWithTag("writer-minor-tools").performScrollToNode(hasTestTag(tag))
            preset.assertIsDisplayed()
        }
        val wideEraser = rule.onNodeWithTag("writer-eraser-width-2")
        wideEraser.performClick()
        rule.waitUntil(5_000) { wideEraser.fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected) == true }
        assertEquals("Switching tools keeps the dock in place", bounds, dockNode.fetchSemanticsNode().boundsInRoot)
        revealPrimary(2)
        brush.performClick().assertIsSelected()
    }

    private fun revealPrimary(index: Int) {
        val scrollTag = "writer-dock-primary-scroll"
        if (rule.onAllNodesWithTag(scrollTag).fetchSemanticsNodes().isNotEmpty()) {
            rule.onNodeWithTag(scrollTag).performScrollToIndex(index)
        }
    }

    private fun checkSettingsThroughMore() {
        if (rule.onAllNodesWithTag("writer-tune").fetchSemanticsNodes().isEmpty()) {
            rule.onNodeWithTag("writer-major-tool-more").performClick()
            rule.onNodeWithText("笔盒与参数").performScrollTo().performClick()
            rule.onNodeWithText("完成").assertIsDisplayed().performClick()
        }
    }

    private fun dragDockToBottom() {
        val root = rule.onNodeWithTag("writer-visual-root").fetchSemanticsNode().boundsInRoot
        val handle = rule.onNodeWithTag("writer-dock-handle")
        val bounds = handle.fetchSemanticsNode().boundsInRoot
        val destination = Offset(root.center.x, root.bottom - 32f) - bounds.topLeft
        handle.performTouchInput { swipe(center, destination, durationMillis = 680) }
    }

    private fun importSamplePdf(name: String) = runBlocking(Dispatchers.IO) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val source = File.createTempFile("writer-visual", ".pdf", context.cacheDir)
        val document = PdfDocument()
        try {
            val page = document.startPage(PdfDocument.PageInfo.Builder(540, 700, 1).create())
            val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 16f }
            page.canvas.drawText("Field notes / PDF annotation sample", 60f, 80f, text)
            text.textSize = 9f
            for (line in 0..3) {
                page.canvas.drawText("Thin strokes, small type and a translucent highlight.", 62f, 110f + line * 16f, text)
            }
            document.finishPage(page)
            source.outputStream().use(document::writeTo)
            DocumentImporter.importPdf(context, Uri.fromFile(source), name)
        } finally {
            document.close()
            source.delete()
        }
    }

    private fun sampleInk(controller: InkController, x: Float, y: Float) {
        fun trace(tool: ToolConfig, vararg points: Pair<Float, Float>) {
            val samples = points.mapIndexed { index, (px, py) -> InkPoint(x + px, y + py, 0.75f, 0f, 0f, index * 12L) }
            controller.beginStroke(samples.first(), tool)
            controller.extendStroke(samples.drop(1))
            controller.endStroke()
        }
        val pen = ToolConfig(InkTool.BALL, 0xFF18191B, 0.34f)
        trace(ToolConfig(InkTool.HIGHLIGHTER, 0xFFFFD65A, 3f), 0f to -64f, 156f to -64f)
        trace(pen, 0f to 0f, 16f to -25f, 32f to 0f)
        trace(pen, 7f to -9f, 26f to -9f)
        trace(pen, 45f to -25f, 45f to 0f, 66f to 0f)
        trace(pen, 92f to -23f, 73f to -23f, 73f to -12f, 89f to -12f, 89f to 0f, 73f to 0f)
        trace(pen.copy(baseWidthMm = 0.9f), 0f to 18f, 156f to 18f)
    }

    private fun zoomPdfForNarrowCheck(): Boolean {
        val focus = rule.runOnIdle {
            val paper = splitPaper()
            if (paper.width >= 400) null else {
                val (x, y) = paper.pageToView(560f, 470f)
                Offset(x, y)
            }
        } ?: return false
        val (originalWidth, minSpan) = rule.runOnIdle {
            val paper = splitPaper()
            paper.pageBoundsView().width() to ViewConfiguration.get(paper.context).scaledMinimumScalingSpan
        }
        val maxSpread = (minSpan * 0.7f + 28f).coerceAtLeast(96f)
        rule.onNodeWithTag("writer-split-paper").performTouchInput {
            down(0, focus - Offset(22f, 20f))
            down(1, focus + Offset(22f, 20f))
            for (step in 1..16) {
                val spread = 22f + (maxSpread - 22f) * step / 16
                val span = Offset(spread, spread * 0.68f)
                updatePointerTo(0, focus - span)
                updatePointerTo(1, focus + span)
                move()
            }
            up(1)
            up(0)
        }
        val zoomedWidth = rule.runOnIdle { splitPaper().pageBoundsView().width() }
        assertTrue("Expected PDF pinch zoom with min span $minSpan, page width $originalWidth → $zoomedWidth", zoomedWidth > originalWidth)
        return true
    }

    private fun assertRenderedPdfInk() {
        val (inkLeftTop, inkRightBottom, marker) = rule.runOnIdle {
            val pdf = splitPaper()
            val location = IntArray(2).also(pdf::getLocationOnScreen)
            fun toScreen(x: Float, y: Float): Pair<Int, Int> {
                val (viewX, viewY) = pdf.pageToView(x, y)
                return (viewX.toInt() + location[0]) to (viewY.toInt() + location[1])
            }
            Triple(toScreen(495f, 589f), toScreen(640f, 647f), toScreen(560f, 556f))
        }
        var darkest = 255
        var highlight = Color.WHITE
        // The screenshots read the compositor, which may still show the previous zoom frame.
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        try {
            rule.waitUntil(5_000) {
                val bitmap = checkNotNull(automation.takeScreenshot())
                try {
                    darkest = (inkLeftTop.second..inkRightBottom.second).minOf { y ->
                        (inkLeftTop.first..inkRightBottom.first).minOf { x -> Color.red(bitmap.getPixel(x, y)) }
                    }
                    highlight = bitmap.getPixel(marker.first, marker.second)
                    darkest < 225 && Color.red(highlight) > 220 && Color.green(highlight) > 190 && Color.blue(highlight) < 236
                } finally {
                    bitmap.recycle()
                }
            }
        } catch (error: androidx.compose.ui.test.ComposeTimeoutException) {
            throw AssertionError("PDF ink in $inkLeftTop to $inkRightBottom: red=$darkest, marker=${Integer.toHexString(highlight)}", error)
        }
    }

    private fun splitPaper(): InkSurfaceView {
        val surfaces = findSurfaces(rule.activity.window.decorView)
        assertEquals(2, surfaces.size)
        return surfaces.last()
    }

    private fun findSurfaces(view: View): List<InkSurfaceView> = when (view) {
        is InkSurfaceView -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { findSurfaces(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun capture(name: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        if (InstrumentationRegistry.getArguments().getString("writerVisualCapture") != "true") return
        val directory = File(instrumentation.targetContext.getExternalFilesDir(null), "writer-visual-check").apply { mkdirs() }
        val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        try {
            File(directory, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally {
            bitmap.recycle()
        }
    }
}
