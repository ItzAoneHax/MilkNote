package com.milknote.ink

import com.milknote.ink.render.PageSwipe
import com.milknote.ink.render.PageTurn
import com.milknote.ink.render.PageViewport
import org.junit.Assert.*
import org.junit.Test

class PageViewportTest {
    @Test fun wholeSheetFitAndLimitsAreIndependentOfPageAndViewAspectRatios() {
        for ((w, h) in listOf(384f to 940f, 2300f to 950f, 2100f to 3100f)) {
            for ((pw, ph) in listOf(1188f to 1684f, 1416f to 998f, 4800f to 150f)) {
                val page = PageViewport()
                page.resize(w, h, pw, ph)
                assertEquals(100, page.percent)
                assertTrue(page.left >= -0.01f && page.top >= -0.01f)
                assertEquals(w, page.left * 2f + page.scale * pw, 0.01f)
                assertEquals(h, page.top * 2f + page.scale * ph, 0.01f)
                assertFalse(page.pan(14f, 12f))
                page.zoomTo(0.01f)
                assertEquals(50, page.percent)
                assertFalse(page.pan(-3000f, 5000f))
                page.zoomTo(1000f)
                assertEquals(800, page.percent)
                assertFalse(page.transform(0f, 0f, 0f, 0f, Float.NaN))
                assertEquals(800, page.percent)
                page.fitPage()
                assertEquals(100, page.percent)
            }
        }
    }

    @Test fun fourCornersCanReachTheCenterButCannotLeaveItBehind() {
        for ((width, height) in listOf(1500f to 800f, 340f to 820f)) {
            val page = PageViewport()
            page.resize(width, height, 800f, 1200f)
            for (factor in listOf(1.25f, 2f, 8f)) {
                page.zoomTo(factor)
                for (x in listOf(-1f, 1f)) for (y in listOf(-1f, 1f)) {
                    page.pan(50000f * x, 50000f * y)
                    assertFalse(page.pan(300f * x, 300f * y))
                    assertEquals(width / 2f, page.left + (if (x > 0) 0f else 800f * page.scale), 0.01f)
                    assertEquals(height / 2f, page.top + (if (y > 0) 0f else 1200f * page.scale), 0.01f)
                    assertEquals(x > 0, page.canStartTurn(true))
                    assertEquals(x < 0, page.canStartTurn(false))
                }
            }
        }
    }

    @Test fun simultaneousPanAndPinchKeepPaperUnderCentroidAndRotationPreservesCenter() {
        val page = PageViewport()
        page.resize(1000f, 800f, 1000f, 800f)
        assertTrue(page.transform(300f, 240f, 420f, 380f, 2f))
        assertEquals(420f, page.left + 300f * page.scale, 0.01f)
        assertEquals(380f, page.top + 240f * page.scale, 0.01f)
        val mx = (500f - page.left) / page.scale
        val my = (400f - page.top) / page.scale
        page.resize(420f, 840f, 1000f, 800f)
        assertEquals(200, page.percent)
        assertEquals(210f, page.left + mx * page.scale, 0.01f)
        assertEquals(420f, page.top + my * page.scale, 0.01f)
        page.resize(420f, 840f, 840f, 420f)
        assertEquals(100, page.percent)
        assertEquals(0f, page.left, 0.01f)
    }

    @Test fun turnsAreArmedOnlyAtTheBeginningAndCancelOnDiagonalOrReversal() {
        val page = PageViewport()
        page.resize(800f, 600f, 800f, 600f)
        page.zoomTo(2f)
        val swipe = PageSwipe(1f, 8f)
        fun start() = swipe.start(500f, 300f, 800f, page.canStartTurn(true), page.canStartTurn(false), false)
        start()
        page.pan(-1600f, 0f)
        assertNull(swipe.release(50f, 300f))
        start()
        assertFalse(swipe.consume(450f, 355f))
        assertNull(swipe.release(100f, 300f))
        start()
        assertTrue(swipe.consume(300f, 300f))
        assertEquals(-1f, swipe.progress)
        assertNull(swipe.release(486f, 300f))
        start()
        assertFalse(swipe.consume(525f, 300f))
        assertNull(swipe.release(200f, 300f))
        start()
        assertEquals(PageTurn.NEXT, swipe.release(300f, 320f))
        assertNull(swipe.release(300f, 320f))
    }

    @Test fun finalPageRequiresALongerPull() {
        val swipe = PageSwipe(1f, 8f)
        fun start(append: Boolean) = swipe.start(500f, 300f, 800f, true, !append, append)
        start(false)
        assertEquals(PageTurn.NEXT, swipe.release(380f, 300f))
        start(true)
        assertNull(swipe.release(380f, 300f))
        start(true)
        assertEquals(PageTurn.NEXT, swipe.release(300f, 300f))
        start(true)
        assertEquals(PageTurn.PREVIOUS, swipe.release(630f, 300f))
        start(true)
        swipe.reset()
        assertNull(swipe.release(20f, 300f))
    }
}
