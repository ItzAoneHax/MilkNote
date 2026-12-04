package com.milknote.app.ui.writer

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.milknote.app.ui.common.MilkCenterPanel
import com.milknote.app.ui.common.MilkSectionLabel
import com.milknote.app.ui.common.PaperPagePreview
import com.milknote.app.ui.common.PaperColorSelector
import com.milknote.app.ui.common.PaperKindSelector
import com.milknote.app.ui.common.paperColorFromHex
import com.milknote.notes.model.PageSpec

@Composable
internal fun PagePaperPanel(
    spec: PageSpec,
    onPaper: (String) -> Unit,
    onColor: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val color = paperColorFromHex(spec.paperColor)
    MilkCenterPanel(title = "本页纸张", onDismiss = onDismiss, maxWidth = 464.dp) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            PaperPagePreview(
                spec = spec,
                longEdge = 150.dp,
                modifier = Modifier.align(Alignment.CenterHorizontally).testTag("page-paper-preview"),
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
