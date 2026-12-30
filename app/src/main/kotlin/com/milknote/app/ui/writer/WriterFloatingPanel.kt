package com.milknote.app.ui.writer

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.milknote.app.ui.common.milkDialogSurface
import com.milknote.app.ui.theme.MilkSpace
import com.milknote.app.ui.theme.milkPanelEnter

/** 整页居中的工具编辑卡片:遮罩轻触关闭无按压灰闪、卡片内空白吸收点击不穿透关闭。 */
@Composable
internal fun WriterFloatingPanel(
    onDismiss: () -> Unit,
    width: Dp = 420.dp,
    maxHeight: Dp = 620.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val dismiss by rememberUpdatedState(onDismiss)
    BoxWithConstraints(Modifier.fillMaxSize().imePadding().testTag("writer-floating-panel-root")) {
        val marginH = if (this.maxWidth < 420.dp) MilkSpace.md else MilkSpace.xxl
        Box(
            Modifier
                .fillMaxSize()
                .background(com.milknote.app.ui.theme.MilkScrim)
                .pointerInput(Unit) { detectTapGestures { dismiss() } }
                .testTag("writer-floating-panel-scrim"),
        )
        Box(
            Modifier.fillMaxSize().padding(horizontal = marginH, vertical = MilkSpace.xxl),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .widthIn(max = width)
                    .fillMaxWidth()
                    .heightIn(max = maxHeight)
                    .milkPanelEnter()
                    .milkDialogSurface()
                    .pointerInput(Unit) { detectTapGestures {} }
                    .testTag("writer-floating-panel"),
                content = content,
            )
        }
        androidx.activity.compose.BackHandler(enabled = true, onBack = onDismiss)
    }
}
