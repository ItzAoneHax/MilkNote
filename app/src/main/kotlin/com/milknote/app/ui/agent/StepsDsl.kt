package com.milknote.app.ui.agent

import java.util.Locale

/**
 * `milksteps` 分步演示 DSL。
 *
 * 每一帧是 `::: step 标题` … `:::` 的一个块,块内必须恰好一个 `<svg>`。
 * 解析只做结构与 SVG 抽取;安全校验/渲染由卡片复用 MiniSvgSanitizer + MiniSvgRenderer,
 * 一帧失败不影响其余帧。
 */
object StepsDsl {

    fun parse(source: String, fallbackTitle: String? = null): StepsDocument {
        val title = fallbackTitle?.trim()?.takeIf { it.isNotEmpty() } ?: "分步演示"
        val lines = source.split('\n')
        val frames = ArrayList<StepsFrame>()
        val issues = ArrayList<StepsIssue>()
        val body = ArrayList<String>()
        var frameTitle: String? = null
        var frameLine = 0
        var closed = false

        fun flush() {
            if (frameTitle == null) {
                body.clear()
                return
            }
            val index = frames.size + 1
            val (svg, error) = extractSvg(body)
            if (error != null) {
                issues.add(StepsIssue(frameLine, StepsSeverity.ERROR, "第 $index 帧:$error"))
            } else if (!closed) {
                issues.add(StepsIssue(frameLine, StepsSeverity.WARNING, "第 $index 帧缺少收尾 :::,已按当前内容渲染"))
            }
            frames.add(
                StepsFrame(
                    index = index,
                    title = frameTitle?.takeIf { it.isNotBlank() } ?: "第 $index 步",
                    svg = svg,
                    line = frameLine,
                    error = error,
                ),
            )
            body.clear()
            frameTitle = null
            frameLine = 0
            closed = false
        }

        lines.forEachIndexed { index, raw ->
            val line = raw.trim()
            val opening = stepPattern.matchEntire(line)
            if (opening != null) {
                if (frameTitle != null) {
                    // 上一帧没写收尾就直接开始下一帧:旧帧仍保留,记 warning
                    closed = false
                    flush()
                }
                frameTitle = opening.groupValues[1].trim().ifEmpty { "第 ${frames.size + 1} 步" }
                frameLine = index + 1
                closed = false
                return@forEachIndexed
            }
            if (frameTitle != null) {
                if (line == ":::") {
                    closed = true
                    flush()
                } else {
                    body.add(raw)
                }
            }
        }
        if (frameTitle != null) flush()

        if (frames.isEmpty()) {
            issues.add(StepsIssue(1, StepsSeverity.ERROR, "没有找到 ::: step 分步帧"))
        }
        if (frames.isNotEmpty() && frames.all { it.error != null }) {
            issues.add(StepsIssue(1, StepsSeverity.ERROR, "全部分步帧都没有可渲染的 SVG"))
        }

        return StepsDocument(title = title, frames = frames, issues = issues)
    }

    private val stepPattern = Regex("^:::[ \\t]*step\\b[ \\t]*(.*)$", RegexOption.IGNORE_CASE)
    private val svgPattern = Regex("<svg\\b[^>]*/>|<svg\\b[^>]*>[\\s\\S]*?</svg>", RegexOption.IGNORE_CASE)

    private fun extractSvg(lines: List<String>): Pair<String, String?> {
        val text = lines.joinToString("\n").trim()
        if (text.isEmpty()) return "" to "缺少 <svg>"
        val matches = svgPattern.findAll(text).toList()
        if (matches.isEmpty()) return text to "缺少 <svg>"
        if (matches.size > 1) return text to "一帧只能包含一个 <svg>,当前有 ${matches.size} 个"
        val svg = matches.single().value.trim()
        if (!svg.lowercase(Locale.ROOT).startsWith("<svg")) return text to "SVG 结构不完整"
        return svg to null
    }
}

enum class StepsSeverity { ERROR, WARNING }

data class StepsIssue(
    val line: Int,
    val severity: StepsSeverity,
    val message: String,
) {
    override fun toString(): String = buildString {
        append("第 ").append(line.coerceAtLeast(1)).append(" 行 · ")
        append(if (severity == StepsSeverity.ERROR) "错误" else "警告")
        append(":").append(message)
    }
}

data class StepsFrame(
    val index: Int,
    val title: String,
    val svg: String,
    val line: Int,
    val error: String? = null,
)

data class StepsDocument(
    val title: String,
    val frames: List<StepsFrame>,
    val issues: List<StepsIssue>,
) {
    val renderableCount: Int get() = frames.count { it.error == null }
    val hasError: Boolean get() = issues.any { it.severity == StepsSeverity.ERROR }
    val allFailed: Boolean get() = frames.isNotEmpty() && frames.all { it.error != null }
}
