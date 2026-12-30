package com.milknote.app.ui.writer

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.milknote.app.ui.common.MilkButton
import com.milknote.app.ui.common.MilkCenterPanel
import com.milknote.app.ui.theme.LocalMilkDark
import com.milknote.app.ui.theme.LocalMilkMotion
import com.milknote.app.ui.theme.LocalMilkSurfaceElevated
import com.milknote.app.ui.theme.MilkMotion
import com.milknote.app.ui.theme.MilkRadius
import com.milknote.app.ui.theme.MilkSpace
import com.milknote.app.ui.theme.MilkText
import com.milknote.ink.model.InkTool

@Composable
internal fun ToolSettingsPanel(
    title: String,
    tool: InkTool,
    color: Long,
    onDismiss: () -> Unit,
    scroll: ScrollState = rememberScrollState(),
    animateBodySize: Boolean = false,
    footer: @Composable RowScope.() -> Unit = {
        Spacer(Modifier.weight(1f))
        MilkButton("完成", onClick = onDismiss)
    },
    content: @Composable ColumnScope.() -> Unit,
) {
    MilkCenterPanel(
        title = title, onDismiss = onDismiss, maxWidth = 460.dp, maxHeight = 760.dp,
        icon = {
            val cs = MaterialTheme.colorScheme
            val dark = LocalMilkDark.current
            val iconShape = RoundedCornerShape(MilkRadius.sm)
            Box(
                Modifier
                    .size(34.dp)
                    .background(if (dark) LocalMilkSurfaceElevated.current else cs.surfaceVariant, iconShape)
                    .border(0.75.dp, cs.outline.copy(alpha = 0.7f), iconShape),
                contentAlignment = Alignment.Center,
            ) { RealPenIcon(tool, color, modifier = Modifier.size(20.dp)) }
        },
        footer = footer,
    ) {
        Column(
            Modifier.fillMaxWidth()
                .then(if (animateBodySize && !LocalMilkMotion.current) Modifier.animateContentSize(MilkMotion.colorSpec()) else Modifier)
                .verticalScroll(scroll).testTag("writer-panel-scroll")
                .padding(vertical = MilkSpace.sm),
            verticalArrangement = Arrangement.spacedBy(MilkSpace.xl),
            content = content,
        )
    }
}

@Composable
internal fun ToolSettingsSection(
    title: String,
    description: String? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(MilkSpace.xs)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs)) {
                Text(title, Modifier.weight(1f).semantics { heading() }, style = MilkText.cardTitle, color = colors.onSurface)
                trailing?.invoke(this)
            }
            if (description != null) {
                Text(description, Modifier.padding(top = MilkSpace.xxs), style = MilkText.caption, color = colors.onSurfaceVariant)
            }
        }
        Column(Modifier.fillMaxWidth(), content = content)
    }
}
