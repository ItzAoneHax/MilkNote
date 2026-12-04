package com.milknote.app.ui.writer

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.platform.app.InstrumentationRegistry
import com.milknote.app.ui.bookshelf.BookshelfViewModel
import com.milknote.app.ui.settings.AppSettingsStore
import com.milknote.app.ui.settings.ThemeMode
import com.milknote.app.ui.theme.MilkTheme
import com.milknote.device.pen.PenAction
import com.milknote.device.pen.PenActionRouter
import com.milknote.device.pen.PenTrigger
import com.milknote.ink.input.PenHoldAction
import com.milknote.ink.model.InkPoint
import com.milknote.ink.model.InkTool
import com.milknote.ink.model.LassoContent
import com.milknote.ink.model.LassoMode
import com.milknote.ink.model.PressureGamma
import com.milknote.notes.storage.NotebookRepository
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class WriterToolPreferencesTest {
    @get:Rule val rule = createComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun editsAllThreePresetsAndAppliesThemFromThePenPanel() {
        var settings by mutableStateOf(WriterToolSettings())
        rule.setContent {
            MilkTheme {
                PenSettingsDialog(
                    tool = InkTool.PEN,
                    settings = settings,
                    onDismiss = {},
                    onWidth = { settings = settings.selectWidth(it) },
                    onSelectColor = {},
                    onColorDetail = {},
                    onSaveWidthPresets = { tool, widths -> settings = settings.editWidthPresets(tool, widths) },
                )
            }
        }
        fun edit(index: Int) = rule.onNodeWithTag("writer-pen-width-edit-$index").performScrollTo().performClick()
        val input = rule.onNodeWithTag("writer-pen-width-input", useUnmergedTree = true)
        val slider = rule.onNodeWithTag("writer-pen-width-slider")
        val save = rule.onNodeWithText("保存")

        edit(0)
        input.performTextReplacement("0.1")
        rule.onNodeWithText("保存").assertIsNotEnabled()
        input.performTextReplacement("0.35")
        save.performClick()
        edit(1)
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(0.85f) }
        save.performClick()
        rule.onNodeWithText("中 · 0.85 mm").performScrollTo().assertIsSelected()
        edit(2)
        input.performTextReplacement("2.1")
        rule.onNodeWithText("取消").performClick()
        rule.runOnIdle { assertEquals(1.2f, settings.widthsFor(InkTool.PEN)[2]) }
        edit(2)
        input.performTextReplacement("1.65")
        save.performClick()
        rule.onNodeWithText("粗 · 1.65 mm").performScrollTo().performClick().assertIsSelected()
        rule.runOnIdle {
            assertEquals(1.65f, settings.current.baseWidthMm)
            assertEquals(listOf(0.35f, 0.85f, 1.65f), writerMinorSpec(WriterMajorTool.BRUSH, settings).widths)
            assertEquals(listOf(0.4f, 0.7f, 1.2f), settings.widthsFor(InkTool.BALL))
        }
    }

    @Test
    fun reopensWriterAndGlobalPreferencesFromDiskAndAutomaticallyReturnsToPen() = runBlocking {
        val file = File(instrumentation.targetContext.cacheDir, "${UUID.randomUUID()}.preferences_pb")
        val writerModels = ViewModelStore()
        val reopenedModels = ViewModelStore()
        val writeJob = SupervisorJob()
        val readJob = SupervisorJob()
        val widths = listOf(0.35f, 0.85f, 1.65f)
        val color = 0xFF127563
        val action = PenHoldAction.entries.first()
        try {
            val store = openSettings(file, writeJob)
            assertFalse(store.flow.first().writerTools.eraserAutoRevert)
            store.setThemeMode(ThemeMode.DARK)
            store.setDefaultPaper("grid")
            store.setDefaultPaperColor("#EEDDC5")
            store.setBookshelfListView(true)
            store.setFrontBufferInk(true)
            store.setPressureGamma(PressureGamma.SOFT)
            store.setSwipeNewPage(false)
            store.setPenHoldAction(action, false)
            store.setTrashDays(0)
            store.setBtPermissionAsked()
            store.setUpdateServer("https://example.test/releases")
            instrumentation.runOnMainSync {
                val writer = newWriter(writerModels, store)
                writer.setWidthPresets(InkTool.PEN, widths)
                writer.setWidth(widths.last())
                writer.setPaletteColor(1, color)
                writer.setPenGamma(PressureGamma.SENSITIVE)
                writer.saveCurrentPenPreset()
                writer.setLassoMode(LassoMode.RECTANGLE)
                writer.toggleLassoFilter(LassoContent.IMAGE)
                writer.setEraserTargets(eraseShapeTools.toSet(), false)
                writer.setEraserAutoRevert(true)
                writer.saveEraserPreset(null, 7.4f)
                writer.setWriterDock(MinorDock.RIGHT)
                writerModels.clear()
            }
            val written = withTimeout(5000) {
                store.flow.first {
                    it.writerDock == MinorDock.RIGHT && it.eraserPresets.isNotEmpty() &&
                        it.penPresets.isNotEmpty() && it.writerTools.eraserAutoRevert
                }
            }
            writeJob.cancelAndJoin()
            val reopened = openSettings(file, readJob)
            val loaded = reopened.flow.first()
            assertEquals(written, loaded)
            assertEquals(ThemeMode.DARK, loaded.themeMode)
            assertEquals("grid", loaded.defaultPaper)
            assertEquals("#EEDDC5", loaded.defaultPaperColor)
            assertTrue(loaded.bookshelfListView)
            assertTrue(loaded.frontBufferInk)
            assertEquals(PressureGamma.SOFT, loaded.pressureGamma)
            assertFalse(loaded.swipeNewPage)
            assertFalse(action in loaded.penHoldActions)
            assertEquals(0, loaded.trashDays)
            assertTrue(loaded.btPermissionAsked)
            assertEquals("https://example.test/releases", loaded.updateServer)
            assertEquals(7.4f, EraserPresets.decode(loaded.eraserPresets).all.last().diameterMm)
            assertEquals(color, PenPresets.decode(loaded.penPresets).single().color)

            lateinit var writer: WriterViewModel
            instrumentation.runOnMainSync { writer = newWriter(reopenedModels, reopened) }
            withTimeout(5000) { writer.state.first { it.toolSettings.eraserAutoRevert } }
            instrumentation.runOnMainSync {
                assertEquals(widths, writer.state.value.toolSettings.widthsFor(InkTool.PEN))
                assertEquals(widths.last(), writer.controller.tool.baseWidthMm)
                assertEquals(color, writer.controller.tool.color)
                assertEquals(color, writer.state.value.toolSettings.palettes.getValue(InkTool.PEN)[1])
                assertEquals(PressureGamma.SENSITIVE, writer.controller.tool.pressureGamma)
                assertEquals(LassoMode.RECTANGLE, writer.controller.lassoMode)
                assertFalse(LassoContent.IMAGE in writer.controller.lassoFilters)
                assertTrue(eraseShapeTools.none { it in checkNotNull(writer.controller.eraserTargets) })
                assertTrue(writer.splitController.eraserAutoRevert)
                writer.toggleEraser()
                assertEquals(InkTool.ERASER, writer.controller.tool.tool)
                writer.controller.beginStroke(InkPoint(30f, 30f, 0.5f, 0f, 0f, 0))
                writer.controller.endStroke()
                assertEquals(InkTool.PEN, writer.controller.tool.tool)
                assertEquals(InkTool.PEN, writer.splitController.tool.tool)
            }
        } finally {
            instrumentation.runOnMainSync {
                writerModels.clear()
                reopenedModels.clear()
            }
            writeJob.cancelAndJoin()
            readJob.cancelAndJoin()
            file.delete()
        }
        Unit
    }

    @Test
    fun disablingStylusLongPressSurvivesRouterRecreation() = runBlocking {
        val file = File(instrumentation.targetContext.cacheDir, "${UUID.randomUUID()}.preferences_pb")
        val writeJob = SupervisorJob()
        val readJob = SupervisorJob()
        try {
            val scope = CoroutineScope(writeJob + Dispatchers.IO)
            val router = PenActionRouter(PreferenceDataStoreFactory.create(scope = scope) { file }, scope)
            router.rebind(PenTrigger.PRIMARY_LONG, PenAction.NONE)
            withTimeout(5000) { router.mapping.first { it[PenTrigger.PRIMARY_LONG] == PenAction.NONE } }
            writeJob.cancelAndJoin()
            val readScope = CoroutineScope(readJob + Dispatchers.IO)
            val reopened = PenActionRouter(PreferenceDataStoreFactory.create(scope = readScope) { file }, readScope)
            withTimeout(5000) { reopened.mapping.first { it[PenTrigger.PRIMARY_LONG] == PenAction.NONE } }
        } finally {
            writeJob.cancelAndJoin()
            readJob.cancelAndJoin()
            file.delete()
        }
        Unit
    }

    @Test
    fun bookshelfWaitsForTrashRetentionAndObservesViewChanges() = runBlocking {
        val root = File(instrumentation.targetContext.cacheDir, UUID.randomUUID().toString()).apply { mkdirs() }
        val job = SupervisorJob()
        val models = ViewModelStore()
        try {
            val repo = NotebookRepository(root, CoroutineScope(job + Dispatchers.IO))
            val store = openSettings(File(root, "settings.preferences_pb"), job)
            store.setTrashDays(0)
            val notebook = repo.create("回收站保留", "#3B5BEC", "dot", "")
            val trash = checkNotNull(repo.moveToTrash(notebook.id))
            repo.updateMeta(trash.copy(trashedAt = System.currentTimeMillis() - 60L * 24 * 60 * 60 * 1000))
            lateinit var bookshelf: BookshelfViewModel
            instrumentation.runOnMainSync {
                val factory = viewModelFactory { initializer { BookshelfViewModel(repo, store) } }
                bookshelf = ViewModelProvider(models, factory)[BookshelfViewModel::class.java]
                bookshelf.refresh()
            }
            store.setBookshelfListView(true)
            withTimeout(5000) { bookshelf.listView.first { it } }
            assertTrue(bookshelf.trashedNotebooks.value.any { it.id == notebook.id })
            instrumentation.runOnMainSync { bookshelf.setListView(false) }
            withTimeout(5000) { store.flow.first { !it.bookshelfListView } }
        } finally {
            instrumentation.runOnMainSync { models.clear() }
            job.cancelAndJoin()
            root.deleteRecursively()
        }
        Unit
    }

    private fun openSettings(file: File, job: Job) = AppSettingsStore(
        PreferenceDataStoreFactory.create(scope = CoroutineScope(job + Dispatchers.IO)) { file },
    )

    private fun newWriter(models: ViewModelStore, store: AppSettingsStore) =
        ViewModelProvider(models, viewModelFactory { initializer { WriterViewModel(store) } })[WriterViewModel::class.java]
}
