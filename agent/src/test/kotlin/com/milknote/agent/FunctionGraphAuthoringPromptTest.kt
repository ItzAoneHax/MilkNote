package com.milknote.agent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 所有函数图像必须走真实采样,不能退回 milkdiagram 的折线近似。 */
class FunctionGraphAuthoringPromptTest {

    @Test
    fun `系统提示把函数曲线固定到 milkplot`() {
        assertTrue(Intents.BASE_SYSTEM.contains("milkplot"))
        assertTrue(Intents.BASE_SYSTEM.contains("所有函数图像"))
        assertTrue(Intents.BASE_SYSTEM.contains("四次及以上"))
        assertTrue(Intents.BASE_SYSTEM.contains("任意次"))
        assertTrue(Intents.BASE_SYSTEM.contains("不要用 milkdiagram"))
    }

    @Test
    fun `示意图技能不再教贝塞尔近似函数曲线`() {
        val skill = BuiltinSkills.all.first { it.id == "diagram_authoring" }
        assertTrue(skill.content.contains("milkplot"))
        assertTrue(skill.content.contains("不要用 milkdiagram"))
        assertTrue(skill.content.contains("五次及以上"))
        assertFalse(skill.content.contains("Q 370 540"))
        assertFalse(skill.content.contains("贝塞尔控制点取"))
    }

    @Test
    fun `insert_function_graph 明确二次三次优先`() {
        val tool = BuiltinTools.createDefaultRegistry()
            .get(BuiltinTools.INSERT_FUNCTION_GRAPH_TOOL_ID)
        assertNotNull(tool)
        val description = tool!!.spec.defaultDescription
        assertTrue(description.contains("x^3"))
        assertTrue(description.contains("所有函数图像"))
        assertTrue(description.contains("四次及以上"))
        assertTrue(description.contains("milkdiagram"))
    }
}
