package com.milknote.app.ui.writer

import android.graphics.BitmapFactory
import android.util.LruCache
import android.webkit.CookieManager
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

enum class BilibiliSearchOrder(val apiValue: String, val label: String) {
    DEFAULT("totalrank", "综合"),
    VIEWS("click", "最多播放"),
    NEWEST("pubdate", "最新发布"),
    FAVORITES("stow", "最多收藏"),
}

data class BilibiliVideoCard(
    val bvid: String,
    val aid: String = "",
    val title: String,
    val author: String,
    val coverUrl: String,
    val durationText: String,
    val playCountText: String = "",
    val pageCount: Int = 1,
    val invalid: Boolean = false,
)

data class BilibiliSearchResult(
    val items: List<BilibiliVideoCard>,
    val page: Int,
    val totalPages: Int,
    val totalResults: Int,
)

data class BilibiliVideoPart(
    val page: Int,
    val cid: Long,
    val title: String,
    val durationSec: Int,
)

data class BilibiliSeasonEpisode(
    val bvid: String,
    val aid: String,
    val cid: Long,
    val title: String,
    val durationSec: Int,
)

data class BilibiliVideoDetail(
    val bvid: String,
    val aid: String,
    val title: String,
    val author: String,
    val coverUrl: String,
    val viewCountText: String,
    val pages: List<BilibiliVideoPart>,
    val seasonTitle: String? = null,
    val seasonEpisodes: List<BilibiliSeasonEpisode> = emptyList(),
)

data class BilibiliAccount(
    val mid: Long,
    val uname: String,
    val faceUrl: String = "",
)

data class BilibiliFavFolder(
    val id: Long,
    val title: String,
    val mediaCount: Int,
    val collected: Boolean = false,
)

data class BilibiliFavPageResult(
    val items: List<BilibiliVideoCard>,
    val page: Int,
    val hasMore: Boolean,
)

data class BilibiliQrSession(
    val url: String,
    val qrcodeKey: String,
)

sealed interface BilibiliQrPollStatus {
    data object WaitingScan : BilibiliQrPollStatus
    data object ScannedWaitingConfirm : BilibiliQrPollStatus
    data object Expired : BilibiliQrPollStatus
    data class Confirmed(val cookies: List<String>) : BilibiliQrPollStatus
    data class Error(val message: String) : BilibiliQrPollStatus
}

/**
 * 纯 Kotlin Bilibili API JSON 解析与 WBI 签名工具（无 Android 框架依赖，便于 JVM 单测全覆盖）。
 */
internal object BilibiliApiParser {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val HTML_TAG_REGEX = Regex("<[^>]+>")
    private val NUMERIC_ENTITY_REGEX = Regex("&#(\\d+);")
    private val HEX_ENTITY_REGEX = Regex("&#x([0-9a-fA-F]+);")

    private val WBI_MIXIN_TABLE = intArrayOf(
        46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35,
        27, 43, 5, 49, 33, 9, 42, 19, 29, 28, 14, 39, 12, 38, 41, 13,
        37, 48, 7, 16, 24, 55, 40, 61, 26, 17, 0, 1, 60, 51, 30, 4,
        22, 25, 54, 21, 56, 59, 6, 63, 57, 62, 11, 36, 20, 34, 44, 52,
    )

    fun stripHtmlAndEntities(raw: String): String {
        if (raw.isEmpty()) return ""
        val noTags = HTML_TAG_REGEX.replace(raw, "")
        val decodedNum = NUMERIC_ENTITY_REGEX.replace(noTags) { m ->
            m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: m.value
        }
        val decodedHex = HEX_ENTITY_REGEX.replace(decodedNum) { m ->
            m.groupValues[1].toIntOrNull(16)?.toChar()?.toString() ?: m.value
        }
        return decodedHex
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")
            .trim()
    }

