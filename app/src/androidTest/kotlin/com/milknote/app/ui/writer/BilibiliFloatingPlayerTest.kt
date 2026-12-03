package com.milknote.app.ui.writer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import android.webkit.WebView
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.core.view.allViews
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.milknote.app.ui.cards.CardsViewModel
import com.milknote.app.ui.theme.MilkTheme
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BilibiliFloatingPlayerTest {

    @get:Rule
    val rule = createComposeRule()

    private class FakeBilibiliDataPort(
        private val account: BilibiliAccount? = BilibiliAccount(mid = 1001L, uname = "测试同学"),
        private val searchTotalPages: Int = 1,
    ) : BilibiliDataPort {
        override suspend fun searchVideos(
            keyword: String,
            page: Int,
            order: BilibiliSearchOrder,
        ): Result<BilibiliSearchResult> = Result.success(
            BilibiliSearchResult(
                items = listOf(
                    BilibiliVideoCard(
                        bvid = "BV1Eb411u7Fw",
                        aid = "48624233",
                        title = "《高等数学》同济版 · $keyword ($page)",
                        author = "宋浩老师官方",
                        coverUrl = "",
                        durationText = "6489:18",
                        playCountText = "2.0亿",
                    ),
                ),
                page = page,
                totalPages = searchTotalPages,
                totalResults = searchTotalPages,
            ),
        )

        override suspend fun fetchVideoDetail(ref: BilibiliVideoRef): Result<BilibiliVideoDetail> = Result.success(
            BilibiliVideoDetail(
                bvid = ref.bvid ?: "BV1Eb411u7Fw",
                aid = ref.aid ?: "48624233",
                title = "《高等数学》同济版",
                author = "宋浩老师官方",
                coverUrl = "",
                viewCountText = "2.0亿",
                pages = listOf(
                    BilibiliVideoPart(1, 2001L, "1.1 映射", 2835),
                    BilibiliVideoPart(2, 2002L, "1.2 函数极限", 1920),
                    BilibiliVideoPart(3, 2003L, "1.3 连续性", 2140),
                ),
            ),
        )

        override suspend fun fetchAccount(): BilibiliAccount? = account

        override suspend fun fetchFavFolders(mid: Long): Result<List<BilibiliFavFolder>> = Result.success(
            listOf(
                BilibiliFavFolder(101L, "默认收藏夹", 1),
                BilibiliFavFolder(102L, "考研数学", 1),
            ),
        )

        override suspend fun fetchFavVideos(mediaId: Long, page: Int): Result<BilibiliFavPageResult> = Result.success(
            if (mediaId == 101L) {
                BilibiliFavPageResult(
                    items = listOf(
                        BilibiliVideoCard(
                            bvid = "BV1GJ411x7h7",
                            title = "默认收藏夹课程",
                            author = "UP主A",
                            coverUrl = "",
                            durationText = "03:33",
                            playCountText = "10.0万",
                        ),
                    ),
                    page = 1,
                    hasMore = false,
                )
            } else {
                BilibiliFavPageResult(
                    items = listOf(
                        BilibiliVideoCard(
                            bvid = "BV1Eb411u7Fw",
                            title = "考研数学合集课程",
                            author = "宋浩老师官方",
                            coverUrl = "",
                            durationText = "47:15",
                            playCountText = "2.0亿",
                            pageCount = 3,
                        ),
                    ),
                    page = 1,
                    hasMore = false,
                )
            },
        )

        override suspend fun generateQrLogin(): Result<BilibiliQrSession> =
            Result.success(BilibiliQrSession("https://account.bilibili.com/h5/test", "key-1"))

        override suspend fun pollQrLogin(qrcodeKey: String): BilibiliQrPollStatus =
            BilibiliQrPollStatus.WaitingScan

        override suspend fun resolveShortLink(shortUrl: String): String? = null
        override fun logout() = Unit
    }

    @Test
    fun compactSearch_loadsNextPageForSubmittedQueryWhileDraftChanges() {
        var playerState by mutableStateOf(BilibiliPlayerUiState(open = true))
        rule.setContent {
            MilkTheme(darkTheme = true) {
                BoxWithConstraints(Modifier.width(336.dp).height(520.dp)) {
                    BilibiliFloatingPlayer(
                        state = playerState,
                        containerWidthPx = constraints.maxWidth.toFloat(),
                        containerHeightPx = constraints.maxHeight.toFloat(),
                        minTopPx = 0f,
                        dark = true,
                        onStateChange = { transform -> playerState = transform(playerState) },
                        onClose = {},
                        onInsertScreenshot = { _, done -> done(true) },
                        onSaveScreenshotCard = { _, done -> done(true) },
                        onSendScreenshotToAi = { _, done -> done(true) },
                        onToast = {},
                        dataPort = FakeBilibiliDataPort(searchTotalPages = 2),
                    )
                }
            }
        }

        rule.onNodeWithTag("bilibili-close").assertIsDisplayed()
        rule.onNodeWithTag("bilibili-snip").assertDoesNotExist()
        rule.onNodeWithTag("bilibili-search-input").performTextInput("高等数学")
        rule.onNodeWithTag("bilibili-search-submit").performClick()
        rule.waitUntil(3_000) { playerState.searchItems.size == 1 }
        rule.onNodeWithTag("bilibili-search-input").performTextReplacement("线性代数")
        rule.onNodeWithTag("bilibili-search-more").performClick()
        rule.waitUntil(3_000) { playerState.searchItems.size == 2 }

        rule.onNodeWithTag("bilibili-search-item-1").assertTextContains("高等数学 (2)", substring = true)
        assertEquals("线性代数", playerState.searchQuery)
    }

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
    fun writerScreen_switchingTabsAndReopeningThePlayerReusesItsWebView() {
        val vm = WriterViewModel()
        val cardsVm = CardsViewModel()
        vm.updateBilibiliState {
            it.copy(
                activePage = BilibiliNavPage.PLAYER,
                loadedUrl = "https://www.bilibili.com/video/BV1Eb411u7Fw/?p=2",
            )
        }
        lateinit var hostView: View
        rule.setContent {
            hostView = LocalView.current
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

        val toggle = rule.onNodeWithTag("writer-bilibili")
        val player = rule.onNodeWithTag("bilibili-floating-player")
        fun currentWebView(): WebView = rule.runOnIdle {
            hostView.allViews.filterIsInstance<WebView>().single { it.isShown }
        }

        toggle.performClick()
        player.assertIsDisplayed()
        val original = currentWebView()
        rule.runOnIdle {
            original.stopLoading()
            original.loadDataWithBaseURL(
                "https://www.bilibili.com/video/BV1Eb411u7Fw/?p=2",
                """
                    <div id="bilibili-player"><video></video></div>
                    <script>
                      const media = document.querySelector("video");
                      window.fixturePaused = false;
                      Object.defineProperties(media, {
                        currentTime: { value: 127 },
                        paused: { get: () => window.fixturePaused },
                        pause: { value: () => { window.fixturePaused = true; } },
                        play: { value: () => { window.fixturePaused = false; return Promise.resolve(); } }
                      });
                    </script>
                """.trimIndent(),
                "text/html", "UTF-8", null,
            )
        }

        fun waitForPlaybackState(paused: Boolean) {
            val matches = AtomicBoolean()
            val check = "window.fixturePaused === $paused && document.querySelector('video')?.currentTime === 127"
            rule.waitUntil(5_000) {
                rule.runOnIdle { original.evaluateJavascript(check) { matches.set(it == "true") } }
                matches.get()
            }
        }

        waitForPlaybackState(paused = false)
        val playbackPage = rule.onNodeWithTag("bilibili-player-page")
        for ((tab, content) in listOf("search" to "bilibili-search-page", "favorites" to "bilibili-library")) {
            val manuallyPaused = tab == "favorites"
            if (manuallyPaused) {
                rule.runOnIdle { original.evaluateJavascript("document.querySelector('video').pause()", null) }
                waitForPlaybackState(paused = true)
            }
            rule.onNodeWithTag("bilibili-tab-$tab").performClick()
            rule.onNodeWithTag(content).assertIsDisplayed()
            playbackPage.assertIsNotDisplayed()
            rule.runOnIdle { assertTrue(!original.isShown) }
            waitForPlaybackState(paused = true)
            rule.onNodeWithTag("bilibili-tab-player").performClick()
            playbackPage.assertIsDisplayed()
            assertSame("Playback should reuse the WebView after visiting $tab", original, currentWebView())
            waitForPlaybackState(paused = manuallyPaused)
        }

        rule.onNodeWithTag("bilibili-close").performClick()
        player.assertIsNotDisplayed()
        rule.runOnIdle { assertTrue(!original.isShown) }
        toggle.performClick()
        player.assertIsDisplayed()
        assertSame(original, currentWebView())

        toggle.performClick()
        player.assertIsNotDisplayed()
        toggle.performClick()
        player.assertIsDisplayed()
        assertSame(original, currentWebView())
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
                        dataPort = FakeBilibiliDataPort(),
                    )
                }
            }
        }
        rule.waitForIdle()
        val initial = readBounds()
        assertEquals(4, initial.size)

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
        var playerState by mutableStateOf(BilibiliPlayerUiState(open = true, activePage = BilibiliNavPage.PLAYER))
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
                        dataPort = FakeBilibiliDataPort(),
                        captureOverride = { makeQuadrantBitmap() },
                    )
                }
            }
        }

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

        rule.onNodeWithTag("bilibili-snip").performClick()
        rule.onNodeWithTag("bilibili-snip-full").assertIsDisplayed().performClick()
        rule.onNodeWithTag("bilibili-snip-card").assertIsDisplayed().performClick()
        rule.waitUntil(3_000) { savedCardBitmap != null }
        assertEquals(400, savedCardBitmap!!.width)
        assertEquals(240, savedCardBitmap!!.height)
        savedCardBitmap!!.recycle()
    }

    @Test
    fun nativeSearch_opensVideoWithMultiParts_switchesParts_andReturnsToSearch() {
        var playerState by mutableStateOf(BilibiliPlayerUiState(open = true, activePage = BilibiliNavPage.SEARCH))
        rule.setContent {
            MilkTheme {
                BoxWithConstraints(Modifier.width(960.dp).height(640.dp)) {
                    BilibiliFloatingPlayer(
                        state = playerState,
                        containerWidthPx = constraints.maxWidth.toFloat(),
                        containerHeightPx = constraints.maxHeight.toFloat(),
                        minTopPx = 48f,
                        dark = false,
                        onStateChange = { transform -> playerState = transform(playerState) },
                        onClose = {},
                        onInsertScreenshot = { _, done -> done(true) },
                        onSaveScreenshotCard = { _, done -> done(true) },
                        onSendScreenshotToAi = { _, done -> done(true) },
                        onToast = {},
                        dataPort = FakeBilibiliDataPort(),
                    )
                }
            }
        }

        // 原生搜索
        rule.onNodeWithTag("bilibili-search-input").performTextInput("高等数学")
        rule.onNodeWithTag("bilibili-search-submit").performClick()
        rule.waitUntil(3_000) { playerState.searchItems.isNotEmpty() }
        rule.onNodeWithTag("bilibili-search-item-0").assertIsDisplayed().performClick()

        // 进入原生播放页并加载 3P 选集
        rule.waitUntil(3_000) { playerState.videoDetail?.pages?.size == 3 }
        rule.onNodeWithTag("bilibili-player-page").assertIsDisplayed()
        rule.onNodeWithTag("bilibili-parts-toggle").assertIsDisplayed().assertTextContains("P1/3", substring = true)

        // 打开分P列表并切到 P2
        rule.onNodeWithTag("bilibili-parts-toggle").performClick()
        rule.onNodeWithTag("bilibili-parts-overlay").assertIsDisplayed()
        rule.onNodeWithTag("bilibili-part-2").assertIsDisplayed().performClick()
        rule.waitForIdle()
        assertEquals(2, playerState.currentPage)
        assertEquals("https://www.bilibili.com/video/BV1Eb411u7Fw/?p=2", playerState.loadedUrl)
        rule.onNodeWithTag("bilibili-parts-toggle").assertTextContains("P2/3", substring = true)

        // 窄窗用选集切换，宽窗也可从播放工具栏直接前进。
        if (rule.onAllNodesWithTag("bilibili-next-part").fetchSemanticsNodes().isNotEmpty()) {
            rule.onNodeWithTag("bilibili-next-part").performClick()
        } else {
            rule.onNodeWithTag("bilibili-parts-toggle").performClick()
            rule.onNodeWithTag("bilibili-parts-list").performScrollToNode(hasTestTag("bilibili-part-3"))
            rule.onNodeWithTag("bilibili-part-3").performClick()
        }
        rule.waitForIdle()
        assertEquals(3, playerState.currentPage)
        assertEquals("https://www.bilibili.com/video/BV1Eb411u7Fw/?p=3", playerState.loadedUrl)

        // 返回搜索页：仍停留在原生搜索页且保留搜索结果
        rule.onNodeWithTag("bilibili-player-back").performClick()
        rule.onNodeWithTag("bilibili-search-page").assertIsDisplayed()
        rule.onNodeWithTag("bilibili-search-item-0").assertIsDisplayed()
    }

    @Test
    fun nativeFavorites_loadsFolders_switchesFolder_andPlaysVideo() {
        var playerState by mutableStateOf(BilibiliPlayerUiState(open = true, activePage = BilibiliNavPage.SEARCH))
        rule.setContent {
            MilkTheme {
                BoxWithConstraints(Modifier.width(960.dp).height(640.dp)) {
                    BilibiliFloatingPlayer(
                        state = playerState,
                        containerWidthPx = constraints.maxWidth.toFloat(),
                        containerHeightPx = constraints.maxHeight.toFloat(),
                        minTopPx = 48f,
                        dark = false,
                        onStateChange = { transform -> playerState = transform(playerState) },
                        onClose = {},
                        onInsertScreenshot = { _, done -> done(true) },
                        onSaveScreenshotCard = { _, done -> done(true) },
                        onSendScreenshotToAi = { _, done -> done(true) },
                        onToast = {},
                        dataPort = FakeBilibiliDataPort(),
                    )
                }
            }
        }

        rule.onNodeWithTag("bilibili-tab-favorites").performClick()
        rule.onNodeWithTag("bilibili-library-account_favorites").performClick()
        rule.waitUntil(3_000) { playerState.favItems.isNotEmpty() }
        rule.onNodeWithTag("bilibili-favorites-page").assertIsDisplayed()
        rule.onNodeWithText("默认收藏夹课程").assertIsDisplayed()

        // 切换至第二个收藏夹并播放
        rule.onNodeWithTag("bilibili-fav-folder-102").performClick()
        rule.waitUntil(3_000) { playerState.favItems.any { it.bvid == "BV1Eb411u7Fw" } }
        rule.onNodeWithText("考研数学合集课程").assertIsDisplayed()
        rule.onNodeWithTag("bilibili-fav-item-0").performClick()

        rule.waitUntil(3_000) { playerState.activePage == BilibiliNavPage.PLAYER && playerState.videoDetail != null }
        rule.onNodeWithTag("bilibili-player-page").assertIsDisplayed()
        rule.onNodeWithTag("bilibili-parts-toggle").assertIsDisplayed()

        // 返回仍回到原生收藏页
        rule.onNodeWithTag("bilibili-player-back").performClick()
        rule.onNodeWithTag("bilibili-favorites-page").assertIsDisplayed()
        rule.onNodeWithText("考研数学合集课程").assertIsDisplayed()
    }

    @Test
    fun videoLibrary_savesFavoritesAndResumesActuallyPlayedPart() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.cacheDir, "bilibili-${UUID.randomUUID()}.preferences_pb")
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val store = BilibiliLibraryStore(PreferenceDataStoreFactory.create(scope = scope) { file })
        val bvid = "BV1Eb411u7Fw"
        val part = BilibiliVideoRef(bvid = bvid, page = 2)
        val url = BilibiliUrlParser.desktopVideoUrl(part)!!
        var playerState by mutableStateOf(BilibiliPlayerUiState(
            open = true,
            activePage = BilibiliNavPage.PLAYER,
            videoRef = part,
            currentPage = 2,
            loadedUrl = url,
            title = "高等数学",
        ))
        lateinit var hostView: View
        try {
            rule.setContent {
                hostView = LocalView.current
                MilkTheme {
                    BoxWithConstraints(Modifier.width(336.dp).height(430.dp)) {
                        BilibiliFloatingPlayer(
                            state = playerState,
                            containerWidthPx = constraints.maxWidth.toFloat(),
                            containerHeightPx = constraints.maxHeight.toFloat(),
                            minTopPx = 0f,
                            dark = false,
                            onStateChange = { transform -> playerState = transform(playerState) },
                            onClose = {},
                            onInsertScreenshot = { _, done -> done(true) },
                            onSaveScreenshotCard = { _, done -> done(true) },
                            onSendScreenshotToAi = { _, done -> done(true) },
                            onToast = {},
                            dataPort = FakeBilibiliDataPort(account = null),
                            libraryStoreOverride = store,
                        )
                    }
                }
            }
            val web = rule.runOnIdle {
                hostView.allViews.filterIsInstance<WebView>().single { it.isShown }.apply {
                    stopLoading()
                    loadDataWithBaseURL(url, """
                        <div id="bilibili-player"><video></video></div>
                        <script>
                          window.started = false;
                          window.samples = 0;
                          Object.defineProperties(document.querySelector('video'), {
                            played: { get: () => { window.samples++; return { length: Number(window.started) }; } },
                            currentTime: { get: () => 93 }
                          });
                        </script>
                    """.trimIndent(), "text/html", "UTF-8", null)
                }
            }
            val sampled = AtomicBoolean()
            rule.waitUntil(10_000) {
                rule.runOnIdle { web.evaluateJavascript("window.samples > 0") { sampled.set(it == "true") } }
                sampled.get()
            }
            assertTrue(runBlocking { store.library.first().history.isEmpty() })

            val favorite = rule.onNodeWithTag("bilibili-toggle-local-favorite")
            favorite.performClick()
            rule.waitUntil(5_000) { runBlocking { store.library.first().favorites.size == 1 } }
            rule.runOnIdle { web.evaluateJavascript("window.started = true", null) }
            rule.waitUntil(5_000) { runBlocking { store.library.first().history.singleOrNull()?.positionSec == 93 } }

            val savedVideo = rule.onNodeWithTag("bilibili-saved-$bvid")
            val remove = rule.onNodeWithTag("bilibili-remove-$bvid")
            rule.onNodeWithTag("bilibili-tab-favorites").performClick()
            savedVideo.assertIsDisplayed()
            savedVideo.assertTextContains("高等数学")
            remove.performClick()
            rule.waitUntil(5_000) { runBlocking { store.library.first().favorites.isEmpty() } }
            rule.onNodeWithText("暂无应用内收藏").assertIsDisplayed()

            rule.onNodeWithTag("bilibili-library-history").performClick()
            savedVideo.assertTextContains("P2 · 看到 01:33")
            savedVideo.performClick()
            assertEquals("$url&t=93", playerState.loadedUrl)
            rule.onNodeWithTag("bilibili-player-back").performClick()
            rule.onNodeWithTag("bilibili-library-history").assertIsDisplayed()
            remove.performClick()
            rule.waitUntil(5_000) { runBlocking { store.library.first().history.isEmpty() } }
            rule.onNodeWithText("暂无观看历史").assertIsDisplayed()
        } finally {
            scope.cancel()
            file.delete()
        }
    }

    @Test
    fun videoLibrary_restoresListsAndMergesVideoAliasesAcrossParts() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.cacheDir, "bilibili-${UUID.randomUUID()}.preferences_pb")
        val originalScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val reopenedScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val original = BilibiliLibraryStore(PreferenceDataStoreFactory.create(scope = originalScope) { file })
            val av = BilibiliSavedVideo(BilibiliVideoRef(aid = "48624233"), "高等数学")
            val bv = av.copy(
                ref = BilibiliVideoRef(bvid = "BV1Eb411u7Fw", aid = "48624233", page = 2),
                partLabel = "P2 · 函数极限",
                positionSec = 315,
            )
            original.setFavorite(av, true)
            original.recordPlayback(av.copy(positionSec = 23))
            original.recordPlayback(BilibiliSavedVideo(BilibiliVideoRef(bvid = "BV1GJ411x7h7"), "另一视频"))
            original.recordPlayback(bv.copy(finished = true))
            originalScope.coroutineContext[Job]!!.cancelAndJoin()

            val reopened = BilibiliLibraryStore(PreferenceDataStoreFactory.create(scope = reopenedScope) { file })
            val library = reopened.library.first()
            assertEquals(listOf("BV1Eb411u7Fw", "BV1GJ411x7h7"), library.history.map { it.ref.displayId })
            assertEquals(315, library.history.first().positionSec)
            assertEquals(bv.ref, library.history.first().playbackRef)
            assertEquals(bv.ref.copy(page = 1), library.favorites.single().playbackRef)

            reopened.removeHistory(av.ref)
            assertEquals(1, reopened.library.first().history.size)
            assertEquals(1, reopened.library.first().favorites.size)
            reopened.setFavorite(bv, false)
            assertTrue(reopened.library.first().favorites.isEmpty())
        } finally {
            originalScope.coroutineContext[Job]!!.cancelAndJoin()
            reopenedScope.coroutineContext[Job]!!.cancelAndJoin()
            file.delete()
        }
    }
}
