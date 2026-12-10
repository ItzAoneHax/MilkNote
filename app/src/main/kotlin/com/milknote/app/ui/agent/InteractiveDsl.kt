package com.milknote.app.ui.agent

import com.milknote.agent.FunctionGraph
import com.milknote.agent.FunctionGraphCurve
import com.milknote.agent.FunctionGraphSampler
import com.milknote.agent.FunctionGraphSpec
import com.milknote.agent.GraphSamplePoint
import com.milknote.agent.GraphViewport
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.pow

/**
 * `milkinteractive` 参数化实验 DSL。
 *
 * 只允许 App 内置模板:模型选模板 + 参数,不能写 JS/HTML/任意表达式。
 * 所有数值计算在 Kotlin 内完成;UI 只更新参数/步骤并重新调用 [InteractiveEngine.build]。
 * 参数错误返回可读 [InteractiveResult.Invalid],不崩溃、不落纸。
 */
object InteractiveDsl {

    fun parse(
        source: String,
        typeHint: String? = null,
        titleHint: String? = null,
        headerParams: Map<String, String> = emptyMap(),
    ): InteractiveDocument {
        val issues = ArrayList<InteractiveIssue>()
        val params = LinkedHashMap<String, String>()
        headerParams.forEach { (key, value) ->
            if (key != "type" && key != "title") params[key.lowercase(Locale.ROOT)] = value
        }
        source.split('\n').forEachIndexed { index, raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
            val pair = DslAttrs.keyValue(line)
                ?: line.split('=', limit = 2).takeIf { it.size == 2 }?.let {
                    it[0].trim().lowercase(Locale.ROOT) to it[1].trim()
                }
            if (pair == null) {
                issues.add(
                    InteractiveIssue(index + 1, InteractiveSeverity.WARNING, "未识别的参数行:$line"),
                )
                return@forEachIndexed
            }
            params[pair.first.lowercase(Locale.ROOT)] = pair.second
        }
        val type = typeHint?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (type.isEmpty()) {
            issues.add(InteractiveIssue(1, InteractiveSeverity.ERROR, "缺少 type 属性"))
        }
        val title = titleHint?.trim()?.takeIf { it.isNotEmpty() }
            ?: InteractiveType.from(type)?.label
            ?: "交互实验"
        return InteractiveDocument(
            type = type,
            title = title,
            params = params,
            issues = issues,
        )
    }
}

enum class InteractiveSeverity { ERROR, WARNING }

data class InteractiveIssue(
    val line: Int,
    val severity: InteractiveSeverity,
    val message: String,
) {
    override fun toString(): String = buildString {
        append("第 ").append(line.coerceAtLeast(1)).append(" 行 · ")
        append(if (severity == InteractiveSeverity.ERROR) "错误" else "警告")
        append(":").append(message)
    }
}

data class InteractiveDocument(
    val type: String,
    val title: String,
    val params: Map<String, String>,
    val issues: List<InteractiveIssue>,
)

enum class InteractiveType(val id: String, val label: String) {
    MAPPING("mapping", "映射实验"),
    REAL_LINE("real_line", "实数轴映射"),
    NATURAL_NUMBERS("natural_numbers", "自然数构造"),
    POWERSET("powerset", "幂集实验"),
    STARS_BARS("stars_bars", "隔板法实验"),
    PIGEONHOLE("pigeonhole", "鸽笼原理"),
    TRIPLE_INTERSECTION("triple_intersection", "三集合容斥"),
    ENUMERATION("enumeration", "有理数枚举"),
    CANTOR("cantor", "对角线论证"),
    PERMUTATION("permutation", "排列组合"),
    BIJECTION("bijection", "双射判断"),
    ;

    companion object {
        fun from(raw: String): InteractiveType? =
            entries.firstOrNull { it.id == raw.lowercase(Locale.ROOT) }
    }
}

sealed interface InteractiveResult {
    data class Ready(val model: InteractiveModel) : InteractiveResult
    data class Invalid(val errors: List<String>) : InteractiveResult
}

sealed interface InteractiveModel {
    val type: InteractiveType
    val title: String
}

