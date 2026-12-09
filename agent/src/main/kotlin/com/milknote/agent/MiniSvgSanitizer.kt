package com.milknote.agent

import java.io.StringReader
import java.util.Locale
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilder
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.ErrorHandler
import org.xml.sax.InputSource
import org.xml.sax.SAXParseException

/**
 * 受控示意图 SVG 的安全子集(AGENT-VISUAL §5.2 / §5.3)。
 *
 * 只做三件事:安全解析、白名单校验、规范化输出;不做渲染,也不依赖 Android。
 * 渲染器只接受 [DiagramValidation.document];任何 errors 都表示不能落纸。
 *
 * 契约:
 * - 根元素必须是 svg,必须带合法 viewBox;
 * - 只允许 §5.2 列出的元素/属性,未知项一律报错(不静默丢弃);
 * - 颜色只接受 none / currentColor / #RGB / #RRGGBB,并归一化为小写 #rrggbb;
 * - 箭头只接受内置 url(#arrow) / url(#arrow-start) / url(#arrow-open);
 * - 错误带行号(按源文本中元素出现顺序定位),便于 UI 直接展示。
 */
object MiniSvgSanitizer {

    const val MAX_BYTES = 200 * 1024
    const val MAX_ELEMENTS = 1500
    const val MAX_DEPTH = 12
    const val MAX_TEXT_CHARS = 256
    const val MAX_TEXT_NODES = 200
    const val MAX_PATH_CHARS = 40_000
    const val MAX_VIEWBOX_EDGE = 20_000f
    const val MAX_ATTR_CHARS = 512

    const val CODE_PARSE = "SVG_PARSE"
    const val CODE_ROOT = "SVG_ROOT"
    const val CODE_VIEWBOX = "SVG_VIEWBOX"
    const val CODE_TAG = "SVG_TAG"
    const val CODE_ATTR = "SVG_ATTR"
    const val CODE_SIZE = "SVG_SIZE"
    const val CODE_TEXT = "SVG_TEXT"
    const val CODE_COORD = "SVG_COORD"

    private const val SVG_NS = "http://www.w3.org/2000/svg"
    private const val MAX_ERRORS = 20

    private val allowedTags = setOf(
        "svg", "g", "path", "line", "polyline", "polygon", "rect",
        "circle", "ellipse", "text", "title", "desc",
    )

    private val allowedAttributes = setOf(
        "viewBox", "x", "y", "x1", "y1", "x2", "y2", "points",
        "cx", "cy", "r", "rx", "ry", "d", "width", "height",
        "fill", "fill-opacity", "fill-rule", "stroke", "stroke-width",
        "stroke-opacity", "stroke-dasharray", "stroke-linecap", "stroke-linejoin",
        "opacity", "transform", "font-size", "font-family", "font-weight",
        "font-style", "text-anchor", "dominant-baseline",
        "marker-start", "marker-end", "id", "class",
    )

    private val markerValues = setOf(
        "url(#arrow)", "url(#arrow-start)", "url(#arrow-open)", "none",
    )

    private val colorAttributes = setOf("fill", "stroke")

