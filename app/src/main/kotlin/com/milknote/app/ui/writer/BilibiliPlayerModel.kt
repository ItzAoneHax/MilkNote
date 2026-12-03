package com.milknote.app.ui.writer

import java.net.URI
import java.net.URLEncoder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Bilibili 视频标识（Base58 大小写敏感，仅规范化 BV 前缀）。 */
data class BilibiliVideoRef(
    val bvid: String? = null,
    val aid: String? = null,
    val page: Int = 1,
    val startSec: Int? = null,
) {
    val hasVideo: Boolean get() = !bvid.isNullOrBlank() || !aid.isNullOrBlank()

    val displayId: String
        get() = bvid ?: aid?.let { "av$it" }.orEmpty()
}

/** 内置 Bilibili 悬浮播放器原生接管的三大页面。 */
enum class BilibiliNavPage {
    PLAYER,
    SEARCH,
    FAVORITES,
}

/** 用户输入解析结果。 */
sealed interface BilibiliInput {
    data class Video(val ref: BilibiliVideoRef) : BilibiliInput
    data class ShortLink(val url: String) : BilibiliInput
    data class WebPage(val url: String, val videoRef: BilibiliVideoRef? = null) : BilibiliInput
    data class Search(val keyword: String) : BilibiliInput
    data object Home : BilibiliInput
}

/**
 * 纯 Kotlin Bilibili 链接/BV/AV/分享文本解析与播放 URL 构造器。
 * 不依赖 android.net.Uri，便于在 JVM 单元测试中直接覆盖所有格式。
 */
object BilibiliUrlParser {

    const val HOME_URL = "https://m.bilibili.com"
    const val REFERER_URL = "https://www.bilibili.com/"

    /** B 站主站和视频页使用桌面 Chrome 布局。 */
    const val DESKTOP_USER_AGENT =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    /** 移动 Chrome UA（不含 wv 与 Tablet）：确保 m.bilibili.com 在浮窗宽度内按单列移动端正常排版。 */
    const val MOBILE_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    private val BVID_REGEX = Regex("""(?i)(?<![0-9A-Za-z])(bv1[0-9A-Za-z]{9,10})(?![0-9A-Za-z])""")
    private val AID_REGEX = Regex("""(?i)(?<![0-9A-Za-z])av(\d{1,12})(?![0-9A-Za-z])""")
    private val DESKTOP_VIDEO_PATH = Regex("""/video/(bv1[0-9A-Za-z]{9,10}|av\d{1,12})/?""", RegexOption.IGNORE_CASE)
    private val SHORT_LINK_REGEX =
        Regex("""https?://(?:b23\.tv|bili2233\.cn)/[0-9A-Za-z._~:/?#\[\]@!$&'()*+,;=%-]+""", RegexOption.IGNORE_CASE)
    private val BILI_URL_REGEX =
        Regex(
            """(?:https?://)?(?:[a-z0-9-]+\.)?(?:bilibili\.com|b23\.tv|bili2233\.cn)(?:/[^\s"'<>）)】》]*)?""",
            RegexOption.IGNORE_CASE,
        )

    fun parse(rawInput: String): BilibiliInput {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return BilibiliInput.Home

        SHORT_LINK_REGEX.find(trimmed)?.let { match ->
            return BilibiliInput.ShortLink(trimUrlPunctuation(match.value))
        }

        BILI_URL_REGEX.find(trimmed)?.let { match ->
            val rawUrl = trimUrlPunctuation(match.value)
            val normalizedUrl = if (rawUrl.startsWith("http://", ignoreCase = true) ||
                rawUrl.startsWith("https://", ignoreCase = true)
            ) {
                rawUrl
            } else {
                "https://$rawUrl"
            }
            if (isShortHost(normalizedUrl)) {
                return BilibiliInput.ShortLink(normalizedUrl)
            }
            val ref = extractVideoRef(normalizedUrl)
            val isDirectVideoUrl = normalizedUrl.contains("/video/", ignoreCase = true) ||
                normalizedUrl.contains("player.bilibili.com", ignoreCase = true)
            return if (ref != null && isDirectVideoUrl) {
                BilibiliInput.Video(ref)
            } else {
                BilibiliInput.WebPage(normalizedUrl, ref)
            }
        }

        extractVideoRef(trimmed)?.let { ref ->
            return BilibiliInput.Video(ref)
        }

        return BilibiliInput.Search(trimmed)
    }