    fun normalizeCoverUrl(raw: String, thumb: Boolean = true): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val https = when {
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("http://", ignoreCase = true) -> "https://${trimmed.substring(7)}"
            else -> trimmed
        }
        return if (thumb && https.contains("hdslb.com", ignoreCase = true) && !https.contains("@")) {
            "$https@320w_200h_1c.webp"
        } else {
            https
        }
    }

    fun formatDuration(seconds: Int): String {
        if (seconds <= 0) return ""
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return if (h > 0) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%02d:%02d", m, s)
        }
    }

    fun formatPlayCount(count: Long): String = when {
        count >= 100_000_000L -> String.format(Locale.US, "%.1f亿", count / 100_000_000.0)
        count >= 10_000L -> String.format(Locale.US, "%.1f万", count / 10_000.0)
        count > 0L -> count.toString()
        else -> ""
    }

    fun computeWbiMixinKey(imgUrl: String, subUrl: String): String {
        val imgKey = imgUrl.substringAfterLast('/').substringBefore('.')
        val subKey = subUrl.substringAfterLast('/').substringBefore('.')
        val raw = imgKey + subKey
        if (raw.length < 64) return ""
        val sb = StringBuilder(32)
        for (i in 0 until 32) {
            sb.append(raw[WBI_MIXIN_TABLE[i]])
        }
        return sb.toString()
    }

    fun signWbiQuery(params: Map<String, String>, mixinKey: String, wtsSec: Long): String {
        val all = LinkedHashMap<String, String>(params.size + 1)
        params.forEach { (k, v) -> all[k] = v.filterNot { it in "!'()*" } }
        all["wts"] = wtsSec.toString()
        val encoded = all.entries.sortedBy { it.key }.joinToString("&") { (k, v) ->
            "${encodeUriComponent(k)}=${encodeUriComponent(v)}"
        }
        val md5 = MessageDigest.getInstance("MD5")
            .digest((encoded + mixinKey).toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return "$encoded&w_rid=$md5"
    }

    private fun encodeUriComponent(value: String): String =
        URLEncoder.encode(value, "UTF-8")
            .replace("+", "%20")
            .replace("%7E", "~")

    fun parseSpiBuvid(body: String): Pair<String, String>? = runCatching {
        val data = json.parseToJsonElement(body).jsonObject.obj("data") ?: return@runCatching null
        val b3 = data.str("b_3").orEmpty()
        val b4 = data.str("b_4").orEmpty()
        if (b3.isBlank()) null else (b3 to b4)
    }.getOrNull()

    fun parseNav(body: String): Pair<BilibiliAccount?, Pair<String, String>?> {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null to null
        val data = root.obj("data") ?: return null to null
        val account = if (data.bool("isLogin") == true) {
            val mid = data.long("mid") ?: 0L
            val uname = data.str("uname").orEmpty()
            if (mid > 0L && uname.isNotEmpty()) {
                BilibiliAccount(
                    mid = mid,
                    uname = uname,
                    faceUrl = normalizeCoverUrl(data.str("face").orEmpty(), thumb = false),
                )
            } else {
                null
            }
        } else {
            null
        }
        val wbi = data.obj("wbi_img")?.let { w ->
            val img = w.str("img_url").orEmpty()
            val sub = w.str("sub_url").orEmpty()
            if (img.isNotEmpty() && sub.isNotEmpty()) img to sub else null
        }
        return account to wbi
    }

    fun parseSearchResponse(body: String): Result<BilibiliSearchResult> = runCatching {
        val root = json.parseToJsonElement(body).jsonObject
        val code = root.int("code") ?: -1
        if (code != 0) {
            error(root.str("message").orEmpty().ifBlank { "搜索请求失败（code=$code）" })
        }
        val data = root.obj("data") ?: error("搜索响应为空")
        if (data.str("v_voucher") != null && data.arr("result") == null) {
            error("触发风控验证，请稍后重试或登录 B站账号")
        }
        val page = data.int("page") ?: 1
        val numPages = data.int("numPages") ?: 1
        val numResults = data.int("numResults") ?: 0
        val resultArr = data.arr("result").orEmpty()
        val items = resultArr.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val bvid = obj.str("bvid").orEmpty().trim()
            val aid = obj.str("aid") ?: obj.long("aid")?.toString().orEmpty()
            if (bvid.isEmpty() && aid.isEmpty()) return@mapNotNull null
            val title = stripHtmlAndEntities(obj.str("title").orEmpty())
            val author = obj.str("author").orEmpty().trim()
            val cover = normalizeCoverUrl(obj.str("pic").orEmpty())
            val duration = obj.str("duration").orEmpty().trim()
            val play = obj.long("play") ?: 0L
            BilibiliVideoCard(
                bvid = bvid,
                aid = aid,
                title = title.ifBlank { bvid.ifBlank { "av$aid" } },
                author = author,
                coverUrl = cover,
                durationText = duration,
                playCountText = formatPlayCount(play),
            )
        }
        BilibiliSearchResult(
            items = items,
            page = page,
            totalPages = numPages.coerceAtLeast(1),
            totalResults = numResults,
        )
    }

    fun parseVideoDetail(body: String): Result<BilibiliVideoDetail> = runCatching {
        val root = json.parseToJsonElement(body).jsonObject
        val code = root.int("code") ?: -1
        if (code != 0) {
            error(root.str("message").orEmpty().ifBlank { "获取视频信息失败（code=$code）" })
        }
        val data = root.obj("data") ?: error("视频数据为空")
        val bvid = data.str("bvid").orEmpty()
        val aid = data.long("aid")?.toString() ?: data.str("aid").orEmpty()
        val title = stripHtmlAndEntities(data.str("title").orEmpty()).ifBlank { bvid.ifBlank { "Bilibili" } }
        val author = data.obj("owner")?.str("name").orEmpty()
        val cover = normalizeCoverUrl(data.str("pic").orEmpty())
        val viewCount = data.obj("stat")?.long("view") ?: 0L

        val pages = data.arr("pages").orEmpty().mapIndexedNotNull { idx, el ->
            val obj = el as? JsonObject ?: return@mapIndexedNotNull null
            val pageNum = obj.int("page") ?: (idx + 1)
            val cid = obj.long("cid") ?: 0L
            val partTitle = stripHtmlAndEntities(obj.str("part").orEmpty()).ifBlank { "P$pageNum" }
            val dur = obj.int("duration") ?: 0
            BilibiliVideoPart(page = pageNum, cid = cid, title = partTitle, durationSec = dur)
        }

        val seasonObj = data.obj("ugc_season")
        val seasonTitle = seasonObj?.str("title")?.trim()?.takeIf { it.isNotEmpty() }
        val seasonEpisodes = seasonObj?.arr("sections").orEmpty().flatMap { secEl ->
            val sec = secEl as? JsonObject ?: return@flatMap emptyList()
            sec.arr("episodes").orEmpty().mapNotNull { epEl ->
                val ep = epEl as? JsonObject ?: return@mapNotNull null
                val epBvid = ep.str("bvid").orEmpty()
                val epAid = ep.long("aid")?.toString() ?: ep.str("aid").orEmpty()
                if (epBvid.isEmpty() && epAid.isEmpty()) return@mapNotNull null
                val epCid = ep.long("cid") ?: ep.obj("page")?.long("cid") ?: 0L
                val epTitle = stripHtmlAndEntities(ep.str("title").orEmpty()).ifBlank { epBvid }
                val epDur = ep.obj("arc")?.int("duration") ?: ep.obj("page")?.int("duration") ?: 0
                BilibiliSeasonEpisode(
                    bvid = epBvid,
                    aid = epAid,
                    cid = epCid,
                    title = epTitle,
                    durationSec = epDur,
                )
            }
        }

        BilibiliVideoDetail(
            bvid = bvid,
            aid = aid,
            title = title,
            author = author,
            coverUrl = cover,
            viewCountText = formatPlayCount(viewCount),
            pages = pages,
            seasonTitle = seasonTitle,
            seasonEpisodes = seasonEpisodes,
        )
    }

    fun parseCreatedFavFolders(body: String): Result<List<BilibiliFavFolder>> = runCatching {
        val root = json.parseToJsonElement(body).jsonObject
        val code = root.int("code") ?: -1
        if (code != 0) {
            error(root.str("message").orEmpty().ifBlank { "获取收藏夹失败（code=$code）" })
        }
        val list = root.obj("data")?.arr("list").orEmpty()
        list.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val id = obj.long("id") ?: return@mapNotNull null
            val title = stripHtmlAndEntities(obj.str("title").orEmpty()).ifBlank { "默认收藏夹" }
            val count = obj.int("media_count") ?: 0
            BilibiliFavFolder(id = id, title = title, mediaCount = count, collected = false)
        }
    }

    fun parseCollectedFavFolders(body: String): Result<List<BilibiliFavFolder>> = runCatching {
        val root = json.parseToJsonElement(body).jsonObject
        val code = root.int("code") ?: -1
        if (code != 0) return@runCatching emptyList()
        val list = root.obj("data")?.arr("list").orEmpty()
        list.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val attr = obj.int("attr") ?: 0
            if (attr and 1 == 1) return@mapNotNull null
            val id = obj.long("id") ?: return@mapNotNull null
            val title = stripHtmlAndEntities(obj.str("title").orEmpty()).ifBlank { "收藏订阅" }
            val count = obj.int("media_count") ?: 0
            BilibiliFavFolder(id = id, title = title, mediaCount = count, collected = true)
        }
    }

    fun parseFavVideos(body: String, page: Int): Result<BilibiliFavPageResult> = runCatching {
        val root = json.parseToJsonElement(body).jsonObject
        val code = root.int("code") ?: -1
        if (code != 0) {
            error(root.str("message").orEmpty().ifBlank { "获取收藏内容失败（code=$code）" })
        }
        val data = root.obj("data") ?: return@runCatching BilibiliFavPageResult(emptyList(), page, false)
        val hasMore = data.bool("has_more") == true
        val medias = data.arr("medias").orEmpty()
        val items = medias.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val bvid = (obj.str("bvid") ?: obj.str("bv_id")).orEmpty().trim()
            val aid = obj.long("id")?.toString().orEmpty()
            if (bvid.isEmpty() && aid.isEmpty()) return@mapNotNull null
            val attr = obj.int("attr") ?: 0
            val title = stripHtmlAndEntities(obj.str("title").orEmpty()).ifBlank { bvid }
            val invalid = attr != 0 || title == "已失效视频"
            val author = obj.obj("upper")?.str("name").orEmpty()
            val cover = normalizeCoverUrl(obj.str("cover").orEmpty())
            val duration = formatDuration(obj.int("duration") ?: 0)
            val playCount = obj.obj("cnt_info")?.long("play") ?: 0L
            val pageCount = (obj.int("page") ?: 1).coerceAtLeast(1)
            BilibiliVideoCard(
                bvid = bvid,
                aid = aid,
                title = title,
                author = author,
                coverUrl = cover,
                durationText = duration,
                playCountText = formatPlayCount(playCount),
                pageCount = pageCount,
                invalid = invalid,
            )
        }
        BilibiliFavPageResult(items = items, page = page, hasMore = hasMore)
    }

    fun parseQrGenerate(body: String): Result<BilibiliQrSession> = runCatching {
        val root = json.parseToJsonElement(body).jsonObject
        val code = root.int("code") ?: -1
        if (code != 0) error(root.str("message").orEmpty().ifBlank { "生成二维码失败" })
        val data = root.obj("data") ?: error("二维码响应为空")
        val url = data.str("url").orEmpty()
        val key = data.str("qrcode_key").orEmpty()
        if (url.isEmpty() || key.isEmpty()) error("二维码数据不完整")
        BilibiliQrSession(url = url, qrcodeKey = key)
    }

    fun parseQrPoll(body: String, setCookieHeaders: List<String>): BilibiliQrPollStatus {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: return BilibiliQrPollStatus.Error("登录状态解析失败")
        if ((root.int("code") ?: -1) != 0) {
            return BilibiliQrPollStatus.Error(root.str("message").orEmpty().ifBlank { "扫码轮询失败" })
        }
        val data = root.obj("data") ?: return BilibiliQrPollStatus.Error("扫码状态为空")
        return when (data.int("code") ?: -1) {
            0 -> {
                val collected = LinkedHashMap<String, String>()
                // 优先取 Set-Cookie 响应头中的完整键值
                for (raw in setCookieHeaders) {
                    val pair = raw.substringBefore(';').trim()
                    val eq = pair.indexOf('=')
                    if (eq > 0) {
                        val k = pair.substring(0, eq).trim()
                        val v = pair.substring(eq + 1).trim()
                        if (k.isNotEmpty() && v.isNotEmpty()) collected[k] = v
                    }
                }
                // 兜底解析 data.url 查询串中的认证参数
                val url = data.str("url").orEmpty()
                val query = url.substringAfter('?', "")
                if (query.isNotEmpty()) {
                    query.split('&').forEach { part ->
                        val eq = part.indexOf('=')
                        if (eq > 0 && eq < part.length - 1) {
                            val k = part.substring(0, eq)
                            val v = part.substring(eq + 1)
                            if (k in setOf("SESSDATA", "DedeUserID", "DedeUserID__ckMd5", "bili_jct")) {
                                collected.putIfAbsent(k, v)
                            }
                        }
                    }
                }
                BilibiliQrPollStatus.Confirmed(collected.entries.map { "${it.key}=${it.value}" })
            }
            86101 -> BilibiliQrPollStatus.WaitingScan
            86090 -> BilibiliQrPollStatus.ScannedWaitingConfirm
            86038 -> BilibiliQrPollStatus.Expired
            else -> BilibiliQrPollStatus.Error(data.str("message").orEmpty().ifBlank { "扫码失败" })
        }
    }

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
    private fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray
    private fun JsonObject.prim(key: String): JsonPrimitive? = this[key] as? JsonPrimitive
    private fun JsonObject.str(key: String): String? = prim(key)?.contentOrNull
    private fun JsonObject.int(key: String): Int? = prim(key)?.intOrNull
    private fun JsonObject.long(key: String): Long? = prim(key)?.longOrNull
    private fun JsonObject.bool(key: String): Boolean? = prim(key)?.booleanOrNull
}

