package com.milknote.app.ui.writer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Picture
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.milknote.ink.input.InkController
import com.milknote.ink.model.InkPoint
import com.milknote.ink.model.InkTool
import com.milknote.ink.model.Stroke
import com.milknote.ink.render.InkSurfaceView
import java.nio.ByteBuffer
import java.util.zip.CRC32
import kotlin.math.sin
import kotlin.system.measureNanoTime
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InkPageRenderTest {
    @Test fun densePageCommitUndoAndReplacementPreservePixels() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val strokes = List(360) { row ->
            val points = List(64) { i ->
                InkPoint(
                    (row % 15) * 60f + 14f + i * 0.78f,
                    (row / 15) * 38f + 30f + sin(i * 0.22f) * 9f,
                    0.2f + i * 0.01f, 0f, 0f, i * 6L,
                )
            }
            Stroke("ink-$row", InkTool.PEN, 0xFF171921, 0.65f, points, zIndex = row + 1L)
        }
        instrumentation.runOnMainSync {
            val ink = InkController()
            val paper = InkSurfaceView(instrumentation.targetContext).apply {
                controller = ink
                paperStyle = "blank"
                setPageSizePx(960f, 960f)
                layout(0, 0, 960, 960)
            }
            fun frame() = Bitmap.createBitmap(960, 960, Bitmap.Config.ARGB_8888).apply {
                paper.draw(Canvas(this))
            }
            ink.loadStrokes(strokes)
            val before = frame()
            val pixels = ByteBuffer.allocate(before.byteCount)
            before.copyPixelsToBuffer(pixels)
            val samples = mutableListOf<Long>()
            repeat(15) { iteration ->
                val dot = InkPoint(942f, 900f, 0.7f, 0f, 0f, iteration * 10L)
                ink.beginStroke(dot)
                ink.endStroke()
                val picture = Picture()
                val elapsed = measureNanoTime {
                    paper.draw(picture.beginRecording(960, 960))
                    picture.endRecording()
                }
                if (iteration >= 3) samples.add(elapsed / 1000)
                ink.undo()
            }
            samples.sort()
            Log.i("MilkInkTiming", "recordUs=$samples crc=" + CRC32().apply { update(pixels.array()) }.value)
            val restored = frame()
            assertTrue("Undo changed existing ink", before.sameAs(restored))
            restored.recycle()
            // A transform preserves the id but replaces the geometry.
            val moved = strokes.first().copy(points = strokes.first().points.map { it.copy(y = it.y + 15f) })
            ink.loadStrokes(listOf(moved) + strokes.drop(1))
            val after = frame()
            assertFalse("Old geometry reused for a changed stroke", before.sameAs(after))
            after.recycle()
            before.recycle()
        }
    }
}
