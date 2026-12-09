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

/** 图表卡:bar/line 渲染、预览/插入回调、空数据禁用插入。 */
class ChartCardTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val barSource = """
        集合基础 | 80
        专项强化 | 80
        运算卷一 | 80
        运算卷二 | 100
    """.trimIndent()

    @Test
    fun `柱状图预览与插入`() {
        var previews = 0
        var inserts = 0
        var insertedSvg = ""
        rule.setContent {
            MilkTheme {
                ChartCard(
                    block = MarkdownLite.Block.Chart(
                        source = barSource,
                        title = "历次成绩",
                        type = "bar",
                        yMin = "0",
                        yMax = "100",
                    ),
                    onPreview = { _, _, bytes ->
                        previews++
                        assertTrue(bytes.isNotEmpty())
                    },
                    onInsert = { svg, _ ->
                        inserts++
                        insertedSvg = svg
                    },
                )
            }
        }

        rule.waitUntil(8_000) {
            rule.onAllNodesWithText("插入当前页").fetchSemanticsNodes().isNotEmpty() &&
                rule.onAllNodesWithText("受控 SVG", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("预览").performClick()
        rule.onNodeWithText("插入当前页").assertIsEnabled().performClick()
        rule.runOnIdle {
            assertEquals(1, previews)
            assertEquals(1, inserts)
            assertTrue(insertedSvg.contains("<rect"))
            assertTrue(insertedSvg.contains("<svg"))
        }
    }

    @Test
    fun `折线图类型与查看源`() {
        rule.setContent {
            MilkTheme {
                ChartCard(
                    block = MarkdownLite.Block.Chart(
                        source = "一月 | 80\n二月 | 100",
                        title = "趋势",
                        type = "line",
                    ),
                )
            }
        }

        rule.waitUntil(8_000) {
            rule.onAllNodesWithText("折线图").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("查看源").performClick()
        rule.onNodeWithText("一月 | 80", substring = true).assertExists()
        rule.onNodeWithText("复制 DSL").assertExists()
    }

    @Test
    fun `空数据禁用插入并显示错误`() {
        rule.setContent {
            MilkTheme {
                ChartCard(
                    block = MarkdownLite.Block.Chart(
                        source = "",
                        title = "空图",
                        type = "bar",
                    ),
                    onPreview = { _, _, _ -> },
                    onInsert = { _, _ -> },
                )
            }
        }

        rule.waitUntil(8_000) {
            rule.onAllNodesWithText("图表没有可用数据").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("插入当前页").assertIsNotEnabled()
        rule.onNodeWithText("预览").assertIsNotEnabled()
    }
}