data class MappingModel(
    override val title: String,
    val target: String,
    val targetLabel: String,
    val limit: Int,
    val index: Int,
    val pairs: List<Pair<Int, Int>>,
) : InteractiveModel {
    override val type: InteractiveType get() = InteractiveType.MAPPING
    val current: Pair<Int, Int> get() = pairs[index.coerceIn(0, pairs.lastIndex)]
}

data class RealLineModel(
    override val title: String,
    val expression: String,
    val normalized: String,
    val xMin: Double,
    val xMax: Double,
    val yMin: Double,
    val yMax: Double,
    val segments: List<List<GraphSamplePoint>>,
    val x: Double,
    val y: Double?,
) : InteractiveModel {
    override val type: InteractiveType get() = InteractiveType.REAL_LINE
}

data class NaturalNumbersModel(
    override val title: String,
    val max: Int,
    val current: Int,
) : InteractiveModel {
    override val type: InteractiveType get() = InteractiveType.NATURAL_NUMBERS
    val directElements: List<Int> get() = (0 until current).toList()
    val cardinality: Int get() = current
    val nested: String get() = NaturalNumberNesting.of(current)
}

data class PowerSetModel(
    override val title: String,
    val items: List<String>,
    val selected: Set<String>,
) : InteractiveModel {
    override val type: InteractiveType get() = InteractiveType.POWERSET
    val subset: List<String> get() = items.filter { it in selected }
    val code: String get() = items.joinToString("") { if (it in selected) "1" else "0" }
    val size: Int get() = 1 shl items.size
}

data class StarsBarsModel(
    override val title: String,
    val stars: Int,
    val bars: Int,
    val labels: List<String>,
    val cuts: List<Int>,
) : InteractiveModel {
    override val type: InteractiveType get() = InteractiveType.STARS_BARS
    val counts: List<Int> get() {
        val sorted = cuts.sorted().map { it.coerceIn(0, stars) }
        var previous = 0
        val out = ArrayList<Int>()
        sorted.forEach { cut ->
            out.add((cut - previous).coerceAtLeast(0))
            previous = cut
        }
        out.add((stars - previous).coerceAtLeast(0))
        return out
    }

    val ways: Long get() = InteractiveMath.comb(stars + bars, bars)
}

data class PigeonholeModel(
    override val title: String,
    val pigeons: Int,
    val holes: Int,
    val placed: Int,
) : InteractiveModel {
    override val type: InteractiveType get() = InteractiveType.PIGEONHOLE
    val holeCounts: List<Int> get() {
        val counts = IntArray(holes)
        repeat(placed.coerceIn(0, pigeons)) { index -> counts[index % holes]++ }
        return counts.toList()
    }

    val maxPerHole: Int get() = holeCounts.maxOrNull() ?: 0
    val ceiling: Int get() = ceil(pigeons.toDouble() / holes).toInt()
}

data class TripleIntersectionModel(
    override val title: String,
    val a: Int,
    val b: Int,
    val c: Int,
    val ab: Int,
    val ac: Int,
    val bc: Int,
    val abc: Int,
    val step: Int,
) : InteractiveModel {
    override val type: InteractiveType get() = InteractiveType.TRIPLE_INTERSECTION
    val onlyA: Int get() = a - ab - ac + abc
    val onlyB: Int get() = b - ab - bc + abc
    val onlyC: Int get() = c - ac - bc + abc
    val onlyAB: Int get() = ab - abc
    val onlyAC: Int get() = ac - abc
    val onlyBC: Int get() = bc - abc
    val union: Int get() = a + b + c - ab - ac - bc + abc
    val currentLabel: String
        get() = when (step) {
            1 -> "只属于一个集合"
            2 -> "只属于两个集合"
            3 -> "三个集合的公共部分"
            else -> "并集"
        }
    val currentValue: Int
        get() = when (step) {
            1 -> onlyA + onlyB + onlyC
            2 -> onlyAB + onlyAC + onlyBC
            3 -> abc
            else -> union
        }
}

data class EnumerationModel(
    override val title: String,
    val limit: Int,
    val step: Int,
    val values: List<String>,
) : InteractiveModel {
    override val type: InteractiveType get() = InteractiveType.ENUMERATION
    val visible: List<String> get() = values.take(step.coerceIn(0, values.size))
}

