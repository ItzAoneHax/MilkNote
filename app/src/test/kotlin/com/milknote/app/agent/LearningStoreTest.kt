package com.milknote.app.agent

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** LearningStore:原子写、损坏回退、attempt 汇总与 digest(纯 JVM)。 */
class LearningStoreTest {

    private lateinit var root: File
    private lateinit var notebooks: File
    private lateinit var store: LearningStore

    @Before
    fun setUp() {
        root = Files.createTempDirectory("milk-learning-test").toFile()
        notebooks = File(root, "notebooks").apply { mkdirs() }
        store = LearningStore(
            appFilesDir = { File(root, "files").apply { mkdirs() } },
            notebookDir = { id -> File(notebooks, "$id.milk") },
            clock = { 1000L },
        )
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    @Test
    fun `无记录时 load 返回 null`() {
        assertNull(store.load("discrete-1", "nb1"))
    }

    @Test
    fun `保存后可读回讲次与进度`() {
        val state = LearningState(
            courseId = "discrete-1",
            lessons = listOf(
                LearningLesson("1.1", "集合", "已完成", done = true, minutes = 8),
                LearningLesson("1.2", "无限集", "", done = false),
            ),
            progress = 50,
            updatedAt = 42L,
        )
        assertTrue(store.save(state, "nb1"))
        val loaded = store.load("discrete-1", "nb1")
        assertNotNull(loaded)
        assertEquals(2, loaded!!.lessons.size)
        assertEquals("1.1", loaded.lessons.first().id)
        assertTrue(loaded.lessons.first().done)
        assertEquals(8, loaded.lessons.first().minutes)
        assertEquals(50, loaded.progress)
    }

    @Test
    fun `recordAttempt 追加并生成 digest`() {
        store.save(
            LearningState(
                courseId = "discrete-1",
                lessons = listOf(
                    LearningLesson("1.1", "集合", "完成", done = true),
                    LearningLesson("1.2", "无限集", "", done = false),
                ),
                updatedAt = 1L,
            ),
            "nb1",
        )
        val attempt = LearningAttempt(
            quizId = "exam-1",
            score = 8,
            maxScore = 10,
            questionCount = 10,
            wrong = listOf(3, 7),
            modules = mapOf(
                "集合" to LearningScore(4, 5),
                "双射" to LearningScore(1, 3),
            ),
            at = 2L,
        )
        assertNotNull(store.recordAttempt("discrete-1", attempt, "nb1"))
        val loaded = store.load("discrete-1", "nb1")
        assertEquals(1, loaded!!.attempts.size)
        val digest = store.courseDigest("discrete-1", "nb1")
        assertNotNull(digest)
        assertTrue(digest!!.contains("进度 50%"))
        assertTrue(digest.contains("上次测验 8/10"))
        assertTrue(digest.contains("双射"))
    }

    @Test
    fun `损坏文件回退为 null 且不抛异常`() {
        val dir = File(notebooks, "nb1.milk/agent/learning").apply { mkdirs() }
        File(dir, "discrete-1.json").writeText("{ 这不是 json")
        assertNull(store.load("discrete-1", "nb1"))
        assertNull(store.notebookDigest("nb1"))
    }

    @Test
    fun `保存失败返回 false 而不是崩溃`() {
        val blocked = File(root, "blocked").apply { writeText("file") }
        val broken = LearningStore(
            appFilesDir = { blocked },
            notebookDir = { null },
        )
        assertFalse(broken.save(LearningState("x"), null))
    }

    @Test
    fun `中文 courseId 使用安全文件名`() {
        assertTrue(store.save(LearningState("离散数学"), "nb1"))
        val dir = File(notebooks, "nb1.milk/agent/learning")
        val files = dir.listFiles().orEmpty().map { it.name }
        assertTrue(files.any { it.startsWith("c_") && it.endsWith(".json") })
    }

    @Test
    fun `notebookDigest 取最近更新的课程`() {
        val clock = longArrayOf(10L)
        val timed = LearningStore(
            appFilesDir = { File(root, "files") },
            notebookDir = { id -> File(notebooks, "$id.milk") },
            clock = { clock[0] },
        )
        timed.save(LearningState("a", progress = 10, updatedAt = 1L), "nb1")
        clock[0] = 20L
        timed.save(LearningState("b", progress = 20, updatedAt = 2L), "nb1")
        val digest = timed.notebookDigest("nb1")
        assertNotNull(digest)
        assertTrue(digest!!.contains("课程 b"))
        assertTrue(digest.contains("进度 20%"))
    }
}
