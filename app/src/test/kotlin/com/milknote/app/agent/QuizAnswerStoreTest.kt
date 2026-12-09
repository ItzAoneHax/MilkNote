package com.milknote.app.agent

import com.milknote.app.ui.agent.QuizAnswer
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 答题记录 key、路径与读写(纯 JVM)。 */
class QuizAnswerStoreTest {

    private val root: File = Files.createTempDirectory("quiz-store").toFile()
    private val notebook: File = File(root, "notebooks/nb.milk")
    private val store = QuizAnswerStore(
        appFilesDir = { root },
        notebookDir = { notebook },
        clock = { 1234L },
    )

    @After
    fun cleanup() {
        root.deleteRecursively()
    }

    @Test
    fun `key 对会话与块序号稳定且不同题不串`() {
        val a = store.keyFor("session-1", 0, "quiz-source")
        val b = store.keyFor("session-1", 0, "quiz-source")
        val c = store.keyFor("session-1", 1, "quiz-source")
        val d = store.keyFor("session-2", 0, "quiz-source")
        assertEquals(a, b)
        assertNotEquals(a, c)
        assertNotEquals(a, d)
        assertEquals(64, a.length)
    }

    @Test
    fun `提交记录写入笔记本并可按 key 恢复`() {
        val key = store.keyFor("s", 0, "src")
        val answers = mapOf(
            1 to QuizAnswer.Choice(setOf("D")),
            2 to QuizAnswer.Text("ℵ0"),
        )
        assertTrue(store.save("nb", key, answers, submitted = true, score = 8, maxScore = 10))

        val file = File(notebook, "agent/quizzes/$key.json")
        assertTrue(file.isFile)

        val loaded = store.load("nb", key)
        assertNotNull(loaded)
        assertEquals(setOf("D"), (loaded!!.answers[1] as QuizAnswer.Choice).labels)
        assertEquals("ℵ0", (loaded.answers[2] as QuizAnswer.Text).value)
        assertTrue(loaded.submitted)
        assertEquals(8, loaded.score)
        assertEquals(10, loaded.maxScore)
        assertEquals(1234L, loaded.updatedAt)
    }

    @Test
    fun `无笔记本时回退应用目录`() {
        val key = store.keyFor(null, 0, "src")
        assertTrue(store.save(null, key, mapOf(1 to QuizAnswer.Text("x")), false, 0, 5))
        assertTrue(File(root, "agent/quizzes/$key.json").isFile)
        assertNotNull(store.load(null, key))
    }

    @Test
    fun `覆盖写入与清除`() {
        val key = store.keyFor("s", 0, "src")
        assertTrue(store.save("nb", key, mapOf(1 to QuizAnswer.Text("旧")), false, 0, 5))
        assertTrue(store.save("nb", key, mapOf(1 to QuizAnswer.Text("新")), true, 5, 5))
        val loaded = store.load("nb", key)
        assertEquals("新", (loaded!!.answers[1] as QuizAnswer.Text).value)
        assertTrue(loaded.submitted)

        assertTrue(store.clear("nb", key))
        assertNull(store.load("nb", key))
        // 幂等:文件已不存在时清除仍视为成功
        assertTrue(store.clear("nb", key))
    }

    @Test
    fun `损坏文件返回 null 不影响作答`() {
        val key = store.keyFor("s", 0, "src")
        val dir = File(notebook, "agent/quizzes").apply { mkdirs() }
        File(dir, "$key.json").writeText("{ broken")
        assertNull(store.load("nb", key))
    }
}
