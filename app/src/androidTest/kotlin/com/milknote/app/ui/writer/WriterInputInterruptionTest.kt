package com.milknote.app.ui.writer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.milknote.ink.input.InkController
import com.milknote.ink.input.PenHoldAction
import com.milknote.ink.model.InkPoint
import com.milknote.ink.model.InkTool
import com.milknote.ink.model.PressureGamma
import com.milknote.ink.model.Stroke
import com.milknote.ink.model.ToolConfig
import com.milknote.ink.render.InkSurfaceView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WriterInputInterruptionTest {
    @get:Rule
    val rule = createComposeRule()

    private fun showSurface(): Pair<InkSurfaceView, InkController> {
        val controller = InkController()
        lateinit var surface: InkSurfaceView
        rule.setContent {
            AndroidView(
                factory = { context ->
                    InkSurfaceView(context).also {
                        surface = it
                        it.controller = controller
                    }
                },
                modifier = Modifier.size(400.dp).testTag("writer-input-surface"),
            )
        }
        rule.waitForIdle()
        rule.runOnUiThread { surface.setPageSizePx(600f, 600f) }
        return surface to controller
    }

    private fun withSurface(block: (InkSurfaceView, InkController) -> Unit) {
        val (surface, controller) = showSurface()
        rule.runOnUiThread { block(surface, controller) }
        rule.waitForIdle()
    }

    @Test
    fun penHoldPreviewsThenCommitsOneShapeAndContinuedInkCanCancelThePreview() {
        val (surface, controller) = showSurface()
        fun send(action: Int, x: Float, y: Float) {
            val (vx, vy) = surface.pageToView(x, y)
            surface.send(action, vx, vy, MotionEvent.TOOL_TYPE_STYLUS, force = 0.55f)
        }
        fun beginLine() {
            send(MotionEvent.ACTION_DOWN, 120f, 220f)
            send(MotionEvent.ACTION_MOVE, 230f, 224f)
            send(MotionEvent.ACTION_MOVE, 365f, 220f)
            assertEquals(InkTool.PEN, controller.activeSnapshot()?.tool)
        }
        fun waitForPreview() = rule.waitUntil(3_000) {
            rule.runOnUiThread { controller.activeSnapshot()?.tool == InkTool.LINE }
        }

        rule.runOnUiThread { beginLine() }
        waitForPreview()
        rule.runOnUiThread {
            assertTrue(controller.page.strokes.isEmpty())
            send(MotionEvent.ACTION_UP, 365f, 220f)
            assertEquals(InkTool.LINE, controller.page.strokes.single().tool)
            controller.undo()
            assertTrue(controller.page.strokes.isEmpty())
            controller.redo()
            assertEquals(InkTool.LINE, controller.page.strokes.single().tool)
            controller.undo()
            beginLine()
        }
        waitForPreview()
        rule.runOnUiThread {
            send(MotionEvent.ACTION_MOVE, 365f, 280f)
            assertEquals(InkTool.PEN, controller.activeSnapshot()?.tool)
            send(MotionEvent.ACTION_UP, 365f, 280f)
            assertEquals(InkTool.PEN, controller.page.strokes.single().tool)
            controller.undo()
            beginLine()
        }
        waitForPreview()
        rule.runOnUiThread {
            send(MotionEvent.ACTION_CANCEL, 365f, 220f)
            assertEquals(null, controller.activeSnapshot())
            assertTrue(controller.page.strokes.isEmpty())
        }
    }

    @Test
    fun penHoldRespectsActionSwitchesAndIgnoresFingerInk() {
        val (surface, controller) = showSurface()
        fun drawAndHold(toolType: Int) {
            fun send(action: Int, x: Float) {
                val (vx, vy) = surface.pageToView(x, 220f)
                surface.send(action, vx, vy, toolType, force = 0.55f)
            }
            rule.runOnUiThread {
                send(MotionEvent.ACTION_DOWN, 120f)
                send(MotionEvent.ACTION_MOVE, 365f)
            }
            SystemClock.sleep(650L)
            rule.runOnUiThread {
                assertEquals(InkTool.PEN, controller.activeSnapshot()?.tool)
                send(MotionEvent.ACTION_UP, 365f)
                assertEquals(InkTool.PEN, controller.page.strokes.single().tool)
                controller.undo()
            }
        }
        drawAndHold(MotionEvent.TOOL_TYPE_FINGER)
        rule.runOnUiThread { surface.penHoldActions = PenHoldAction.defaults - PenHoldAction.LINE }
        drawAndHold(MotionEvent.TOOL_TYPE_STYLUS)
    }

    @Test
    fun stationaryStylusTapLeavesInkAtBothPageScales() = withSurface { surface, controller ->
        fun tapAtScale(pageSize: Float): Set<Pair<Int, Int>> {
            controller.loadStrokes()
            surface.setPageSizePx(pageSize, pageSize)
            val (x, y) = surface.pageToView(100f, 100f)
            surface.send(MotionEvent.ACTION_DOWN, x, y, MotionEvent.TOOL_TYPE_STYLUS)
            surface.send(MotionEvent.ACTION_UP, x, y, MotionEvent.TOOL_TYPE_STYLUS)
            val image = surface.snapshotBitmap(pageSize.toInt(), withPaper = false)
            return try {
                buildSet {
                    for (py in 90..110) for (px in 90..110) {
                        if (Color.alpha(image.getPixel(px, py)) > 64) add(px to py)
                    }
                }
            } finally {
                image.recycle()
            }
        }
        val first = tapAtScale(600f)
        assertTrue("A stationary down/up must leave a visible dot", first.size > 4)
        assertEquals(first, tapAtScale(1200f))
    }

    @Test
    fun eraserPreviewsTheSweptCircleAndCommitsOneUndoableGesture() = withSurface { surface, controller ->
        fun dot(id: String, x: Float, y: Float) = Stroke(
            id, InkTool.PEN, 0xFF121212, 1f, listOf(InkPoint(x, y, 0.5f, 0f, 0f, 0L)),
        )
        fun event(action: Int, x: Float, y: Float) {
            val (vx, vy) = surface.pageToView(x, y)
            surface.send(action, vx, vy, MotionEvent.TOOL_TYPE_STYLUS)
        }
        fun inkVisible(x: Float, y: Float): Boolean {
            val frame = Bitmap.createBitmap(surface.width, surface.height, Bitmap.Config.ARGB_8888)
            try {
                surface.draw(Canvas(frame))
                val (vx, vy) = surface.pageToView(x, y)
                return Color.red(frame.getPixel(vx.toInt(), vy.toInt())) < 100
            } finally {
                frame.recycle()
            }
        }

        surface.paperStyle = "blank"
        controller.loadStrokes(listOf(dot("crossed", 150f, 150f), dot("insideBoxOnly", 100f, 180f)))
        controller.tool = ToolConfig(tool = InkTool.ERASER, baseWidthMm = 4f)
        assertTrue(inkVisible(150f, 150f))
        event(MotionEvent.ACTION_DOWN, 100f, 100f)
        event(MotionEvent.ACTION_MOVE, 200f, 200f)
        assertTrue("Crossed stroke disappears before pen-up", !inkVisible(150f, 150f))
        assertTrue("The sweep's bounding box is only a broad filter", inkVisible(100f, 180f))
        event(MotionEvent.ACTION_CANCEL, 200f, 200f)
        assertTrue(inkVisible(150f, 150f))

        event(MotionEvent.ACTION_DOWN, 100f, 100f)
        event(MotionEvent.ACTION_UP, 200f, 200f)
        assertEquals(listOf("insideBoxOnly"), controller.page.strokes.map { it.id })
        controller.undo()
        assertEquals(listOf("crossed", "insideBoxOnly"), controller.page.strokes.map { it.id })
    }

    @Test
    fun eraserHandlesDenseOverlappingPenStrokesAndKeepsOneUndoStep() = withSurface { surface, controller ->
        val strokes = List(18) { index ->
            Stroke(
                "loop-$index", InkTool.PEN, 0xFF121212, 1.2f,
                List(1_201) { step ->
                    val angle = step * Math.PI / 12
                    val radius = 32f + (step / 24) % 5
                    InkPoint(
                        250f + index + radius * kotlin.math.cos(angle).toFloat(),
                        250f + radius * kotlin.math.sin(angle).toFloat(),
                        0.5f, 0f, 0f, step * 8L,
                    )
                },
            )
        }
        controller.loadStrokes(strokes)
        controller.tool = ToolConfig(tool = InkTool.ERASER, baseWidthMm = 4f)
        fun event(action: Int, x: Float) {
            val (vx, vy) = surface.pageToView(x, 250f)
            surface.send(action, vx, vy, MotionEvent.TOOL_TYPE_STYLUS)
        }

        val start = SystemClock.elapsedRealtime()
        event(MotionEvent.ACTION_DOWN, 250f)
        repeat(5) { event(MotionEvent.ACTION_MOVE, 251f + it) }
        event(MotionEvent.ACTION_UP, 255f)
        val missTime = SystemClock.elapsedRealtime() - start
        assertEquals(strokes, controller.page.strokes)

        val hitStart = SystemClock.elapsedRealtime()
        event(MotionEvent.ACTION_DOWN, 250f)
        event(MotionEvent.ACTION_MOVE, 312f)
        event(MotionEvent.ACTION_UP, 312f)
        val hitTime = SystemClock.elapsedRealtime() - hitStart
        assertTrue(controller.page.strokes.isEmpty())
        controller.undo()
        assertEquals(strokes, controller.page.strokes)
        val timings = "miss=${missTime}ms, hit=${hitTime}ms"
        android.util.Log.i("EraserRegression", timings)
        assertTrue("Eraser blocked the UI thread ($timings)", missTime < 600 && hitTime < 600)
    }

    @Test
    fun eraserHitsTheRenderedInkOfAPageSpanningStroke() = withSurface { surface, controller ->
        surface.setPageSizePx(1600f, 600f)
        val stroke = Stroke(
            "across-page", InkTool.PEN, 0xFF121212, 1.2f,
            List(141) { step -> InkPoint(100f + step * 10, 300f, 0.5f, 0f, 0f, step * 8L) },
        )
        controller.loadStrokes(listOf(stroke))
        controller.tool = ToolConfig(tool = InkTool.ERASER, baseWidthMm = 4f)
        fun tap(pageY: Float) {
            val (x, y) = surface.pageToView(800f, pageY)
            surface.send(MotionEvent.ACTION_DOWN, x, y, MotionEvent.TOOL_TYPE_STYLUS)
            surface.send(MotionEvent.ACTION_UP, x, y, MotionEvent.TOOL_TYPE_STYLUS)
        }
        tap(320f)
        assertEquals(listOf(stroke), controller.page.strokes)
        tap(300f)
        assertTrue(controller.page.strokes.isEmpty())
    }

    @Test
    fun invertedEraserHitsVisibleDashButSkipsGap() = withSurface { surface, controller ->
        val stroke = Stroke(
            "dash", InkTool.DASHED_LINE, 0xFF121212, 4f,
            listOf(InkPoint(100f, 100f, 1f, 0f, 0f, 0L), InkPoint(450f, 100f, 1f, 0f, 0f, 8L)),
        )
        controller.loadStrokes(listOf(stroke))
        controller.eraserWidthMm = 2f
        fun tap(x: Float) {
            val (vx, vy) = surface.pageToView(x, 100f)
            surface.send(MotionEvent.ACTION_DOWN, vx, vy, MotionEvent.TOOL_TYPE_ERASER)
            surface.send(MotionEvent.ACTION_UP, vx, vy, MotionEvent.TOOL_TYPE_ERASER)
        }
        tap(190f)
        assertEquals(listOf(stroke), controller.page.strokes)
        tap(140f)
        assertTrue(controller.page.strokes.isEmpty())
    }

    @Test
    fun defaultPenRendersReadableLightStrokesAndRestrainedHeavyStrokes() = withSurface { surface, _ ->
        val pressures = listOf(0.02f, 0.25f, 0.50f, 0.85f, 0.98f)
        val expectedMm = listOf(0.49f, 0.57f, 0.70f, 0.87f, 0.91f)
        val start = SystemClock.uptimeMillis()
        pressures.forEachIndexed { i, pressure ->
            for (step in 0..2) {
                val (x, y) = surface.pageToView(210f + step * 20, 200f + i * 20)
                val action = when (step) {
                    0 -> MotionEvent.ACTION_DOWN
                    1 -> MotionEvent.ACTION_MOVE
                    else -> MotionEvent.ACTION_UP
                }
                surface.send(action, x, y, MotionEvent.TOOL_TYPE_STYLUS, pressure, start + i * 30 + step * 8)
            }
        }
        val bitmap = surface.snapshotBitmap(1800, withPaper = false)
        try {
            val scale = bitmap.width / surface.pageWidthPx
            expectedMm.forEachIndexed { i, mm ->
                val x = (220 * scale).toInt()
                val y = ((200 + i * 20) * scale).toInt()
                val coverage = (y - 20..y + 20).sumOf { Color.alpha(bitmap.getPixel(x, it)) } / 255f
                assertEquals("paper width at pressure ${pressures[i]}", mm, coverage / (scale * surface.mmToPx), 0.025f)
            }
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun pressureRampKeepsItsPaperWidthAfterPinchZoom() = withSurface { surface, controller ->
        val pressures = listOf(0.12f, 0.3f, 0.5f, 0.78f, 0.93f, 0.65f, 0.25f)
        fun writeAndMeasure(): List<Int> {
            controller.loadStrokes()
            val start = SystemClock.uptimeMillis()
            pressures.forEachIndexed { i, pressure ->
                val (x, y) = surface.pageToView(210f + 10 * i, 240f)
                val action = when (i) {
                    0 -> MotionEvent.ACTION_DOWN
                    pressures.lastIndex -> MotionEvent.ACTION_UP
                    else -> MotionEvent.ACTION_MOVE
                }
                surface.send(action, x, y, MotionEvent.TOOL_TYPE_STYLUS, pressure, start + i * 8L)
            }
            val stroke = controller.page.strokes.single()
            assertEquals(pressures, stroke.points.map { it.pressure })
            val bitmap = surface.snapshotBitmap(1800, withPaper = false)
            return try {
                (0 until pressures.lastIndex).map { i ->
                    (690..750).count { y ->
                        Color.alpha(bitmap.getPixel((215 + 10 * i) * 3, y)) >= 128
                    }
                }
            } finally {
                bitmap.recycle()
            }
        }

        val first = writeAndMeasure()
        assertTrue("The heavy part should be wider than the light part", first.max() > first.min() + 3)
        val before = surface.pageBoundsView().width()
        surface.readingMode = true
        val center = surface.width / 2f
        val initialSpan = android.view.ViewConfiguration.get(surface.context).scaledMinimumScalingSpan + 40f
        val start = SystemClock.uptimeMillis()
        surface.send(MotionEvent.ACTION_DOWN, center - initialSpan / 2, 250f, MotionEvent.TOOL_TYPE_FINGER)
        fun pinch(action: Int, factor: Float, step: Int) {
            val half = initialSpan * factor / 2
            surface.sendTwoPointers(action, center - half, 250f, center + half, 250f, start + step * 8L)
        }
        pinch(MotionEvent.ACTION_POINTER_DOWN, 1f, 1)
        for (step in 1..10) pinch(MotionEvent.ACTION_MOVE, 1f + step * 0.15f, step + 1)
        pinch(MotionEvent.ACTION_POINTER_UP, 2.5f, 12)
        surface.send(MotionEvent.ACTION_UP, center - initialSpan * 1.25f, 250f, MotionEvent.TOOL_TYPE_FINGER,
            time = start + 104L)
        surface.readingMode = false
        val after = surface.pageBoundsView().width()
        assertTrue("Expected pinch zoom, page width was $before and is now $after", after > before * 1.4f)
        assertEquals(first, writeAndMeasure())
    }

    @Test
    fun reversalLooksTheSameWhileWritingAndAfterCommit() = withSurface { surface, controller ->
        fun frame() = Bitmap.createBitmap(surface.width, surface.height, Bitmap.Config.ARGB_8888).also {
            surface.draw(Canvas(it))
        }
        fun point(x: Float, y: Float, t: Long) = InkPoint(x, y, 0.32f, 0f, 0f, t)
        surface.paperStyle = "blank"
        controller.tool = controller.tool.copy(baseWidthMm = 1.8f, pressureGamma = PressureGamma.SENSITIVE)
        controller.beginStroke(point(200f, 200f, 0))
        controller.extendStroke(listOf(point(240f, 200f, 8), point(260f, 200f, 16)))
        controller.predict(listOf(point(275f, 200f, 24)))
        frame().recycle()
        controller.extendStroke(listOf(point(250f, 200f, 24), point(220f, 230f, 32)))
        val live = frame()
        controller.endStroke()
        controller.tool = controller.tool.copy(pressureGamma = PressureGamma.SOFT)
        val committed = frame()
        try {
            val (x, y) = surface.pageToView(260f, 200f)
            assertTrue(Color.red(live.getPixel(x.toInt(), y.toInt())) < 100)
            assertTrue("Live ink must match the committed outline including the reversal", live.sameAs(committed))
        } finally {
            live.recycle()
            committed.recycle()
        }
    }

    @Test
    fun penAndEraserHoverLeaveTheCanvasUnchanged() = withSurface { surface, controller ->
        fun frame() = Bitmap.createBitmap(surface.width, surface.height, Bitmap.Config.ARGB_8888).also {
            surface.draw(Canvas(it))
        }

        surface.paperStyle = "blank"
        val (x, y) = surface.pageToView(300f, 300f)
        val hoverInputs = listOf(
            InkTool.PEN to MotionEvent.TOOL_TYPE_STYLUS,
            InkTool.ERASER to MotionEvent.TOOL_TYPE_STYLUS,
            InkTool.PEN to MotionEvent.TOOL_TYPE_ERASER,
        )
        for ((tool, pointerType) in hoverInputs) {
            controller.tool = ToolConfig(tool = tool, baseWidthMm = 4f)
            val before = frame()
            surface.send(MotionEvent.ACTION_HOVER_ENTER, x, y, pointerType)
            surface.send(MotionEvent.ACTION_HOVER_MOVE, x + 15f, y, pointerType)
            val duringHover = frame()
            try {
                assertTrue("$tool with pointer $pointerType must leave no hover mark", before.sameAs(duringHover))
            } finally {
                before.recycle()
                duringHover.recycle()
                surface.send(MotionEvent.ACTION_HOVER_EXIT, x + 15f, y, pointerType)
            }
        }
    }

    @Test
    fun stylusHover_preventsAccidentalFingerInk() = withSurface { surface, controller ->
        surface.send(MotionEvent.ACTION_HOVER_MOVE, 200f, 200f, MotionEvent.TOOL_TYPE_STYLUS)
        surface.send(MotionEvent.ACTION_DOWN, 200f, 200f, MotionEvent.TOOL_TYPE_FINGER)
        surface.send(MotionEvent.ACTION_MOVE, 260f, 240f, MotionEvent.TOOL_TYPE_FINGER)
        surface.send(MotionEvent.ACTION_UP, 260f, 240f, MotionEvent.TOOL_TYPE_FINGER)
        assertEquals(0, controller.page.strokes.size)
    }

    @Test
    fun pointerCancel_cancelsActiveStrokeWithoutCommit() = withSurface { surface, controller ->
        surface.send(MotionEvent.ACTION_DOWN, 160f, 180f, MotionEvent.TOOL_TYPE_STYLUS)
        surface.send(MotionEvent.ACTION_MOVE, 250f, 260f, MotionEvent.TOOL_TYPE_STYLUS)
        surface.send(MotionEvent.ACTION_CANCEL, 250f, 260f, MotionEvent.TOOL_TYPE_STYLUS)
        assertEquals(0, controller.page.strokes.size)
        assertEquals(false, controller.drawing)
    }

    @Test
    fun measuredPenTailIsTheSameBeforeAndAfterReleaseAtTheSamePosition() = withSurface { surface, controller ->
        val start = SystemClock.uptimeMillis()
        controller.tool = ToolConfig(tool = InkTool.PEN, baseWidthMm = 1.4f)
        surface.paperStyle = "blank"
        fun frame() = Bitmap.createBitmap(surface.width, surface.height, Bitmap.Config.ARGB_8888).also {
            surface.draw(Canvas(it))
        }
        fun send(action: Int, x: Float, pressure: Float, offset: Long) {
            val (vx, vy) = surface.pageToView(x, 200f)
            surface.send(action, vx, vy, MotionEvent.TOOL_TYPE_STYLUS, pressure, start + offset)
        }
        send(MotionEvent.ACTION_DOWN, 100f, 0.6f, 0)
        send(MotionEvent.ACTION_MOVE, 130f, 0.6f, 8)
        send(MotionEvent.ACTION_MOVE, 160f, 0.15f, 16)
        val measured = frame()
        controller.predict(listOf(InkPoint(175f, 217f, 0.15f, 0f, 0f, start + 25)))
        val preview = frame()
        send(MotionEvent.ACTION_UP, 160f, 0f, 20)
        val saved = frame()
        try {
            assertTrue("An unconfirmed turn must not appear in pen ink", measured.sameAs(preview))
            assertTrue("Releasing without a new position must preserve the visible outline", preview.sameAs(saved))
            assertEquals(3, controller.page.strokes.single().points.size)
        } finally {
            measured.recycle()
            preview.recycle()
            saved.recycle()
        }
    }

    @Test
    fun quickPenLiftNarrowsTheVisibleTailAndKeepsTheMeasuredEnd() = withSurface { surface, controller ->
        val start = SystemClock.uptimeMillis()
        controller.tool = ToolConfig(tool = InkTool.PEN, baseWidthMm = 1.4f)
        fun send(action: Int, x: Float, pressure: Float, offset: Long) {
            val (vx, vy) = surface.pageToView(x, 200f)
            surface.send(action, vx, vy, MotionEvent.TOOL_TYPE_STYLUS, pressure, start + offset)
        }
        send(MotionEvent.ACTION_DOWN, 100f, 0.6f, 0)
        send(MotionEvent.ACTION_MOVE, 130f, 0.6f, 8)
        send(MotionEvent.ACTION_MOVE, 160f, 0.15f, 16)
        send(MotionEvent.ACTION_UP, 160f, 0f, 20)

        val image = surface.snapshotBitmap(1800, withPaper = false)
        try {
            fun coverage(x: Int) = (580..620).sumOf { Color.alpha(image.getPixel(x * 3, it)) }
            assertTrue("The accepted trajectory must remain visible to its endpoint", coverage(159) > 0)
            assertTrue("The final pen mark should narrow toward the endpoint", coverage(159) < coverage(130) * 0.6f)
            assertEquals("The duplicate release should not be a new sample", 3, controller.page.strokes.single().points.size)
        } finally {
            image.recycle()
        }
    }

    @Test
    fun fastSuccessiveStrokesKeepAForwardLiftAndDiscardAReleaseRebound() = withSurface { surface, controller ->
        val start = SystemClock.uptimeMillis()
        fun send(action: Int, x: Float, y: Float, pressure: Float, offset: Long) {
            val (vx, vy) = surface.pageToView(x, y)
            surface.send(action, vx, vy, MotionEvent.TOOL_TYPE_STYLUS, pressure, start + offset)
        }
        send(MotionEvent.ACTION_DOWN, 100f, 200f, 0.5f, 0)
        send(MotionEvent.ACTION_MOVE, 120f, 200f, 0.45f, 8)
        send(MotionEvent.ACTION_UP, 129f, 203f, 0f, 12)
        send(MotionEvent.ACTION_DOWN, 140f, 205f, 0.5f, 16)
        send(MotionEvent.ACTION_MOVE, 160f, 205f, 0.45f, 24)
        send(MotionEvent.ACTION_UP, 163f, 220f, 0.04f, 28)

        val (first, second) = controller.page.strokes
        assertEquals(2, controller.page.strokes.size)
        assertEquals(129f, first.points.last().x, 0.01f)
        assertEquals(203f, first.points.last().y, 0.01f)
        assertEquals(160f, second.points.last().x, 0.01f)
        assertEquals(205f, second.points.last().y, 0.01f)
    }

    @Test
    fun liftingTheStylusBeforeTheSecondContactCommitsOnlyStylusInk() = withSurface { surface, controller ->
        val start = SystemClock.uptimeMillis()
        surface.send(MotionEvent.ACTION_DOWN, 140f, 160f, MotionEvent.TOOL_TYPE_STYLUS, time = start)
        surface.send(MotionEvent.ACTION_MOVE, 165f, 170f, MotionEvent.TOOL_TYPE_STYLUS, time = start + 8)
        surface.sendTwoPointers(MotionEvent.ACTION_POINTER_DOWN, 165f, 170f, 320f, 300f, start + 10)
        surface.sendTwoPointers(MotionEvent.ACTION_POINTER_UP, 172f, 173f, 320f, 300f, start + 14, actionIndex = 0)
        assertEquals(false, controller.drawing)
        assertEquals(1, controller.page.strokes.size)
        val stroke = controller.page.strokes.single()
        val (x, y) = surface.pageToView(stroke.points.last().x, stroke.points.last().y)
        assertEquals(172f, x, 0.01f)
        assertEquals(173f, y, 0.01f)
        surface.send(MotionEvent.ACTION_UP, 320f, 300f, MotionEvent.TOOL_TYPE_FINGER, time = start + 20)
        assertEquals(listOf(stroke), controller.page.strokes)
    }

    @Test
    fun secondContact_doesNotCreateAnotherStroke() = withSurface { surface, controller ->
        surface.send(MotionEvent.ACTION_DOWN, 140f, 160f, MotionEvent.TOOL_TYPE_STYLUS)
        surface.sendTwoPointers(MotionEvent.ACTION_POINTER_DOWN, 140f, 160f, 320f, 300f)
        surface.sendTwoPointers(MotionEvent.ACTION_POINTER_UP, 140f, 160f, 320f, 300f)
        surface.send(MotionEvent.ACTION_MOVE, 220f, 240f, MotionEvent.TOOL_TYPE_STYLUS)
        surface.send(MotionEvent.ACTION_UP, 220f, 240f, MotionEvent.TOOL_TYPE_STYLUS)
        assertEquals(1, controller.page.strokes.size)
    }

    @Test
    fun readingMode_allowsInputWithoutWritingInk() = withSurface { surface, controller ->
        surface.readingMode = true
        surface.send(MotionEvent.ACTION_DOWN, 160f, 180f, MotionEvent.TOOL_TYPE_STYLUS)
        surface.send(MotionEvent.ACTION_MOVE, 250f, 260f, MotionEvent.TOOL_TYPE_STYLUS)
        surface.send(MotionEvent.ACTION_UP, 250f, 260f, MotionEvent.TOOL_TYPE_STYLUS)
        assertEquals(0, controller.page.strokes.size)
    }

    @Test
    fun fitSwipeAndFreshBoundarySwipeAreSeparateFromCornerWriting() = withSurface { surface, controller ->
        surface.penConnected = true
        surface.canTurnNext = true
        surface.canTurnPrevious = true
        var turns = 0
        surface.onNextPage = { turns++ }
        surface.onPreviousPage = { turns-- }
        val w = surface.width.toFloat()
        val h = surface.height.toFloat()
        fun drag(dx: Float, dy: Float, cancel: Boolean = false) {
            val x = if (dx < 0f) 0.88f * w else 0.12f * w
            val y = if (dy < 0f) 0.88f * h else 0.12f * h
            surface.send(MotionEvent.ACTION_DOWN, x, y, MotionEvent.TOOL_TYPE_FINGER)
            for (k in 1..8) surface.send(MotionEvent.ACTION_MOVE, x + dx * k / 8, y + dy * k / 8, MotionEvent.TOOL_TYPE_FINGER)
            surface.send(if (cancel) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP, x + dx, y + dy, MotionEvent.TOOL_TYPE_FINGER)
        }
        drag(-w * 0.6f, 0f)
        assertEquals(1, turns)
        surface.readingMode = true
        drag(w * 0.6f, 0f)
        assertEquals(0, turns)
        drag(w * 0.6f, 0f, cancel = true)
        drag(w * 0.6f, h * 0.6f)
        drag(w * 0.03f, 0f)
        assertEquals(0, turns)
        surface.readingMode = false
        for (dx in listOf(1f, -1f)) for (dy in listOf(1f, -1f)) {
            surface.fitPage()
            surface.zoomToPercent(200)
            repeat(2) { drag(dx * w * 0.68f, dy * h * 0.68f) }
            val x = if (dx > 0) 0f else 600f
            val y = if (dy > 0) 0f else 600f
            val (cx, cy) = surface.pageToView(x, y)
            assertEquals(w / 2f, cx, 0.5f)
            assertEquals(h / 2f, cy, 0.5f)
            val bounds = surface.pageBoundsView()
            surface.send(MotionEvent.ACTION_DOWN, cx + dx * 5f, cy + dy * 5f, MotionEvent.TOOL_TYPE_STYLUS)
            surface.send(MotionEvent.ACTION_MOVE, cx + dx * 0.4f * w, cy + dy * 5f, MotionEvent.TOOL_TYPE_STYLUS)
            surface.send(MotionEvent.ACTION_UP, cx + dx * 0.4f * w, cy + dy * 5f, MotionEvent.TOOL_TYPE_STYLUS)
            assertEquals(bounds, surface.pageBoundsView())
            assertEquals(0, turns)
        }
        assertEquals(4, controller.page.strokes.size)
        drag(-0.6f * w, 0f)
        assertEquals(1, turns)
        surface.fitPage()
        surface.canTurnNext = false
        drag(-0.6f * w, 0f)
        assertEquals(1, turns)
        surface.onNextPageAtEnd = { turns += 10 }
        drag(-0.6f * w, 0f)
        assertEquals(11, turns)
    }

    @Test
    fun pinchTranslatesWithBothFingersAndNeverFlipsFromResidualFinger() = withSurface { surface, controller ->
        surface.readingMode = true
        surface.canTurnPrevious = true
        surface.canTurnNext = true
        var turns = 0
        surface.onPreviousPage = { turns++ }
        surface.onNextPage = { turns++ }
        val zooms = mutableListOf<Int>()
        surface.onZoomChanged = { zooms.add(it) }
        val cx = surface.width / 2f
        val cy = surface.height / 2f
        val start = SystemClock.uptimeMillis()
        surface.send(MotionEvent.ACTION_DOWN, cx - 40, cy, MotionEvent.TOOL_TYPE_FINGER, time = start)
        surface.sendTwoPointers(MotionEvent.ACTION_POINTER_DOWN, cx - 40, cy, cx + 40, cy, start + 8)
        surface.sendTwoPointers(MotionEvent.ACTION_MOVE, cx - 80, cy, cx + 80, cy, start + 16)
        surface.sendTwoPointers(MotionEvent.ACTION_MOVE, cx - 40, cy + 10, cx + 120, cy + 10, start + 24)
        val (x, y) = surface.pageToView(300f, 300f)
        assertEquals(cx + 40, x, 0.01f)
        assertEquals(cy + 10, y, 0.01f)
        assertEquals(listOf(200), zooms)
        surface.sendTwoPointers(MotionEvent.ACTION_POINTER_UP, cx - 40, cy + 10, cx + 120, cy + 10, start + 32, actionIndex = 0)
        surface.send(MotionEvent.ACTION_MOVE, 2f, cy + 10f, MotionEvent.TOOL_TYPE_FINGER, time = start + 50)
        surface.send(MotionEvent.ACTION_UP, 2f, cy + 10f, MotionEvent.TOOL_TYPE_FINGER, time = start + 65)
        assertEquals(0, turns)
        assertEquals(x, surface.pageToView(300f, 300f).first, 0.01f)
        assertTrue(controller.page.strokes.isEmpty())
        surface.zoomToPercent(2000)
        assertEquals(800, surface.zoomPercent)
        surface.zoomToPercent(5)
        assertEquals(50, surface.zoomPercent)
        surface.fitPage()
        assertEquals(100, surface.zoomPercent)
    }

    @Test
    fun pageBackdropDoesNotInterceptNavigationOrMoveLikeAnInsertedPhoto() = withSurface { surface, controller ->
        val pdf = com.milknote.ink.model.ImageElement("pdf", "images/pdf/1.png", 0f, 0f, 600f, 600f)
        controller.addImageElement(pdf)
        surface.penConnected = true
        surface.preservePdfInkColors = true
        surface.canTurnNext = true
        var turns = 0
        surface.onNextPage = { turns++ }
        val y = surface.height / 2f
        surface.send(MotionEvent.ACTION_DOWN, surface.width * 0.8f, y, MotionEvent.TOOL_TYPE_FINGER)
        surface.send(MotionEvent.ACTION_MOVE, surface.width * 0.2f, y, MotionEvent.TOOL_TYPE_FINGER)
        surface.send(MotionEvent.ACTION_UP, surface.width * 0.2f, y, MotionEvent.TOOL_TYPE_FINGER)
        assertEquals(1, turns)
        assertEquals(null, controller.selectionSnapshot())
        assertEquals(pdf.x, controller.page.images.single().x, 0f)
    }

    @Test
    fun pageBindingRemembersPositionAndInvalidatesStaleSwipes() = withSurface { surface, _ ->
        val finger = MotionEvent.TOOL_TYPE_FINGER
        surface.penConnected = true
        val width = surface.width.toFloat()
        surface.bindPage("book", "p1", 600f, 600f)
        surface.zoomToPercent(275)
        surface.send(MotionEvent.ACTION_DOWN, width * .87f, 300f, finger)
        surface.send(MotionEvent.ACTION_MOVE, width * .2f, 130f, finger)
        surface.send(MotionEvent.ACTION_UP, width * .2f, 130f, finger)
        val original = surface.pageBoundsView()
        surface.bindPage("book", "p2", 600f, 600f)
        assertEquals(275, surface.zoomPercent)
        assertTrue(surface.pageBoundsView().left >= 0f)
        assertTrue(surface.pageBoundsView().top >= 0f)
        surface.fitPage()
        surface.bindPage("book", "p1", 600f, 600f)
        assertEquals(original.left, surface.pageBoundsView().left, .5f)
        assertEquals(original.top, surface.pageBoundsView().top, .5f)
        surface.bindPage("book", "p2", 600f, 600f)
        assertEquals(100, surface.zoomPercent)
        var turns = 0
        surface.onNextPage = { turns++ }
        surface.onNextPageAtEnd = { turns += 10 }
        surface.canTurnNext = true
        fun startPull() {
            surface.send(MotionEvent.ACTION_DOWN, width * .9f, 300f, finger)
            surface.send(MotionEvent.ACTION_MOVE, width * .13f, 300f, finger)
        }
        startPull()
        surface.canTurnNext = false
        surface.send(MotionEvent.ACTION_UP, width * .13f, 300f, finger)
        assertEquals(0, turns)
        startPull()
        surface.bindPage("another", "p1", 600f, 600f)
        surface.send(MotionEvent.ACTION_UP, width * .13f, 300f, finger)
        assertEquals(0, turns)
        assertEquals(100, surface.zoomPercent)
    }

    @Test
    fun stylusAfterPalmCommitsOnlyNibAndLassoKeepsItsPointer() = withSurface { surface, controller ->
        surface.penConnected = true
        surface.canTurnNext = true
        var turns = 0
        surface.onNextPage = { turns++ }
        val finger = MotionEvent.TOOL_TYPE_FINGER
        val pen = MotionEvent.TOOL_TYPE_STYLUS
        fun pair(action: Int, x: Float, y: Float) {
            surface.sendTwoPointers(action, 510f, 450f, x, y, firstTool = finger, secondTool = pen)
        }
        surface.send(MotionEvent.ACTION_DOWN, 510f, 450f, finger)
        pair(MotionEvent.ACTION_POINTER_DOWN, 90f, 120f)
        pair(MotionEvent.ACTION_MOVE, 200f, 150f)
        pair(MotionEvent.ACTION_POINTER_UP, 235f, 160f)
        surface.send(MotionEvent.ACTION_UP, 70f, 450f, finger)
        assertEquals(0, turns)
        val stroke = controller.page.strokes.single()
        assertTrue(stroke.points.all { it.x < 280f && it.y < 210f })
        controller.armLasso()
        surface.send(MotionEvent.ACTION_DOWN, 510f, 450f, finger)
        pair(MotionEvent.ACTION_POINTER_DOWN, 60f, 60f)
        pair(MotionEvent.ACTION_MOVE, 260f, 60f)
        pair(MotionEvent.ACTION_MOVE, 260f, 210f)
        pair(MotionEvent.ACTION_MOVE, 60f, 210f)
        assertTrue(controller.lassoLoopSnapshot().isNotEmpty())
        assertTrue(controller.lassoLoopSnapshot().all { it.x < 300f })
        pair(MotionEvent.ACTION_POINTER_UP, 60f, 60f)
        surface.send(MotionEvent.ACTION_UP, 60f, 450f, finger)
        assertTrue(controller.lassoLoopSnapshot().isEmpty())
        assertEquals(1, controller.page.strokes.size)
        controller.armLasso()
        surface.send(MotionEvent.ACTION_DOWN, 60f, 60f, pen)
        surface.sendTwoPointers(MotionEvent.ACTION_POINTER_DOWN, 60f, 60f, 510f, 450f)
        surface.sendTwoPointers(MotionEvent.ACTION_MOVE, 260f, 60f, 500f, 440f)
        surface.sendTwoPointers(MotionEvent.ACTION_POINTER_UP, 260f, 60f, 500f, 440f)
        assertTrue(controller.lassoLoopSnapshot().isNotEmpty())
        surface.send(MotionEvent.ACTION_CANCEL, 260f, 60f, pen)
        assertTrue(controller.lassoLoopSnapshot().isEmpty())
        assertEquals(0, turns)
    }

    private fun InkSurfaceView.send(
        action: Int, x: Float, y: Float, toolType: Int,
        force: Float = 1f, time: Long = SystemClock.uptimeMillis(),
    ) {
        val properties = MotionEvent.PointerProperties().apply { id = 0; this.toolType = toolType }
        val coordinates = MotionEvent.PointerCoords().apply {
            this.x = x; this.y = y; pressure = force; size = 1f
        }
        val event = MotionEvent.obtain(
            0L, time, action, 1, arrayOf(properties), arrayOf(coordinates),
            0, 0, 1f, 1f, 0, 0,
            if (toolType == MotionEvent.TOOL_TYPE_FINGER) InputDevice.SOURCE_TOUCHSCREEN else InputDevice.SOURCE_STYLUS,
            0,
        )
        try {
            onTouchEvent(event)
        } finally {
            event.recycle()
        }
    }

    private fun InkSurfaceView.sendTwoPointers(
        action: Int, x1: Float, y1: Float, x2: Float, y2: Float, time: Long = SystemClock.uptimeMillis(),
        actionIndex: Int = 1,
        firstTool: Int = if (readingMode) MotionEvent.TOOL_TYPE_FINGER else MotionEvent.TOOL_TYPE_STYLUS,
        secondTool: Int = MotionEvent.TOOL_TYPE_FINGER,
    ) {
        val properties = arrayOf(
            MotionEvent.PointerProperties().apply { id = 0; toolType = firstTool },
            MotionEvent.PointerProperties().apply { id = 1; toolType = secondTool },
        )
        val coordinates = arrayOf(
            MotionEvent.PointerCoords().apply { x = x1; y = y1; pressure = 1f; size = 1f },
            MotionEvent.PointerCoords().apply { x = x2; y = y2; pressure = 1f; size = 1f },
        )
        val indexedAction = if (action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_POINTER_UP) {
            action or (actionIndex shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        } else action
        val event = MotionEvent.obtain(
            0L, time, indexedAction, 2, properties, coordinates,
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
        )
        try {
            onTouchEvent(event)
        } finally {
            event.recycle()
        }
    }
}
