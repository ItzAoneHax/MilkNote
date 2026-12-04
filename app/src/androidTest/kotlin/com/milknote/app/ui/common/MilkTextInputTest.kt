package com.milknote.app.ui.common

import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.milknote.app.ui.theme.MilkTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class MilkTextInputTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun tappingBlankPanelSpaceClearsFocusAndKeepsText() {
        lateinit var panelView: View
        rule.setContent {
            MilkTheme {
                var text by remember { mutableStateOf("") }
                MilkCenterPanel(title = "输入", onDismiss = {}) {
                    panelView = LocalView.current
                    MilkTextField(text, { text = it }, inputModifier = Modifier.testTag("field"))
                    Spacer(Modifier.fillMaxWidth().height(64.dp).testTag("blank"))
                }
            }
        }

        val field = rule.onNodeWithTag("field")
        fun imeVisible() =
            ViewCompat.getRootWindowInsets(panelView)?.isVisible(WindowInsetsCompat.Type.ime()) == true

        field.performTouchInput { click() }
        field.performTextInput("draft")
        field.assertIsFocused()
        rule.waitUntil(5_000) { imeVisible() }
        rule.onNodeWithTag("blank").performTouchInput { click() }

        field.assertIsNotFocused().assertTextEquals("draft")
        rule.waitUntil(5_000) { !imeVisible() }
    }

    @Test
    fun composerKeepsFocusDuringGesturesAndTransfersFocusToOtherInput() {
        rule.setContent {
            MilkTheme {
                var message by remember { mutableStateOf("") }
                MilkInputArea { inputArea ->
                    Column(inputArea.fillMaxSize()) {
                        MilkComposerField(message, { message = it })
                        MilkTextField("", {}, inputModifier = Modifier.testTag("other-field"))
                        Spacer(Modifier.fillMaxWidth().height(96.dp).testTag("blank"))
                    }
                }
            }
        }

        val composer = rule.onNode(hasSetTextAction() and !hasTestTag("other-field"))
        val other = rule.onNodeWithTag("other-field")
        val blank = rule.onNodeWithTag("blank")
        composer.performTouchInput { click() }
        composer.performTextInput("draft")
        blank.performTouchInput { swipeUp() }
        composer.assertIsFocused()

        other.performTouchInput { click() }
        other.assertIsFocused()
        composer.assertIsNotFocused().assertTextEquals("draft")
        composer.performTouchInput { click() }
        composer.assertIsFocused()
        blank.performTouchInput { click() }
        composer.assertIsNotFocused().assertTextEquals("draft")
    }

    @Test
    fun blankPopupSpaceOnlyClearsFocusWithinPopup() {
        rule.setContent {
            MilkTheme {
                Popup(properties = PopupProperties(focusable = true)) {
                    MilkInputArea { inputArea ->
                        Column(inputArea) {
                            MilkTextField("draft", {}, inputModifier = Modifier.testTag("popup-field"))
                            Spacer(Modifier.fillMaxWidth().height(64.dp).testTag("popup-blank"))
                        }
                    }
                }
            }
        }

        val field = rule.onNodeWithTag("popup-field")
        field.performTouchInput { click() }
        field.assertIsFocused()
        rule.onNodeWithTag("popup-blank").performTouchInput { click() }
        field.assertIsNotFocused().assertTextEquals("draft")
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun blankPaletteSpaceLeavesEscapeShortcutAvailable() {
        var dismissals = 0
        rule.setContent {
            MilkTheme {
                MilkInputArea { inputArea ->
                    CommandPalette(items = emptyList(), onDismiss = { dismissals++ }, inputArea = inputArea)
                }
            }
        }

        val search = rule.onNode(hasSetTextAction())
        search.assertIsFocused()
        search.performTextInput("draft")
        val emptyResult = rule.onNodeWithText("无匹配结果")
        emptyResult.performTouchInput { click() }
        search.assertIsNotFocused().assertTextEquals("draft")
        rule.runOnIdle { assertEquals(0, dismissals) }
        emptyResult.performKeyInput { pressKey(Key.Escape) }
        rule.runOnIdle { assertEquals(1, dismissals) }
    }
}
