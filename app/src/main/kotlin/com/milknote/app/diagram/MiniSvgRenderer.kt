package com.milknote.app.diagram

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.graphics.PathParser
import com.milknote.agent.MiniSvgDocument
import com.milknote.agent.MiniSvgNode
import com.milknote.agent.MiniSvgViewBox
import com.milknote.agent.SvgMatrix
import com.milknote.agent.SvgTransformParser
import java.io.ByteArrayOutputStream
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 受控 SVG 示意图渲染器(AGENT-VISUAL §5.4)。
 *
 * 只接受 [MiniSvgDocument](先经 :agent 的 MiniSvgSanitizer 校验),不解析任意 XML;
 * 输出透明底 PNG,供预览卡与落纸资产共用。渲染失败不抛给 UI:路径解析失败记 warning,
 * 其余元素继续绘制;越界文字也记 warning,由卡片展示。
 */
object MiniSvgRenderer {

    const val DEFAULT_LONG_EDGE_PX = 1600
    private const val INK = 0xFF1F2328.toInt()
    private const val MAX_WARNINGS = 20

    fun render(
        document: MiniSvgDocument,
        style: String = "print",
        maxLongEdgePx: Int = DEFAULT_LONG_EDGE_PX,
    ): RenderedDiagram {
        val ink = style.equals("ink", ignoreCase = true)
        val vb = document.viewBox
        val unit = (max(vb.width, vb.height) / 640f).coerceIn(0.25f, 8f)
        val longEdge = maxLongEdgePx.coerceIn(64, 4096)
        val scale = longEdge / max(vb.width, vb.height)
        val widthPx = ceil(vb.width * scale).toInt().coerceAtLeast(1)
        val heightPx = ceil(vb.height * scale).toInt().coerceAtLeast(1)

        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(widthPx / vb.width, heightPx / vb.height)
        canvas.translate(-vb.minX, -vb.minY)
        canvas.clipRect(vb.minX, vb.minY, vb.maxX, vb.maxY)

        val rootStyle = applyAttributes(
            SvgStyle(
                strokeWidth = (if (ink) 2.8f else 2.5f) * unit,
                cap = if (ink) Paint.Cap.ROUND else Paint.Cap.BUTT,
                join = if (ink) Paint.Join.ROUND else Paint.Join.MITER,
                fontSize = 22f * unit,
            ),
            document.attributes,
        )
        val warnings = ArrayList<String>(4)
        document.children.forEach { child ->
            drawNode(canvas, child, rootStyle, vb, warnings)
        }

        val png = ByteArrayOutputStream().also {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }.toByteArray()
        bitmap.recycle()
        return RenderedDiagram(png, widthPx, heightPx, warnings.toList())
    }

    // ==================== 遍历 ====================

    private fun drawNode(
        canvas: Canvas,
        node: MiniSvgNode,
        parent: SvgStyle,
        viewBox: MiniSvgViewBox,
        warnings: MutableList<String>,
    ) {
        val element = node as? MiniSvgNode.Element ?: return
        val style = applyAttributes(parent, element.attributes)
        val save = canvas.save()
        try {
            element.attributes["transform"]?.let { raw ->
                SvgTransformParser.parse(raw)?.let { canvas.concat(it.toAndroidMatrix()) }
            }
            when (element.tag) {
                "g" -> element.children.forEach { drawNode(canvas, it, style, viewBox, warnings) }
                "path", "line", "polyline", "polygon", "rect", "circle", "ellipse" -> {
                    val path = buildPath(element, warnings)
                    if (path != null) drawShape(canvas, path, style)
                }
                "text" -> drawText(canvas, element, style, viewBox, warnings)
                else -> Unit // title/desc 已在 sanitizer 中忽略
            }
        } finally {
            canvas.restoreToCount(save)
        }
    }

