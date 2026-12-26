package com.milknote.app.ui.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import com.milknote.app.di.ServiceLocator
import com.milknote.app.ui.theme.MilkTheme
import com.milknote.ink.input.PenHoldAction
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SettingsSearchInteractionTest {
    @get:Rule
    val rule = createComposeRule()

    private fun showSearch() {
        rule.setContent {
            MilkTheme(darkTheme = false) {
                SettingsScreen(onBack = {}, initialPage = "appearance")
            }
        }
        if (rule.onAllNodes(hasTestTag("settings-search")).fetchSemanticsNodes().isEmpty()) {
            rule.onNodeWithContentDescription("搜索设置").performClick()
        }
    }

    @Test
    fun darkBackgroundSearchControlsAreDisabledInLightTheme() {
        showSearch()
        rule.onNodeWithTag("settings-search").performTextInput("深色背景")
        rule.onNodeWithText("石墨").assertIsDisplayed().assertIsNotEnabled()
        rule.onNodeWithText("纯黑").assertIsNotEnabled()
    }

    @Test
    fun editsDescriptionMatchAndOpensItsPage() {
        val store = ServiceLocator.appSettings
        val previous = runBlocking { store.flow.first().swipeNewPage }
        try {
            runBlocking { store.setSwipeNewPage(true) }
            showSearch()
            rule.onNodeWithTag("settings-search").performTextInput("追加空白页")
            val toggle = rule.onNodeWithContentDescription(SWIPE_NEW_PAGE_TITLE)
            toggle.assertIsOn().performClick()
            runBlocking { withTimeout(5_000) { store.flow.first { !it.swipeNewPage } } }
            toggle.assertIsOff()
            rule.onNodeWithText("搜索结果").assertIsDisplayed()
            rule.onNodeWithContentDescription("前往书写：$SWIPE_NEW_PAGE_TITLE").performClick()
            rule.onNodeWithText("压感曲线").assertIsDisplayed()
            rule.onNodeWithText("搜索结果").assertDoesNotExist()
        } finally {
            runBlocking { store.setSwipeNewPage(previous) }
        }
    }

    @Test
    fun displaysOptionMatchAndRestoresPageAfterClearing() {
        val store = ServiceLocator.appSettings
        val previous = runBlocking { store.flow.first().defaultPaperColor }
        try {
            runBlocking { store.setDefaultPaperColor("#FFFFFF") }
            showSearch()
            val field = rule.onNodeWithTag("settings-search")
            field.performTextInput("浅蓝")
            rule.onNodeWithText("默认纸色").assertIsDisplayed()
            rule.onNodeWithTag("paper-color-#EAF2F8").assertIsDisplayed().performClick()
            runBlocking { withTimeout(5_000) { store.flow.first { it.defaultPaperColor == "#EAF2F8" } } }
            field.performTextClearance()
            field.performTextInput("zxqvnm")
            rule.onNodeWithText("未找到匹配的设置").assertIsDisplayed()
            field.performTextClearance()
            rule.onNodeWithText("主题模式").assertIsDisplayed()
            rule.onNodeWithText("未找到匹配的设置").assertDoesNotExist()
        } finally {
            runBlocking { store.setDefaultPaperColor(previous) }
        }
    }

    @Test
    fun longPressPreviewsDefaultPaperWithoutSelectingIt() {
        val store = ServiceLocator.appSettings
        val previous = runBlocking { store.flow.first().defaultPaper }
        try {
            runBlocking { store.setDefaultPaper("dot") }
            showSearch()
            rule.onNodeWithTag("settings-search").performTextInput("默认纸纹")
            val cornell = rule.onNodeWithTag("paper-kind-cornell")
            cornell.performScrollTo().performTouchInput { longClick() }
            rule.onNodeWithText("康奈尔预览").assertIsDisplayed()
            rule.onNodeWithTag("default-paper-preview").assertIsDisplayed()
            assertEquals("dot", runBlocking { store.flow.first().defaultPaper })

            rule.onNodeWithContentDescription("关闭康奈尔预览").performClick()
            rule.onNodeWithTag("default-paper-preview").assertDoesNotExist()
            cornell.performClick()
            runBlocking { withTimeout(5_000) { store.flow.first { it.defaultPaper == "cornell" } } }
        } finally {
            runBlocking { store.setDefaultPaper(previous) }
        }
    }

    @Test
    fun changesOnePenHoldActionThroughSearchAndShowsAllSixSwitchesInWritingSettings() {
        val store = ServiceLocator.appSettings
        val previous = runBlocking { store.flow.first().penHoldActions }
        val line = PenHoldAction.LINE
        val searchTitle = "拟合${line.settingsTitle}"
        try {
            runBlocking { store.setPenHoldAction(line, true) }
            showSearch()
            rule.onNodeWithTag("settings-search").performTextInput(searchTitle)
            rule.onNodeWithContentDescription(searchTitle).assertIsOn().performClick()
            val saved = runBlocking { withTimeout(5_000) { store.flow.first { line !in it.penHoldActions } } }
            org.junit.Assert.assertEquals(previous - line, saved.penHoldActions)
            rule.onNodeWithContentDescription(searchTitle).assertIsOff()
            rule.onNodeWithText("已关闭").assertDoesNotExist()
            rule.onNodeWithContentDescription("前往书写：$searchTitle").performClick()
            PenHoldAction.entries.forEach { action ->
                val toggle = rule.onNode(isToggleable() and hasText(action.settingsTitle))
                toggle.performScrollTo().assertIsDisplayed()
                if (action in saved.penHoldActions) toggle.assertIsOn() else toggle.assertIsOff()
            }
        } finally {
            runBlocking { store.setPenHoldAction(line, line in previous) }
        }
    }
}
