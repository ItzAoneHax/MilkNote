package com.milknote.app.ui.writer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.milknote.app.agent.PageRenderer
import com.milknote.app.ui.common.MilkCenterPanel
import com.milknote.app.ui.common.MilkSectionLabel
import com.milknote.app.ui.common.NotebookPaperPattern
import com.milknote.app.ui.common.PaperColorSelector
import com.milknote.app.ui.common.PaperKindSelector
import com.milknote.app.ui.common.paperColorFromHex
import com.milknote.app.ui.theme.MilkRadius
import com.milknote.notes.model.PageSpec

@Composable
internal fun PagePaperPanel(
    spec: PageSpec,
    onPaper: (String) -> Unit,
    onColor: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val color = paperColorFromHex(spec.paperColor)
    val paperSize = Size(spec.widthMm * PageRenderer.MM_TO_PX, spec.heightMm * PageRenderer.MM_TO_PX)
    val ratio = paperSize.width / paperSize.height
    val previewShape = RoundedCornerShape(MilkRadius.xs)

    MilkCenterPanel(title = "本页纸张", onDismiss = onDismiss, maxWidth = 464.dp) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            NotebookPaperPattern(
                kind = spec.paper,
                paperColor = color,
                pageSizePx = paperSize,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(150.dp * minOf(1f, ratio))
                    .aspectRatio(ratio)
                    .clip(previewShape)
                    .background(color)
                    .border(1.dp, MaterialTheme.colorScheme.outline, previewShape)
                    .testTag("page-paper-preview"),
            )
            Spacer(Modifier.height(16.dp))
            MilkSectionLabel("纸纹")
            Spacer(Modifier.height(8.dp))
            PaperKindSelector(selected = spec.paper, onSelect = onPaper, paperColor = color)
            Spacer(Modifier.height(16.dp))
            MilkSectionLabel("纸色")
            Spacer(Modifier.height(8.dp))
            PaperColorSelector(selected = spec.paperColor, onSelect = onColor)
        }
    }
}
