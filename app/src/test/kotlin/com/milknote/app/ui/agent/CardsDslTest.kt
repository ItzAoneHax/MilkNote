package com.milknote.app.ui.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** milkcards / milkderivation:解析、tone、箭头与结论。 */
class CardsDslTest {

    @Test
    fun `解析并排卡片与 tone`() {
        val doc = CardsDsl.parseCards(
            """
                ::: card title="上次相关题目" tone="error" value="70 分"
                计算错误
                :::
                ::: card title="本次相关题目" tone="success" value="3/3"
                全部正确
                :::
            """.trimIndent(),
            fallbackTitle = "环和与环积",
            columnsHint = 2,
        )
        assertEquals("环和与环积", doc.title)
        assertEquals(2, doc.cards.size)
        assertEquals(CardTone.ERROR, doc.cards[0].tone)
        assertEquals("70 分", doc.cards[0].value)
        assertEquals("计算错误", doc.cards[0].description)
        assertEquals(CardTone.SUCCESS, doc.cards[1].tone)
        assertTrue(doc.issues.isEmpty())
    }

    @Test
    fun `缺少收尾与没有卡片都记问题`() {
        val unclosed = CardsDsl.parseCards("::: card title=\"A\"\r\n内容", "T", 1)
        assertTrue(unclosed.issues.any { it.message.contains("缺少收尾") })

        val empty = CardsDsl.parseCards("没有卡片", "T", 2)
        assertTrue(empty.hasError)
        assertTrue(empty.issues.any { it.message.contains("没有找到") })
    }

    @Test
    fun `推导链解析公式箭头与结论`() {
        val doc = CardsDsl.parseDerivation(
            """
                A ⊆ A
                <> 幂集定义
                A ∈ P(A)
                <> 单元素集合转换
                {A} ⊆ P(A)
                => 以上命题全部恒成立
            """.trimIndent(),
            "等价命题链",
        )
        assertEquals("等价命题链", doc.title)
        assertEquals(6, doc.steps.size)
        assertTrue(doc.steps[0] is DerivationStep.Formula)
        assertTrue(doc.steps[1] is DerivationStep.Arrow)
        assertEquals("幂集定义", (doc.steps[1] as DerivationStep.Arrow).label)
        assertTrue(doc.steps.last() is DerivationStep.Conclusion)
        assertEquals("以上命题全部恒成立", (doc.steps.last() as DerivationStep.Conclusion).text)
    }

    @Test
    fun `没有公式的推导链是 error`() {
        val doc = CardsDsl.parseDerivation("<> 只有箭头\n=> 结论", "坏链")
        assertTrue(doc.hasError)
    }
}