/**
 * 与 Android WebView CookieManager 互通的 Bilibili 会话管理：
 * 登录态（SESSDATA / DedeUserID）自动持久化并在原生 API 与内嵌播放器之间共享。
 */
internal object BilibiliCookieStore {

    @Volatile
    private var cachedBuvid: Pair<String, String>? = null

    private val DOMAINS = listOf(
        "https://www.bilibili.com",
        "https://api.bilibili.com",
        "https://player.bilibili.com",
        "https://m.bilibili.com",
    )

    fun readCookieHeader(): String {
        val merged = LinkedHashMap<String, String>()
        cachedBuvid?.let { (b3, b4) ->
            if (b3.isNotEmpty()) merged["buvid3"] = b3
            if (b4.isNotEmpty()) merged["buvid4"] = b4
        }
        runCatching {
            val cm = CookieManager.getInstance()
            for (url in listOf("https://www.bilibili.com", "https://api.bilibili.com")) {
                cm.getCookie(url)?.split(';')?.forEach { part ->
                    val eq = part.indexOf('=')
                    if (eq > 0) {
                        val k = part.substring(0, eq).trim()
                        val v = part.substring(eq + 1).trim()
                        if (k.isNotEmpty() && v.isNotEmpty()) merged[k] = v
                    }
                }
            }
        }
        return merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    fun hasLoginSession(): Boolean {
        val header = readCookieHeader()
        return header.contains("SESSDATA=") && header.contains("DedeUserID=")
    }

    fun setBuvid(b3: String, b4: String) {
        cachedBuvid = b3 to b4
        saveCookies(listOfNotNull(
            b3.takeIf { it.isNotEmpty() }?.let { "buvid3=$it" },
            b4.takeIf { it.isNotEmpty() }?.let { "buvid4=$it" },
        ))
    }

    fun saveCookies(cookiePairs: List<String>) {
        if (cookiePairs.isEmpty()) return
        runCatching {
            val cm = CookieManager.getInstance()
            cm.setAcceptCookie(true)
            for (pair in cookiePairs) {
                val clean = pair.substringBefore(';').trim()
                if (clean.contains('=')) {
                    for (domain in DOMAINS) {
                        cm.setCookie(domain, "$clean; Domain=.bilibili.com; Path=/; Secure")
                    }
                }
            }
            cm.flush()
        }
    }

    fun clearLoginSession() {
        val authKeys = listOf("SESSDATA", "DedeUserID", "DedeUserID__ckMd5", "bili_jct", "sid")
        runCatching {
            val cm = CookieManager.getInstance()
            for (key in authKeys) {
                for (domain in DOMAINS) {
                    cm.setCookie(domain, "$key=; Domain=.bilibili.com; Path=/; Max-Age=0")
                }
            }
            cm.flush()
        }
    }
}

/**
 * 原生 Bilibili HTTP API 客户端（基于 JDK HttpURLConnection，零第三方网络依赖）。
 */
internal object BilibiliApiClient {

