package com.milknote.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 受控 SVG 校验(AGENT-VISUAL §5.2/§5.3):白名单、XXE、上限、行号与规范化 */
class MiniSvgSanitizerTest {

    private val validSvg = """
        <svg viewBox="0 0 640 420" xmlns="http://www.w3.org/2000/svg">
          <polygon points="90,340 590,340 430,150 230,150" fill="#F3F0E8" stroke="#1F2328" stroke-width="2.5"/>
          <line x1="330" y1="255" x2="330" y2="90" stroke="#2563EB" stroke-width="3" marker-end="url(#arrow)"/>
          <text x="345" y="95" font-size="22" text-anchor="middle">N θ</text>
          <g transform="translate(10 20) scale(1.2)">
            <circle cx="40" cy="40" r="8" fill="none" stroke="#D2483C"/>
          </g>
        </svg>
    """.trimIndent()

    @Test
    fun `合法示意图通过并输出规范化 SVG`() {
        val result = MiniSvgSanitizer.sanitize(validSvg)

        assertTrue(result.errors.joinToString { it.toString() }, result.ok)
        val document = result.document!!
        assertEquals(640f, document.viewBox.width, 0.001f)
        assertEquals(420f, document.viewBox.height, 0.001f)
        val normalized = result.normalizedSvg
        assertNotNull(normalized)
        assertTrue(normalized!!.contains("xmlns=\"http://www.w3.org/2000/svg\""))
        assertTrue(normalized.contains("marker-end=\"url(#arrow)\""))
    }

    @Test
    fun `同一输入规范化输出稳定且颜色归一化`() {
        val reordered = validSvg
            .replace("fill=\"#F3F0E8\" stroke=\"#1F2328\"", "stroke=\"#1F2328\" fill=\"#f3f0e8\"")
        val first = MiniSvgSanitizer.sanitize(validSvg)
        val second = MiniSvgSanitizer.sanitize(reordered)

        assertEquals(first.normalizedSvg, second.normalizedSvg)
        assertTrue(first.normalizedSvg!!.contains("fill=\"#f3f0e8\""))
    }

    @Test
    fun `缺少 viewBox 报错并带行号`() {
        val result = MiniSvgSanitizer.sanitize(
            """<svg xmlns="http://www.w3.org/2000/svg"><line x1="0" y1="0" x2="10" y2="10"/></svg>""",
        )

        assertFalse(result.ok)
        val error = result.errors.first()
        assertEquals(MiniSvgSanitizer.CODE_VIEWBOX, error.code)
        assertEquals(1, error.line)
    }

    @Test
    fun `script 与 foreignObject 被拒绝且行号可读`() {
        val script = MiniSvgSanitizer.sanitize(
            """
            <svg viewBox="0 0 100 100" xmlns="http://www.w3.org/2000/svg">
              <script>alert(1)</script>
            </svg>
            """.trimIndent(),
        )
        assertFalse(script.ok)
        val scriptError = script.errors.first { it.code == MiniSvgSanitizer.CODE_TAG }
        assertTrue(scriptError.message.contains("script"))
        assertTrue("行号应指向 script 所在行", scriptError.line >= 2)

        val foreign = MiniSvgSanitizer.sanitize(
            """
            <svg viewBox="0 0 100 100" xmlns="http://www.w3.org/2000/svg">
              <foreignObject x="0" y="0" width="10" height="10"/>
            </svg>
            """.trimIndent(),
        )
        assertFalse(foreign.ok)
        assertTrue(foreign.errors.any { it.code == MiniSvgSanitizer.CODE_TAG })
    }

    @Test
    fun `DOCTYPE 与外部实体在解析前被拒绝`() {
        val result = MiniSvgSanitizer.sanitize(
            """
            <?xml version="1.0"?>
            <!DOCTYPE svg [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
            <svg viewBox="0 0 10 10" xmlns="http://www.w3.org/2000/svg">
              <text x="1" y="1">&xxe;</text>
            </svg>
            """.trimIndent(),
        )

        assertFalse(result.ok)
        assertTrue(result.errors.any { it.code == MiniSvgSanitizer.CODE_PARSE })
        assertEquals(2, result.errors.first().line)
    }

