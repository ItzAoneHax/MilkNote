package com.milknote.app.agent

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/** 队首是待答题，掌握后移除，未掌握时移至队尾。已完成用空队列表示。 */
internal data class FlashcardReview(val pending: List<Int>) {
    fun grade(known: Boolean): FlashcardReview {
        val current = pending.firstOrNull() ?: return this
        val rest = pending.drop(1)
        return FlashcardReview(if (known) rest else rest + current)
    }

    companion object {
        fun start(count: Int) = FlashcardReview((0 until count).toList())
    }
}

/** 沿用测验的笔记本目录与内容键，复习队列独立存储，避免混入课程分数。 */
internal class FlashcardStore(private val records: QuizAnswerStore) {
    fun key(sessionId: String?, messageId: String?, blockIndex: Int, source: String): String =
        records.keyFor(sessionId, blockIndex, "${messageId.orEmpty()}\u0000$source")

    private fun file(notebookId: String?, key: String): File? {
        if (!key.matches(Regex("[0-9a-f]{64}"))) return null
        return records.resolveDir(notebookId)?.let { File(it, "flashcards/$key.json") }
    }

    @Synchronized
    fun load(notebookId: String?, key: String, count: Int): FlashcardReview {
        val initial = FlashcardReview.start(count)
        val target = file(notebookId, key) ?: return initial
        if (!target.isFile || target.length() > 64 * 1024) return initial
        return runCatching {
            val list = Json.parseToJsonElement(target.readText()).jsonArray.map { it.jsonPrimitive.int }
            require(list.size == list.distinct().size && list.all { it in 0 until count })
            FlashcardReview(list)
        }.getOrDefault(initial)
    }

    @Synchronized
    fun save(notebookId: String?, key: String, review: FlashcardReview): Boolean {
        val target = file(notebookId, key) ?: return false
        return runCatching {
            val dir = requireNotNull(target.parentFile)
            dir.mkdirs()
            val temp = File(dir, "$key.tmp")
            temp.writeText(JsonArray(review.pending.map { JsonPrimitive(it) }).toString())
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            true
        }.getOrDefault(false)
    }
}