    @Volatile
    private var cachedWbiMixinKey: String? = null

    private data class RawHttp(val code: Int, val body: String, val setCookies: List<String>)

    private fun httpGet(url: String, withCookies: Boolean = true): RawHttp {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", BilibiliUrlParser.DESKTOP_USER_AGENT)
            setRequestProperty("Referer", BilibiliUrlParser.REFERER_URL)
            setRequestProperty("Accept", "application/json, text/plain, */*")
            if (withCookies) {
                val cookie = BilibiliCookieStore.readCookieHeader()
                if (cookie.isNotEmpty()) setRequestProperty("Cookie", cookie)
            }
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use(BufferedReader::readText).orEmpty()
            val setCookies = conn.headerFields.entries
                .filter { it.key.equals("Set-Cookie", ignoreCase = true) }
                .flatMap { it.value.orEmpty() }
            RawHttp(code = code, body = body, setCookies = setCookies)
        } finally {
            conn.disconnect()
        }
    }

    private fun ensureBuvid() {
        val current = BilibiliCookieStore.readCookieHeader()
        if (current.contains("buvid3=")) return
        runCatching {
            val resp = httpGet("https://api.bilibili.com/x/frontend/finger/spi", withCookies = false)
            BilibiliApiParser.parseSpiBuvid(resp.body)?.let { (b3, b4) ->
                BilibiliCookieStore.setBuvid(b3, b4)
            }
        }
    }

