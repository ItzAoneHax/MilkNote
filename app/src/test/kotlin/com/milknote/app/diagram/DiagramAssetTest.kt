package com.milknote.app.diagram

import java.io.File
import java.nio.file.Files
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 示意图资产(§5.5):内容 hash 命名、sidecar 查找与去重 */
class DiagramAssetTest {

    private fun tempRoot(): File = Files.createTempDirectory("milk-diagram-test").toFile()

    @Test
    fun `保存内容寻址 PNG 与 sidecar`() {
        val root = tempRoot()
        val images = File(root, "images")
        val png = byteArrayOf(1, 2, 3, 4, 5)

        val rel = DiagramAsset.save(
            imagesDir = images,
            png = png,
            svg = """<svg viewBox="0 0 10 10"><text x="1" y="1">N</text></svg>""",
            title = "斜面上的物块",
            style = "ink",
            widthPx = 1600,
            heightPx = 1050,
            sourcePrompt = "画一个受力分析图",
            createdAt = 1760000000000L,
        )

        assertTrue(rel.startsWith("images/diagram_"))
        assertTrue(rel.endsWith(".png"))
        val pngFile = File(root, rel)
        assertTrue(pngFile.isFile)
        assertArrayEquals(png, pngFile.readBytes())

        val sidecar = DiagramAsset.sidecarFor(root, rel)
        assertTrue(sidecar != null && sidecar.isFile)
        val name = rel.substringAfterLast('/').removeSuffix(".png")
        assertEquals("$name.diagram.json", sidecar!!.name)

        val json = Json.parseToJsonElement(sidecar.readText()).jsonObject
        assertEquals(1, json["version"]!!.jsonPrimitive.content.toInt())
        assertEquals("diagram", json["kind"]!!.jsonPrimitive.content)
        assertEquals("斜面上的物块", json["title"]!!.jsonPrimitive.content)
        assertEquals("ink", json["style"]!!.jsonPrimitive.content)
        assertEquals("milk-minisvg/1", json["renderer"]!!.jsonPrimitive.content)
        assertEquals("1600", json["widthPx"]!!.jsonPrimitive.content)
        assertEquals("画一个受力分析图", json["sourcePrompt"]!!.jsonPrimitive.content)

        val read = DiagramAsset.readSidecar(root, rel)!!
        assertEquals("斜面上的物块", read.title)
        assertEquals("ink", read.style)
        assertEquals(1600, read.widthPx)
        assertEquals(1050, read.heightPx)
    }

    @Test
    fun `相同 PNG 去重且路径稳定`() {
        val root = tempRoot()
        val images = File(root, "images")
        val png = ByteArray(64) { (it * 7).toByte() }

        val first = DiagramAsset.save(images, png, "<svg/>", "A", "print", 1200, 800)
        val second = DiagramAsset.save(images, png, "<svg/>", "A", "print", 1200, 800)

        assertEquals(first, second)
        val pngs = images.listFiles().orEmpty().filter { it.name.endsWith(".png") }
        assertEquals(1, pngs.size)
    }

    @Test
    fun `sidecar 只匹配 diagram 资产`() {
        val root = tempRoot()
        assertNull(DiagramAsset.sidecarFor(root, "images/graph_123.png"))
        assertNull(DiagramAsset.sidecarFor(root, "diagram_123.png"))
        assertNull(DiagramAsset.sidecarFor(root, "images/diagram_123.jpg"))
        assertNull("缺少 sidecar 时返回 null", DiagramAsset.readSidecar(root, "images/diagram_123.png"))
    }
}
