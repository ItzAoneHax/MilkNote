package com.milknote.app.ui.agent

import com.milknote.app.agent.LearningAttempt
import com.milknote.app.agent.LearningScore
import com.milknote.app.agent.LearningState
import java.util.Locale

/**
 * `milkstats` 学情报告 DSL。
 *
 * 正文不写分数:App 从 LearningStore 读取最近一次/多次 attempt,生成
 * 大分数卡、较上次变化、逐题网格、题型统计、模块正确率、趋势与薄弱点。
 * 没有记录时只显示空态,绝不生成假数据。
 */
object StatsDsl {

    fun parse(
        source: String,
        fallbackTitle: String? = null,
        courseHint: String? = null,
        quizHint: String? = null,
        showHint: String? = null,
    ): StatsDocument {
        val issues = ArrayList<StatsIssue>()
        var courseId = courseHint?.trim()?.takeIf { it.isNotEmpty() } ?: "default"
        var quizId = quizHint?.trim().orEmpty()
        var show = parseShow(showHint, issues, 1)

        source.split('\n').forEachIndexed { index, raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
            val pair = DslAttrs.keyValue(line)
            if (pair == null) {
                issues.add(StatsIssue(index + 1, StatsSeverity.WARNING, "未识别的行:$line"))
                return@forEachIndexed
            }
            when (pair.first) {
                "course" -> courseId = pair.second
                "quiz" -> quizId = pair.second
                "show" -> show = parseShow(pair.second, issues, index + 1)
                else -> issues.add(
                    StatsIssue(index + 1, StatsSeverity.WARNING, "未知属性 ${pair.first},已忽略"),
                )
            }
        }

        if (quizId.isEmpty()) {
            issues.add(StatsIssue(1, StatsSeverity.WARNING, "未指定 quiz,报告将使用最近一次作答"))
        }
        return StatsDocument(
            title = fallbackTitle?.trim()?.takeIf { it.isNotEmpty() } ?: "学情报告",
            courseId = courseId,
            quizId = quizId,
            show = show,
            issues = issues,
        )
    }

    fun build(document: StatsDocument, state: LearningState?): StatsReport {
        val attempts = state?.attempts.orEmpty()
            .filter { document.quizId.isBlank() || it.quizId == document.quizId }
            .takeLast(MAX_TREND)
        val latest = attempts.lastOrNull()
        if (latest == null) {
            return StatsReport(
                title = document.title,
                courseId = document.courseId,
                quizId = document.quizId,
                hasData = false,
            )
        }
        val previous = attempts.dropLast(1).lastOrNull()
        val modules = latest.modules.map { (name, score) -> score.toModule(name) }
        val types = latest.types.map { (name, score) -> score.toType(name) }
        val grid = buildGrid(latest)
        val trend = attempts.mapIndexed { index, attempt ->
            ChartPoint(
                label = "第${index + 1}次",
                value = if (attempt.maxScore > 0) {
                    attempt.score * 100f / attempt.maxScore
                } else {
                    0f
                },
            )
        }
        val weak = modules
            .filter { it.total > 0 && it.accuracy < WEAK_THRESHOLD }
            .sortedBy { it.accuracy }
            .take(3)
        val percent = if (latest.maxScore > 0) latest.score * 100 / latest.maxScore else 0
        val advice = buildString {
            append(
                when {
                    percent >= 90 -> "整体掌握良好，可以进入下一阶段。"
                    percent >= 70 -> "基础掌握，建议针对薄弱模块做专项练习。"
                    else -> "建议先回顾基础概念，再做一次整卷。"
                },
            )
            if (weak.isNotEmpty()) {
                append(" 优先复习：")
                append(weak.joinToString("、") { it.name })
                append('。')
            }
        }
        return StatsReport(
            title = document.title,
            courseId = document.courseId,
            quizId = document.quizId,
            hasData = true,
            score = latest.score,
            maxScore = latest.maxScore,
            delta = previous?.let { latest.score - it.score },
            questionCount = latest.questionCount.coerceAtLeast(grid.size),
            grid = grid,
            types = types,
            modules = modules,
            weakModules = weak,
            trend = trend,
            attempts = attempts.size,
            latestAt = latest.at,
            advice = advice,
        )
    }