    private fun buildPath(element: MiniSvgNode.Element, warnings: MutableList<String>): Path? {
        val attrs = element.attributes
        return when (element.tag) {
            "path" -> {
                val d = attrs["d"] ?: return null
                runCatching { PathParser.createPathFromPathData(d) }.getOrElse {
                    warn(warnings, "第 ${element.line} 行 path 无法解析,已跳过")
                    null
                }
            }

            "line" -> Path().apply {
                moveTo(attrs.float("x1"), attrs.float("y1"))
                lineTo(attrs.float("x2"), attrs.float("y2"))
            }

            "polyline", "polygon" -> {
                val numbers = numberList(attrs["points"])
                if (numbers.size < 4 || numbers.size % 2 != 0) return null
                Path().apply {
                    moveTo(numbers[0], numbers[1])
                    var index = 2
                    while (index + 1 < numbers.size) {
                        lineTo(numbers[index], numbers[index + 1])
                        index += 2
                    }
                    if (element.tag == "polygon") close()
                }
            }

            "rect" -> {
                val x = attrs.float("x")
                val y = attrs.float("y")
                val width = attrs.float("width")
                val height = attrs.float("height")
                if (width <= 0f || height <= 0f) return null
                val rxRaw = attrs["rx"]?.toFloatOrNull()
                val ryRaw = attrs["ry"]?.toFloatOrNull()
                val rx = (rxRaw ?: ryRaw ?: 0f).coerceIn(0f, width / 2f)
                val ry = (ryRaw ?: rxRaw ?: 0f).coerceIn(0f, height / 2f)
                Path().apply {
                    if (rx > 0f || ry > 0f) {
                        addRoundRect(RectF(x, y, x + width, y + height), rx, ry, Path.Direction.CW)
                    } else {
                        addRect(x, y, x + width, y + height, Path.Direction.CW)
                    }
                }
            }

            "circle" -> {
                val r = attrs.float("r")
                if (r <= 0f) return null
                val cx = attrs.float("cx")
                val cy = attrs.float("cy")
                Path().apply { addOval(RectF(cx - r, cy - r, cx + r, cy + r), Path.Direction.CW) }
            }

            "ellipse" -> {
                val rx = attrs.float("rx")
                val ry = attrs.float("ry")
                if (rx <= 0f || ry <= 0f) return null
                val cx = attrs.float("cx")
                val cy = attrs.float("cy")
                Path().apply {
                    addOval(RectF(cx - rx, cy - ry, cx + rx, cy + ry), Path.Direction.CW)
                }
            }

            else -> null
        }
    }

    private fun drawShape(canvas: Canvas, path: Path, style: SvgStyle) {
        path.fillType = style.fillRule
        val fill = style.fill
        if (fill != null) {
            canvas.drawPath(path, fillPaint(fill, style))
        }
        val stroke = style.stroke
        if (stroke != null && style.strokeWidth > 0f) {
            canvas.drawPath(path, strokePaint(stroke, style))
            drawMarkers(canvas, path, style, stroke)
        }
    }

    // ==================== 文字 ====================

    private fun drawText(
        canvas: Canvas,
        element: MiniSvgNode.Element,
        style: SvgStyle,
        viewBox: MiniSvgViewBox,
        warnings: MutableList<String>,
    ) {
        val text = element.children
            .filterIsInstance<MiniSvgNode.Text>()
            .joinToString("") { it.value }
        if (text.isBlank()) return
        val fill = style.fill
        val stroke = style.stroke
        if (fill == null && (stroke == null || style.strokeWidth <= 0f)) return

        val font = typeface(style)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = fill ?: stroke ?: INK
            textSize = style.fontSize
            typeface = font
            alpha = alphaOf(style.opacity * style.fillOpacity)
        }
        val metrics = paint.fontMetrics
        val width = paint.measureText(text)
        val x = element.attributes.float("x")
        val y = element.attributes.float("y")
        val left = when (style.textAnchor) {
            "middle", "central" -> x - width / 2f
            "end" -> x - width
            else -> x
        }
        val baseline = y + baselineShift(metrics, style.dominantBaseline)
        if (fill != null) canvas.drawText(text, left, baseline, paint)
        if (stroke != null && style.strokeWidth > 0f) {
            val strokePaint = strokePaint(stroke, style).apply {
                this.textSize = style.fontSize
                this.typeface = font
                this.alpha = alphaOf(style.opacity * style.strokeOpacity)
            }
            canvas.drawText(text, left, baseline, strokePaint)
        }