    private fun ensureWbiKey(): String {
        cachedWbiMixinKey?.let { if (it.length == 32) return it }
        val resp = httpGet("https://api.bilibili.com/x/web-interface/nav")
        val (_, wbi) = BilibiliApiParser.parseNav(resp.body)
        val key = wbi?.let { (img, sub) -> BilibiliApiParser.computeWbiMixinKey(img, sub) }.orEmpty()
        if (key.length == 32) cachedWbiMixinKey = key
        return key
    }

    suspend fun searchVideos(
        keyword: String,
        page: Int = 1,
        order: BilibiliSearchOrder = BilibiliSearchOrder.DEFAULT,
    ): Result<BilibiliSearchResult> = withContext(Dispatchers.IO) {
        runCatching {
            ensureBuvid()
            val encodedKw = URLEncoder.encode(keyword.trim(), "UTF-8")
            val legacyUrl = "https://api.bilibili.com/x/web-interface/search/type" +
                "?search_type=video&keyword=$encodedKw&page=${page.coerceAtLeast(1)}&order=${order.apiValue}"
            val primary = BilibiliApiParser.parseSearchResponse(httpGet(legacyUrl).body)
            if (primary.isSuccess) return@runCatching primary.getOrThrow()

            // 回退至 WBI 签名搜索接口
            val mixin = ensureWbiKey()
            if (mixin.length == 32) {
                val query = BilibiliApiParser.signWbiQuery(
                    params = mapOf(
                        "search_type" to "video",
                        "keyword" to keyword.trim(),
                        "page" to page.coerceAtLeast(1).toString(),
                        "order" to order.apiValue,
                    ),
                    mixinKey = mixin,
                    wtsSec = System.currentTimeMillis() / 1000L,
                )
                val wbiUrl = "https://api.bilibili.com/x/web-interface/wbi/search/type?$query"
                return@runCatching BilibiliApiParser.parseSearchResponse(httpGet(wbiUrl).body).getOrThrow()
            }
            primary.getOrThrow()
        }
    }

