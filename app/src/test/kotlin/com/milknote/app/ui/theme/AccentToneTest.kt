package com.milknote.app.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.pow
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 强调色对比度门禁:主色要能当文字用(选中项/链接),onPrimary 要能压在实心按钮上。
 * 亮色对标白底、暗色对标暗色背景,任一档低于 4.5:1 即失败。
 */
class AccentToneTest {

    private fun linear(c: Float): Double {
        val v = c.toDouble()
        return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }

    private fun luminance(c: Color): Double =
        0.2126 * linear(c.red) + 0.7152 * linear(c.green) + 0.0722 * linear(c.blue)

    private fun ratio(fg: Color, bg: Color): Double {
        val l1 = maxOf(luminance(fg), luminance(bg))
        val l2 = minOf(luminance(fg), luminance(bg))
        return (l1 + 0.05) / (l2 + 0.05)
    }

    @Test
    fun `每种强调色在亮暗两套底色上都达到 4_5`() {
        AccentTone.entries.forEach { tone ->
            val onLight = ratio(tone.primary(dark = false), PaperLight)
            assertTrue("${tone.label} 亮色主色对比 $onLight < 4.5", onLight >= 4.5)

            val onDark = ratio(tone.primary(dark = true), PaperDark)
            assertTrue("${tone.label} 暗色主色对比 $onDark < 4.5", onDark >= 4.5)
        }
    }

    @Test
    fun `实心按钮前景在每种强调色上都达到 4_5`() {
        AccentTone.entries.forEach { tone ->
            val light = ratio(tone.onPrimary(dark = false), tone.primary(dark = false))
            assertTrue("${tone.label} 亮色按钮前景 $light < 4.5", light >= 4.5)

            val dark = ratio(tone.onPrimary(dark = true), tone.primary(dark = true))
            assertTrue("${tone.label} 暗色按钮前景 $dark < 4.5", dark >= 4.5)
        }
    }
}