    fun extractVideoRef(raw: String): BilibiliVideoRef? {
        if (raw.isBlank()) return null
        val params = parseQueryParams(raw)
        val bvidFromQuery = params["bvid"]?.let { normalizeBvid(it) }
        val bvidFromText = BVID_REGEX.find(raw)?.groupValues?.getOrNull(1)?.let { normalizeBvid(it) }
        val bvid = bvidFromQuery ?: bvidFromText

        val aidFromQuery = params["aid"]?.takeIf { it.all(Char::isDigit) && it.isNotEmpty() }
        val aidFromText = AID_REGEX.find(raw)?.groupValues?.getOrNull(1)
        val aid = if (bvid == null) aidFromQuery ?: aidFromText else aidFromQuery

        if (bvid == null && aid == null) return null

        val page = (params["p"] ?: params["page"])?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val startSec = parseStartSeconds(params["t"] ?: params["start_progress"])
        return BilibiliVideoRef(
            bvid = bvid,
            aid = aid,
            page = page,
            startSec = startSec,
        )
    }

    fun desktopVideoUrl(ref: BilibiliVideoRef): String? {
        val id = normalizeBvid(ref.bvid.orEmpty())
            ?: ref.aid?.takeIf { it.length in 1..12 && it.all { ch -> ch in '0'..'9' } }?.let { "av$it" }
            ?: return null
        val query = ArrayList<String>(2)
        if (ref.page > 1) query += "p=${ref.page}"
        ref.startSec?.takeIf { it > 0 }?.let { query += "t=$it" }
        val suffix = if (query.isEmpty()) "" else "?${query.joinToString("&")}"
        return "https://www.bilibili.com/video/$id/$suffix"
    }

    fun searchUrl(keyword: String): String {
        val encoded = URLEncoder.encode(keyword.trim(), "UTF-8")
        return "https://m.bilibili.com/search?keyword=$encoded"
    }

    /** 仅允许常规 HTTP(S) 页面在 WebView 内加载，拦截 bilibili://、intent:// 等唤起外部应用协议。 */
    fun isAllowedNavigationUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.trim().lowercase()
        return lower.startsWith("https://") || lower.startsWith("http://")
    }

    /** 只识别实际的 B 站桌面视频页，视频 ID 以路径为准。 */
    fun desktopVideoRef(url: String?): BilibiliVideoRef? {
        val uri = url?.let { runCatching { URI(it) }.getOrNull() } ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true) ||
            !uri.host.equals("www.bilibili.com", ignoreCase = true) ||
            uri.userInfo != null || (uri.port != -1 && uri.port != 443)
        ) return null
        val id = DESKTOP_VIDEO_PATH.matchEntire(uri.rawPath.orEmpty())?.groupValues?.get(1) ?: return null
        val params = parseQueryParams(url)
        return BilibiliVideoRef(
            bvid = normalizeBvid(id),
            aid = if (id.startsWith("av", ignoreCase = true)) id.drop(2) else null,
            page = params["p"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1,
            startSec = parseStartSeconds(params["t"]),
        )
    }

    fun cleanTitle(rawTitle: String?, fallbackRef: BilibiliVideoRef? = null): String {
        val cleaned = rawTitle.orEmpty()
            .trim()
            .removeSuffix("_哔哩哔哩_bilibili")
            .removeSuffix("-哔哩哔哩")
            .removeSuffix("_bilibili")
            .removeSuffix(" - 哔哩哔哩")
            .trim()
        val isGenericEmbedTitle = cleaned.startsWith("External Player", ignoreCase = true) ||
            cleaned.contains("嵌入式外链播放器")
        return when {
            cleaned.isNotEmpty() && !isGenericEmbedTitle && !cleaned.startsWith("http", ignoreCase = true) -> cleaned
            fallbackRef?.displayId?.isNotEmpty() == true -> fallbackRef.displayId
            else -> "Bilibili"
        }
    }

    private fun normalizeBvid(candidate: String): String? {
        val clean = candidate.trim()
        if (!BVID_REGEX.matches(clean)) return null
        return "BV" + clean.substring(2)
    }

    private fun isShortHost(url: String): Boolean {
        val afterScheme = url.substringAfter("://", url)
        val host = afterScheme.substringBefore('/').substringBefore('?').lowercase()
        return host == "b23.tv" || host.endsWith(".b23.tv") ||
            host == "bili2233.cn" || host.endsWith(".bili2233.cn")
    }

    private fun trimUrlPunctuation(url: String): String =
        url.trimEnd('.', ',', ';', '!', '?', ')', ']', '}', '）', '】', '》', '。', '，', '"', '\'')

    private fun parseQueryParams(raw: String): Map<String, String> {
        val queryIndex = raw.indexOf('?')
        if (queryIndex < 0) return emptyMap()
        val afterQuery = raw.substring(queryIndex + 1).substringBefore('#').substringBefore(' ')
        if (afterQuery.isEmpty()) return emptyMap()
        val out = LinkedHashMap<String, String>()
        afterQuery.split('&').forEach { pair ->
            val eq = pair.indexOf('=')
            if (eq > 0 && eq < pair.length - 1) {
                val key = pair.substring(0, eq).lowercase()
                val value = pair.substring(eq + 1)
                if (key.isNotEmpty()) out[key] = value
            }
        }
        return out
    }

    private fun parseStartSeconds(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        val clean = raw.trim().lowercase()
        clean.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { return it.roundToInt().takeIf { sec -> sec > 0 } }
        val hms = Regex("""(?:(\d+)h)?(?:(\d+)m)?(?:(\d+)s)?""").matchEntire(clean) ?: return null
        val h = hms.groupValues[1].toIntOrNull() ?: 0
        val m = hms.groupValues[2].toIntOrNull() ?: 0
        val s = hms.groupValues[3].toIntOrNull() ?: 0
        val total = h * 3600 + m * 60 + s
        return total.takeIf { it > 0 }
    }
}

