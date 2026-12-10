package com.milknote.agent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 历史剥离:受控块只留摘要,完整 DSL/SVG 不回灌模型。 */
class HistoryDigestTest {

    private val mixed = """
        前文
        ```milkquiz title="1.2 自测" total="20"
        ### 1. [单选][4分] 题干不应进入历史
        A. 选项甲
        B. 选项乙
        ::: answer
        A
        :::
        ```
        中间
        ```milksteps title="一一对应"
        ::: step 第 1 组
        <svg viewBox="0 0 10 10"><text x="1" y="5">A</text></svg>
        :::
        ::: step 第 2 组
        <svg viewBox="0 0 10 10"><text x="1" y="5">B</text></svg>
        :::
        ```
        ```milkchart type="line" title="成绩"
        集合 | 80
        运算 | 100
        ```
        ```milkdiagram title="受力图"
        <svg viewBox="0 0 10 10"><line x1="0" y1="0" x2="5" y2="5"/></svg>
        ```
        ```milkdoc title="笔记.md"
        正文内容
        ```
        结尾
    """.trimIndent()

    @Test
    fun `受控块压成标题与数量摘要`() {
        val digest = PromptEngine.digestHistoryText(mixed)

        assertTrue(digest.contains("[测验: 1.2 自测, 1 题]"))
        assertTrue(digest.contains("[分步图: 一一对应, 2 帧]"))
        assertTrue(digest.contains("[图表: 成绩, line]"))
        assertTrue(digest.contains("[示意图: 受力图]"))
        assertTrue(digest.contains("[文档: 笔记.md, 4 字]"))
        assertTrue(digest.contains("前文"))
        assertTrue(digest.contains("结尾"))

        assertFalse(digest.contains("<svg"))
        assertFalse(digest.contains("milkquiz"))
        assertFalse(digest.contains("题干不应进入历史"))
        assertFalse(digest.contains("选项甲"))
        assertFalse(digest.contains("正文内容"))
    }

    @Test
    fun `未闭合块也不泄漏半截正文`() {
        val open = """
            说明
            ```milkquiz title="半截"
            ### 1. [单选] 这段不能出现
            A. 也不能出现
        """.trimIndent()
        val digest = PromptEngine.digestHistoryText(open)
        assertTrue(digest.contains("[测验: 半截, 1 题]"))
        assertFalse(digest.contains("这段不能出现"))
        assertFalse(digest.contains("也不能出现"))
    }

    @Test
    fun `文档内层代码围栏不会提前结束摘要`() {
        val doc = """
            ```milkdoc title="带代码.md"
            # 标题
            ```kotlin
            val x = 1
            ```
            收尾文字
            ```
        """.trimIndent()
        val digest = PromptEngine.digestHistoryText(doc)
        assertTrue(digest.contains("[文档: 带代码.md,"))
        assertFalse(digest.contains("val x = 1"))
        assertFalse(digest.contains("收尾文字"))
    }

    @Test
    fun `技能启用时提示词包含测验与图表契约`() {
        val prompt = PromptEngine.systemPrompt(
            spec = Intents.all.first(),
            enabledSkills = listOf(BuiltinSkills.quizAuthoring, BuiltinSkills.interactiveVisuals),
            enabledTools = emptyList(),
        )
        assertTrue(prompt.contains("milkquiz"))
        assertTrue(prompt.contains("milksteps"))
        assertTrue(prompt.contains("milkchart"))
        assertTrue(prompt.contains("不要输出 HTML/JS"))
    }

    @Test
    fun `测验内层代码围栏不会提前结束摘要`() {
        val quiz = """
            ```milkquiz title="编程"
            ### 1. [单选] 题干
            ::: analysis
            ```kotlin
            val secret = 1
            ```
            :::
            ### 2. [判断] 第二题
            ::: answer
            正确
            :::
            ```
        """.trimIndent()
        val digest = PromptEngine.digestHistoryText(quiz)
        assertTrue(digest.contains("[测验: 编程, 2 题]"))
        assertFalse(digest.contains("val secret"))
    }

    @Test
    fun `裸 SVG 兜底清除`() {
        val digest = PromptEngine.digestHistoryText("看图\n<svg viewBox=\"0 0 10 10\"><text>A</text></svg>\n完")
        assertFalse(digest.contains("<svg"))
        assertTrue(digest.contains("[示意图]"))
    }

    @Test
    fun `课程与交互块只留标题摘要`() {
        val text = """
            前言
            ```milklesson title="第一章" course="c"
            - [x] 1.1 集合
            - [ ] 1.2 无限集
            ::: gate quiz="q" pass="80"
            开始
            :::
            ```
            ```milkstats title="模拟卷" course="c" quiz="q"
            ```
            ```milkinteractive type="pigeonhole" title="鸽笼" pigeons="4" holes="3"
            ```
            ```milkplot title="映射" xMin="-6" xMax="6"
            expr: arctan(x)/pi + 0.5
            ```
            ```milkcards title="对比"
            ::: card title="A"
            内容不应进入历史
            :::
            ```
            ```milkderivation title="链"
            A ⊆ A
            <> 幂集
            => 恒成立
            ```
        """.trimIndent()
        val digest = PromptEngine.digestHistoryText(text)
        assertTrue(digest.contains("[课程: 第一章, 2 讲]"))
        assertTrue(digest.contains("[学情: 模拟卷, q]"))
        assertTrue(digest.contains("[交互实验: 鸽笼, pigeonhole]"))
        assertTrue(digest.contains("[函数图: 映射, 1 条曲线]"))
        assertTrue(digest.contains("[卡片: 对比, 1 张]"))
        assertTrue(digest.contains("[推导链: 链, 2 步]"))
        assertFalse(digest.contains("pigeons=\"4\""))
        assertFalse(digest.contains("arctan"))
        assertFalse(digest.contains("内容不应进入历史"))
    }

    @Test
    fun `历史总量受预算控制`() {
        val long = "长内容".repeat(2_000) // 6000 字 → 单条截到 4000
        val messages = (1..8).map { index ->
            "user" to "第 $index 条\n$long"
        }
        val history = PromptEngine.windowedHistory(messages)
        val total = history.sumOf { it.content.length }
        assertTrue("历史总字数应受预算控制,实际 $total", total <= 12_000)
        assertTrue(history.isNotEmpty())
        assertTrue(history.first().content.contains("第 1 条"))
        assertTrue(history.last().content.contains("第 8 条"))
    }
}
