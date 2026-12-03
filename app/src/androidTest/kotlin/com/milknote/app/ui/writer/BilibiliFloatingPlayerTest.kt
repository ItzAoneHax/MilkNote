package com.milknote.app.ui.writer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.milknote.app.ui.cards.CardsViewModel
import com.milknote.app.ui.theme.MilkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BilibiliFloatingPlayerTest {

    @get:Rule
    val rule = createComposeRule()

    private fun readBounds(): List<Int> {
        val desc = rule.onNodeWithTag("bilibili-floating-player")
            .fetchSemanticsNode()
            .config[SemanticsProperties.StateDescription]
        return desc.split(",").map { it.trim().toInt() }
    }

    private fun makeQuadrantBitmap(): Bitmap {
        val bmp = Bitmap.createBitmap(400, 240, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint()
        p.color = Color.RED
        c.drawRect(0f, 0f, 200f, 120f, p)
        p.color = Color.GREEN
        c.drawRect(200f, 0f, 400f, 120f, p)
        p.color = Color.BLUE
        c.drawRect(0f, 120f, 200f, 240f, p)
        p.color = Color.YELLOW
        c.drawRect(200f, 120f, 400f, 240f, p)
        return bmp
    }

    @Test
    fun writerScreen_togglesBilibiliPlayerOnAndOff() {
        val vm = WriterViewModel()
        val cardsVm = CardsViewModel()
        rule.setContent {
            MilkTheme {
                Box(Modifier.width(1100.dp).height(700.dp)) {
                    WriterScreen(
                        vm = vm,
                        cardsVm = cardsVm,
                        dark = false,
                        onBack = {},
                        onOpenDiagnostics = {},
                    )
                }
            }
        }
        rule.onNodeWithTag("writer-bilibili").assertIsDisplayed()
        rule.onNodeWithTag("bilibili-floating-player").assertDoesNotExist()

        rule.onNodeWithTag("writer-bilibili").performClick()
        rule.onNodeWithTag("bilibili-floating-player").assertIsDisplayed()

        rule.onNodeWithTag("bilibili-close").performClick()
        rule.onNodeWithTag("bilibili-floating-player").assertDoesNotExist()

        rule.onNodeWithTag("writer-bilibili").performClick()
        rule.onNodeWithTag("bilibili-floating-player").assertIsDisplayed()
        rule.onNodeWithTag("writer-bilibili").performClick()
        rule.onNodeWithTag("bilibili-floating-player").assertDoesNotExist()
    }

    @Test
    fun floatingPlayer_dragsAndResizesCleanly() {
        var playerState by mutableStateOf(BilibiliPlayerUiState(open = true))
        rule.setContent {
            MilkTheme {
                BoxWithConstraints(Modifier.width(1000.dp).height(700.dp)) {
                    BilibiliFloatingPlayer(
                        state = playerState,
                        containerWidthPx = constraints.maxWidth.toFloat(),
                        containerHeightPx = constraints.maxHeight.toFloat(),
                        minTopPx = 48f,
                        dark = false,
                        onStateChange = { transform -> playerState = transform(playerState) },
                        onClose = { playerState = playerState.copy(open = false) },
                        onInsertScreenshot = { _, done -> done(true) },
                        onSaveScreenshotCard = { _, done -> done(true) },
                        onSendScreenshotToAi = { _, done -> done(true) },
                        onToast = {},
                    )
                }
            }
        }
        rule.waitForIdle()
        val initial = readBounds()
        assertEquals(4, initial.size)

        // 向左下拖拽顶栏：位置变化，宽高不变
        rule.onNodeWithTag("bilibili-drag-bar").performTouchInput {
            swipe(
                start = center,
                end = Offset(center.x - 160f, center.y + 120f),
                durationMillis = 240,
            )
        }
        rule.waitForIdle()
        val afterDrag = readBounds()
        assertTrue("Expected x to move left: $initial -> $afterDrag", afterDrag[0] < initial[0] - 40)
        assertTrue("Expected y to move down: $initial -> $afterDrag", afterDrag[1] > initial[1] + 40)
        assertEquals(initial[2], afterDrag[2])
        assertEquals(initial[3], afterDrag[3])

        // 拖拽右下角放大：宽高同时增大，左上角锚定不变
        rule.onNodeWithTag("bilibili-resize-br").performTouchInput {
            swipe(
                start = center,
                end = Offset(center.x + 140f, center.y + 100f),
                durationMillis = 240,
            )
        }
        rule.waitForIdle()
        val afterGrow = readBounds()
        assertEquals(afterDrag[0], afterGrow[0])
        assertEquals(afterDrag[1], afterGrow[1])
        assertTrue("Expected width to grow: $afterDrag -> $afterGrow", afterGrow[2] > afterDrag[2] + 40)
        assertTrue("Expected height to grow: $afterDrag -> $afterGrow", afterGrow[3] > afterDrag[3] + 40)

        // 拖拽左下角右移缩小：右边缘保持锚定
        val rightEdge = afterGrow[0] + afterGrow[2]
        rule.onNodeWithTag("bilibili-resize-bl").performTouchInput {
            swipe(
                start = center,
                end = Offset(center.x + 100f, center.y),
                durationMillis = 240,
            )
        }
        rule.waitForIdle()
        val afterShrinkLeft = readBounds()
        assertTrue("Expected width to shrink: $afterGrow -> $afterShrinkLeft", afterShrinkLeft[2] < afterGrow[2] - 20)
        assertTrue("Right edge stays anchored", kotlin.math.abs((afterShrinkLeft[0] + afterShrinkLeft[2]) - rightEdge) <= 3)
    }

    @Test
    fun floatingPlayer_marqueeScreenshotCropsSelectedQuadrantAndInserts() {
        var playerState by mutableStateOf(BilibiliPlayerUiState(open = true))
        var insertedBitmap: Bitmap? = null
        var savedCardBitmap: Bitmap? = null
        rule.setContent {
            MilkTheme {
                BoxWithConstraints(Modifier.width(900.dp).height(620.dp)) {
                    BilibiliFloatingPlayer(
                        state = playerState,
                        containerWidthPx = constraints.maxWidth.toFloat(),
                        containerHeightPx = constraints.maxHeight.toFloat(),
                        minTopPx = 48f,
                        dark = false,
                        onStateChange = { transform -> playerState = transform(playerState) },
                        onClose = {},
                        onInsertScreenshot = { bmp, done ->
                            insertedBitmap = bmp
                            done(true)
                        },
                        onSaveScreenshotCard = { bmp, done ->
                            savedCardBitmap = bmp
                            done(true)
                        },
                        onSendScreenshotToAi = { _, done -> done(true) },
                        onToast = {},
                        captureOverride = { makeQuadrantBitmap() },
                    )
                }
            }
        }

        // 进入框选截图，拖选右上绿色象限
        rule.onNodeWithTag("bilibili-snip").performClick()
        rule.onNodeWithTag("bilibili-snip-overlay").assertIsDisplayed()
        rule.onNodeWithTag("bilibili-snip-overlay").performTouchInput {
            swipe(
                start = Offset(width * 0.60f, height * 0.10f),
                end = Offset(width * 0.90f, height * 0.40f),
                durationMillis = 240,
            )
        }
        rule.onNodeWithTag("bilibili-snip-dimensions").assertIsDisplayed()
        rule.onNodeWithTag("bilibili-snip-insert").assertIsDisplayed().performClick()
        rule.waitUntil(3_000) { insertedBitmap != null }

        val cropped = insertedBitmap
        assertNotNull(cropped)
        val centerPixel = cropped!!.getPixel(cropped.width / 2, cropped.height / 2)
        assertEquals("Cropped top-right quadrant must be green", Color.GREEN, centerPixel)
        assertTrue("Cropped width should be smaller than full frame", cropped.width < 200)
        rule.onNodeWithTag("bilibili-snip-overlay").assertDoesNotExist()
        cropped.recycle()

        // 再验证一键「截取整帧」+「存卡片」
        rule.onNodeWithTag("bilibili-snip").performClick()
        rule.onNodeWithTag("bilibili-snip-full").assertIsDisplayed().performClick()
        rule.onNodeWithTag("bilibili-snip-card").assertIsDisplayed().performClick()
        rule.waitUntil(3_000) { savedCardBitmap != null }
        assertEquals(400, savedCardBitmap!!.width)
        assertEquals(240, savedCardBitmap!!.height)
        savedCardBitmap!!.recycle()
    }
}
