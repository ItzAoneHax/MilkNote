package com.milknote.app.ui.writer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import com.milknote.app.agent.AgentBridge
import com.milknote.app.agent.PageRenderer
import com.milknote.ink.render.PaperRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

class PaperTemplateRenderTest {
    @Test
    fun cornellReservesFullWidthSummaryAndOpenCueColumn() {
        for ((width, height) in listOf(850 to 1100, 1100 to 850)) {
            for (paperColor in listOf(0xFFEAF2F8.toInt(), 0xFF16171A.toInt())) {
                val bitmap = render("cornell", width, height, paperColor)

                // Coordinates from the 2.5:6 column split and 2:11 summary height.
                val margin = minOf(width, height) * 0.045f
                val cueX = (margin + (width - 2 * margin) * 2.5f / 8.5f).roundToInt()
                val summaryY = (height - margin - height * 2f / 11f).roundToInt()
                val cueCenter = cueX / 2
                val notesCenter = (cueX + width) / 2
                assertRuleNear(bitmap, cueX, height / 2, paperColor)
                assertRuleNear(bitmap, cueCenter, summaryY, paperColor)
                assertRuleNear(bitmap, notesCenter, summaryY, paperColor)
                assertTrue((100 until summaryY - 4).any { bitmap.getPixel(notesCenter, it) != paperColor })
                assertTrue((100 until summaryY - 4).all { bitmap.getPixel(cueCenter, it) == paperColor })
                assertTrue((summaryY + 4 until (height - margin).toInt() - 4).all {
                    bitmap.getPixel(cueX, it) == paperColor && bitmap.getPixel(notesCenter, it) == paperColor
                })
            }
        }
    }

    @Test
    fun gridUsesSquaresAndUnknownPaperFallsBackToBlank() {
        val grid = render("grid", 260, 320, Color.WHITE)
        assertRuleNear(grid, 26, 100, Color.WHITE)
        assertRuleNear(grid, 100, 26, Color.WHITE)
        assertEquals(Color.WHITE, grid.getPixel(15, 15))

        val blank = render("legacy-unknown", 130, 162, Color.WHITE)
        val pixels = IntArray(blank.width * blank.height)
        blank.getPixels(pixels, 0, blank.width, 0, 0, blank.width, blank.height)
        assertTrue(pixels.all { it == Color.WHITE })
    }

    @Test
    fun offscreenPageAndCropKeepTheSamePaperGeometryAndColor() {
        val paperColor = 0xFFF4F1DE.toInt()
        val data = AgentBridge.PageData(
            emptyList(), emptyList(), "cornell", "A4", "portrait", paperColor = "#F4F1DE",
        )
        val expected = render("cornell", 850, 1100, paperColor)
        val crop = Bitmap.createBitmap(506, 220, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(crop)
        canvas.translate(-200f, -800f)
        PageRenderer.drawAll(canvas, data, 850f, 1100f, RectF(200f, 800f, 706f, 1020f))

        val pixels = IntArray(crop.width * crop.height)
        val expectedPixels = IntArray(pixels.size)
        crop.getPixels(pixels, 0, crop.width, 0, 0, crop.width, crop.height)
        expected.getPixels(expectedPixels, 0, crop.width, 200, 800, crop.width, crop.height)
        assertTrue(expectedPixels.contentEquals(pixels))
    }

    private fun render(kind: String, width: Int, height: Int, paperColor: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(paperColor)
        PaperRenderer.draw(canvas, kind, width.toFloat(), height.toFloat(), paperColor)
        return bitmap
    }

    private fun assertRuleNear(bitmap: Bitmap, x: Int, y: Int, paperColor: Int) {
        assertTrue("Expected a rule at ($x, $y)", (-1..1).any { dx ->
            (-1..1).any { dy -> bitmap.getPixel(x + dx, y + dy) != paperColor }
        })
    }
}
