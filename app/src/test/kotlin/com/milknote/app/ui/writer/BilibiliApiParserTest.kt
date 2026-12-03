package com.milknote.app.ui.writer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BilibiliApiParserTest {

    @Test
    fun htmlAndFormattersCleanSearchDataCorrectly() {
        assertEquals(
            "《高等数学》全程教学 & 习题",
            BilibiliApiParser.stripHtmlAndEntities("《<em class=\"keyword\">高等数学</em>》全程教学 &amp; 习题"),
        )
        assertEquals(
            "https://i0.hdslb.com/bfs/archive/abc.jpg@320w_200h_1c.webp",
            BilibiliApiParser.normalizeCoverUrl("//i0.hdslb.com/bfs/archive/abc.jpg"),
        )
        assertEquals("03:33", BilibiliApiParser.formatDuration(213))
        assertEquals("1:05:09", BilibiliApiParser.formatDuration(3909))
        assertEquals("1.4亿", BilibiliApiParser.formatPlayCount(143_745_296L))
        assertEquals("17.5万", BilibiliApiParser.formatPlayCount(175_371L))
        assertEquals("820", BilibiliApiParser.formatPlayCount(820L))
    }

    @Test
    fun wbiMixinAndSignatureMatchBilibiliSpec() {
        val mixin = BilibiliApiParser.computeWbiMixinKey(
            imgUrl = "https://i0.hdslb.com/bfs/wbi/7cd084941338484aae1ad9425b84077c.png",
            subUrl = "https://i0.hdslb.com/bfs/wbi/4932caff0ff746eab6f01bf08b70ac45.png",
        )
        assertEquals("ea1db124af3c7062474693fa704f4ff8", mixin)

        val signed = BilibiliApiParser.signWbiQuery(
            params = mapOf("keyword" to "高等数学", "page" to "1", "search_type" to "video"),
            mixinKey = mixin,
            wtsSec = 1700000000L,
        )
        assertTrue(signed.contains("keyword=%E9%AB%98%E7%AD%89%E6%95%B0%E5%AD%A6"))
        assertTrue(signed.contains("wts=1700000000"))
        assertTrue(signed.contains("&w_rid="))
        assertEquals(32, signed.substringAfter("&w_rid=").length)
    }

    @Test
    fun parseSearchResponseExtractsVideosAndFlagsVoucher() {
        val okJson = """
            {
              "code": 0,
              "data": {
                "page": 1,
                "numPages": 5,
                "numResults": 92,
                "result": [
                  {
                    "bvid": "BV1CAxaeHEeH",
                    "aid": 113229984501716,
                    "title": "《<em class=\"keyword\">高等数学</em>》2.0版",
                    "author": "宋浩老师官方",
                    "pic": "//i0.hdslb.com/bfs/archive/test.jpg",
                    "duration": "6489:18",
                    "play": 143745296
                  }
                ]
              }
            }
        """.trimIndent()
        val parsed = BilibiliApiParser.parseSearchResponse(okJson).getOrThrow()
        assertEquals(1, parsed.page)
        assertEquals(5, parsed.totalPages)
        assertEquals(1, parsed.items.size)
        assertEquals("BV1CAxaeHEeH", parsed.items[0].bvid)
        assertEquals("《高等数学》2.0版", parsed.items[0].title)
        assertEquals("宋浩老师官方", parsed.items[0].author)
        assertEquals("1.4亿", parsed.items[0].playCountText)

        val voucherJson = """{"code":0,"data":{"v_voucher":"voucher_abc"}}"""
        assertTrue(BilibiliApiParser.parseSearchResponse(voucherJson).isFailure)
    }

    @Test
    fun parseVideoDetailExtractsMultiPartsAndUgcSeason() {
        val viewJson = """
            {
              "code": 0,
              "data": {
                "bvid": "BV1Eb411u7Fw",
                "aid": 48624233,
                "title": "《高等数学》同济版",
                "pic": "http://i2.hdslb.com/bfs/archive/cover.jpg",
                "owner": { "name": "宋浩老师官方" },
                "stat": { "view": 203966494 },
                "pages": [
                  { "cid": 1001, "page": 1, "part": "1.1 映射", "duration": 2835 },
                  { "cid": 1002, "page": 2, "part": "1.2 极限", "duration": 1820 }
                ],
                "ugc_season": {
                  "title": "高等数学合集",
                  "sections": [
                    {
                      "episodes": [
                        { "bvid": "BV1Eb411u7Fw", "aid": 48624233, "cid": 1001, "title": "上册", "arc": { "duration": 2835 } },
                        { "bvid": "BV1xx411c7mD", "aid": 170001, "cid": 2001, "title": "下册", "arc": { "duration": 3100 } }
                      ]
                    }
                  ]
                }
              }
            }
        """.trimIndent()
        val detail = BilibiliApiParser.parseVideoDetail(viewJson).getOrThrow()
        assertEquals("BV1Eb411u7Fw", detail.bvid)
        assertEquals("《高等数学》同济版", detail.title)
        assertEquals(2, detail.pages.size)
        assertEquals(1002L, detail.pages[1].cid)
        assertEquals("1.2 极限", detail.pages[1].title)
        assertEquals("高等数学合集", detail.seasonTitle)
        assertEquals(2, detail.seasonEpisodes.size)
        assertEquals("BV1xx411c7mD", detail.seasonEpisodes[1].bvid)
    }

    @Test
    fun parseFavoritesAndQrPollHandleAllStates() {
        val foldersJson = """
            {"code":0,"data":{"list":[{"id":58972837,"title":"默认收藏夹","media_count":61}]}}
        """.trimIndent()
        val folders = BilibiliApiParser.parseCreatedFavFolders(foldersJson).getOrThrow()
        assertEquals(1, folders.size)
        assertEquals(58972837L, folders[0].id)
        assertEquals(61, folders[0].mediaCount)

        val favItemsJson = """
            {
              "code": 0,
              "data": {
                "has_more": true,
                "medias": [
                  {
                    "id": 1001,
                    "bvid": "BV1gx4y1D7WW",
                    "title": "微积分精讲",
                    "cover": "http://i2.hdslb.com/bfs/archive/a.jpg",
                    "duration": 285,
                    "page": 12,
                    "attr": 0,
                    "upper": { "name": "数学老师" },
                    "cnt_info": { "play": 175371 }
                  },
                  {
                    "id": 1002,
                    "bvid": "BV1invalid000",
                    "title": "已失效视频",
                    "cover": "",
                    "duration": 0,
                    "page": 1,
                    "attr": 9,
                    "upper": { "name": "" },
                    "cnt_info": { "play": 0 }
                  }
                ]
              }
            }
        """.trimIndent()
        val favPage = BilibiliApiParser.parseFavVideos(favItemsJson, 1).getOrThrow()
        assertTrue(favPage.hasMore)
        assertEquals(2, favPage.items.size)
        assertEquals(12, favPage.items[0].pageCount)
        assertFalse(favPage.items[0].invalid)
        assertTrue(favPage.items[1].invalid)

        val waitStatus = BilibiliApiParser.parseQrPoll("""{"code":0,"data":{"code":86101}}""", emptyList())
        assertEquals(BilibiliQrPollStatus.WaitingScan, waitStatus)
        val scanStatus = BilibiliApiParser.parseQrPoll("""{"code":0,"data":{"code":86090}}""", emptyList())
        assertEquals(BilibiliQrPollStatus.ScannedWaitingConfirm, scanStatus)
        val expStatus = BilibiliApiParser.parseQrPoll("""{"code":0,"data":{"code":86038}}""", emptyList())
        assertEquals(BilibiliQrPollStatus.Expired, expStatus)

        val confirmed = BilibiliApiParser.parseQrPoll(
            """{"code":0,"data":{"code":0,"url":"https://passport.biligame.com/x?DedeUserID=42&SESSDATA=tok123&bili_jct=csrf"}}""",
            listOf("SESSDATA=hdr_tok; Path=/; HttpOnly"),
        ) as BilibiliQrPollStatus.Confirmed
        assertTrue(confirmed.cookies.contains("SESSDATA=hdr_tok"))
        assertTrue(confirmed.cookies.contains("DedeUserID=42"))
        assertTrue(confirmed.cookies.contains("bili_jct=csrf"))
    }

    @Test
    fun qrEncoderProducesValidMatrixWithFinderAndTimingPatterns() {
        val url = "https://account.bilibili.com/h5/account-h5/auth/scan-web?navhide=1&callback=close&qrcode_key=1bc84823b58ff6ceb9363d5fdaffb809&from="
        val m = BilibiliQrCode.encode(url)
        assertNotNull(m)
        assertTrue("Expected version 6+ size >= 41, got ${m.size}", m.size >= 41)
        // Top-left 7x7 finder corners & center
        assertTrue(m.get(0, 0))
        assertTrue(m.get(6, 0))
        assertTrue(m.get(0, 6))
        assertTrue(m.get(3, 3))
        assertFalse(m.get(1, 1))
        // Top-right & bottom-left finder centers
        assertTrue(m.get(m.size - 4, 3))
        assertTrue(m.get(3, m.size - 4))
        // Dark module invariant at (8, size - 8)
        assertTrue(m.get(8, m.size - 8))
        // Horizontal timing pattern alternating on row 6
        assertTrue(m.get(8, 6))
        assertFalse(m.get(9, 6))
        assertTrue(m.get(10, 6))
    }
}
