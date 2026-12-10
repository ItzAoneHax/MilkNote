package com.milknote.app.ui.agent

import java.util.Locale

/**
 * 受控围栏头的共享属性扫描:
 * `title="..." course='...' mode=exam` → 小写键 → 去引号值。
 * 只用于块头与 `::: card` 头,不解析正文里的任意表达式。
 */
internal object DslAttrs {

    private val attributePattern =
        Regex("([A-Za-z][\\w-]*)\\s*=\\s*(\"([^\"]*)\"|'([^']*)'|(\\S+))")

    fun parse(header: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        attributePattern.findAll(header).forEach { match ->
            val value = match.groupValues[3].ifEmpty {
                match.groupValues[4].ifEmpty { match.groupValues[5] }
            }
            out[match.groupValues[1].lowercase(Locale.ROOT)] = value.trim()
        }
        return out
    }

    fun hasAttribute(header: String, name: String): Boolean =
        parse(header).containsKey(name.lowercase(Locale.ROOT))

    /** 第一个空白前的裸关键词(已小写) */
    fun keyword(header: String): String =
        header.trim().takeWhile { !it.isWhitespace() }.lowercase(Locale.ROOT)

    /** 去掉所有 `k=v` 后剩下的位置参数(用于 `milkstats` 这类允许裸 title 的块)。 */
    fun positional(header: String): String =
        attributePattern.replace(header, " ").trim()

    /** 按 `|` 切段,保留段内空格;空段丢弃。 */
    fun segments(line: String): List<String> =
        line.split('|').map { it.trim() }.filter { it.isNotEmpty() }

    /** `key: value` → key 小写 + value;没有冒号时返回 null。 */
    fun keyValue(segment: String): Pair<String, String>? {
        val index = segment.indexOf(':')
        if (index <= 0) return null
        val key = segment.substring(0, index).trim().lowercase(Locale.ROOT)
        val value = segment.substring(index + 1).trim()
        if (key.isEmpty() || value.isEmpty()) return null
        return key to value
    }

    /** `key: value` 或 `key=value` 都接受(绘图/交互参数行混用两种写法)。 */
    fun assignment(segment: String): Pair<String, String>? =
        keyValue(segment) ?: segment.split('=', limit = 2).takeIf { it.size == 2 }?.let {
            val key = it[0].trim().lowercase(Locale.ROOT)
            val value = it[1].trim()
            if (key.isEmpty() || value.isEmpty()) null else key to value
        }

    fun escapeQuotes(value: String): String = value.replace('"', '\'')
}
