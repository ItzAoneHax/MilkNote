package com.milknote.app.agent

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * 课程与学情存储(AI 面板私有,不进入页面模型):
 * - 优先 `<notebookDir>/agent/learning/<courseId>.json`;notebookDir 本身已是 `<id>.milk`;
 * - 没有笔记本上下文时落应用 filesDir/agent/learning;
 * - 只存状态与统计,不存答案正文、完整题目或云同步数据;
 * - 写入失败只返回 false,由卡片提示,不影响作答/浏览。
 *
 * 课程进度以讲次完成数推导;显式 progress 只在没有讲次状态时作为初始值。
 */
class LearningStore(
    private val appFilesDir: () -> File?,
    private val notebookDir: (String) -> File?,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    private val _revision = MutableStateFlow(0L)

    /** 写入代际:课程卡/学情卡观察它以在提交测验后刷新。 */
    val revision: StateFlow<Long> = _revision

    fun load(courseId: String, notebookId: String? = null): LearningState? {
        val file = fileFor(courseId, notebookId) ?: return null
        if (!file.isFile) return null
        return runCatching { parseState(file.readText(), courseId) }.getOrNull()
    }

    fun save(state: LearningState, notebookId: String? = null): Boolean {
        val dir = resolveDir(notebookId) ?: return false
        val id = safeFileId(state.courseId)
        val target = File(dir, "$id.json")
        val json = encodeState(state)
        return runCatching {
            dir.mkdirs()
            val temp = File(dir, "$id.json.tmp")
            temp.writeText(json)
            runCatching {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }.getOrElse {
                target.writeText(json)
                temp.delete()
            }
            true
        }.getOrDefault(false).also { ok ->
            if (ok) _revision.value = _revision.value + 1
        }
    }

    fun recordAttempt(
        courseId: String,
        attempt: LearningAttempt,
        notebookId: String? = null,
    ): LearningState? {
        val current = load(courseId, notebookId) ?: LearningState(
            courseId = courseId,
            updatedAt = clock(),
        )
        val next = current.copy(
            attempts = (current.attempts + attempt).takeLast(MAX_ATTEMPTS),
            updatedAt = clock(),
        )
        return if (save(next, notebookId)) next else null
    }

    /**
     * 给下一轮 system 的一行摘要:进度 + 最近一次测验 + 薄弱模块。
     * 不包含题目正文、选项或答案。
     */
    fun courseDigest(courseId: String, notebookId: String? = null): String? {
        val state = load(courseId, notebookId) ?: return null
        val progress = effectiveProgress(state)
        val done = state.lessons.filter { it.done }.map { it.id }
        val last = state.attempts.lastOrNull()
        val weak = last?.modules
            ?.filter { it.value.total > 0 && it.value.correct * 100 < it.value.total * 60 }
            ?.keys
            ?.take(3)
            ?.toList()
            .orEmpty()
        return buildString {
            append("课程 ").append(state.courseId)
            append(" 进度 ").append(progress).append('%')
            if (done.isNotEmpty()) append("，已完成 ").append(done.joinToString("、"))
            if (last != null) {
                append("；上次测验 ").append(last.score).append('/').append(last.maxScore)
            }
            if (weak.isNotEmpty()) append("；薄弱模块 ").append(weak.joinToString("、"))
        }
    }

    /** 笔记本级摘要:取最近更新的课程。 */
    fun notebookDigest(notebookId: String?): String? {
        val dir = resolveDir(notebookId) ?: return null
        if (!dir.isDirectory) return null
        val latest = dir.listFiles { file -> file.isFile && file.extension == "json" }
            ?.mapNotNull { file ->
                runCatching { parseState(file.readText(), file.nameWithoutExtension) }.getOrNull()
            }
            ?.maxByOrNull { it.updatedAt }
            ?: return null
        return courseDigest(latest.courseId, notebookId)
    }

    fun listCourses(notebookId: String? = null): List<LearningState> {
        val dir = resolveDir(notebookId) ?: return emptyList()
        if (!dir.isDirectory) return emptyList()
        return dir.listFiles { file -> file.isFile && file.extension == "json" }
            ?.mapNotNull { file ->
                runCatching { parseState(file.readText(), file.nameWithoutExtension) }.getOrNull()
            }
            ?.sortedByDescending { it.updatedAt }
            .orEmpty()
    }

    // ==================== 文件与 JSON ====================

    fun resolveDir(notebookId: String? = null): File? {
        val notebook = notebookId
            ?.takeIf { it.isNotBlank() }
            ?.let { runCatching { notebookDir(it) }.getOrNull() }
        if (notebook != null) {
            // notebookDir 在本项目里通常已是 `<id>.milk`;只有拿到父目录时才补 `.milk`。
            val base = if (notebook.name.endsWith(".milk", ignoreCase = true)) {
                notebook
            } else {
                File(notebook, ".milk")
            }
            return File(base, NOTEBOOK_DIR)
        }
        val files = appFilesDir() ?: return null
        return File(files, FALLBACK_DIR)
    }

    private fun fileFor(courseId: String, notebookId: String?): File? =
        resolveDir(notebookId)?.let { File(it, "${safeFileId(courseId)}.json") }

    private fun effectiveProgress(state: LearningState): Int {
        if (state.lessons.isNotEmpty()) {
            val done = state.lessons.count { it.done }
            return (done * 100.0 / state.lessons.size).toInt().coerceIn(0, 100)
        }
        return (state.progress ?: 0).coerceIn(0, 100)
    }

    private fun safeFileId(courseId: String): String {
        val trimmed = courseId.trim().ifBlank { "course" }
        if (trimmed.matches(Regex("[A-Za-z0-9._-]{1,80}"))) return trimmed
        return "c_" + MessageDigest.getInstance("SHA-256")
            .digest(trimmed.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(16)
    }

    private fun encodeState(state: LearningState): String {
        val root = buildJsonObject {
            put("version", VERSION)
            put("courseId", state.courseId)
            put(
                "lessons",
                JsonArray(
                    state.lessons.map { lesson ->
                        buildJsonObject {
                            put("id", lesson.id)
                            put("title", lesson.title)
                            put("status", lesson.status)
                            put("done", lesson.done)
                            lesson.minutes?.let { put("minutes", it) }
                        }
                    },
                ),
            )
            state.progress?.let { put("progress", it.coerceIn(0, 100)) }
            put(
                "attempts",
                JsonArray(
                    state.attempts.map { attempt ->
                        buildJsonObject {
                            put("quizId", attempt.quizId)
                            put("score", attempt.score)
                            put("maxScore", attempt.maxScore)
                            put("questionCount", attempt.questionCount)
                            put("wrong", JsonArray(attempt.wrong.map { JsonPrimitive(it) }))
                            put("unanswered", JsonArray(attempt.unanswered.map { JsonPrimitive(it) }))
                            put("modules", encodeScores(attempt.modules))
                            put("types", encodeScores(attempt.types))
                            put("at", attempt.at)
                        }
                    },
                ),
            )
            put("updatedAt", state.updatedAt)
        }
        return root.toString()
    }

    private fun encodeScores(scores: Map<String, LearningScore>): JsonObject = buildJsonObject {
        scores.forEach { (key, value) ->
            put(
                key,
                buildJsonObject {
                    put("correct", value.correct)
                    put("total", value.total)
                },
            )
        }
    }

    private fun parseState(raw: String, fallbackCourseId: String): LearningState? {
        val root = Json.parseToJsonElement(raw).jsonObject
        if (root["version"]?.jsonPrimitive?.intOrNull != VERSION) return null
        val courseId = root["courseId"]?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.isNotBlank() }
            ?: fallbackCourseId
        val lessons = root["lessons"]?.jsonArray?.mapNotNull { element ->
            val obj = element.jsonObject
            val id = obj["id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (id.isEmpty()) return@mapNotNull null
            LearningLesson(
                id = id,
                title = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                status = obj["status"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                done = obj["done"]?.jsonPrimitive?.booleanOrNull ?: false,
                minutes = obj["minutes"]?.jsonPrimitive?.intOrNull,
            )
        }.orEmpty()
        val attempts = root["attempts"]?.jsonArray?.mapNotNull { element ->
            val obj = element.jsonObject
            val quizId = obj["quizId"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (quizId.isEmpty()) return@mapNotNull null
            LearningAttempt(
                quizId = quizId,
                score = obj["score"]?.jsonPrimitive?.intOrNull ?: 0,
                maxScore = obj["maxScore"]?.jsonPrimitive?.intOrNull ?: 0,
                questionCount = obj["questionCount"]?.jsonPrimitive?.intOrNull ?: 0,
                wrong = obj["wrong"]?.jsonArray?.mapNotNull { it.jsonPrimitive.intOrNull }.orEmpty(),
                unanswered = obj["unanswered"]?.jsonArray
                    ?.mapNotNull { it.jsonPrimitive.intOrNull }
                    .orEmpty(),
                modules = parseScores(obj["modules"]),
                types = parseScores(obj["types"]),
                at = obj["at"]?.jsonPrimitive?.longOrNull ?: 0L,
            )
        }.orEmpty()
        return LearningState(
            courseId = courseId,
            lessons = lessons,
            progress = root["progress"]?.jsonPrimitive?.intOrNull,
            attempts = attempts,
            updatedAt = root["updatedAt"]?.jsonPrimitive?.longOrNull ?: 0L,
        )
    }

    private fun parseScores(element: kotlinx.serialization.json.JsonElement?): Map<String, LearningScore> {
        val obj = element?.jsonObject ?: return emptyMap()
        val out = LinkedHashMap<String, LearningScore>()
        obj.forEach { (key, value) ->
            val entry = value.jsonObject
            out[key] = LearningScore(
                correct = entry["correct"]?.jsonPrimitive?.intOrNull ?: 0,
                total = entry["total"]?.jsonPrimitive?.intOrNull ?: 0,
            )
        }
        return out
    }

    companion object {
        const val VERSION = 1
        private const val MAX_ATTEMPTS = 100
        // notebookDir 本身已是 `<id>.milk`;与 AgentStore 的 `agent/sessions` 同级。
        private const val NOTEBOOK_DIR = "agent/learning"
        private const val FALLBACK_DIR = "agent/learning"
    }
}

data class LearningState(
    val courseId: String,
    val lessons: List<LearningLesson> = emptyList(),
    val progress: Int? = null,
    val attempts: List<LearningAttempt> = emptyList(),
    val updatedAt: Long = 0L,
)

data class LearningLesson(
    val id: String,
    val title: String,
    val status: String = "",
    val done: Boolean = false,
    val minutes: Int? = null,
)

data class LearningAttempt(
    val quizId: String,
    val score: Int,
    val maxScore: Int,
    val questionCount: Int = 0,
    val wrong: List<Int> = emptyList(),
    val unanswered: List<Int> = emptyList(),
    val modules: Map<String, LearningScore> = emptyMap(),
    val types: Map<String, LearningScore> = emptyMap(),
    val at: Long = 0L,
)

data class LearningScore(
    val correct: Int,
    val total: Int,
) {
    val accuracy: Float
        get() = if (total <= 0) 0f else correct.toFloat() / total
}
