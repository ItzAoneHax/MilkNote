package com.milknote.app.ui.agent

import com.milknote.app.agent.FlashcardReview
import com.milknote.app.agent.FlashcardStore
import com.milknote.app.agent.QuizAnswerStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StudyInteractionTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun flashcardProgressResumesAndIsScopedToTheMessage() {
        val files = tmp.newFolder()
        val store = FlashcardStore(QuizAnswerStore({ files }, { null }))
        val key = store.key("session", "message", 1, "deck")
        val start = FlashcardReview.start(3)
        val attempt = start.grade(false).grade(true)
        assertEquals(listOf(2, 0), attempt.pending)
        assertTrue(store.save(null, key, attempt))
        assertEquals(attempt, store.load(null, key, 3))
        assertEquals(start, store.load(null, store.key("session", "another", 1, "deck"), 3))
        assertTrue(store.save(null, key, attempt.grade(true).grade(true)))
        assertTrue(store.load(null, key, 3).pending.isEmpty())
        assertFalse(store.save(null, "../test", attempt))
        files.walk().first { it.name == "$key.json" }.writeText("[8,8,-1]")
        assertEquals(start, store.load(null, key, 3))
    }

    @Test
    fun flashcardsKeepOrdinaryCardsCompatibleAndHaveStaticExport() {
        val raw = "```milkcards mode=\"flashcards\" title=\"二次函数\"\n::: card title=\"顶点位置\"\n<b>答案</b>\n:::\n```"
        val deck = MarkdownLite.parse(raw).single() as MarkdownLite.Block.Cards
        assertTrue(deck.flashcards)
        assertFalse((MarkdownLite.parse(raw.replace("flashcards", "grid")).single() as MarkdownLite.Block.Cards).flashcards)
        val html = MarkdownHtmlRenderer.renderFullHtml(raw, dark = false)
        assertTrue(html.contains("顶点位置") && html.contains("答案"))
        assertFalse(html.contains("<b>答案</b>"))
    }

    @Test
    fun stableNumericOrderMissingLastAndRestoration() {
        val data = TableRows(listOf("科目", "分数"), listOf(
            listOf("A", "100"), listOf("B", "2"), listOf("C", "-1.5"), listOf("D", "2.0"), listOf("E", ""),
        ))
        val asc = TableOrder(1)
        assertEquals(listOf(2, 1, 3, 0, 4), data.indices(asc))
        val desc = asc.toggle(1)!!
        assertEquals(listOf(0, 1, 3, 2, 4), data.indices(desc))
        assertEquals(listOf(0, 1, 2, 3, 4), data.indices(desc.toggle(1)))
        assertNull(data.stats(1))
        assertTrue(data.delimited(data.indices(asc), ',').startsWith("科目,分数\r\nC,-1.5\r\nB,2"))
    }

    @Test
    fun csvKeepsQuotedCellsAndDoesNotEvaluateText() {
        val data = TableRows(listOf("a,b", "列2"), listOf(
            listOf("甲\"乙\n丙", " =2+2"), listOf("-3.125", "+cmd"), listOf("@name", "-1.2e+3"),
        ))
        assertEquals("\"a,b\",列2\r\n\"甲\"\"乙\n丙\",' =2+2\r\n-3.125,'+cmd\r\n'@name,-1.2e+3",
            data.delimited(data.indices(null), ','))
    }

    @Test
    fun stackedChartKeepsRawColumnsAndPercentages() {
        val doc = ChartDsl.parse("第一组 | 0.125 | 0.25\n第二组 | 0.2 | 0.5",
            typeHint = "stacked", seriesHint = "甲,乙", formatHint = "percent")
        val data = TableRows.from(doc.toTable())
        assertEquals(listOf("第一组", "12.5%", "25%"), data.rows.first())
        assertEquals(0.1625, data.stats(1)!!.mean, 1e-9)
        assertTrue(ChartDsl.parse("A | NaN | 4", typeHint = "stacked").hasError)
        assertTrue(ChartDsl.parse("A | Infinity | 4", typeHint = "stacked").hasError)
    }

    @Test
    fun plotProbeUsesTheFormulaAndDoesNotJoinDiscontinuities() {
        val doc = PlotDsl.parse("slider: a=1 | min=0 | max=5 | step=0.5\nexpr: a*x\nexpr: 1/x",
            xMinHint = "-2", xMaxHint = "2", yMinHint = "-1", yMaxHint = "1")
        assertFalse(doc.hasError)
        assertEquals(1.5, doc.sliders.first().snap(.32f), 0.0)
        val model = PlotEvaluator.build(doc, mapOf("a" to 2.0), samples = 15)
        assertNull(model.read(.5f).values.last())
        assertEquals(2.0, model.read(.75f).values.first()!!, 1e-8)
        val clipped = model.visibleCurves.first().segments.single()
        assertTrue(clipped.all { it.y in -1.0..1.0 })
        assertEquals(-0.5, clipped.first().x, 1e-8)
        assertEquals(0.5, clipped.last().x, 1e-8)
        assertTrue(PlotEvaluator.build(PlotDsl.parse("expr: 9")).visibleCurves.first().segments.isEmpty())
        for (range in listOf("min=8 | max=2", "min=NaN", "step=0", "max=Infinity")) {
            assertTrue(PlotDsl.parse("slider: a=1 | $range\nexpr: a*x").hasError)
        }
    }
}