    /** 解析并校验;同一份 SVG 的 normalizedSvg 稳定,可直接用于内容 hash。 */
    fun sanitize(svg: String): DiagramValidation {
        if (svg.isBlank()) return failure(1, CODE_PARSE, "SVG 内容为空")
        if (svg.toByteArray(Charsets.UTF_8).size > MAX_BYTES) {
            return failure(1, CODE_SIZE, "SVG 超过 ${MAX_BYTES / 1024} KB 上限")
        }
        if (svg.contains("<!DOCTYPE", ignoreCase = true) || svg.contains("<!ENTITY", ignoreCase = true)) {
            return failure(lineOfRaw(svg, "<!"), CODE_PARSE, "不允许 DOCTYPE/实体声明")
        }

        val document = try {
            newDocumentBuilder().parse(InputSource(StringReader(svg)))
        } catch (e: SAXParseException) {
            return failure(e.lineNumber.coerceAtLeast(1), CODE_PARSE, parseMessage(e))
        } catch (e: Exception) {
            return failure(1, CODE_PARSE, "SVG 解析失败:${e.message ?: e::class.simpleName}")
        }

        val root = document.documentElement
            ?: return failure(1, CODE_ROOT, "缺少根元素")
        if (root.tagName.lowercase(Locale.US) != "svg") {
            return failure(lineOfRaw(svg, root.tagName), CODE_ROOT, "根元素必须是 svg")
        }

        val locator = LineLocator(svg)
        val rootLine = locator.nextLine("svg")
        val errors = ArrayList<DiagramValidationError>()
        val warnings = ArrayList<String>()
        val count = Counter()

        val rootAttributes = readAttributes(root, isRoot = true, line = rootLine, errors, warnings)
        val viewBox = parseViewBox(rootAttributes["viewBox"], rootLine, errors)
            ?: return DiagramValidation(
                errors = errors.ifEmpty {
                    mutableListOf(DiagramValidationError(rootLine, CODE_VIEWBOX, "缺少 viewBox"))
                },
            )

        val children = ArrayList<MiniSvgNode>()
        count.elements++ // 根元素
        root.childNodes.forEachElement { child ->
            buildNode(child, depth = 1, locator, count, errors, warnings)?.let(children::add)
        }

        val doc = MiniSvgDocument(viewBox, children, rootAttributes)
        val ok = errors.isEmpty()
        return DiagramValidation(
            document = if (ok) doc else null,
            normalizedSvg = if (ok) buildSvg(doc) else null,
            errors = errors.toList(),
            warnings = warnings.toList(),
        )
    }

    // ==================== DOM → 受控模型 ====================

    private fun buildNode(
        element: Element,
        depth: Int,
        locator: LineLocator,
        count: Counter,
        errors: MutableList<DiagramValidationError>,
        warnings: MutableList<String>,
    ): MiniSvgNode.Element? {
        val tag = element.tagName.lowercase(Locale.US)
        val line = locator.nextLine(tag)
        count.elements++
        if (count.elements > MAX_ELEMENTS) {
            report(errors, line, CODE_SIZE, "元素数量超过 $MAX_ELEMENTS")
            return null
        }
        if (depth > MAX_DEPTH) {
            report(errors, line, CODE_SIZE, "嵌套深度超过 $MAX_DEPTH")
            return null
        }
        if (tag !in allowedTags) {
            report(errors, line, CODE_TAG, "不支持的元素 <$tag>")
            return null
        }
        if (tag == "svg") {
            report(errors, line, CODE_TAG, "不支持嵌套 svg")
            return null
        }

        val attributes = readAttributes(element, isRoot = false, line, errors, warnings)
        validateShapes(tag, attributes, line, errors)

        val children = ArrayList<MiniSvgNode>()
        if (tag == "title" || tag == "desc") {
            // 元信息原样忽略,不进入渲染模型
            return MiniSvgNode.Element(tag, attributes, children, line)
        }

        if (tag == "text") {
            val inline = StringBuilder()
            element.childNodes.forEachNode { child ->
                when (child.nodeType) {
                    Node.ELEMENT_NODE -> report(errors, line, CODE_TEXT, "text 内只允许纯文本")
                    Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> {
                        val raw = child.nodeValue.orEmpty()
                        if (raw.isNotBlank()) inline.append(raw)
                    }
                }
            }
            val value = inline.toString().replace(Regex("\\s+"), " ").trim()
            if (value.isNotEmpty()) {
                count.textNodes++
                if (count.textNodes > MAX_TEXT_NODES) {
                    report(errors, line, CODE_SIZE, "文本节点超过 $MAX_TEXT_NODES 个")
                }
                if (value.length > MAX_TEXT_CHARS) {
                    report(errors, line, CODE_TEXT, "单条文本超过 $MAX_TEXT_CHARS 字符")
                } else {
                    children.add(MiniSvgNode.Text(value, line))
                }
            }
            return MiniSvgNode.Element(tag, attributes, children, line)
        }

        element.childNodes.forEachNode { child ->
            when (child.nodeType) {
                Node.ELEMENT_NODE -> (child as? Element)?.let {
                    buildNode(it, depth + 1, locator, count, errors, warnings)?.let(children::add)
                }
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> {
                    if (!child.nodeValue.isNullOrBlank()) {
                        report(errors, line, CODE_TEXT, "文本只能放在 text 元素内")
                    }
                }
            }
        }
        return MiniSvgNode.Element(tag, attributes, children, line)
    }