    suspend fun fetchVideoDetail(ref: BilibiliVideoRef): Result<BilibiliVideoDetail> = withContext(Dispatchers.IO) {
        runCatching {
            val query = when {
                !ref.bvid.isNullOrBlank() -> "bvid=${ref.bvid}"
                !ref.aid.isNullOrBlank() -> "aid=${ref.aid}"
                else -> error("缺少视频编号")
            }
            val resp = httpGet("https://api.bilibili.com/x/web-interface/view?$query")
            BilibiliApiParser.parseVideoDetail(resp.body).getOrThrow()
        }
    }

    suspend fun fetchAccount(): BilibiliAccount? = withContext(Dispatchers.IO) {
        runCatching {
            ensureBuvid()
            val resp = httpGet("https://api.bilibili.com/x/web-interface/nav")
            val (account, wbi) = BilibiliApiParser.parseNav(resp.body)
            wbi?.let { (img, sub) ->
                val key = BilibiliApiParser.computeWbiMixinKey(img, sub)
                if (key.length == 32) cachedWbiMixinKey = key
            }
            account
        }.getOrNull()
    }

    suspend fun fetchFavFolders(mid: Long): Result<List<BilibiliFavFolder>> = withContext(Dispatchers.IO) {
        runCatching {
            ensureBuvid()
            val createdResp = httpGet(
                "https://api.bilibili.com/x/v3/fav/folder/created/list-all?up_mid=$mid",
            )
            val created = BilibiliApiParser.parseCreatedFavFolders(createdResp.body).getOrThrow()
            val collected = runCatching {
                val collectedResp = httpGet(
                    "https://api.bilibili.com/x/v3/fav/folder/collected/list?pn=1&ps=20&up_mid=$mid",
                )
                BilibiliApiParser.parseCollectedFavFolders(collectedResp.body).getOrDefault(emptyList())
            }.getOrDefault(emptyList())
            (created + collected).distinctBy { it.id }
        }
    }

