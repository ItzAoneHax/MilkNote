package com.milknote.app.ui.agent

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.milknote.app.ui.theme.MilkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** 示意图卡的真实 Compose 行为:后台渲染、预览/插入回调、坏 SVG 错误态。 */
class DiagramCardTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val validSvg = """
        <svg viewBox="0 0 640 420" xmlns="http://www.w3.org/2000/svg">
          <polygon points="90,340 590,340 430,150 230,150" fill="#F3F0E8" stroke="#1F2328" stroke-width="2.5"/>
          <line x1="330" y1="255" x2="330" y2="90" stroke="#2563EB" stroke-width="3" marker-end="url(#arrow)"/>
          <text x="345" y="95" font-size="22">N</text>
        </svg>
    """.trimIndent()

    @Test
    fun `渲染完成后可预览与插入`() {
        var previews = 0
        var inserts = 0
        rule.setContent {
            MilkTheme {
                DiagramCard(
                    block = MarkdownLite.Block.Diagram(
                        svg = validSvg,
                        title = "斜面上的物块",
                        style = "print",
                    ),
                    onPreview = { previews++ },
                    onInsert = { inserts++ },
                )
            }
        }

        rule.waitUntil(8_000) {
            rule.onAllNodesWithText("透明底", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("插入当前页").assertIsEnabled().performClick()
        rule.onNodeWithText("预览").performClick()
        rule.runOnIdle {
            assertEquals(1, inserts)
            assertEquals(1, previews)
        }
    }

    @Test
    fun `坏 SVG 显示行号且插入禁用`() {
        rule.setContent {
            MilkTheme {
                DiagramCard(
                    block = MarkdownLite.Block.Diagram(
                        svg = """
                            <svg viewBox="0 0 100 100" xmlns="http://www.w3.org/2000/svg">
                              <script>alert(1)</script>
                            </svg>
                        """.trimIndent(),
                        title = "坏图",
                    ),
                    onPreview = {},
                    onInsert = {},
                )
            }
        }

        rule.waitUntil(8_000) {
            rule.onAllNodesWithText("示意图格式有误", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("插入当前页").assertIsNotEnabled()
        assertTrue(rule.onAllNodesWithText("SVG_TAG", substring = true).fetchSemanticsNodes().isNotEmpty())
    }
}
