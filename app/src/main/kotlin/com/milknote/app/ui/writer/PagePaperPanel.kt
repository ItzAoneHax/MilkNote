package com.milknote.app.ui.writer

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.milknote.app.ui.common.MilkCenterPanel
import com.milknote.app.ui.common.MilkSectionLabel
import com.milknote.app.ui.common.PaperColorSelector
import com.milknote.app.ui.common.PaperKindSelector
import com.milknote.app.ui.common.PaperPagePreview
import com.milknote.app.ui.common.paperColorFromHex
import com.milknote.app.ui.common.paperColorName
import com.milknote.app.ui.theme.MilkSpace
import com.milknote.app.ui.theme.MilkText
import com.milknote.notes.model.PAPER_KINDS
import com.milknote.notes.model.PageSpec

@Composable
internal fun PagePaperPanel(
    spec: PageSpec,
    onPaper: (String) -> Unit,
    onColor: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val color = paperColorFromHex(spec.paperColor)
    val kindName = PAPER_KINDS.firstOrNull { it.first == spec.paper }?.second ?: spec.paper
    val orient = if (spec.widthMm >= spec.heightMm) "横向" else "竖向"
    val summary = "$kindName · ${spec.widthMm.toInt()}×${spec.heightMm.toInt()} mm $orient · ${paperColorName(spec.paperColor)}"
    MilkCenterPanel(
        title = "本页纸张",
        subtitle = "仅修改当前页，不影响笔记本默认设置",
        onDismiss = onDismiss,
        maxWidth = 464.dp,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .testTag("writer-panel-scroll"),
        ) {
            Spacer(Modifier.height(MilkSpace.sm))
            PaperPagePreview(
                spec = spec,
                longEdge = 150.dp,
                modifier = Modifier.align(Alignment.CenterHorizontally).testTag("page-paper-preview"),
            )
            Spacer(Modifier.height(MilkSpace.sm))
            Text(
                summary,
                style = MilkText.monoMeta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            Spacer(Modifier.height(MilkSpace.lg))
            MilkSectionLabel("纸纹")
            Spacer(Modifier.height(MilkSpace.sm))
            PaperKindSelector(selected = spec.paper, onSelect = onPaper, paperColor = color)
            Spacer(Modifier.height(MilkSpace.lg))
            MilkSectionLabel("纸色")
            Spacer(Modifier.height(MilkSpace.sm))
            PaperColorSelector(selected = spec.paperColor, onSelect = onColor)
        }
    }
}
