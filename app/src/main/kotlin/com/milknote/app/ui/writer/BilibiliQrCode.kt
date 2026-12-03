package com.milknote.app.ui.writer

/**
 * 轻量纯 Kotlin ISO/IEC 18004 QR Code 编码器（Byte 模式，ECC-L，支持 Version 1–10，最多 271 字节）。
 * 专为 Bilibili 扫码登录 URL（约 110–140 字节）设计，零外部依赖，可直接绘制像素级清晰二维码。
 */
internal object BilibiliQrCode {

    data class Matrix(val size: Int, val modules: BooleanArray) {
        fun get(x: Int, y: Int): Boolean = modules[y * size + x]
    }

    private data class VersionSpec(
        val version: Int,
        val totalCodewords: Int,
        val ecPerBlock: Int,
        val g1Blocks: Int,
        val g1Data: Int,
        val g2Blocks: Int,
        val g2Data: Int,
        val alignCenters: IntArray,
    ) {
        val totalDataCodewords: Int get() = g1Blocks * g1Data + g2Blocks * g2Data
        val size: Int get() = version * 4 + 17
    }

    // ISO/IEC 18004 Table 9 (ECC Level L, Versions 1..10) & Table E.1 (Alignment Patterns)
    private val VERSIONS = arrayOf(
        VersionSpec(1, 26, 7, 1, 19, 0, 0, intArrayOf()),
        VersionSpec(2, 44, 10, 1, 34, 0, 0, intArrayOf(6, 18)),
        VersionSpec(3, 70, 15, 1, 55, 0, 0, intArrayOf(6, 22)),
        VersionSpec(4, 100, 20, 1, 80, 0, 0, intArrayOf(6, 26)),
        VersionSpec(5, 134, 26, 1, 108, 0, 0, intArrayOf(6, 30)),
        VersionSpec(6, 172, 18, 2, 68, 0, 0, intArrayOf(6, 34)),
        VersionSpec(7, 196, 20, 2, 78, 0, 0, intArrayOf(6, 22, 38)),
        VersionSpec(8, 242, 24, 2, 97, 0, 0, intArrayOf(6, 24, 42)),
        VersionSpec(9, 292, 30, 2, 116, 0, 0, intArrayOf(6, 26, 46)),
        VersionSpec(10, 346, 18, 2, 68, 2, 69, intArrayOf(6, 28, 50)),
    )

    // Precomputed format info bits for ECC-L (01) and masks 0..7 (BCH 15,5 XOR 0x5412)
    private val FORMAT_INFO_L = intArrayOf(
        0x77C4, 0x72F3, 0x7DAA, 0x789D, 0x662F, 0x6318, 0x6C41, 0x6976,
    )

    // Precomputed 18-bit version info for versions 7..10
    private val VERSION_INFO = mapOf(
        7 to 0x07C94,
        8 to 0x085BC,
        9 to 0x09A99,
        10 to 0x0A4D3,
    )

