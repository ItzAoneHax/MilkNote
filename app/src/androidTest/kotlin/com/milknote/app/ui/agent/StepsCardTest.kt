package com.milknote.app.ui.agent

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.milknote.app.ui.theme.MilkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** 分步卡:前后帧、播放/暂停、错误帧隔离与插入当前帧。 */
class StepsCardTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun svg(text: String) =
        """<svg viewBox="0 0 200 100" xmlns="http://www.w3.org/2000/svg">
           <text x="10" y="40" font-size="16">$text</text>
           </svg>"""

    private fun stepsSource(vararg frames: Pair<String, String>): String = buildString {
        frames.forEachIndexed { index, (title, body) ->
            append("::: step ").append(title).append('\n')
            append(body).append('\n')
            append(":::\n")
            if (index < frames.lastIndex) append('\n')
        }
    }

    @Test
    fun `前后帧与播放暂停`() {
        val source = stepsSource(
            "第 1 组" to svg("帧一"),
            "第 2 组" to svg("帧二"),
            "第 3 组" to svg("帧三"),
        )
        var inserts = 0
        var insertedSvg = ""
        rule.setContent {
            MilkTheme {
                StepsCard(
                    block = MarkdownLite.Block.Steps(source, "对应"),
                    onInsertFrame = { svg, _ ->
                        inserts++
                        insertedSvg = svg
                    },
                )
            }
        }

        rule.waitUntil(8_000) {
            rule.onAllNodesWithText("第 1 / 3 帧").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("下一帧").assertIsEnabled().performClick()
        rule.waitUntil(3_000) {
            rule.onAllNodesWithText("第 2 / 3 帧").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("插入当前帧").performClick()
        rule.runOnIdle {
            assertEquals(1, inserts)
            assertTrue(insertedSvg.contains("帧二"))
        }

        rule.onNodeWithText("播放").performClick()
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("第 3 / 3 帧").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("暂停").performClick()
        rule.waitUntil(3_000) {
            rule.onAllNodesWithText("播放").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun `错误帧不阻塞其他帧`() {
        val bad = """<svg viewBox="0 0 200 100" xmlns="http://www.w3.org/2000/svg">
            <script>alert(1)</script>
            </svg>"""
        val source = stepsSource(
            "正常一" to svg("正常一"),
            "坏帧" to bad,
            "正常二" to svg("正常二"),
        )
        var inserts = 0
        rule.setContent {
            MilkTheme {
                StepsCard(
                    block = MarkdownLite.Block.Steps(source, "错误隔离"),
                    onInsertFrame = { _, _ -> inserts++ },
                )
            }
        }

        rule.waitUntil(8_000) {
            rule.onAllNodesWithText("第 1 / 3 帧").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("下一帧").performClick()
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("SVG_TAG", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("插入当前帧").assertDoesNotExist()

        rule.onNodeWithText("下一帧").performClick()
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("第 3 / 3 帧").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("插入当前帧").assertIsEnabled().performClick()
        rule.runOnIdle { assertEquals(1, inserts) }
    }
}