/** 悬浮窗在容器内的像素几何。 */
data class BilibiliWindowBounds(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
)

/** 支持拖拽缩放的边与角。 */
enum class BilibiliResizeHandle {
    LEFT,
    RIGHT,
    BOTTOM,
    BOTTOM_LEFT,
    BOTTOM_RIGHT,
}

/**
 * 悬浮窗拖拽、缩放与边界钳制的纯数学实现。
 * 所有拖拽缩放均锁定对侧基准边，拖过最小尺寸时不会误推窗体平移。
 */
object BilibiliWindowGeometry {

    fun defaultBounds(
        containerWidth: Float,
        containerHeight: Float,
        minTop: Float,
        margin: Float,
        preferredWidth: Float,
        chromeHeight: Float,
        minWidth: Float,
        minHeight: Float,
        initialTopOffset: Float = 0f,
    ): BilibiliWindowBounds {
        val availW = (containerWidth - margin * 2f).coerceAtLeast(1f)
        val availH = (containerHeight - minTop - margin).coerceAtLeast(1f)
        val targetW = min(preferredWidth, availW * 0.56f).coerceIn(min(minWidth, availW), availW)
        val targetH = (targetW * 9f / 16f + chromeHeight).coerceIn(min(minHeight, availH), availH)
        val x = containerWidth - targetW - margin
        val y = minTop + margin + initialTopOffset.coerceAtLeast(0f)
        return clamp(
            bounds = BilibiliWindowBounds(x, y, targetW, targetH),
            containerWidth = containerWidth,
            containerHeight = containerHeight,
            minTop = minTop,
            margin = margin,
            minWidth = minWidth,
            minHeight = minHeight,
        )
    }

    fun clamp(
        bounds: BilibiliWindowBounds,
        containerWidth: Float,
        containerHeight: Float,
        minTop: Float,
        margin: Float,
        minWidth: Float,
        minHeight: Float,
    ): BilibiliWindowBounds {
        if (containerWidth <= 0f || containerHeight <= 0f) return bounds
        val availW = (containerWidth - margin * 2f).coerceAtLeast(1f)
        val availH = (containerHeight - minTop - margin).coerceAtLeast(1f)
        val effMinW = min(minWidth, availW)
        val effMinH = min(minHeight, availH)
        val w = bounds.width.coerceIn(effMinW, availW)
        val h = bounds.height.coerceIn(effMinH, availH)
        val maxX = max(margin, containerWidth - margin - w)
        val maxY = max(minTop, containerHeight - margin - h)
        val x = bounds.x.coerceIn(margin, maxX)
        val y = bounds.y.coerceIn(minTop, maxY)
        return BilibiliWindowBounds(x = x, y = y, width = w, height = h)
    }