    private val GF_EXP = IntArray(512)
    private val GF_LOG = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            GF_EXP[i] = x
            GF_LOG[x] = i
            x = x shl 1
            if (x and 0x100 != 0) x = x xor 0x11D
        }
        for (i in 255 until 512) {
            GF_EXP[i] = GF_EXP[i - 255]
        }
    }

    fun encode(text: String): Matrix {
        val bytes = text.toByteArray(Charsets.UTF_8)
        val spec = VERSIONS.firstOrNull { v ->
            val countBits = if (v.version <= 9) 8 else 16
            val neededBits = 4 + countBits + bytes.size * 8
            neededBits <= v.totalDataCodewords * 8
        } ?: error("QR 内容超长（${bytes.size} 字节）")

        val dataCodewords = buildDataCodewords(bytes, spec)
        val finalCodewords = interleaveWithEcc(dataCodewords, spec)
        val size = spec.size

        val isFunction = BooleanArray(size * size)
        val base = BooleanArray(size * size)
        drawFunctionPatterns(base, isFunction, spec)
        placeDataBits(base, isFunction, size, finalCodewords)

        var bestMask = 0
        var bestPenalty = Int.MAX_VALUE
        var bestModules = BooleanArray(size * size)
        for (mask in 0 until 8) {
            val candidate = base.copyOf()
            applyMask(candidate, isFunction, size, mask)
            drawFormatBits(candidate, size, FORMAT_INFO_L[mask])
            val penalty = computePenalty(candidate, size)
            if (penalty < bestPenalty) {
                bestPenalty = penalty
                bestMask = mask
                bestModules = candidate
            }
        }
        // bestMask 已写入 bestModules
        @Suppress("UNUSED_EXPRESSION")
        bestMask
        return Matrix(size, bestModules)
    }

    private fun buildDataCodewords(bytes: ByteArray, spec: VersionSpec): ByteArray {
        val bits = ArrayList<Boolean>(spec.totalDataCodewords * 8)
        fun appendBits(value: Int, count: Int) {
            for (i in count - 1 downTo 0) bits += ((value ushr i) and 1) == 1
        }
        // Byte mode indicator: 0100
        appendBits(0b0100, 4)
        appendBits(bytes.size, if (spec.version <= 9) 8 else 16)
        for (b in bytes) appendBits(b.toInt() and 0xFF, 8)

        val maxBits = spec.totalDataCodewords * 8
        val terminator = minOf(4, maxBits - bits.size)
        repeat(terminator) { bits += false }
        while (bits.size % 8 != 0) bits += false

        val out = ByteArray(spec.totalDataCodewords)
        val byteCount = bits.size / 8
        for (i in 0 until byteCount) {
            var v = 0
            for (j in 0 until 8) {
                v = (v shl 1) or if (bits[i * 8 + j]) 1 else 0
            }
            out[i] = v.toByte()
        }
        var padIndex = 0
        for (i in byteCount until spec.totalDataCodewords) {
            out[i] = if (padIndex++ % 2 == 0) 0xEC.toByte() else 0x11.toByte()
        }
        return out
    }

    private fun interleaveWithEcc(data: ByteArray, spec: VersionSpec): ByteArray {
        val totalBlocks = spec.g1Blocks + spec.g2Blocks
        val dataBlocks = ArrayList<ByteArray>(totalBlocks)
        val ecBlocks = ArrayList<ByteArray>(totalBlocks)
        val gen = rsGenerator(spec.ecPerBlock)

        var offset = 0
        repeat(spec.g1Blocks) {
            val block = data.copyOfRange(offset, offset + spec.g1Data)
            offset += spec.g1Data
            dataBlocks += block
            ecBlocks += rsCompute(block, gen)
        }
        repeat(spec.g2Blocks) {
            val block = data.copyOfRange(offset, offset + spec.g2Data)
            offset += spec.g2Data
            dataBlocks += block
            ecBlocks += rsCompute(block, gen)
        }

        val out = ByteArray(spec.totalCodewords)
        var pos = 0
        val maxDataLen = maxOf(spec.g1Data, spec.g2Data)
        for (i in 0 until maxDataLen) {
            for (b in dataBlocks) {
                if (i < b.size) out[pos++] = b[i]
            }
        }
        for (i in 0 until spec.ecPerBlock) {
            for (ec in ecBlocks) {
                out[pos++] = ec[i]
            }
        }
        return out
    }

    private fun gfMul(a: Int, b: Int): Int {
        if (a == 0 || b == 0) return 0
        return GF_EXP[GF_LOG[a] + GF_LOG[b]]
    }

    private fun rsGenerator(degree: Int): IntArray {
        var poly = intArrayOf(1)
        for (i in 0 until degree) {
            val next = IntArray(poly.size + 1)
            val root = GF_EXP[i]
            for (j in poly.indices) {
                next[j] = next[j] xor poly[j]
                next[j + 1] = next[j + 1] xor gfMul(poly[j], root)
            }
            poly = next
        }
        return poly
    }

    private fun rsCompute(data: ByteArray, gen: IntArray): ByteArray {
        val ecLen = gen.size - 1
        val rem = IntArray(ecLen)
        for (b in data) {
            val factor = (b.toInt() and 0xFF) xor rem[0]
            System.arraycopy(rem, 1, rem, 0, ecLen - 1)
            rem[ecLen - 1] = 0
            if (factor != 0) {
                for (j in 0 until ecLen) {
                    rem[j] = rem[j] xor gfMul(gen[j + 1], factor)
                }
            }
        }
        return ByteArray(ecLen) { rem[it].toByte() }
    }

    private fun drawFunctionPatterns(modules: BooleanArray, isFunc: BooleanArray, spec: VersionSpec) {
        val size = spec.size
        fun setFunc(x: Int, y: Int, dark: Boolean) {
            if (x in 0 until size && y in 0 until size) {
                modules[y * size + x] = dark
                isFunc[y * size + x] = true
            }
        }

        // Finder patterns + separators
        fun drawFinder(cx: Int, cy: Int) {
            for (dy in -4..4) {
                for (dx in -4..4) {
                    val dist = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                    val dark = dist != 2 && dist != 4
                    setFunc(cx + dx, cy + dy, dark)
                }
            }
        }
        drawFinder(3, 3)
        drawFinder(size - 4, 3)
        drawFinder(3, size - 4)

        // Timing patterns
        for (i in 8 until size - 8) {
            setFunc(i, 6, i % 2 == 0)
            setFunc(6, i, i % 2 == 0)
        }

        // Alignment patterns
        val centers = spec.alignCenters
        for (cy in centers) {
            for (cx in centers) {
                val overlapsFinder =
                    (cx <= 8 && cy <= 8) || (cx >= size - 9 && cy <= 8) || (cx <= 8 && cy >= size - 9)
                if (overlapsFinder) continue
                for (dy in -2..2) {
                    for (dx in -2..2) {
                        val dist = maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy))
                        setFunc(cx + dx, cy + dy, dist != 1)
                    }
                }
            }
        }

        // Dark module
        setFunc(8, size - 8, true)

        // Reserve format information areas
        for (i in 0..8) {
            if (i != 6) {
                setFunc(8, i, false)
                setFunc(i, 8, false)
            }
        }
        for (i in 0 until 8) {
            setFunc(size - 1 - i, 8, false)
        }
        for (i in 0 until 7) {
            setFunc(8, size - 7 + i, false)
        }

        // Version information (version >= 7)
        VERSION_INFO[spec.version]?.let { bits ->
            for (i in 0 until 18) {
                val dark = ((bits ushr i) and 1) == 1
                val a = size - 11 + (i % 3)
                val b = i / 3
                setFunc(a, b, dark)
                setFunc(b, a, dark)
            }
        }
    }

    private fun drawFormatBits(modules: BooleanArray, size: Int, formatBits: Int) {
        fun bit(i: Int): Boolean = ((formatBits ushr i) and 1) == 1
        // Around top-left finder
        for (i in 0..5) modules[i * size + 8] = bit(i)
        modules[7 * size + 8] = bit(6)
        modules[8 * size + 8] = bit(7)
        modules[8 * size + 7] = bit(8)
        for (i in 9 until 15) modules[8 * size + (14 - i)] = bit(i)
        // Bottom-left and top-right
        for (i in 0 until 8) modules[8 * size + (size - 1 - i)] = bit(i)
        for (i in 8 until 15) modules[(size - 15 + i) * size + 8] = bit(i)
        modules[(size - 8) * size + 8] = true
    }

    private fun placeDataBits(modules: BooleanArray, isFunc: BooleanArray, size: Int, codewords: ByteArray) {
        var bitIdx = 0
        val totalBits = codewords.size * 8
        var right = size - 1
        var upward = true
        while (right >= 1) {
            if (right == 6) right-- // skip vertical timing column
            for (step in 0 until size) {
                val y = if (upward) size - 1 - step else step
                for (dx in 0..1) {
                    val x = right - dx
                    val idx = y * size + x
                    if (!isFunc[idx]) {
                        val dark = if (bitIdx < totalBits) {
                            ((codewords[bitIdx ushr 3].toInt() ushr (7 - (bitIdx and 7))) and 1) == 1
                        } else {
                            false
                        }
                        modules[idx] = dark
                        bitIdx++
                    }
                }
            }
            right -= 2
            upward = !upward
        }
    }

    private fun applyMask(modules: BooleanArray, isFunc: BooleanArray, size: Int, mask: Int) {
        for (y in 0 until size) {
            for (x in 0 until size) {
                val idx = y * size + x
                if (isFunc[idx]) continue
                val invert = when (mask) {
                    0 -> (x + y) % 2 == 0
                    1 -> y % 2 == 0
                    2 -> x % 3 == 0
                    3 -> (x + y) % 3 == 0
                    4 -> ((y / 2) + (x / 3)) % 2 == 0
                    5 -> (x * y) % 2 + (x * y) % 3 == 0
                    6 -> ((x * y) % 2 + (x * y) % 3) % 2 == 0
                    else -> ((x + y) % 2 + (x * y) % 3) % 2 == 0
                }
                if (invert) modules[idx] = !modules[idx]
            }
        }
    }

    private fun computePenalty(modules: BooleanArray, size: Int): Int {
        var penalty = 0
        // Rule 1: runs of 5+ same color
        for (y in 0 until size) {
            var runColor = modules[y * size]
            var runLen = 1
            for (x in 1 until size) {
                val c = modules[y * size + x]
                if (c == runColor) {
                    runLen++
                } else {
                    if (runLen >= 5) penalty += 3 + (runLen - 5)
                    runColor = c
                    runLen = 1
                }
            }
            if (runLen >= 5) penalty += 3 + (runLen - 5)
        }
        for (x in 0 until size) {
            var runColor = modules[x]
            var runLen = 1
            for (y in 1 until size) {
                val c = modules[y * size + x]
                if (c == runColor) {
                    runLen++
                } else {
                    if (runLen >= 5) penalty += 3 + (runLen - 5)
                    runColor = c
                    runLen = 1
                }
            }
            if (runLen >= 5) penalty += 3 + (runLen - 5)
        }
        // Rule 2: 2x2 blocks
        for (y in 0 until size - 1) {
            for (x in 0 until size - 1) {
                val c = modules[y * size + x]
                if (c == modules[y * size + x + 1] &&
                    c == modules[(y + 1) * size + x] &&
                    c == modules[(y + 1) * size + x + 1]
                ) {
                    penalty += 3
                }
            }
        }
        // Rule 4: dark ratio balance
        var darkCount = 0
        for (m in modules) if (m) darkCount++
        val total = size * size
        val k = kotlin.math.abs(darkCount * 20 - total * 10) / total
        penalty += k * 10
        return penalty
    }
}