    suspend fun fetchFavVideos(mediaId: Long, page: Int = 1): Result<BilibiliFavPageResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                ensureBuvid()
                val url = "https://api.bilibili.com/x/v3/fav/resource/list" +
                    "?media_id=$mediaId&pn=${page.coerceAtLeast(1)}&ps=20&platform=web"
                BilibiliApiParser.parseFavVideos(httpGet(url).body, page).getOrThrow()
            }
        }

    suspend fun generateQrLogin(): Result<BilibiliQrSession> = withContext(Dispatchers.IO) {
        runCatching {
            ensureBuvid()
            val resp = httpGet("https://passport.bilibili.com/x/passport-login/web/qrcode/generate")
            BilibiliApiParser.parseQrGenerate(resp.body).getOrThrow()
        }
    }

    suspend fun pollQrLogin(qrcodeKey: String): BilibiliQrPollStatus = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = URLEncoder.encode(qrcodeKey, "UTF-8")
            val resp = httpGet(
                "https://passport.bilibili.com/x/passport-login/web/qrcode/poll?qrcode_key=$encoded",
            )
            val status = BilibiliApiParser.parseQrPoll(resp.body, resp.setCookies)
            if (status is BilibiliQrPollStatus.Confirmed && status.cookies.isNotEmpty()) {
                BilibiliCookieStore.saveCookies(status.cookies)
            }
            status
        }.getOrElse {
            BilibiliQrPollStatus.Error(it.message ?: "网络异常")
        }
    }
}

/** 轻量内存缓存缩略图加载器（仅用于搜索与收藏视频封面，单图 ~10KB，最多缓 60 张）。 */
internal object BilibiliImageCache {

    private val cache = LruCache<String, ImageBitmap>(60)

    fun peek(url: String): ImageBitmap? = if (url.isBlank()) null else cache.get(url)

    suspend fun load(url: String): ImageBitmap? {
        if (url.isBlank()) return null
        cache.get(url)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8_000
                    readTimeout = 8_000
                    setRequestProperty("User-Agent", BilibiliUrlParser.DESKTOP_USER_AGENT)
                    setRequestProperty("Referer", BilibiliUrlParser.REFERER_URL)
                }
                try {
                    if (conn.responseCode !in 200..299) return@runCatching null
                    val bytes = conn.inputStream.use { it.readBytes() }
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                    var sample = 1
                    while (opts.outWidth / (sample * 2) >= 320 && opts.outHeight / (sample * 2) >= 200) {
                        sample *= 2
                    }
                    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)?.asImageBitmap()?.also {
                        cache.put(url, it)
                    }
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()
        }
    }
}
