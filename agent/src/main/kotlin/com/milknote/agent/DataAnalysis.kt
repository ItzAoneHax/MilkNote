package com.milknote.agent

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.sqrt

/** 四分位数使用线性插值，位置为 p × (n - 1)。 */
@Serializable
data class SampleStats(
    val count: Int,
    val sum: Double,
    val min: Double,
    val q1: Double,
    val median: Double,
    val q3: Double,
    val max: Double,
    val mean: Double,
    val populationStdDev: Double,
    val sampleStdDev: Double? = null,
)

@Serializable
data class LinearFit(
    val slope: Double? = null,
    val intercept: Double? = null,
    val pearsonR: Double? = null,
    val rSquared: Double? = null,
)

@Serializable
data class DataAnalysis(val x: SampleStats, val y: SampleStats? = null, val fit: LinearFit? = null) {
    companion object {
        const val MAX_SAMPLES = 2048

        // Neumaier 补偿求和，避免大数正负抵消时丢掉中间的小样本。
        private inline fun stableSum(n: Int, term: (Int) -> Double): Double {
            var sum = 0.0
            var correction = 0.0
            repeat(n) { i ->
                val x = term(i)
                val next = sum + x
                correction += if (abs(sum) >= abs(x)) (sum - next) + x else (x - next) + sum
                sum = next
            }
            return sum + correction
        }

        /** 非有限数、量级超限和不成对的观测值都整组拒绝，不能丢点后把两列错配。 */
        fun of(x: List<Double>, y: List<Double>? = null): DataAnalysis {
            require(x.size in 1..MAX_SAMPLES) { "需要 1 到 $MAX_SAMPLES 个数值" }
            require(y == null || y.size == x.size) { "两列数据长度必须相同" }
            val a = Sample(x)
            if (y == null) return DataAnalysis(a.stats)
            val b = Sample(y)
            val xy = stableSum(x.size) { a.deviations[it] * b.deviations[it] }
            val slope = (xy / a.ss).takeIf { it.isFinite() }
            val intercept = slope?.let { b.stats.mean - it * a.stats.mean }?.takeIf { it.isFinite() }
            val r = (xy / sqrt(a.ss) / sqrt(b.ss)).takeIf { it.isFinite() }?.coerceIn(-1.0, 1.0)
            return DataAnalysis(a.stats, b.stats, LinearFit(slope, intercept, r, r?.let { it * it }))
        }
    }

    private class Sample(values: List<Double>) {
        val stats: SampleStats
        val deviations: DoubleArray
        val ss: Double

        init {
            // 控制二次矩的数值范围。先移去中位数附近的公共偏移，避免大基数小差异被吞掉。
            require(values.all { it.isFinite() && (it == 0.0 || abs(it) in 1e-100..1e100) }) {
                "需要有限数值，非零数绝对值须在 1e-100 到 1e100 之间"
            }
            val sorted = values.sorted()
            val n = sorted.size
            fun quantile(fraction: Double): Double {
                val index = fraction * (n - 1)
                val left = index.toInt()
                val right = (left + 1).coerceAtMost(n - 1)
                return sorted[left] + (sorted[right] - sorted[left]) * (index - left)
            }
            val origin = sorted[n / 2]
            val sum = stableSum(n) { values[it] }
            val offset = stableSum(n) { values[it] - origin } / n
            deviations = DoubleArray(n) { (values[it] - origin) - offset }
            ss = stableSum(n) { deviations[it] * deviations[it] }
            stats = SampleStats(
                n, sum, sorted.first(), quantile(.25), quantile(.5), quantile(.75),
                sorted.last(), sum / n, sqrt(ss / n), if (n > 1) sqrt(ss / (n - 1)) else null,
            )
        }
    }
}