data class CantorModel(
    override val title: String,
    val bits: String,
    val step: Int,
    val rows: List<String>,
) : InteractiveModel {
    override val type: InteractiveType get() = InteractiveType.CANTOR
    val diagonal: String
        get() = rows.mapIndexed { index, row -> row.getOrNull(index) ?: '0' }.joinToString("")
    val flipped: String
        get() = diagonal.map { if (it == '1') '0' else '1' }.joinToString("")
    val visibleRows: Int get() = step.coerceIn(0, rows.size)
}

data class PermutationModel(
    override val title: String,
    val n: Int,
    val r: Int,
    val ordered: Boolean,
    val repeat: Boolean,
) : InteractiveModel {
    override val type: InteractiveType get() = InteractiveType.PERMUTATION
    val count: Long
        get() = when {
            ordered && !repeat -> InteractiveMath.perm(n, r)
            ordered && repeat -> n.toDouble().pow(r).toLong()
            !ordered && !repeat -> InteractiveMath.comb(n, r)
            else -> InteractiveMath.comb(n + r - 1, r)
        }
    val formula: String
        get() = when {
            ordered && !repeat -> "P($n,$r) = $count"
            ordered && repeat -> "$n^$r = $count"
            !ordered && !repeat -> "C($n,$r) = $count"
            else -> "C(${n + r - 1},$r) = $count"
        }
    val modeLabel: String
        get() = when {
            ordered && !repeat -> "排列（不重复）"
            ordered -> "排列（可重复）"
            !repeat -> "组合（不重复）"
            else -> "组合（可重复）"
        }
}

data class BijectionModel(
    override val title: String,
    val domain: List<String>,
    val codomain: List<String>,
    val mapping: Map<String, String>,
) : InteractiveModel {
    override val type: InteractiveType get() = InteractiveType.BIJECTION
    val injective: Boolean get() = mapping.isNotEmpty() && mapping.values.toSet().size == mapping.size
    val surjective: Boolean
        get() = mapping.isNotEmpty() && codomain.isNotEmpty() && mapping.values.toSet().containsAll(codomain)
    val bijective: Boolean get() = injective && surjective
    val summary: String
        get() = when {
            mapping.isEmpty() -> "未提供映射"
            bijective -> "双射"
            injective && !surjective -> "单射，不是满射"
            !injective && surjective -> "满射，不是单射"
            else -> "既不是单射也不是满射"
        }
}

object InteractiveEngine {