    private fun readAttributes(
        element: Element,
        isRoot: Boolean,
        line: Int,
        errors: MutableList<DiagramValidationError>,
        warnings: MutableList<String>,
    ): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        val attributes = element.attributes
        for (index in 0 until attributes.length) {
            val attr = attributes.item(index) ?: continue
            val rawName = attr.nodeName
            val value = attr.nodeValue.orEmpty().trim()
            if (isRoot && rawName == "xmlns") {
                if (value != SVG_NS) {
                    report(errors, line, CODE_ATTR, "xmlns 必须是 $SVG_NS")
                }
                continue
            }
            if (rawName.startsWith("xmlns:")) {
                report(errors, line, CODE_ATTR, "不允许命名空间声明 $rawName")
                continue
            }
            if (rawName !in allowedAttributes) {
                report(errors, line, CODE_ATTR, "不允许的属性 $rawName")
                continue
            }
            if (rawName == "viewBox" && !isRoot) {
                report(errors, line, CODE_ATTR, "viewBox 只能出现在根 svg 上")
                continue
            }
            if (rawName == "transform" && isRoot) {
                report(errors, line, CODE_ATTR, "根元素不支持 transform;请包一层 g")
                continue
            }
            val limit = when (rawName) {
                "d" -> MAX_PATH_CHARS
                "points" -> 8_000
                else -> MAX_ATTR_CHARS
            }
            if (value.length > limit) {
                report(errors, line, CODE_ATTR, "属性 $rawName 过长")
                continue
            }
            val normalized = normalizeAttribute(rawName, value, line, errors) ?: continue
            result[rawName] = normalized
        }
        return result
    }

    private fun normalizeAttribute(
        name: String,
        value: String,
        line: Int,
        errors: MutableList<DiagramValidationError>,
    ): String? {
        if (value.isEmpty()) {
            report(errors, line, CODE_ATTR, "属性 $name 不能为空")
            return null
        }
        return when {
            name in colorAttributes -> {
                val color = normalizeColor(value)
                if (color == null) {
                    report(errors, line, CODE_ATTR, "颜色 $name=\"$value\" 不受支持(只允许 #RGB/#RRGGBB/none/currentColor)")
                    null
                } else {
                    color
                }
            }

            name == "fill-opacity" || name == "stroke-opacity" || name == "opacity" -> {
                val parsed = value.toFloatOrNull()
                if (parsed == null || !parsed.isFinite() || parsed < 0f || parsed > 1f) {
                    report(errors, line, CODE_ATTR, "$name 必须是 0..1 的数值")
                    null
                } else {
                    formatNumber(parsed)
                }
            }

            name == "fill-rule" -> value.takeIf { it == "nonzero" || it == "evenodd" } ?: run {
                report(errors, line, CODE_ATTR, "fill-rule 只能是 nonzero/evenodd")
                null
            }

            name == "stroke-linecap" -> value.takeIf { it in setOf("butt", "round", "square") } ?: run {
                report(errors, line, CODE_ATTR, "stroke-linecap 只能是 butt/round/square")
                null
            }

            name == "stroke-linejoin" -> value.takeIf { it in setOf("miter", "round", "bevel") } ?: run {
                report(errors, line, CODE_ATTR, "stroke-linejoin 只能是 miter/round/bevel")
                null
            }

            name == "stroke-dasharray" -> normalizeDashArray(value, line, errors)

            name == "text-anchor" -> value.takeIf { it in setOf("start", "middle", "end") } ?: run {
                report(errors, line, CODE_ATTR, "text-anchor 只能是 start/middle/end")
                null
            }

            name == "dominant-baseline" -> value.takeIf {
                it in setOf("auto", "alphabetic", "ideographic", "middle", "central", "hanging", "text-top", "text-bottom")
            } ?: run {
                report(errors, line, CODE_ATTR, "dominant-baseline 取值不受支持")
                null
            }

            name == "font-style" -> value.takeIf { it in setOf("normal", "italic", "oblique") } ?: run {
                report(errors, line, CODE_ATTR, "font-style 只能是 normal/italic/oblique")
                null
            }

            name == "font-weight" -> value.takeIf {
                it in setOf("normal", "bold", "bolder", "lighter") ||
                    it.toIntOrNull()?.let { weight -> weight in 100..900 && weight % 100 == 0 } == true
            } ?: run {
                report(errors, line, CODE_ATTR, "font-weight 取值不受支持")
                null
            }

            name == "font-family" -> value.takeIf { it.length <= 64 } ?: run {
                report(errors, line, CODE_ATTR, "font-family 过长")
                null
            }

            name == "font-size" -> {
                val parsed = value.toFloatOrNull()
                if (parsed == null || !parsed.isFinite() || parsed <= 0f || parsed > 1000f) {
                    report(errors, line, CODE_ATTR, "font-size 必须是 0..1000 的数值")
                    null
                } else {
                    formatNumber(parsed)
                }
            }

            name == "stroke-width" -> {
                val parsed = value.toFloatOrNull()
                if (parsed == null || !parsed.isFinite() || parsed < 0f || parsed > 500f) {
                    report(errors, line, CODE_ATTR, "stroke-width 必须是 0..500 的数值")
                    null
                } else {
                    formatNumber(parsed)
                }
            }

            name == "marker-start" || name == "marker-end" -> {
                val normalized = value.replace(" ", "")
                if (normalized !in markerValues) {
                    report(errors, line, CODE_ATTR, "只支持内置箭头 url(#arrow)/url(#arrow-start)/url(#arrow-open)")
                    null
                } else {
                    normalized
                }
            }

            name == "transform" -> {
                if (SvgTransformParser.parse(value) == null) {
                    report(errors, line, CODE_ATTR, "transform 语法不受支持")
                    null
                } else {
                    value
                }
            }

            name == "points" -> {
                val numbers = parseNumbers(value)
                if (numbers == null || numbers.size < 4 || numbers.size % 2 != 0) {
                    report(errors, line, CODE_ATTR, "points 必须是至少两个成对坐标")
                    null
                } else {
                    value
                }
            }

            name == "d" -> {
                if (value.length > MAX_PATH_CHARS) {
                    report(errors, line, CODE_SIZE, "path 数据超过 $MAX_PATH_CHARS 字符")
                    null
                } else if (!value.all { it.isPathChar() }) {
                    report(errors, line, CODE_ATTR, "path d 含不支持的字符")
                    null
                } else {
                    value
                }
            }

            name == "x" || name == "y" || name == "x1" || name == "y1" ||
                name == "x2" || name == "y2" || name == "cx" || name == "cy" ||
                name == "r" || name == "rx" || name == "ry" ||
                name == "width" || name == "height" -> {
                val parsed = value.toFloatOrNull()
                if (parsed == null || !parsed.isFinite() || kotlin.math.abs(parsed) > 1_000_000f) {
                    report(errors, line, CODE_COORD, "$name 必须是有限数值")
                    null
                } else if (name in setOf("r", "rx", "ry", "width", "height") && parsed < 0f) {
                    report(errors, line, CODE_COORD, "$name 不能为负数")
                    null
                } else {
                    formatNumber(parsed)
                }
            }

            name == "viewBox" -> value

            name == "id" -> {
                if (value.length > 64 || !value.matches(Regex("[A-Za-z_][A-Za-z0-9_-]{0,63}"))) {
                    report(errors, line, CODE_ATTR, "id 只允许字母、数字、下划线与连字符")
                    null
                } else {
                    value
                }
            }

            name == "class" -> {
                if (value.length > 128 || value.any { it == '<' || it == '>' || it == '&' || it == '"' }) {
                    report(errors, line, CODE_ATTR, "class 含不支持字符")
                    null
                } else {
                    value
                }
            }

            else -> value
        }
    }

    private fun validateShapes(
        tag: String,
        attributes: Map<String, String>,
        line: Int,
        errors: MutableList<DiagramValidationError>,
    ) {
        when (tag) {
            "path" -> if (attributes["d"].isNullOrBlank()) {
                report(errors, line, CODE_ATTR, "path 缺少 d")
            }
            "polyline", "polygon" -> if (attributes["points"].isNullOrBlank()) {
                report(errors, line, CODE_ATTR, "$tag 缺少 points")
            }
            "circle" -> if (attributes["r"].isNullOrBlank()) {
                report(errors, line, CODE_ATTR, "circle 缺少 r")
            }
            "ellipse" -> if (attributes["rx"].isNullOrBlank() || attributes["ry"].isNullOrBlank()) {
                report(errors, line, CODE_ATTR, "ellipse 缺少 rx/ry")
            }
        }
    }

    // ==================== viewBox / 颜色 / 数字 ====================

    private fun parseViewBox(
        raw: String?,
        line: Int,
        errors: MutableList<DiagramValidationError>,
    ): MiniSvgViewBox? {
        if (raw.isNullOrBlank()) {
            report(errors, line, CODE_VIEWBOX, "缺少 viewBox")
            return null
        }
        val parts = raw.trim().split(Regex("[\\s,]+"))
        if (parts.size != 4) {
            report(errors, line, CODE_VIEWBOX, "viewBox 必须是 4 个数字")
            return null
        }
        val values = parts.mapNotNull { it.toFloatOrNull() }
        if (values.size != 4 || values.any { !it.isFinite() }) {
            report(errors, line, CODE_VIEWBOX, "viewBox 含非法数字")
            return null
        }
        val (minX, minY, width, height) = values
        if (kotlin.math.abs(minX) > 1_000_000f || kotlin.math.abs(minY) > 1_000_000f) {
            report(errors, line, CODE_VIEWBOX, "viewBox 原点超出允许范围")
            return null
        }
        if (width <= 0f || height <= 0f || width > MAX_VIEWBOX_EDGE || height > MAX_VIEWBOX_EDGE) {
            report(errors, line, CODE_VIEWBOX, "viewBox 宽高必须在 0..${MAX_VIEWBOX_EDGE.toInt()} 之间")
            return null
        }
        return MiniSvgViewBox(minX, minY, width, height)
    }

    private fun normalizeColor(raw: String): String? {
        val value = raw.trim()
        if (value.equals("none", ignoreCase = true)) return "none"
        if (value.equals("currentColor", ignoreCase = true)) return "currentColor"
        if (!value.startsWith("#")) return null
        val hex = value.substring(1)
        if (hex.length == 3 && hex.all { it.isHexDigit() }) {
            return "#" + buildString {
                hex.forEach { c ->
                    append(c.lowercaseChar())
                    append(c.lowercaseChar())
                }
            }
        }
        if (hex.length == 6 && hex.all { it.isHexDigit() }) return "#" + hex.lowercase(Locale.US)
        return null
    }

    private fun normalizeDashArray(
        raw: String,
        line: Int,
        errors: MutableList<DiagramValidationError>,
    ): String? {
        if (raw.equals("none", ignoreCase = true)) return "none"
        val numbers = parseNumbers(raw)
        if (numbers == null || numbers.isEmpty() || numbers.size > 16 || numbers.any { it < 0f }) {
            report(errors, line, CODE_ATTR, "stroke-dasharray 必须是不超过 16 个非负数值")
            return null
        }
        if (numbers.all { it == 0f }) {
            report(errors, line, CODE_ATTR, "stroke-dasharray 不能全为 0")
            return null
        }
        val even = if (numbers.size % 2 == 0) numbers else numbers + numbers
        return even.joinToString(",") { formatNumber(it) }
    }

    private fun parseNumbers(raw: String): List<Float>? {
        val parts = raw.trim().split(Regex("[\\s,]+")).filter { it.isNotEmpty() }
        if (parts.isEmpty()) return emptyList()
        val values = parts.mapNotNull { it.toFloatOrNull()?.takeIf { v -> v.isFinite() } }
        return if (values.size == parts.size) values else null
    }

    private fun Char.isHexDigit(): Boolean =
        this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'

    private fun Char.isPathChar(): Boolean =
        this.isWhitespace() || this == ',' || this == '.' || this == '+' || this == '-' ||
            this in '0'..'9' || this in "MmZzLlHhVvCcSsQqTtAaEe"

    // ==================== 规范化输出 ====================

    private fun buildSvg(document: MiniSvgDocument): String = buildString {
        val vb = document.viewBox
        append("<svg viewBox=\"")
        append(formatNumber(vb.minX)).append(' ')
        append(formatNumber(vb.minY)).append(' ')
        append(formatNumber(vb.width)).append(' ')
        append(formatNumber(vb.height))
        append("\" xmlns=\"").append(SVG_NS).append("\">")
        document.attributes
            .filterKeys { it != "viewBox" && it != "width" && it != "height" }
            .toSortedMap()
            .forEach { (name, value) ->
                append(' ').append(name).append("=\"").append(escapeAttribute(value)).append('"')
            }
        document.children.forEach { appendNode(it) }
        append("</svg>")
    }

    private fun StringBuilder.appendNode(node: MiniSvgNode) {
        when (node) {
            is MiniSvgNode.Text -> append(escapeText(node.value))
            is MiniSvgNode.Element -> {
                append('<').append(node.tag)
                node.attributes.toSortedMap().forEach { (name, value) ->
                    append(' ').append(name).append("=\"").append(escapeAttribute(value)).append('"')
                }
                if (node.children.isEmpty()) {
                    append("/>")
                } else {
                    append('>')
                    node.children.forEach { appendNode(it) }
                    append("</").append(node.tag).append('>')
                }
            }
        }
    }

    private fun escapeAttribute(value: String): String = buildString(value.length + 8) {
        value.forEach { c ->
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                else -> append(c)
            }
        }
    }

    private fun escapeText(value: String): String = buildString(value.length + 8) {
        value.forEach { c ->
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                else -> append(c)
            }
        }
    }

    fun formatNumber(value: Float): String {
        if (value == value.toLong().toFloat()) return value.toLong().toString()
        return String.format(Locale.US, "%.4f", value).trimEnd('0').trimEnd('.')
    }

    // ==================== 安全解析 ====================

    private fun newDocumentBuilder(): DocumentBuilder {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = true
        // Android 的工厂不支持 XInclude 开关,会抛 ParserConfigurationException;默认即为关闭
        runCatching { factory.isXIncludeAware = false }
        factory.isExpandEntityReferences = false
        setFeature(factory, XMLConstants.FEATURE_SECURE_PROCESSING, true)
        setFeature(factory, "http://apache.org/xml/features/disallow-doctype-decl", true)
        setFeature(factory, "http://xml.org/sax/features/external-general-entities", false)
        setFeature(factory, "http://xml.org/sax/features/external-parameter-entities", false)
        setFeature(factory, "http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
        runCatching { factory.setAttribute("http://javax.xml.XMLConstants/property/accessExternalDTD", "") }
        runCatching { factory.setAttribute("http://javax.xml.XMLConstants/property/accessExternalSchema", "") }
        val builder = factory.newDocumentBuilder()
        builder.setErrorHandler(object : ErrorHandler {
            override fun warning(exception: SAXParseException) = Unit
            override fun error(exception: SAXParseException) {
                throw exception
            }

            override fun fatalError(exception: SAXParseException) {
                throw exception
            }
        })
        return builder
    }

    private fun setFeature(factory: DocumentBuilderFactory, name: String, value: Boolean) {
        runCatching { factory.setFeature(name, value) }
    }

    private fun parseMessage(e: SAXParseException): String {
        val reason = e.message?.substringAfter(": ", e.message.orEmpty())?.trim()
        return "SVG 解析失败:${reason?.takeIf { it.isNotEmpty() } ?: "XML 不合法"}"
    }

    // ==================== 错误 / 行号 ====================

    private fun failure(line: Int, code: String, message: String): DiagramValidation =
        DiagramValidation(errors = listOf(DiagramValidationError(line.coerceAtLeast(1), code, message)))

    private fun report(
        errors: MutableList<DiagramValidationError>,
        line: Int,
        code: String,
        message: String,
    ) {
        if (errors.size >= MAX_ERRORS) return
        errors.add(DiagramValidationError(line.coerceAtLeast(1), code, message))
    }

    private fun lineOfRaw(raw: String, needle: String): Int {
        val index = raw.indexOf(needle, ignoreCase = true)
        if (index < 0) return 1
        var line = 1
        for (i in 0 until index) if (raw[i] == '\n') line++
        return line
    }

    /** DOM 遍历顺序与源文本一致:逐个标签向后找,得到近似行号(属性错误用元素行)。 */
    private class LineLocator(raw: String) {
        private val text = raw
        private val lineStarts = buildList {
            add(0)
            text.forEachIndexed { index, c -> if (c == '\n') add(index + 1) }
        }.toIntArray()
        private var cursor = 0

        fun nextLine(tag: String): Int {
            val index = findTag(tag, cursor)
            if (index < 0) return 1
            cursor = index + tag.length + 1
            var low = 0
            var high = lineStarts.lastIndex
            while (low <= high) {
                val mid = (low + high) ushr 1
                if (lineStarts[mid] <= index) low = mid + 1 else high = mid - 1
            }
            return (high + 1).coerceAtLeast(1)
        }

        private fun findTag(tag: String, from: Int): Int {
            var index = text.indexOf('<', from)
            while (index >= 0) {
                var start = index + 1
                if (start < text.length && text[start] == '/') {
                    index = text.indexOf('<', index + 1)
                    continue
                }
                val end = start + tag.length
                if (end <= text.length && text.regionMatches(start, tag, 0, tag.length, ignoreCase = true)) {
                    val next = if (end < text.length) text[end] else ' '
                    if (next == ' ' || next == '\t' || next == '\n' || next == '\r' || next == '>' || next == '/') {
                        return index
                    }
                }
                index = text.indexOf('<', index + 1)
            }
            return -1
        }
    }

    private class Counter {
        var elements = 0
        var textNodes = 0
    }
}