        val top = baseline + metrics.ascent
        val bottom = baseline + metrics.descent
        if (left < viewBox.minX - 0.5f || left + width > viewBox.maxX + 0.5f ||
            top < viewBox.minY - 0.5f || bottom > viewBox.maxY + 0.5f
        ) {
            warn(warnings, "文字「${text.take(12)}」超出画布边界")
        }
    }

    private fun baselineShift(metrics: Paint.FontMetrics, baseline: String): Float = when (baseline) {
        "middle", "central" -> -(metrics.ascent + metrics.descent) / 2f
        "hanging", "text-top" -> -metrics.ascent
        "text-bottom", "ideographic" -> -metrics.descent
        else -> 0f
    }

    private fun typeface(style: SvgStyle): Typeface {
        val family = style.fontFamily?.lowercase()
        val base = when {
            family?.contains("mono") == true -> Typeface.MONOSPACE
            family?.contains("serif") == true && family?.contains("sans") != true -> Typeface.SERIF
            else -> Typeface.SANS_SERIF
        }
        val variant = when {
            style.bold && style.italic -> Typeface.BOLD_ITALIC
            style.bold -> Typeface.BOLD
            style.italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        return Typeface.create(base, variant)
    }

    // ==================== 箭头 ====================

    private fun drawMarkers(canvas: Canvas, path: Path, style: SvgStyle, color: Int) {
        val start = style.markerStart
        val end = style.markerEnd
        if (start == null && end == null) return
        val measure = PathMeasure(path, false)
        val length = measure.length
        if (length <= 0.01f) return
        if (start != null && start != "none") {
            drawMarker(canvas, measure, 0f, atStart = true, open = start.contains("open"), style, color)
        }
        if (end != null && end != "none") {
            drawMarker(canvas, measure, length, atStart = false, open = end.contains("open"), style, color)
        }
    }

    private fun drawMarker(
        canvas: Canvas,
        measure: PathMeasure,
        distance: Float,
        atStart: Boolean,
        open: Boolean,
        style: SvgStyle,
        color: Int,
    ) {
        val position = FloatArray(2)
        val tangent = FloatArray(2)
        if (!measure.getPosTan(distance, position, tangent)) return
        val baseDirectionX = tangent[0]
        val baseDirectionY = tangent[1]
        val directionX = if (atStart) -baseDirectionX else baseDirectionX
        val directionY = if (atStart) -baseDirectionY else baseDirectionY
        val size = (style.strokeWidth * 4f).coerceIn(7f, 48f)
        val halfWidth = size * 0.46f
        val tipX = position[0]
        val tipY = position[1]
        val baseX = tipX - directionX * size
        val baseY = tipY - directionY * size
        val normalX = -directionY
        val normalY = directionX
        val leftX = baseX + normalX * halfWidth
        val leftY = baseY + normalY * halfWidth
        val rightX = baseX - normalX * halfWidth
        val rightY = baseY - normalY * halfWidth

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            alpha = alphaOf(style.opacity * style.strokeOpacity)
            strokeWidth = style.strokeWidth
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            this.style = if (open) Paint.Style.STROKE else Paint.Style.FILL
        }
        if (open) {
            val arrow = Path().apply {
                moveTo(leftX, leftY)
                lineTo(tipX, tipY)
                lineTo(rightX, rightY)
            }
            canvas.drawPath(arrow, paint)
        } else {
            val arrow = Path().apply {
                moveTo(tipX, tipY)
                lineTo(leftX, leftY)
                lineTo(rightX, rightY)
                close()
            }
            canvas.drawPath(arrow, paint)
        }
    }

    // ==================== 样式 ====================

    private fun applyAttributes(base: SvgStyle, attrs: Map<String, String>): SvgStyle {
        var style = base
        attrs["fill"]?.let { style = style.copy(fill = parseColor(it)) }
        attrs["fill-opacity"]?.toFloatOrNull()?.let { style = style.copy(fillOpacity = it) }
        attrs["fill-rule"]?.let {
            style = style.copy(fillRule = if (it == "evenodd") Path.FillType.EVEN_ODD else Path.FillType.WINDING)
        }
        attrs["stroke"]?.let { style = style.copy(stroke = parseColor(it)) }
        attrs["stroke-width"]?.toFloatOrNull()?.let { style = style.copy(strokeWidth = it) }
        attrs["stroke-opacity"]?.toFloatOrNull()?.let { style = style.copy(strokeOpacity = it) }
        attrs["stroke-dasharray"]?.let { style = style.copy(dash = parseDash(it)) }
        attrs["stroke-linecap"]?.let {
            style = style.copy(
                cap = when (it) {
                    "round" -> Paint.Cap.ROUND
                    "square" -> Paint.Cap.SQUARE
                    else -> Paint.Cap.BUTT
                },
            )
        }
        attrs["stroke-linejoin"]?.let {
            style = style.copy(
                join = when (it) {
                    "round" -> Paint.Join.ROUND
                    "bevel" -> Paint.Join.BEVEL
                    else -> Paint.Join.MITER
                },
            )
        }
        attrs["opacity"]?.toFloatOrNull()?.let { style = style.copy(opacity = style.opacity * it) }
        attrs["font-size"]?.toFloatOrNull()?.let { style = style.copy(fontSize = it) }
        attrs["font-family"]?.let { style = style.copy(fontFamily = it) }
        attrs["font-weight"]?.let {
            val weight = it.toIntOrNull()
            style = style.copy(bold = it == "bold" || it == "bolder" || (weight != null && weight >= 600))
        }
        attrs["font-style"]?.let { style = style.copy(italic = it != "normal") }
        attrs["text-anchor"]?.let { style = style.copy(textAnchor = it) }
        attrs["dominant-baseline"]?.let { style = style.copy(dominantBaseline = it) }
        attrs["marker-start"]?.let { style = style.copy(markerStart = it) }
        attrs["marker-end"]?.let { style = style.copy(markerEnd = it) }
        return style
    }

    private fun fillPaint(color: Int, style: SvgStyle): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        this.style = Paint.Style.FILL
        alpha = alphaOf(style.opacity * style.fillOpacity)
    }

    private fun strokePaint(color: Int, style: SvgStyle): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        this.style = Paint.Style.STROKE
        strokeWidth = style.strokeWidth
        strokeCap = style.cap
        strokeJoin = style.join
        pathEffect = style.dash?.let { DashPathEffect(it, 0f) }
        alpha = alphaOf(style.opacity * style.strokeOpacity)
    }

    private fun parseColor(raw: String): Int? = when {
        raw == "none" -> null
        raw == "currentColor" -> INK
        raw.startsWith("#") -> runCatching { Color.parseColor(raw) }.getOrNull()
        else -> null
    }

    private fun parseDash(raw: String): FloatArray? {
        if (raw == "none") return null
        val values = raw.split(',').mapNotNull { it.trim().toFloatOrNull() }
        if (values.isEmpty() || values.all { it == 0f }) return null
        return values.toFloatArray()
    }

    private fun alphaOf(value: Float): Int = (value.coerceIn(0f, 1f) * 255f).roundToInt()

    private fun warn(warnings: MutableList<String>, message: String) {
        if (warnings.size < MAX_WARNINGS) warnings.add(message)
    }

    private fun SvgMatrix.toAndroidMatrix(): Matrix = Matrix().apply {
        setValues(
            floatArrayOf(
                a, c, e,
                b, d, f,
                0f, 0f, 1f,
            ),
        )
    }

    private data class SvgStyle(
        val fill: Int? = INK,
        val fillOpacity: Float = 1f,
        val fillRule: Path.FillType = Path.FillType.WINDING,
        val stroke: Int? = null,
        val strokeWidth: Float,
        val strokeOpacity: Float = 1f,
        val dash: FloatArray? = null,
        val cap: Paint.Cap = Paint.Cap.BUTT,
        val join: Paint.Join = Paint.Join.MITER,
        val opacity: Float = 1f,
        val fontSize: Float,
        val fontFamily: String? = null,
        val bold: Boolean = false,
        val italic: Boolean = false,
        val textAnchor: String = "start",
        val dominantBaseline: String = "auto",
        val markerStart: String? = null,
        val markerEnd: String? = null,
    )
}

/** 渲染结果:透明底 PNG + 实际像素尺寸 + 可读 warning(越界文字/坏路径)。 */
data class RenderedDiagram(
    val png: ByteArray,
    val widthPx: Int,
    val heightPx: Int,
    val warnings: List<String>,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RenderedDiagram) return false
        return widthPx == other.widthPx &&
            heightPx == other.heightPx &&
            png.contentEquals(other.png) &&
            warnings == other.warnings
    }

    override fun hashCode(): Int {
        var result = png.contentHashCode()
        result = 31 * result + widthPx
        result = 31 * result + heightPx
        result = 31 * result + warnings.hashCode()
        return result
    }
}

private fun Map<String, String>.float(name: String): Float =
    this[name]?.toFloatOrNull() ?: 0f

private fun numberList(raw: String?): List<Float> {
    if (raw.isNullOrBlank()) return emptyList()
    val parts = raw.trim().split(Regex("[\\s,]+")).filter { it.isNotEmpty() }
    val values = parts.mapNotNull { it.toFloatOrNull() }
    return if (values.size == parts.size) values else emptyList()
}
