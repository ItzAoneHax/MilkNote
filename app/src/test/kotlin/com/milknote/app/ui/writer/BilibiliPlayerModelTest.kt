package com.milknote.app.ui.writer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BilibiliPlayerModelTest {

    @Test
    fun parsePreservesBase58CaseForBvId() {
        val parsed = BilibiliUrlParser.parse("bv1GJ411x7h7") as BilibiliInput.Video
        assertEquals("BV1GJ411x7h7", parsed.ref.bvid)
        assertEquals(1, parsed.ref.page)
        assertNull(parsed.ref.startSec)
    }

    @Test
    fun parseExtractsAvIdAndDesktopUrlParams() {
        val av = BilibiliUrlParser.parse("AV170001") as BilibiliInput.Video
        assertNull(av.ref.bvid)
        assertEquals("170001", av.ref.aid)
        assertEquals("av170001", av.ref.displayId)

        val desktop = BilibiliUrlParser.parse(
            "https://www.bilibili.com/video/BV1GJ411x7h7/?p=3&t=125&spm_id_from=333.1007",
        ) as BilibiliInput.Video
        assertEquals("BV1GJ411x7h7", desktop.ref.bvid)
        assertEquals(3, desktop.ref.page)
        assertEquals(125, desktop.ref.startSec)
    }

    @Test
    fun parseHandlesShareTextShortLinksAndTimeUnits() {
        val share = BilibiliUrlParser.parse(
            "【高等数学精讲】 https://m.bilibili.com/video/BV1xx411c7mD?p=2&t=1m30s",
        ) as BilibiliInput.Video
        assertEquals("BV1xx411c7mD", share.ref.bvid)
        assertEquals(2, share.ref.page)
        assertEquals(90, share.ref.startSec)

        val short = BilibiliUrlParser.parse("【线性代数】 https://b23.tv/abc1234）") as BilibiliInput.ShortLink
        assertEquals("https://b23.tv/abc1234", short.url)
    }

    @Test
    fun parseHandlesPlayerEmbedBangumiSearchAndBlank() {
        val embed = BilibiliUrlParser.parse(
            "https://player.bilibili.com/player.html?bvid=BV1GJ411x7h7&page=4",
        ) as BilibiliInput.Video
        assertEquals("BV1GJ411x7h7", embed.ref.bvid)
        assertEquals(4, embed.ref.page)

        val bangumi = BilibiliUrlParser.parse(
            "https://www.bilibili.com/bangumi/play/ep12345",
        ) as BilibiliInput.WebPage
        assertEquals("https://www.bilibili.com/bangumi/play/ep12345", bangumi.url)
        assertNull(bangumi.videoRef)

        val search = BilibiliUrlParser.parse("高等数学 宋浩") as BilibiliInput.Search
        assertEquals("高等数学 宋浩", search.keyword)
        assertTrue(BilibiliUrlParser.searchUrl(search.keyword).startsWith("https://m.bilibili.com/search?keyword="))

        assertEquals(BilibiliInput.Home, BilibiliUrlParser.parse("   "))
    }

    @Test
    fun desktopUrlPreservesPageAndTimestampWithoutTheExternalPlayer() {
        val ref = BilibiliVideoRef(bvid = "BV1GJ411x7h7", page = 2, startSec = 65)
        assertEquals(
            "https://www.bilibili.com/video/BV1GJ411x7h7/?p=2&t=65",
            BilibiliUrlParser.desktopVideoUrl(ref),
        )
        assertEquals(
            ref,
            BilibiliUrlParser.desktopVideoRef("https://www.bilibili.com/video/BV1GJ411x7h7/?p=2&t=65"),
        )
        assertEquals(
            "https://www.bilibili.com/video/av170001/",
            BilibiliUrlParser.desktopVideoUrl(BilibiliVideoRef(aid = "170001")),
        )
        assertNull(BilibiliUrlParser.desktopVideoUrl(BilibiliVideoRef(bvid = "BV1invalid#")))
    }

    @Test
    fun desktopPlayerAllowsOnlyOfficialVideoPagesAsMainFrames() {
        val urls = listOf(
            "https://player.bilibili.com/player.html?bvid=BV1GJ411x7h7",
            "https://m.bilibili.com/video/BV1GJ411x7h7/",
            "https://www.bilibili.com.invalid/video/BV1GJ411x7h7/",
            "https://www.bilibili.com@invalid/video/BV1GJ411x7h7/",
            "https://www.bilibili.com/read/BV1GJ411x7h7/",
        )
        urls.forEach { assertNull(it, BilibiliUrlParser.desktopVideoRef(it)) }
    }

    @Test
    fun navigationAllowlistBlocksAppHijackSchemes() {
        assertTrue(BilibiliUrlParser.isAllowedNavigationUrl("https://m.bilibili.com/video/BV1GJ411x7h7"))
        assertTrue(BilibiliUrlParser.isAllowedNavigationUrl("http://player.bilibili.com/player.html"))
        assertFalse(BilibiliUrlParser.isAllowedNavigationUrl("bilibili://video/170001"))
        assertFalse(BilibiliUrlParser.isAllowedNavigationUrl("intent://bilibili#Intent;end"))
        assertFalse(BilibiliUrlParser.isAllowedNavigationUrl("javascript:alert(1)"))
        assertFalse(BilibiliUrlParser.isAllowedNavigationUrl(null))
    }

    @Test
    fun cleanTitleStripsBilibiliSuffixesAndFallsBackCleanly() {
        assertEquals("高等数学第一讲", BilibiliUrlParser.cleanTitle("高等数学第一讲_哔哩哔哩_bilibili"))
        assertEquals(
            "BV1GJ411x7h7",
            BilibiliUrlParser.cleanTitle(
                "External Player - 哔哩哔哩嵌入式外链播放器",
                BilibiliVideoRef(bvid = "BV1GJ411x7h7"),
            ),
        )
        assertEquals(
            "BV1GJ411x7h7",
            BilibiliUrlParser.cleanTitle("https://player.bilibili.com/player.html", BilibiliVideoRef(bvid = "BV1GJ411x7h7")),
        )
        assertEquals("Bilibili", BilibiliUrlParser.cleanTitle(""))
    }

    @Test
    fun dragAndResizeStayWithinBoundsAndAnchorOppositeEdges() {
        val default = BilibiliWindowGeometry.defaultBounds(
            containerWidth = 1400f,
            containerHeight = 900f,
            minTop = 60f,
            margin = 10f,
            preferredWidth = 520f,
            chromeHeight = 60f,
            minWidth = 300f,
            minHeight = 220f,
        )
        assertTrue(default.x >= 10f && default.x + default.width <= 1390f)
        assertTrue(default.y >= 60f && default.y + default.height <= 890f)

        // 拖出左上界时应钳制在安全边距与 minTop 内
        val clampedTopLeft = BilibiliWindowGeometry.drag(
            bounds = default,
            dx = -5000f,
            dy = -5000f,
            containerWidth = 1400f,
            containerHeight = 900f,
            minTop = 60f,
            margin = 10f,
            minWidth = 300f,
            minHeight = 220f,
        )
        assertEquals(10f, clampedTopLeft.x, 0.01f)
        assertEquals(60f, clampedTopLeft.y, 0.01f)

        // 右下角放大不移动左上角
        val start = BilibiliWindowBounds(x = 200f, y = 120f, width = 480f, height = 320f)
        val grown = BilibiliWindowGeometry.resize(
            bounds = start,
            handle = BilibiliResizeHandle.BOTTOM_RIGHT,
            dx = 120f,
            dy = 80f,
            containerWidth = 1400f,
            containerHeight = 900f,
            minTop = 60f,
            margin = 10f,
            minWidth = 300f,
            minHeight = 220f,
        )
        assertEquals(200f, grown.x, 0.01f)
        assertEquals(120f, grown.y, 0.01f)
        assertEquals(600f, grown.width, 0.01f)
        assertEquals(400f, grown.height, 0.01f)

        // 左下角大幅向右缩小时锁定右边缘，不能把窗体整体推走
        val rightEdgeBefore = start.x + start.width
        val shrunkLeft = BilibiliWindowGeometry.resize(
            bounds = start,
            handle = BilibiliResizeHandle.BOTTOM_LEFT,
            dx = 500f,
            dy = -500f,
            containerWidth = 1400f,
            containerHeight = 900f,
            minTop = 60f,
            margin = 10f,
            minWidth = 300f,
            minHeight = 220f,
        )
        assertEquals(300f, shrunkLeft.width, 0.01f)
        assertEquals(220f, shrunkLeft.height, 0.01f)
        assertEquals(rightEdgeBefore, shrunkLeft.x + shrunkLeft.width, 0.01f)
    }

    @Test
    fun normalizedCropHandlesReverseDragCornerAdjustMoveAndPixelMapping() {
        val rect = NormalizedCropRect.fromDrag(300f, 200f, 100f, 50f, 400f, 250f)
        assertNotNull(rect)
        assertEquals(0.25f, rect!!.left, 0.001f)
        assertEquals(0.20f, rect.top, 0.001f)
        assertEquals(0.75f, rect.right, 0.001f)
        assertEquals(0.80f, rect.bottom, 0.001f)
        assertTrue(rect.isValidInView(400f, 250f))

        val tiny = NormalizedCropRect.fromDrag(100f, 100f, 110f, 110f, 400f, 250f)!!
        assertFalse(tiny.isValidInView(400f, 250f))

        val moved = NormalizedCropRect.moveBy(rect, 300f, 300f, 400f, 250f)
        assertEquals(rect.width, moved.width, 0.001f)
        assertEquals(rect.height, moved.height, 0.001f)
        assertEquals(1f, moved.right, 0.001f)
        assertEquals(1f, moved.bottom, 0.001f)

        val adjusted = NormalizedCropRect.adjustCorner(rect, 3, 20f, 20f, 400f, 250f, minSidePx = 40f)
        assertEquals(0.35f, adjusted.right, 0.001f)
        assertEquals(0.36f, adjusted.bottom, 0.001f)

        val px = rect.toPixelRect(1200, 800)
        assertEquals(300, px.left)
        assertEquals(160, px.top)
        assertEquals(600, px.width)
        assertEquals(480, px.height)
    }
}