/** 校验结果:errors 非空时 document/normalizedSvg 均为 null。 */
data class DiagramValidation(
    val document: MiniSvgDocument? = null,
    val normalizedSvg: String? = null,
    val errors: List<DiagramValidationError> = emptyList(),
    val warnings: List<String> = emptyList(),
) {
    val ok: Boolean get() = document != null && errors.isEmpty()
}

data class DiagramValidationError(val line: Int, val code: String, val message: String) {
    override fun toString(): String = "第 ${line.coerceAtLeast(1)} 行 · $code:$message"
}

data class MiniSvgDocument(
    val viewBox: MiniSvgViewBox,
    val children: List<MiniSvgNode>,
    val attributes: Map<String, String> = emptyMap(),
)

data class MiniSvgViewBox(
    val minX: Float,
    val minY: Float,
    val width: Float,
    val height: Float,
) {
    val maxX: Float get() = minX + width
    val maxY: Float get() = minY + height
}

sealed interface MiniSvgNode {
    val line: Int

    data class Element(
        val tag: String,
        val attributes: Map<String, String>,
        val children: List<MiniSvgNode>,
        override val line: Int,
    ) : MiniSvgNode

    data class Text(val value: String, override val line: Int) : MiniSvgNode
}

/** 2D 仿射矩阵(与 android.graphics.Matrix 的 [a b c d e f] 同序)。 */
data class SvgMatrix(
    val a: Float,
    val b: Float,
    val c: Float,
    val d: Float,
    val e: Float,
    val f: Float,
) {
    operator fun times(other: SvgMatrix): SvgMatrix = SvgMatrix(
        a = a * other.a + c * other.b,
        b = b * other.a + d * other.b,
        c = a * other.c + c * other.d,
        d = b * other.c + d * other.d,
        e = a * other.e + c * other.f + e,
        f = b * other.e + d * other.f + f,
    )

    companion object {
        val IDENTITY = SvgMatrix(1f, 0f, 0f, 1f, 0f, 0f)
    }
}

