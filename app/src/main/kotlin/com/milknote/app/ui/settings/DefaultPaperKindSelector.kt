package com.milknote.app.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.milknote.app.ui.common.MilkCenterPanel
import com.milknote.app.ui.common.PaperKindSelector
import com.milknote.app.ui.common.PaperPagePreview
import com.milknote.app.ui.common.paperColorFromHex
import com.milknote.notes.model.PAPER_KINDS
import com.milknote.notes.model.PageSpec

@Composable
internal fun DefaultPaperKindSelector(selected: String, onSelect: (String) -> Unit, paperColor: String) {
    var previewKind by rememberSaveable { mutableStateOf<String?>(null) }
    PaperKindSelector(
        selected = selected,
        onSelect = onSelect,
        paperColor = paperColorFromHex(paperColor),
        onPreview = { previewKind = it },
    )

    val template = PAPER_KINDS.firstOrNull { it.first == previewKind } ?: return
    MilkCenterPanel(title = "${template.second}预览", maxWidth = 320.dp, onDismiss = { previewKind = null }) {
        Box(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.Center,
        ) {
            PaperPagePreview(
                spec = PageSpec(paper = template.first, paperColor = paperColor),
                longEdge = 228.dp,
                modifier = Modifier.testTag("default-paper-preview"),
            )
        }
    }
}
