package com.milknote.app.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {
    private val entries = listOf(
        SettingsSearchEntry("theme", "appearance", "主题模式", "导出与缩略图恒为浅色纸", listOf("跟随系统", "浅色", "深色")),
        SettingsSearchEntry("paper", "appearance", "默认纸色", options = listOf("奶白", "浅蓝")),
        SettingsSearchEntry("buffer", "writing", "前置缓冲出墨", "关闭后使用 Canvas 路径"),
        SettingsSearchEntry("swipe", "writing", "末页右滑自动新建页", "追加空白页"),
        SettingsSearchEntry("protocol", "agent", "默认聊天流形式", options = listOf("ChatCompletions", "Anthropic", "Responses")),
    )

    @Test
    fun ranksNamesDescriptionsAndOptions() {
        assertEquals(listOf("paper"), ids("浅蓝"))
        assertEquals(listOf("theme"), ids("浅色纸"))
        assertEquals(listOf("protocol"), ids("ＲＥＳＰＯＮＳＥＳ"))
        assertEquals(listOf("swipe"), ids("自动新建  空白"))
        assertEquals(listOf("theme"), ids("外观 深色"))
        assertTrue(ids("深色 Canvas").isEmpty())
    }

    @Test
    fun acceptsOneCloseEditAndRejectsLooseMatches() {
        assertEquals(listOf("theme"), ids("主题摸式"))
        assertEquals(listOf("protocol"), ids("Anhtropic"))
        assertEquals(listOf("buffer"), ids("Canavs"))
        assertTrue(ids("主模式题").isEmpty())
        assertTrue(ids("主题月球").isEmpty())
        assertTrue(ids("Cn").isEmpty())
        assertTrue(ids("    ").isEmpty())
    }

    @Test
    fun exactOptionOutranksDescriptionAndTypo() {
        val description = SettingsSearchEntry("description", "writing", "书写选项", "可使用深色")
        val typo = SettingsSearchEntry("typo", "appearance", "主题莫式")
        assertEquals(listOf("theme", "description"), searchSettings(listOf(description, entries[0]), "深色").map { it.id })
        assertEquals(listOf("theme", "typo"), searchSettings(listOf(typo, entries[0]), "主题模式").map { it.id })
    }

    private fun ids(query: String) = searchSettings(entries, query).map { it.id }
}
