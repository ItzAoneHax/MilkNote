package com.milknote.app.ui.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** milkinteractive:参数校验与 7 个 P0 模板的本地计算。 */
class InteractiveDslTest {

    private fun ready(type: String, params: Map<String, String> = emptyMap()): InteractiveModel {
        val result = InteractiveEngine.build(type, params)
        assertTrue("$type -> $result", result is InteractiveResult.Ready)
        return (result as InteractiveResult.Ready).model
    }

    private fun invalid(type: String, params: Map<String, String> = emptyMap()): InteractiveResult.Invalid {
        val result = InteractiveEngine.build(type, params)
        assertTrue("$type -> $result", result is InteractiveResult.Invalid)
        return result as InteractiveResult.Invalid
    }

    @Test
    fun `mapping 生成平方映射与索引`() {
        val model = ready("mapping", mapOf("target" to "square", "limit" to "5", "index" to "2")) as MappingModel
        assertEquals(3, model.current.first)
        assertEquals(9, model.current.second)
        assertEquals(5, model.pairs.size)
        assertEquals("完全平方数", model.targetLabel)
    }

    @Test
    fun `real_line 采样和当前点`() {
        val model = ready(
            "real_line",
            mapOf("expr" to "arctan(x)/pi+0.5", "xMin" to "-6", "xMax" to "6", "x" to "1"),
        ) as RealLineModel
        assertTrue(model.segments.isNotEmpty())
        assertNotNull(model.y)
        assertEquals(0.75, model.y!!, 0.02)
        assertEquals(1.0, model.x, 0.0)
    }

    @Test
    fun `natural_numbers 直接元素与嵌套表示`() {
        val model = ready("natural_numbers", mapOf("max" to "5", "current" to "3")) as NaturalNumbersModel
        assertEquals(listOf(0, 1, 2), model.directElements)
        assertEquals(3, model.cardinality)
        assertEquals("{∅, {∅}, {∅, {∅}}}", model.nested)
    }

    @Test
    fun `powerset 子集与二进制编码`() {
        val model = ready("powerset", mapOf("items" to "a,b,c", "selected" to "a,c")) as PowerSetModel
        assertEquals(listOf("a", "c"), model.subset)
        assertEquals("101", model.code)
        assertEquals(8, model.size)
    }

    @Test
    fun `stars_bars 隔板计数`() {
        val model = ready(
            "stars_bars",
            mapOf("stars" to "4", "bars" to "2", "labels" to "苹果,橙子,梨", "cuts" to "1,3"),
        ) as StarsBarsModel
        assertEquals(listOf(1, 2, 1), model.counts)
        assertEquals(15L, model.ways)
    }

    @Test
    fun `pigeonhole 分配与上限`() {
        val model = ready("pigeonhole", mapOf("pigeons" to "4", "holes" to "3", "placed" to "4")) as PigeonholeModel
        assertEquals(listOf(2, 1, 1), model.holeCounts)
        assertEquals(2, model.maxPerHole)
        assertEquals(2, model.ceiling)
    }

    @Test
    fun `triple_intersection 容斥`() {
        val model = ready(
            "triple_intersection",
            mapOf("a" to "20", "b" to "18", "c" to "16", "ab" to "5", "ac" to "4", "bc" to "3", "abc" to "2"),
        ) as TripleIntersectionModel
        assertEquals(13, model.onlyA)
        assertEquals(3, model.onlyAB)
        assertEquals(44, model.union)
    }

    @Test
    fun `坏参数返回可读错误`() {
        assertTrue(invalid("mapping", mapOf("target" to "foo")).errors.any { it.contains("target") })
        assertTrue(invalid("real_line", mapOf("expr" to "a*x")).errors.any { it.contains("未知") })
        assertTrue(invalid("stars_bars", mapOf("stars" to "4", "bars" to "2", "labels" to "苹果")).errors.any { it.contains("labels") })
        assertTrue(
            invalid(
                "triple_intersection",
                mapOf("a" to "5", "b" to "5", "c" to "5", "ab" to "1", "ac" to "1", "bc" to "1", "abc" to "2"),
            ).errors.any { it.contains("交集") },
        )
    }

    @Test
    fun `解析围栏头参数`() {
        val doc = InteractiveDsl.parse(
            source = "",
            typeHint = "pigeonhole",
            titleHint = "鸽笼",
            headerParams = mapOf("pigeons" to "4", "holes" to "3"),
        )
        val model = InteractiveEngine.build(doc)
        assertTrue(model is InteractiveResult.Ready)
        assertEquals("pigeonhole", doc.type)
        assertEquals("4", doc.params["pigeons"])
    }

    @Test
    fun `P1 模板基础计算`() {
        val enumeration = ready("enumeration", mapOf("limit" to "5", "step" to "5")) as EnumerationModel
        assertEquals(listOf("1/1", "1/2", "2/1", "1/3", "2/2"), enumeration.visible)

        val cantor = ready("cantor", mapOf("bits" to "0101", "step" to "4")) as CantorModel
        assertEquals("0101", cantor.diagonal)
        assertEquals("1010", cantor.flipped)

        val permutation = ready(
            "permutation",
            mapOf("n" to "5", "r" to "2", "ordered" to "true", "repeat" to "false"),
        ) as PermutationModel
        assertEquals(20L, permutation.count)

        val bijection = ready(
            "bijection",
            mapOf("mapping" to "1->a,2->b", "domain" to "1,2", "codomain" to "a,b"),
        ) as BijectionModel
        assertTrue(bijection.bijective)
    }
}