    @Test
    fun `未知属性与 style 被拒绝`() {
        val result = MiniSvgSanitizer.sanitize(
            """
            <svg viewBox="0 0 100 100" xmlns="http://www.w3.org/2000/svg">
              <line x1="0" y1="0" x2="10" y2="10" stroke="#1F2328" onclick="x" style="stroke:red"/>
            </svg>
            """.trimIndent(),
        )

        assertFalse(result.ok)
        val messages = result.errors.filter { it.code == MiniSvgSanitizer.CODE_ATTR }.map { it.message }
        assertTrue(messages.any { it.contains("onclick") })
        assertTrue(messages.any { it.contains("style") })
    }

    @Test
    fun `颜色只接受十六进制与内置 token`() {
        val rgb = MiniSvgSanitizer.sanitize(
            """<svg viewBox="0 0 10 10" xmlns="http://www.w3.org/2000/svg"><rect width="5" height="5" fill="rgb(1,2,3)"/></svg>""",
        )
        assertFalse(rgb.ok)
        assertTrue(rgb.errors.any { it.code == MiniSvgSanitizer.CODE_ATTR })

        val short = MiniSvgSanitizer.sanitize(
            """<svg viewBox="0 0 10 10" xmlns="http://www.w3.org/2000/svg"><rect width="5" height="5" fill="#abc"/></svg>""",
        )
        assertTrue(short.ok)
        assertTrue(short.normalizedSvg!!.contains("#aabbcc"))

        val current = MiniSvgSanitizer.sanitize(
            """<svg viewBox="0 0 10 10" xmlns="http://www.w3.org/2000/svg"><rect width="5" height="5" fill="currentColor"/></svg>""",
        )
        assertTrue(current.ok)
    }

    @Test
    fun `自定义箭头与 url 外链被拒绝`() {
        val result = MiniSvgSanitizer.sanitize(
            """
            <svg viewBox="0 0 100 100" xmlns="http://www.w3.org/2000/svg">
              <line x1="0" y1="0" x2="10" y2="10" stroke="#1F2328" marker-end="url(#myArrow)"/>
              <rect width="5" height="5" fill="url(http://example.com/x)"/>
            </svg>
            """.trimIndent(),
        )

        assertFalse(result.ok)
        assertTrue(result.errors.count { it.code == MiniSvgSanitizer.CODE_ATTR } >= 2)
    }

    @Test
    fun `嵌套深度超过上限`() {
        val svg = buildString {
            append("""<svg viewBox="0 0 100 100" xmlns="http://www.w3.org/2000/svg">""")
            repeat(13) { append("<g>") }
            append("""<line x1="0" y1="0" x2="10" y2="10" stroke="#1F2328"/>""")
            repeat(13) { append("</g>") }
            append("</svg>")
        }

        val result = MiniSvgSanitizer.sanitize(svg)

        assertFalse(result.ok)
        assertTrue(result.errors.any { it.code == MiniSvgSanitizer.CODE_SIZE && it.message.contains("嵌套深度") })
    }

    @Test
    fun `元素数量超过上限`() {
        val svg = buildString {
            append("""<svg viewBox="0 0 100 100" xmlns="http://www.w3.org/2000/svg">""")
            repeat(MiniSvgSanitizer.MAX_ELEMENTS + 1) {
                append("""<line x1="0" y1="0" x2="1" y2="1" stroke="#1F2328"/>""")
            }
            append("</svg>")
        }

        val result = MiniSvgSanitizer.sanitize(svg)

        assertFalse(result.ok)
        assertTrue(result.errors.any { it.code == MiniSvgSanitizer.CODE_SIZE && it.message.contains("元素数量") })
    }

    @Test
    fun `单条文本超过上限`() {
        val longText = "字".repeat(MiniSvgSanitizer.MAX_TEXT_CHARS + 1)
        val result = MiniSvgSanitizer.sanitize(
            """<svg viewBox="0 0 100 100" xmlns="http://www.w3.org/2000/svg"><text x="1" y="1">$longText</text></svg>""",
        )

        assertFalse(result.ok)
        assertTrue(result.errors.any { it.code == MiniSvgSanitizer.CODE_TEXT })
    }