    fun drag(
        bounds: BilibiliWindowBounds,
        dx: Float,
        dy: Float,
        containerWidth: Float,
        containerHeight: Float,
        minTop: Float,
        margin: Float,
        minWidth: Float,
        minHeight: Float,
    ): BilibiliWindowBounds = clamp(
        bounds = bounds.copy(x = bounds.x + dx, y = bounds.y + dy),
        containerWidth = containerWidth,
        containerHeight = containerHeight,
        minTop = minTop,
        margin = margin,
        minWidth = minWidth,
        minHeight = minHeight,
    )

    fun resize(
        bounds: BilibiliWindowBounds,
        handle: BilibiliResizeHandle,
        dx: Float,
        dy: Float,
        containerWidth: Float,
        containerHeight: Float,
        minTop: Float,
        margin: Float,
        minWidth: Float,
        minHeight: Float,
    ): BilibiliWindowBounds {
        val availW = (containerWidth - margin * 2f).coerceAtLeast(1f)
        val availH = (containerHeight - minTop - margin).coerceAtLeast(1f)
        val effMinW = min(minWidth, availW)
        val effMinH = min(minHeight, availH)

        var x = bounds.x
        val y = bounds.y
        var w = bounds.width
        var h = bounds.height

        val rightAnchor = bounds.x + bounds.width
        val maxRight = containerWidth - margin
        val maxBottom = containerHeight - margin

        when (handle) {
            BilibiliResizeHandle.LEFT -> {
                val maxLeft = (rightAnchor - effMinW).coerceAtLeast(margin)
                x = (bounds.x + dx).coerceIn(margin, maxLeft)
                w = (rightAnchor - x).coerceAtLeast(effMinW)
            }
            BilibiliResizeHandle.RIGHT -> {
                val maxW = (maxRight - bounds.x).coerceAtLeast(effMinW)
                w = (bounds.width + dx).coerceIn(effMinW, maxW)
            }
            BilibiliResizeHandle.BOTTOM -> {
                val maxH = (maxBottom - bounds.y).coerceAtLeast(effMinH)
                h = (bounds.height + dy).coerceIn(effMinH, maxH)
            }
            BilibiliResizeHandle.BOTTOM_LEFT -> {
                val maxLeft = (rightAnchor - effMinW).coerceAtLeast(margin)
                x = (bounds.x + dx).coerceIn(margin, maxLeft)
                w = (rightAnchor - x).coerceAtLeast(effMinW)
                val maxH = (maxBottom - bounds.y).coerceAtLeast(effMinH)
                h = (bounds.height + dy).coerceIn(effMinH, maxH)
            }
            BilibiliResizeHandle.BOTTOM_RIGHT -> {
                val maxW = (maxRight - bounds.x).coerceAtLeast(effMinW)
                val maxH = (maxBottom - bounds.y).coerceAtLeast(effMinH)
                w = (bounds.width + dx).coerceIn(effMinW, maxW)
                h = (bounds.height + dy).coerceIn(effMinH, maxH)
            }
        }

        return clamp(
            bounds = BilibiliWindowBounds(x = x, y = y, width = w, height = h),
            containerWidth = containerWidth,
            containerHeight = containerHeight,
            minTop = minTop,
            margin = margin,
            minWidth = minWidth,
            minHeight = minHeight,
        )
    }
}