/** SVG transform 子集:translate/scale/rotate/matrix/skewX/skewY,按书写顺序左乘。 */
object SvgTransformParser {

    private val functionPattern = Regex("([A-Za-z]+)\\s*\\(([^)]*)\\)")

    fun parse(raw: String): SvgMatrix? {
        val text = raw.trim()
        if (text.isEmpty()) return SvgMatrix.IDENTITY
        var cursor = 0
        var result = SvgMatrix.IDENTITY
        functionPattern.findAll(text).forEach { match ->
            if (text.substring(cursor, match.range.first).any { !it.isWhitespace() && it != ',' }) return null
            cursor = match.range.last + 1
            val name = match.groupValues[1].lowercase(Locale.US)
            val values = match.groupValues[2].trim()
                .split(Regex("[\\s,]+"))
                .filter { it.isNotEmpty() }
                .mapNotNull { it.toFloatOrNull()?.takeIf { v -> v.isFinite() } }
            val expected = when (name) {
                "matrix" -> setOf(6)
                "translate" -> setOf(1, 2)
                "scale" -> setOf(1, 2)
                "rotate" -> setOf(1, 3)
                "skewx", "skewy" -> setOf(1)
                else -> return null
            }
            if (values.size !in expected) return null
            val matrix = when (name) {
                "matrix" -> SvgMatrix(values[0], values[1], values[2], values[3], values[4], values[5])
                "translate" -> SvgMatrix(1f, 0f, 0f, 1f, values[0], values.getOrElse(1) { 0f })
                "scale" -> {
                    val sx = values[0]
                    val sy = values.getOrElse(1) { sx }
                    SvgMatrix(sx, 0f, 0f, sy, 0f, 0f)
                }
                "rotate" -> {
                    val degrees = values[0]
                    val rad = Math.toRadians(degrees.toDouble())
                    val cos = kotlin.math.cos(rad).toFloat()
                    val sin = kotlin.math.sin(rad).toFloat()
                    val rotation = SvgMatrix(cos, sin, -sin, cos, 0f, 0f)
                    if (values.size == 3) {
                        val cx = values[1]
                        val cy = values[2]
                        SvgMatrix(1f, 0f, 0f, 1f, cx, cy) * rotation * SvgMatrix(1f, 0f, 0f, 1f, -cx, -cy)
                    } else {
                        rotation
                    }
                }
                "skewx" -> SvgMatrix(1f, 0f, kotlin.math.tan(Math.toRadians(values[0].toDouble())).toFloat(), 1f, 0f, 0f)
                "skewy" -> SvgMatrix(1f, kotlin.math.tan(Math.toRadians(values[0].toDouble())).toFloat(), 0f, 1f, 0f, 0f)
                else -> return null
            }
            result = result * matrix
        }
        if (text.substring(cursor).any { !it.isWhitespace() && it != ',' }) return null
        return result
    }
}

private inline fun org.w3c.dom.NodeList.forEachNode(action: (Node) -> Unit) {
    for (index in 0 until length) this.item(index)?.let(action)
}

private inline fun org.w3c.dom.NodeList.forEachElement(action: (Element) -> Unit) {
    for (index in 0 until length) {
        val node = this.item(index)
        if (node is Element) action(node)
    }
}
