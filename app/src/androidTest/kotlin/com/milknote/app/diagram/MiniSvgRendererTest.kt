package com.milknote.app.diagram

import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.milknote.agent.MiniSvgDocument
import com.milknote.agent.MiniSvgSanitizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** 渲染器真机/模拟器验收(AGENT-VISUAL §5.9):透明底、尺寸、文字越界、箭头。 */
@RunWith(AndroidJUnit4::class)
class MiniSvgRendererTest {

    private fun document(svg: String): MiniSvgDocument {
        val result = MiniSvgSanitizer.sanitize(svg)
        return result.document ?: error("fixture 校验失败:${result.errors}")
    }

    private fun decode(rendered: RenderedDiagram) =
        BitmapFactory.decodeByteArray(rendered.png, 0, rendered.png.size)

    @Test
    fun `透明底且尺寸按 viewBox 等比`() {
        val rendered = MiniSvgRenderer.render(
            document(
                """
                <svg viewBox="0 0 640 420" xmlns="http://www.w3.org/2000/svg">
                  <rect x="100" y="100" width="200" height="120" fill="#F3F0E8" stroke="#1F2328" stroke-width="2.5"/>
                  <circle cx="420" cy="180" r="40" fill="none" stroke="#2563EB" stroke-width="3"/>
                </svg>
                """.trimIndent(),
            ),
            style = "print",
            maxLongEdgePx = 800,
        )

        assertEquals(800, rendered.widthPx)
        assertEquals(525, rendered.heightPx)
        val bitmap = decode(rendered)
        assertEquals(0, Color.alpha(bitmap.getPixel(0, 0)))
        assertEquals(0, Color.alpha(bitmap.getPixel(bitmap.width - 1, bitmap.height - 1)))
        assertTrue("中心图形应产生不透明像素", Color.alpha(bitmap.getPixel(200, 160)) > 0)
    }

    @Test
    fun `文字越界产生可读 warning`() {
        val rendered = MiniSvgRenderer.render(
            document(
                """
                <svg viewBox="0 0 100 100" xmlns="http://www.w3.org/2000/svg">
                  <text x="95" y="50" font-size="20">超长文字超出边界</text>
                </svg>
                """.trimIndent(),
            ),
            style = "print",
            maxLongEdgePx = 200,
        )

        assertTrue(rendered.warnings.any { it.contains("超出画布") })
    }

    @Test
    fun `marker-end 在端点附近增加箭头像素`() {
        val base = """
            <svg viewBox="0 0 640 420" xmlns="http://www.w3.org/2000/svg">
              <line x1="100" y1="200" x2="540" y2="200" stroke="#1F2328" stroke-width="3"%s/>
            </svg>
        """.trimIndent()
        val plain = MiniSvgRenderer.render(
            document(base.format("")),
            style = "print",
            maxLongEdgePx = 640,
        )
        val marked = MiniSvgRenderer.render(
            document(base.format(" marker-end=\"url(#arrow)\"")),
            style = "print",
            maxLongEdgePx = 640,
        )

        fun endBoxPixels(rendered: RenderedDiagram): Int {
            val bitmap = decode(rendered)
            var count = 0
            for (x in 520 until 540) {
                for (y in 190 until 210) {
                    if (Color.alpha(bitmap.getPixel(x, y)) > 0) count++
                }
            }
            return count
        }

        assertTrue(
            "箭头区域像素应明显多于纯线段",
            endBoxPixels(marked) > endBoxPixels(plain) + 10,
        )
    }
}