/** 归一化裁剪框（相对捕获帧 0..1）。 */
data class NormalizedCropRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)

    fun isValidInView(viewWidth: Float, viewHeight: Float, minSidePx: Float = 24f): Boolean =
        width * viewWidth >= minSidePx && height * viewHeight >= minSidePx

    fun toPixelRect(bitmapWidth: Int, bitmapHeight: Int): CropPixelRect {
        require(bitmapWidth > 0 && bitmapHeight > 0) { "位图尺寸必须为正" }
        val l = (left * bitmapWidth).roundToInt().coerceIn(0, bitmapWidth - 1)
        val t = (top * bitmapHeight).roundToInt().coerceIn(0, bitmapHeight - 1)
        val r = (right * bitmapWidth).roundToInt().coerceIn(l + 1, bitmapWidth)
        val b = (bottom * bitmapHeight).roundToInt().coerceIn(t + 1, bitmapHeight)
        return CropPixelRect(left = l, top = t, width = r - l, height = b - t)
    }

    companion object {
        fun fullFrame(): NormalizedCropRect = NormalizedCropRect(0f, 0f, 1f, 1f)

        fun fromDrag(
            startX: Float,
            startY: Float,
            endX: Float,
            endY: Float,
            viewWidth: Float,
            viewHeight: Float,
        ): NormalizedCropRect? {
            if (viewWidth <= 0f || viewHeight <= 0f) return null
            val l = (min(startX, endX) / viewWidth).coerceIn(0f, 1f)
            val t = (min(startY, endY) / viewHeight).coerceIn(0f, 1f)
            val r = (max(startX, endX) / viewWidth).coerceIn(0f, 1f)
            val b = (max(startY, endY) / viewHeight).coerceIn(0f, 1f)
            return NormalizedCropRect(l, t, r, b)
        }

        fun nearestCorner(
            rect: NormalizedCropRect,
            xPx: Float,
            yPx: Float,
            viewWidth: Float,
            viewHeight: Float,
            tolerancePx: Float,
        ): Int? {
            val l = rect.left * viewWidth
            val t = rect.top * viewHeight
            val r = rect.right * viewWidth
            val b = rect.bottom * viewHeight
            var best: Int? = null
            var bestDist = Float.MAX_VALUE
            listOf(0 to (l to t), 1 to (r to t), 2 to (l to b), 3 to (r to b)).forEach { (idx, pt) ->
                val d = abs(xPx - pt.first) + abs(yPx - pt.second)
                if (d < tolerancePx && d < bestDist) {
                    bestDist = d
                    best = idx
                }
            }
            return best
        }

        fun adjustCorner(
            rect: NormalizedCropRect,
            corner: Int,
            xPx: Float,
            yPx: Float,
            viewWidth: Float,
            viewHeight: Float,
            minSidePx: Float = 24f,
        ): NormalizedCropRect {
            if (viewWidth <= 0f || viewHeight <= 0f) return rect
            val nx = (xPx / viewWidth).coerceIn(0f, 1f)
            val ny = (yPx / viewHeight).coerceIn(0f, 1f)
            val minW = (minSidePx / viewWidth).coerceAtMost(1f)
            val minH = (minSidePx / viewHeight).coerceAtMost(1f)
            return when (corner) {
                0 -> NormalizedCropRect(
                    left = nx.coerceAtMost(rect.right - minW).coerceAtLeast(0f),
                    top = ny.coerceAtMost(rect.bottom - minH).coerceAtLeast(0f),
                    right = rect.right,
                    bottom = rect.bottom,
                )
                1 -> NormalizedCropRect(
                    left = rect.left,
                    top = ny.coerceAtMost(rect.bottom - minH).coerceAtLeast(0f),
                    right = nx.coerceAtLeast(rect.left + minW).coerceAtMost(1f),
                    bottom = rect.bottom,
                )
                2 -> NormalizedCropRect(
                    left = nx.coerceAtMost(rect.right - minW).coerceAtLeast(0f),
                    top = rect.top,
                    right = rect.right,
                    bottom = ny.coerceAtLeast(rect.top + minH).coerceAtMost(1f),
                )
                else -> NormalizedCropRect(
                    left = rect.left,
                    top = rect.top,
                    right = nx.coerceAtLeast(rect.left + minW).coerceAtMost(1f),
                    bottom = ny.coerceAtLeast(rect.top + minH).coerceAtMost(1f),
                )
            }
        }

        fun moveBy(
            rect: NormalizedCropRect,
            dxPx: Float,
            dyPx: Float,
            viewWidth: Float,
            viewHeight: Float,
        ): NormalizedCropRect {
            if (viewWidth <= 0f || viewHeight <= 0f) return rect
            val w = rect.width
            val h = rect.height
            val nl = (rect.left + dxPx / viewWidth).coerceIn(0f, (1f - w).coerceAtLeast(0f))
            val nt = (rect.top + dyPx / viewHeight).coerceIn(0f, (1f - h).coerceAtLeast(0f))
            return NormalizedCropRect(nl, nt, (nl + w).coerceAtMost(1f), (nt + h).coerceAtMost(1f))
        }
    }
}

data class CropPixelRect(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
)