    fun build(document: InteractiveDocument): InteractiveResult {
        val type = InteractiveType.from(document.type)
            ?: return InteractiveResult.Invalid(listOf("未知模板「${document.type}」"))
        val errors = ArrayList<String>()
        fun int(name: String, default: Int, min: Int, max: Int): Int {
            val raw = document.params[name] ?: return default
            val value = raw.toIntOrNull()
            if (value == null) {
                errors.add("$name 必须是整数")
                return default
            }
            if (value < min || value > max) {
                errors.add("$name 必须在 $min..$max")
                return value.coerceIn(min, max)
            }
            return value
        }

        fun double(name: String, default: Double): Double {
            val raw = document.params[name] ?: return default
            val value = raw.toDoubleOrNull()
            if (value == null || !value.isFinite()) {
                errors.add("$name 必须是有限数值")
                return default
            }
            return value
        }

        fun bool(name: String, default: Boolean): Boolean =
            when (document.params[name]?.lowercase(Locale.ROOT)) {
                null, "" -> default
                "1", "true", "yes", "on", "是" -> true
                "0", "false", "no", "off", "否" -> false
                else -> {
                    errors.add("$name 只能是 true/false")
                    default
                }
            }

        val title = document.title
        val model = when (type) {
            InteractiveType.MAPPING -> {
                val target = document.params["target"]?.lowercase(Locale.ROOT) ?: "square"
                if (target !in setOf("square", "even", "odd")) {
                    errors.add("target 只支持 square/even/odd")
                }
                val limit = int("limit", 5, 1, 12)
                val index = int("index", 0, 0, limit - 1)
                val pairs = (1..limit).map { n ->
                    n to when (target) {
                        "even" -> 2 * n
                        "odd" -> 2 * n - 1
                        else -> n * n
                    }
                }
                MappingModel(
                    title = title,
                    target = target,
                    targetLabel = when (target) {
                        "even" -> "正偶数"
                        "odd" -> "正奇数"
                        else -> "完全平方数"
                    },
                    limit = limit,
                    index = index,
                    pairs = pairs,
                )
            }

            InteractiveType.REAL_LINE -> {
                val expression = document.params["expr"]?.trim().orEmpty()
                val xMin = double("xmin", -6.0)
                val xMax = double("xmax", 6.0)
                val yMin = double("ymin", 0.0)
                val yMax = double("ymax", 1.0)
                if (expression.isEmpty()) errors.add("缺少 expr 属性")
                if (xMin >= xMax) errors.add("xMin 必须小于 xMax")
                if (yMin >= yMax) errors.add("yMin 必须小于 yMax")
                val normalized = if (expression.isEmpty()) "" else runCatching {
                    FunctionGraph.normalizeExpression(expression)
                }.getOrElse {
                    errors.add(it.message ?: "表达式不合法")
                    ""
                }
                val x = double("x", (xMin + xMax) / 2.0).coerceIn(xMin, xMax)
                val segments = if (normalized.isEmpty()) {
                    emptyList()
                } else {
                    runCatching {
                        val spec = FunctionGraphSpec(
                            curves = listOf(
                                FunctionGraphCurve(
                                    source = expression,
                                    expression = normalized,
                                    color = FunctionGraph.colorAt(0),
                                ),
                            ),
                            viewport = GraphViewport(xMin, xMax, yMin, yMax),
                        )
                        FunctionGraphSampler.segments(spec, curveIndex = 0, samples = 220)
                    }.getOrElse {
                        errors.add(it.message ?: "曲线采样失败")
                        emptyList()
                    }
                }
                RealLineModel(
                    title = title,
                    expression = expression,
                    normalized = normalized,
                    xMin = xMin,
                    xMax = xMax,
                    yMin = yMin,
                    yMax = yMax,
                    segments = segments,
                    x = x,
                    y = if (normalized.isEmpty()) null else {
                        FunctionGraphSampler.valueAt(normalized, x)
                    },
                )
            }

            InteractiveType.NATURAL_NUMBERS -> {
                val max = int("max", 5, 0, 8)
                val current = int("current", 0, 0, max)
                NaturalNumbersModel(title, max, current)
            }

            InteractiveType.POWERSET -> {
                val items = (document.params["items"] ?: "a,b,c")
                    .split(',', '，')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinct()
                if (items.isEmpty()) errors.add("items 不能为空")
                if (items.size > 8) errors.add("items 最多 8 个")
                val selected = (document.params["selected"] ?: "")
                    .split(',', '，')
                    .map { it.trim() }
                    .filter { it in items }
                    .toSet()
                PowerSetModel(title, items, selected)
            }

            InteractiveType.STARS_BARS -> {
                val stars = int("stars", 4, 0, 20)
                val bars = int("bars", 2, 1, 5)
                val labels = (document.params["labels"] ?: "")
                    .split(',', '，')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                val resolvedLabels = if (labels.size == bars + 1) labels else {
                    if (labels.isNotEmpty()) {
                        errors.add("labels 数量应为 ${bars + 1}")
                    }
                    List(bars + 1) { "类别${it + 1}" }
                }
                val cuts = (document.params["cuts"] ?: List(bars) { "0" }.joinToString(","))
                    .split(',', '，')
                    .mapNotNull { it.trim().toIntOrNull() }
                    .let { raw ->
                        if (raw.size != bars || raw.any { it < 0 || it > stars }) {
                            errors.add("cuts 需要 $bars 个 0..$stars 的整数")
                            List(bars) { 0 }
                        } else {
                            raw.sorted()
                        }
                    }
                StarsBarsModel(title, stars, bars, resolvedLabels, cuts)
            }

            InteractiveType.PIGEONHOLE -> {
                val pigeons = int("pigeons", 4, 1, 20)
                val holes = int("holes", 3, 1, 8)
                val placed = int("placed", 0, 0, pigeons)
                PigeonholeModel(title, pigeons, holes, placed)
            }

            InteractiveType.TRIPLE_INTERSECTION -> {
                val a = int("a", 20, 0, 100)
                val b = int("b", 18, 0, 100)
                val c = int("c", 16, 0, 100)
                val ab = int("ab", 5, 0, 100)
                val ac = int("ac", 4, 0, 100)
                val bc = int("bc", 3, 0, 100)
                val abc = int("abc", 2, 0, 100)
                if (ab < abc || ac < abc || bc < abc) {
                    errors.add("两两交集不能小于三集合交集")
                }
                if (ab + ac - abc > a || ab + bc - abc > b || ac + bc - abc > c) {
                    errors.add("交集超过单集合大小,参数不满足集合计数")
                }
                val step = int("step", 0, 0, 3)
                TripleIntersectionModel(title, a, b, c, ab, ac, bc, abc, step)
            }

            InteractiveType.ENUMERATION -> {
                val limit = int("limit", 12, 1, 30)
                val step = int("step", limit, 0, limit)
                val values = ArrayList<String>()
                var sum = 2
                while (values.size < limit) {
                    for (p in 1 until sum) {
                        val q = sum - p
                        values.add("$p/$q")
                        if (values.size >= limit) break
                    }
                    sum++
                }
                EnumerationModel(title, limit, step, values)
            }

            InteractiveType.CANTOR -> {
                val bits = (document.params["bits"] ?: "0101").trim()
                    .takeIf { it.isNotEmpty() && it.all { ch -> ch == '0' || ch == '1' } }
                    ?: run {
                        errors.add("bits 只能是 0/1 字符串")
                        "0101"
                    }
                val n = bits.length.coerceIn(1, 10)
                val normalizedBits = bits.padEnd(n, '0').take(n)
                // 每一行都是同一条 0/1 序列;第 i 行取第 i 位组成对角线。
                val rows = List(n) { normalizedBits }
                val step = int("step", n, 0, n)
                CantorModel(title, normalizedBits, step, rows)
            }

            InteractiveType.PERMUTATION -> {
                val n = int("n", 5, 0, 12)
                val r = int("r", 2, 0, n)
                PermutationModel(
                    title = title,
                    n = n,
                    r = r,
                    ordered = bool("ordered", true),
                    repeat = bool("repeat", false),
                )
            }

            InteractiveType.BIJECTION -> {
                val rawMapping = document.params["mapping"].orEmpty()
                val parsed = LinkedHashMap<String, String>()
                if (rawMapping.isNotBlank()) {
                    rawMapping.split(',', '，').forEach { entry ->
                        val parts = entry.split("->", "→")
                        if (parts.size != 2 || parts[0].isBlank() || parts[1].isBlank()) {
                            errors.add("mapping 需要「a->x,b->y」格式")
                        } else {
                            parsed[parts[0].trim()] = parts[1].trim()
                        }
                    }
                }
                val domain = (document.params["domain"] ?: parsed.keys.joinToString(","))
                    .split(',', '，').map { it.trim() }.filter { it.isNotEmpty() }
                val codomain = (document.params["codomain"] ?: parsed.values.distinct().joinToString(","))
                    .split(',', '，').map { it.trim() }.filter { it.isNotEmpty() }
                BijectionModel(title, domain, codomain, parsed)
            }
        }

        return if (errors.isEmpty()) {
            InteractiveResult.Ready(model)
        } else {
            InteractiveResult.Invalid(errors.distinct())
        }
    }

    /** 测试/卡片共用:按类型默认参数构建。 */
    fun build(type: String, params: Map<String, String> = emptyMap()): InteractiveResult =
        build(
            InteractiveDocument(
                type = type,
                title = InteractiveType.from(type)?.label ?: "交互实验",
                params = params,
                issues = emptyList(),
            ),
        )
}

private object NaturalNumberNesting {
    fun of(n: Int): String {
        if (n <= 0) return "∅"
        return (0 until n).joinToString(prefix = "{", postfix = "}", separator = ", ") { of(it) }
    }
}

private object InteractiveMath {
    fun comb(n: Int, r: Int): Long {
        if (r < 0 || r > n) return 0
        var result = 1L
        for (i in 1..r) {
            result = result * (n - r + i) / i
        }
        return result
    }

    fun perm(n: Int, r: Int): Long {
        if (r < 0 || r > n) return 0
        var result = 1L
        for (i in 0 until r) result *= (n - i)
        return result
    }
}