    @Test
    fun `非法路径字符与奇数 points 被拒绝`() {
        val badPath = MiniSvgSanitizer.sanitize(
            """<svg viewBox="0 0 100 100" xmlns="http://www.w3.org/2000/svg"><path d="M0 0 L10 10; evil"/></svg>""",
        )
        assertFalse(badPath.ok)
        assertTrue(badPath.errors.any { it.code == MiniSvgSanitizer.CODE_ATTR })

        val oddPoints = MiniSvgSanitizer.sanitize(
            """<svg viewBox="0 0 100 100" xmlns="http://www.w3.org/2000/svg"><polyline points="0,0 10,10 20" stroke="#1F2328"/></svg>""",
        )
        assertFalse(oddPoints.ok)
        assertTrue(oddPoints.errors.any { it.code == MiniSvgSanitizer.CODE_ATTR })
    }

    @Test
    fun `非法虚线与 transform 被拒绝`() {
        val dash = MiniSvgSanitizer.sanitize(
            """<svg viewBox="0 0 100 100" xmlns="http://www.w3.org/2000/svg"><line x1="0" y1="0" x2="10" y2="10" stroke="#1F2328" stroke-dasharray="1,-2"/></svg>""",
        )
        assertFalse(dash.ok)
        assertTrue(dash.errors.any { it.code == MiniSvgSanitizer.CODE_ATTR })

        val transform = MiniSvgSanitizer.sanitize(
            """<svg viewBox="0 0 100 100" xmlns="http://www.w3.org/2000/svg"><g transform="translate("><line x1="0" y1="0" x2="1" y2="1" stroke="#1F2328"/></g></svg>""",
        )
        assertFalse(transform.ok)
        assertTrue(transform.errors.any { it.code == MiniSvgSanitizer.CODE_ATTR })
    }

    @Test
    fun `text 内不允许嵌套元素`() {
        val result = MiniSvgSanitizer.sanitize(
            """
            <svg viewBox="0 0 100 100" xmlns="http://www.w3.org/2000/svg">
              <text x="1" y="1"><tspan>坏</tspan></text>
            </svg>
            """.trimIndent(),
        )

        assertFalse(result.ok)
        assertTrue(result.errors.any { it.code == MiniSvgSanitizer.CODE_TEXT && it.message.contains("text") })
    }

    @Test
    fun `title 与 desc 允许且不计入渲染`() {
        val result = MiniSvgSanitizer.sanitize(
            """
            <svg viewBox="0 0 100 100" xmlns="http://www.w3.org/2000/svg">
              <title>标题</title>
              <desc>说明</desc>
              <rect width="10" height="10" fill="#1F2328"/>
            </svg>
            """.trimIndent(),
        )

        assertTrue(result.ok)
        val tags = result.document!!.children.filterIsInstance<MiniSvgNode.Element>().map { it.tag }
        assertEquals(listOf("title", "desc", "rect"), tags)
    }

    @Test
    fun `超过字节上限直接拒绝`() {
        val huge = "M0 0" + " L1 1".repeat(50_000)
        val result = MiniSvgSanitizer.sanitize(
            """<svg viewBox="0 0 100 100" xmlns="http://www.w3.org/2000/svg"><path d="$huge"/></svg>""",
        )

        assertFalse(result.ok)
        assertTrue(result.errors.any { it.code == MiniSvgSanitizer.CODE_SIZE })
    }

    @Test
    fun `transform 解析按书写顺序组合`() {
        val matrix = SvgTransformParser.parse("translate(10 20) scale(2)")!!
        assertEquals(2f, matrix.a, 0.001f)
        assertEquals(2f, matrix.d, 0.001f)
        assertEquals(10f, matrix.e, 0.001f)
        assertEquals(20f, matrix.f, 0.001f)
        assertEquals(null, SvgTransformParser.parse("translate(10"))
    }

    @Test
    fun `内置示意图技能的全部示例都能通过校验`() {
        val examples = Regex("```milkdiagram[^\\n]*\\n([\\s\\S]*?)```")
            .findAll(BuiltinSkills.diagramAuthoring.content)
            .toList()

        assertTrue("diagram_authoring 至少应包含 5 类示例", examples.size >= 5)
        examples.forEachIndexed { index, match ->
            val result = MiniSvgSanitizer.sanitize(match.groupValues[1].trim())
            assertTrue(
                "示例 ${index + 1} 校验失败:${result.errors.joinToString { it.toString() }}",
                result.ok,
            )
        }
    }
}
