package com.milknote.app.ui.writer

import com.milknote.agent.GraphViewport
import org.junit.Assert.assertEquals
import org.junit.Test

class FunctionGraphPanTest {

    @Test
    fun `向右拖使x同时减小且跨度不变`() {
        val viewport = GraphViewport(-10.0, 10.0, -7.0, 7.0)
        val next = panGraphViewport(viewport, dxPx = 100f, dyPx = 0f, widthPx = 1000f, heightPx = 800f)
        assertEquals(-12.0, next.xMin, 1e-6)
        assertEquals(8.0, next.xMax, 1e-6)
        assertEquals(20.0, next.xMax - next.xMin, 1e-6)
        assertEquals(-7.0, next.yMin, 1e-6)
        assertEquals(7.0, next.yMax, 1e-6)
    }

    @Test
    fun `向下拖使y同时增大且跨度不变`() {
        val viewport = GraphViewport(-10.0, 10.0, -7.0, 7.0)
        val next = panGraphViewport(viewport, dxPx = 0f, dyPx = 80f, widthPx = 1000f, heightPx = 800f)
        assertEquals(-10.0, next.xMin, 1e-6)
        assertEquals(10.0, next.xMax, 1e-6)
        assertEquals(-5.6, next.yMin, 1e-6)
        assertEquals(8.4, next.yMax, 1e-6)
        assertEquals(14.0, next.yMax - next.yMin, 1e-6)
    }

    @Test
    fun `零位移无效尺寸与非有限值保持原视口`() {
        val viewport = GraphViewport(-10.0, 10.0, -7.0, 7.0)
        assertEquals(viewport, panGraphViewport(viewport, 0f, 0f, 1000f, 800f))
        assertEquals(viewport, panGraphViewport(viewport, 100f, 50f, 0f, 800f))
        assertEquals(viewport, panGraphViewport(viewport, 100f, 50f, 1000f, 0f))
        assertEquals(viewport, panGraphViewport(viewport, Float.NaN, 50f, 1000f, 800f))
        assertEquals(viewport, panGraphViewport(viewport, 100f, Float.POSITIVE_INFINITY, 1000f, 800f))
    }
}
