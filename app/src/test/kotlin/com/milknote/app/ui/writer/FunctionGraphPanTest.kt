package com.milknote.app.ui.writer

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.milknote.agent.FunctionGraph
import com.milknote.agent.GraphViewport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FunctionGraphPanTest {
    private val plotSize = Size(1000f, 800f)

    @Test
    fun `向右拖使x同时减小且跨度不变`() {
        val viewport = GraphViewport(-10.0, 10.0, -7.0, 7.0)
        val next = transformGraphViewport(viewport, plotSize, Offset(100f, 0f))
        assertEquals(-12.0, next.xMin, 1e-6)
        assertEquals(8.0, next.xMax, 1e-6)
        assertEquals(20.0, next.xMax - next.xMin, 1e-6)
        assertEquals(-7.0, next.yMin, 1e-6)
        assertEquals(7.0, next.yMax, 1e-6)
    }

    @Test
    fun `向下拖使y同时增大且跨度不变`() {
        val viewport = GraphViewport(-10.0, 10.0, -7.0, 7.0)
        val next = transformGraphViewport(viewport, plotSize, Offset(0f, 80f))
        assertEquals(-10.0, next.xMin, 1e-6)
        assertEquals(10.0, next.xMax, 1e-6)
        assertEquals(-5.6, next.yMin, 1e-6)
        assertEquals(8.4, next.yMax, 1e-6)
        assertEquals(14.0, next.yMax - next.yMin, 1e-6)
    }

    @Test
    fun `拖到视口上限时保持合法且跨度不变`() {
        val viewport = GraphViewport(-999.0, -979.0, 985.0, 999.0)
        val next = transformGraphViewport(viewport, plotSize, Offset(100f, 80f))
        assertEquals(GraphViewport(-1000.0, -980.0, 986.0, 1000.0), next)
    }

    @Test
    fun `捏合以偏心触点为锚点且可反向恢复`() {
        val viewport = GraphViewport()
        val anchor = Offset(750f, 200f)
        val zoomed = transformGraphViewport(viewport, plotSize, Offset.Zero, zoom = 2f, anchor = anchor)
        assertEquals(GraphViewport(-2.5, 7.5, -1.75, 5.25), zoomed)
        assertEquals(viewport, transformGraphViewport(zoomed, plotSize, Offset.Zero, zoom = 0.5f, anchor = anchor))
    }

    @Test
    fun `同时平移和缩放时原中心下的坐标随触点移动`() {
        val next = transformGraphViewport(
            GraphViewport(), plotSize, Offset(100f, 80f), zoom = 2f, anchor = Offset(750f, 200f),
        )
        assertEquals(-3.5, next.xMin, 1e-9)
        assertEquals(6.5, next.xMax, 1e-9)
        assertEquals(-1.05, next.yMin, 1e-9)
        assertEquals(5.95, next.yMax, 1e-9)
    }

    @Test
    fun `过量缩放时仍保留合法范围和坐标比例`() {
        val viewport = GraphViewport()
        val anchor = Offset(750f, 200f)
        val smallest = transformGraphViewport(viewport, plotSize, Offset.Zero, Float.MAX_VALUE, anchor)
        val largest = transformGraphViewport(viewport, plotSize, Offset.Zero, Float.MIN_VALUE, anchor)
        FunctionGraph.validateViewport(smallest)
        FunctionGraph.validateViewport(largest)
        assertEquals(1e-6, smallest.yMax - smallest.yMin, 1e-12)
        assertEquals(2000.0, largest.xMax - largest.xMin, 1e-9)
        assertEquals(1400.0, largest.yMax - largest.yMin, 1e-9)
        assertTrue(transformGraphViewport(smallest, plotSize, Offset.Zero, 0.5f, anchor) != smallest)
    }

    @Test
    fun `零位移无效尺寸与非有限值保持原视口`() {
        val viewport = GraphViewport()
        val pan = Offset(100f, 50f)
        assertEquals(viewport, transformGraphViewport(viewport, plotSize, Offset.Zero))
        assertEquals(viewport, transformGraphViewport(viewport, Size(0f, 800f), pan))
        assertEquals(viewport, transformGraphViewport(viewport, Size(1000f, 0f), pan))
        assertEquals(viewport, transformGraphViewport(viewport, plotSize, Offset(Float.NaN, 50f)))
        assertEquals(viewport, transformGraphViewport(viewport, plotSize, Offset(100f, Float.POSITIVE_INFINITY)))
        assertEquals(viewport, transformGraphViewport(viewport, plotSize, pan, zoom = 0f))
    }
}
