package com.milknote.app.agent

import com.milknote.app.ui.agent.QuizAnswer
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * 测验答题记录(独立于 AgentMessage schema):
 * - 优先 `<notebookDir>/agent/quizzes/<key>.json`(notebookDir 本身已是 `<id>.milk`),随笔记本备份;
 * - 没有笔记本上下文时落在应用 filesDir/agent/quizzes;
 * - key = sha256(sessionId + blockIndex + blockSource),同一题重复出现也不会串答案。
 *
 * 写入失败只返回 false,由卡片提示,不影响作答。
 */
class QuizAnswerStore(
    private val appFilesDir: () -> File?,
    private val notebookDir: (String) -> File?,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    fun keyFor(sessionId: String?, blockIndex: Int, source: String): String {
        val payload = "${sessionId.orEmpty()}\u0000$blockIndex\u0000$source"
        return MessageDigest.getInstance("SHA-256")
            .digest(payload.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    fun resolveDir(notebookId: String?): File? {
        val notebook = notebookId
            ?.takeIf { it.isNotBlank() }
            ?.let { runCatching { notebookDir(it) }.getOrNull() }
        if (notebook != null) return File(notebook, NOTEBOOK_DIR)
        val files = appFilesDir() ?: return null
        return File(files, FALLBACK_DIR)
    }

    fun load(notebookId: String?, key: String): QuizStoredState? {
        val file = fileFor(notebookId, key) ?: return null
        if (!file.isFile) return null
        return runCatching {
            val root = Json.parseToJsonElement(file.readText()).jsonObject
            if (root["version"]?.jsonPrimitive?.intOrNull != VERSION) return null
            if (root["key"]?.jsonPrimitive?.contentOrNull != key) return null
            val answers = LinkedHashMap<Int, QuizAnswer>()
            root["answers"]?.jsonArray?.forEach { element ->
                val entry = element.jsonObject
                val number = entry["number"]?.jsonPrimitive?.intOrNull ?: return@forEach
                val labels = entry["labels"]?.jsonArray
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                    ?.filter { it.isNotBlank() }
                    ?.toSet()
                    .orEmpty()
                answers[number] = if (labels.isNotEmpty()) {
                    QuizAnswer.Choice(labels)
                } else {
                    QuizAnswer.Text(entry["text"]?.jsonPrimitive?.contentOrNull.orEmpty())
                }
            }
            QuizStoredState(
                key = key,
                answers = answers,
                submitted = root["submitted"]?.jsonPrimitive?.booleanOrNull ?: false,
                score = root["score"]?.jsonPrimitive?.intOrNull ?: 0,
                maxScore = root["maxScore"]?.jsonPrimitive?.intOrNull ?: 0,
                updatedAt = root["updatedAt"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L,
            )
        }.getOrNull()
    }

    fun save(
        notebookId: String?,
        key: String,
        answers: Map<Int, QuizAnswer>,
        submitted: Boolean,
        score: Int,
        maxScore: Int,
    ): Boolean {
        val dir = resolveDir(notebookId) ?: return false
        val target = File(dir, "$key.json")
        val json = buildJsonObject {
            put("version", VERSION)
            put("key", key)
            put(
                "answers",
                JsonArray(
                    answers.entries.sortedBy { it.key }.map { (number, answer) ->
                        buildJsonObject {
                            put("number", number)
                            when (answer) {
                                is QuizAnswer.Choice -> put(
                                    "labels",
                                    JsonArray(answer.labels.sorted().map { JsonPrimitive(it) }),
                                )

                                is QuizAnswer.Text -> put("text", answer.value)
                            }
                        }
                    },
                ),
            )
            put("submitted", submitted)
            put("score", score)
            put("maxScore", maxScore)
            put("updatedAt", clock())
        }
        return runCatching {
            dir.mkdirs()
            val temp = File(dir, "$key.json.tmp")
            temp.writeText(json.toString())
            runCatching {
                Files.move(
                    temp.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                )
            }.getOrElse {
                target.writeText(json.toString())
                temp.delete()
            }
            true
        }.getOrDefault(false)
    }

    fun clear(notebookId: String?, key: String): Boolean {
        val file = fileFor(notebookId, key) ?: return false
        return runCatching { !file.exists() || file.delete() }.getOrDefault(false)
    }

    private fun fileFor(notebookId: String?, key: String): File? =
        resolveDir(notebookId)?.let { File(it, "$key.json") }

    companion object {
        const val VERSION = 1
        // notebookDir 本身已是 `<id>.milk`;与 AgentStore 的 `agent/sessions` 同级,避免再套一层 .milk
        private const val NOTEBOOK_DIR = "agent/quizzes"
        private const val FALLBACK_DIR = "agent/quizzes"
    }
}

data class QuizStoredState(
    val key: String,
    val answers: Map<Int, QuizAnswer>,
    val submitted: Boolean,
    val score: Int,
    val maxScore: Int,
    val updatedAt: Long,
)
