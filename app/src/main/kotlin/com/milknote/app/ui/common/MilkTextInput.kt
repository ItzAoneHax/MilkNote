package com.milknote.app.ui.common

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation

private class MilkInputFocus {
    var dismissFocusedInput: (() -> Unit)? = null
}

private val LocalMilkInputFocus = staticCompositionLocalOf<MilkInputFocus?> { null }

/** A Compose window observes blank taps after its child controls have handled the gesture. */
@Composable
internal fun MilkInputArea(content: @Composable (Modifier) -> Unit) {
    val focus = remember { MilkInputFocus() }
    // Keep focus in this window so Android cannot immediately restore it to an editor.
    val focusRequester = remember { FocusRequester() }
    val blankTap = Modifier.pointerInput(focus) {
        awaitEachGesture {
            val down = awaitFirstDown(pass = PointerEventPass.Final)
            val dismiss = focus.dismissFocusedInput ?: return@awaitEachGesture
            do {
                val event = awaitPointerEvent(PointerEventPass.Final)
                val change = event.changes.singleOrNull() ?: break
                if (change.id != down.id || change.isConsumed ||
                    (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                ) break
                if (!change.pressed) {
                    if (change.uptimeMillis - down.uptimeMillis < viewConfiguration.longPressTimeoutMillis &&
                        focus.dismissFocusedInput === dismiss
                    ) {
                        focusRequester.requestFocus()
                        dismiss()
                    }
                    break
                }
            } while (true)
        }
    }
    CompositionLocalProvider(LocalMilkInputFocus provides focus) {
        content(blankTap.focusRequester(focusRequester).focusTarget())
    }
}

/** Registers the editor that should leave input mode when its window receives a blank tap. */
@Composable
internal fun rememberMilkInputFocus(onDismiss: () -> Unit = {}): (Boolean) -> Unit {
    val scope = LocalMilkInputFocus.current
    val currentDismiss = rememberUpdatedState(onDismiss)
    val dismiss: () -> Unit = remember { { currentDismiss.value() } }
    DisposableEffect(scope) {
        onDispose {
            if (scope?.dismissFocusedInput === dismiss) scope.dismissFocusedInput = null
        }
    }
    return remember(scope, dismiss) {
        { focused ->
            if (scope != null) {
                if (focused) scope.dismissFocusedInput = dismiss
                else if (scope.dismissFocusedInput === dismiss) scope.dismissFocusedInput = null
            }
        }
    }
}

/** Shared editing surface used by form fields, the composer, and compact search fields. */
@Composable
internal fun MilkTextInput(
    value: String,
    onValueChange: (String) -> Unit,
    textStyle: TextStyle,
    modifier: Modifier = Modifier,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    enabled: Boolean = true,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    onFocusChange: (Boolean) -> Unit = {},
    decorationBox: @Composable (innerTextField: @Composable () -> Unit) -> Unit = { it() },
) {
    val updateInputFocus = rememberMilkInputFocus()
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.onFocusChanged {
            updateInputFocus(it.isFocused)
            onFocusChange(it.isFocused)
        },
        textStyle = textStyle,
        singleLine = singleLine,
        minLines = minLines,
        maxLines = maxLines,
        enabled = enabled,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        decorationBox = decorationBox,
    )
}
