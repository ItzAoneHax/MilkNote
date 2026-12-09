package com.milknote.app.diagram

import com.milknote.agent.DiagramValidation
import com.milknote.agent.MiniSvgSanitizer

/**
 * 示意图预览管线:校验 → 渲染 → 内存缓存。
 * 缓存 key = 原始 SVG + 风格 + 长边;卡片用 produceState 在后台调用,
 * 重组/滚动不会重复渲染,同一消息里重复出现的图也直接命中。
 */
object DiagramPreview {

    const val PREVIEW_LONG_EDGE_PX = 1200
    private const val MAX_CACHE = 16

    private val cache = object : LinkedHashMap<String, DiagramPreviewResult>(MAX_CACHE, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, DiagramPreviewResult>?,
        ): Boolean = size > MAX_CACHE
    }

    fun load(
        svg: String,
        style: String? = null,
        longEdgePx: Int = PREVIEW_LONG_EDGE_PX,
    ): DiagramPreviewResult {
        val normalizedStyle = if (style.equals("ink", ignoreCase = true)) "ink" else "print"
        val key = DiagramAsset.sha256("$normalizedStyle\u0000$longEdgePx\u0000$svg".toByteArray())
        synchronized(cache) { cache[key]?.let { return it } }

        val validation = MiniSvgSanitizer.sanitize(svg)
        val result = if (!validation.ok) {
            DiagramPreviewResult(validation, error = validation.errors.firstOrNull()?.toString())
        } else {
            runCatching {
                MiniSvgRenderer.render(validation.document!!, normalizedStyle, longEdgePx)
            }.fold(
                onSuccess = { DiagramPreviewResult(validation, it) },
                onFailure = {
                    DiagramPreviewResult(
                        validation,
                        error = "渲染失败:${it.message ?: it::class.simpleName}",
                    )
                },
            )
        }
        synchronized(cache) { cache[key] = result }
        return result
    }

    fun clear() {
        synchronized(cache) { cache.clear() }
    }
}

data class DiagramPreviewResult(
    val validation: DiagramValidation,
    val rendered: RenderedDiagram? = null,
    val error: String? = null,
) {
    val ok: Boolean get() = rendered != null && error == null
}
