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
                val margin = 22f
                val cueX = (margin + (width - 2 * margin) * 2.5f / 8.5f).roundToInt()
                val summaryY = (height - margin - height * 2f / 11f).roundToInt()
                val cueCenter = cueX / 2
                val notesCenter = (cueX + width) / 2
                val ruled = render("line", width, height, paperColor)
                assertEquals(ruled.getPixel(notesCenter, 42), bitmap.getPixel(notesCenter, 42))
                assertEquals(paperColor, bitmap.getPixel(cueCenter, margin.toInt()))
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
        assertRuleNear(grid, 48, 100, Color.WHITE)
        assertRuleNear(grid, 100, 48, Color.WHITE)
        assertEquals(Color.WHITE, grid.getPixel(15, 15))

        for (kind in listOf("blank", "legacy-unknown")) {
            val blank = render(kind, 130, 162, Color.WHITE)
            val pixels = IntArray(blank.width * blank.height)
            blank.getPixels(pixels, 0, blank.width, 0, 0, blank.width, blank.height)
            assertTrue(pixels.all { it == Color.WHITE })
        }
    }

    @Test
    fun eachPracticePaperKeepsItsWritingGuides() {
        val dot = render("dot", 260, 320, Color.WHITE)
        assertRuleNear(dot, 26, 26, Color.WHITE)
        assertEquals(Color.WHITE, dot.getPixel(39, 26))

        val line = render("line", 260, 320, Color.WHITE)
        assertRuleNear(line, 100, 42, Color.WHITE)
        assertRuleNear(line, 100, 84, Color.WHITE)
        assertEquals(Color.WHITE, line.getPixel(15, 42))

        val english = render("english", 260, 320, Color.WHITE)
        // Four lines, a broken x-height guide, and open space between writing rows.
        val guide = (15..240).map { english.getPixel(it, 41) }
        assertTrue(guide.any { it == Color.WHITE } && guide.any { it != Color.WHITE })
        listOf(26, 57, 73).forEach { assertRuleNear(english, 100, it, Color.WHITE) }
        assertEquals(Color.WHITE, english.getPixel(100, 87))

        val tian = render("tian", 260, 320, Color.WHITE)
        assertRuleNear(tian, 33, 85, Color.WHITE)
        val centerGuide = (34..95).map { tian.getPixel(it, 62) }
        assertTrue(centerGuide.any { it == Color.WHITE } && centerGuide.any { it != Color.WHITE })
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
