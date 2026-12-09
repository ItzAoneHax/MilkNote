package com.milknote.app.diagram

import java.io.File
import java.security.MessageDigest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * 示意图资产(AGENT-VISUAL §5.5):内容寻址 PNG + 同名 `.diagram.json` sidecar。
 *
 * - PNG:`images/diagram_<sha256 前 24>.png`,以 PNG 字节做 hash(同图天然去重);
 * - sidecar:`images/diagram_<hash>.diagram.json`,由 `.png` 直接替换后缀即可查找;
 * - 只写笔记本自己的 images/ 目录,随 `.milk` 备份/导出走。
 */
object DiagramAsset {

    const val VERSION = 1
    const val KIND = "diagram"
    const val RENDERER = "milk-minisvg/1"

    fun save(
        imagesDir: File,
        png: ByteArray,
        svg: String,
        title: String?,
        style: String,
        widthPx: Int,
        heightPx: Int,
        sourcePrompt: String? = null,
        createdAt: Long = System.currentTimeMillis(),
    ): String {
        imagesDir.mkdirs()
        val hash = sha256(png).take(24)
        val name = "diagram_$hash.png"
        val file = File(imagesDir, name)
        if (!file.exists()) file.writeBytes(png)

        val sidecar = File(imagesDir, "diagram_$hash.diagram.json")
        val json = buildJsonObject {
            put("version", VERSION)
            put("kind", KIND)
            if (!title.isNullOrBlank()) put("title", title)
            put("style", style)
            put("svg", svg)
            if (!sourcePrompt.isNullOrBlank()) put("sourcePrompt", sourcePrompt)
            put("renderer", RENDERER)
            put("widthPx", widthPx)
            put("heightPx", heightPx)
            put("createdAt", createdAt)
        }
        sidecar.writeText(json.toString())
        return "images/$name"
    }

    /** 由 ImageElement.src 找 sidecar;不是 diagram 资产或路径不合法时返回 null。 */
    fun sidecarFor(notebookDir: File, pngRelPath: String): File? {
        val rel = pngRelPath.replace('\\', '/').trimStart('/')
        if (!rel.startsWith("images/") || !rel.endsWith(".png")) return null
        val name = rel.substringAfterLast('/')
        if (!name.startsWith("diagram_")) return null
        val base = name.removeSuffix(".png")
        return File(notebookDir, "images/$base.diagram.json")
    }

    fun readSidecar(notebookDir: File, pngRelPath: String): DiagramSidecar? {
        val file = sidecarFor(notebookDir, pngRelPath) ?: return null
        if (!file.isFile) return null
        return runCatching {
            val obj = Json.parseToJsonElement(file.readText()).jsonObject
            DiagramSidecar(
                title = obj["title"]?.jsonPrimitive?.contentOrNull,
                style = obj["style"]?.jsonPrimitive?.contentOrNull ?: "print",
                svg = obj["svg"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                sourcePrompt = obj["sourcePrompt"]?.jsonPrimitive?.contentOrNull,
                widthPx = obj["widthPx"]?.jsonPrimitive?.intOrNull ?: 0,
                heightPx = obj["heightPx"]?.jsonPrimitive?.intOrNull ?: 0,
            )
        }.getOrNull()
    }

    fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }

    data class DiagramSidecar(
        val title: String?,
        val style: String,
        val svg: String,
        val sourcePrompt: String?,
        val widthPx: Int,
        val heightPx: Int,
    )
}