    private fun buildGrid(attempt: LearningAttempt): List<StatsGridCell> {
        val count = attempt.questionCount.coerceAtLeast(
            maxOf(
                attempt.wrong.maxOrNull() ?: 0,
                attempt.unanswered.maxOrNull() ?: 0,
            ),
        )
        if (count <= 0) return emptyList()
        val wrong = attempt.wrong.toSet()
        val unanswered = attempt.unanswered.toSet()
        return (1..count).map { number ->
            StatsGridCell(
                number = number,
                state = when (number) {
                    in wrong -> StatsGridState.WRONG
                    in unanswered -> StatsGridState.UNANSWERED
                    else -> StatsGridState.CORRECT
                },
            )
        }
    }

    private fun parseShow(
        raw: String?,
        issues: MutableList<StatsIssue>,
        line: Int,
    ): Set<StatsSection> {
        if (raw.isNullOrBlank()) return StatsSection.entries.toSet()
        val out = LinkedHashSet<StatsSection>()
        raw.split(',', '，', ' ', '|').map { it.trim() }.filter { it.isNotEmpty() }.forEach { token ->
            when (token.lowercase(Locale.ROOT)) {
                "score", "分数", "得分" -> out.add(StatsSection.SCORE)
                "grid", "逐题", "网格" -> out.add(StatsSection.GRID)
                "types", "题型" -> out.add(StatsSection.TYPES)
                "modules", "模块", "正确率" -> out.add(StatsSection.MODULES)
                "trend", "趋势" -> out.add(StatsSection.TREND)
                "weakness", "weak", "薄弱", "薄弱点" -> out.add(StatsSection.WEAKNESS)
                else -> issues.add(StatsIssue(line, StatsSeverity.WARNING, "未知展示项「$token」"))
            }
        }
        return if (out.isEmpty()) StatsSection.entries.toSet() else out
    }

    private fun LearningScore.toModule(name: String) = StatsModule(
        name = name,
        correct = correct,
        total = total,
    )

    private fun LearningScore.toType(name: String) = StatsType(
        name = name,
        correct = correct,
        total = total,
    )

    private const val MAX_TREND = 12
    private const val WEAK_THRESHOLD = 0.6f
}

enum class StatsSection { SCORE, GRID, TYPES, MODULES, TREND, WEAKNESS }

enum class StatsSeverity { ERROR, WARNING }

data class StatsIssue(
    val line: Int,
    val severity: StatsSeverity,
    val message: String,
) {
    override fun toString(): String = buildString {
        append("第 ").append(line.coerceAtLeast(1)).append(" 行 · ")
        append(if (severity == StatsSeverity.ERROR) "错误" else "警告")
        append(":").append(message)
    }
}

data class StatsDocument(
    val title: String,
    val courseId: String,
    val quizId: String,
    val show: Set<StatsSection>,
    val issues: List<StatsIssue>,
)

enum class StatsGridState { CORRECT, WRONG, UNANSWERED }

data class StatsGridCell(
    val number: Int,
    val state: StatsGridState,
)

data class StatsModule(
    val name: String,
    val correct: Int,
    val total: Int,
) {
    val accuracy: Float get() = if (total <= 0) 0f else correct.toFloat() / total
}

data class StatsType(
    val name: String,
    val correct: Int,
    val total: Int,
) {
    val accuracy: Float get() = if (total <= 0) 0f else correct.toFloat() / total
}

data class StatsReport(
    val title: String,
    val courseId: String,
    val quizId: String,
    val hasData: Boolean,
    val score: Int = 0,
    val maxScore: Int = 0,
    val delta: Int? = null,
    val questionCount: Int = 0,
    val grid: List<StatsGridCell> = emptyList(),
    val types: List<StatsType> = emptyList(),
    val modules: List<StatsModule> = emptyList(),
    val weakModules: List<StatsModule> = emptyList(),
    val trend: List<ChartPoint> = emptyList(),
    val attempts: Int = 0,
    val latestAt: Long = 0L,
    val advice: String = "",
)
