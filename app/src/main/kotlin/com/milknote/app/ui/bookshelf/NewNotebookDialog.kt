package com.milknote.app.ui.bookshelf

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.milknote.app.ui.common.CoverColorSelector
import com.milknote.app.ui.common.MilkBookCover
import com.milknote.app.ui.common.MilkButton
import com.milknote.app.ui.common.MilkButtonVariant
import com.milknote.app.ui.common.MilkCenterPanel
import com.milknote.app.ui.common.MilkHairlineDivider
import com.milknote.app.ui.common.MilkIcons
import com.milknote.app.ui.common.MilkSectionLabel
import com.milknote.app.ui.common.MilkTextField
import com.milknote.app.ui.common.NotebookAdvancedOptions
import com.milknote.app.ui.common.PaperKindSelector
import com.milknote.app.ui.common.coverColorFromHex
import com.milknote.app.ui.common.paperColorFromHex
import com.milknote.app.ui.common.paperColorName
import com.milknote.app.ui.theme.LocalMilkMotion
import com.milknote.app.ui.theme.MilkMotion
import com.milknote.app.ui.theme.MilkSpace
import com.milknote.app.ui.theme.MilkText
import com.milknote.notes.model.COVER_COLORS
import com.milknote.notes.model.PAGE_ORIENTATIONS

@Composable
fun NewNotebookDialog(
    onDismiss: () -> Unit,
    onCreate: (name: String, coverHex: String, paper: String, purpose: String, pageSize: String, orientation: String, paperColor: String) -> Unit,
    defaultPaper: String = "dot",
    defaultPaperColor: String = "#FFFFFF",
) {
    var name by rememberSaveable { mutableStateOf("") }
    var cover by rememberSaveable { mutableStateOf(COVER_COLORS.first()) }
    var paper by rememberSaveable { mutableStateOf(defaultPaper) }
    var paperColor by rememberSaveable { mutableStateOf(defaultPaperColor) }
    var pageSize by rememberSaveable { mutableStateOf("B5") }
    var orientation by rememberSaveable { mutableStateOf("landscape") }
    var purpose by rememberSaveable { mutableStateOf(com.milknote.notes.model.PURPOSE_TAGS.first()) }
    var showAdvanced by rememberSaveable { mutableStateOf(false) }
    val reducedMotion = LocalMilkMotion.current
    val scrollState = rememberScrollState()
    val chevronAngle by animateFloatAsState(
        targetValue = if (showAdvanced) 180f else 0f,
        animationSpec = if (reducedMotion) snap() else MilkMotion.uiSpring(),
        label = "newNotebookChevron",
    )

    LaunchedEffect(showAdvanced) {
        if (showAdvanced) {
            kotlinx.coroutines.delay(if (reducedMotion) 16L else 120L)
            if (reducedMotion) scrollState.scrollTo(scrollState.maxValue)
            else scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    fun submit() {
        onCreate(name.trim().ifBlank { "未命名笔记" }, cover, paper, purpose, pageSize, orientation, paperColor)
    }

    val previewName = name.trim().ifBlank { "未命名" }
    val sheetColor = paperColorFromHex(paperColor)

    MilkCenterPanel(
        title = "新建笔记本",
        onDismiss = onDismiss,
        maxWidth = 640.dp,
        maxHeight = 720.dp,
        footer = {
            MilkButton(
                label = if (showAdvanced) "收起设置" else "更多设置",
                onClick = { showAdvanced = !showAdvanced },
                variant = MilkButtonVariant.TEXT,
                leading = {
                    Icon(
                        MilkIcons.ChevronDown,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .size(16.dp)
                            .graphicsLayer { rotationZ = chevronAngle },
                    )
                },
            )
            Spacer(Modifier.weight(1f))
            MilkButton(label = "创建", onClick = { submit() })
        },
    ) {
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(scrollState),
        ) {
            Spacer(Modifier.height(MilkSpace.md))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val compact = maxWidth < 540.dp
                val direction = PAGE_ORIENTATIONS.firstOrNull { it.first == orientation }?.second ?: orientation
                val summary = "$pageSize · $direction · ${paperColorName(paperColor)} · $purpose"
                val appearance: @Composable () -> Unit = {
                    CoverColorSelector(cover) { cover = it }
                    Spacer(Modifier.height(MilkSpace.md))
                    MilkSectionLabel("纸纹")
                    Spacer(Modifier.height(MilkSpace.sm))
                    PaperKindSelector(
                        selected = paper,
                        onSelect = { paper = it },
                        paperColor = sheetColor,
                    )
                }
                Column {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(if (compact) MilkSpace.md else MilkSpace.xxl),
                        verticalAlignment = if (compact) Alignment.CenterVertically else Alignment.Top,
                    ) {
                        MilkBookCover(
                            name = previewName,
                            cover = coverColorFromHex(cover),
                            paperColor = sheetColor,
                            paper = paper,
                            modifier = Modifier.width(if (compact) 96.dp else 164.dp).aspectRatio(0.76f)
                                .semantics { contentDescription = "书架封面预览" },
                            shadowElevation = 4.dp,
                        )
                        Column(Modifier.weight(1f)) {
                            MilkTextField(
                                value = name,
                                onValueChange = { name = it },
                                placeholder = "笔记本名称",
                                mono = false,
                                onClear = { name = "" },
                                leading = if (compact) null else {
                                    { Icon(MilkIcons.Book, null, Modifier.size(18.dp), MaterialTheme.colorScheme.onSurfaceVariant) }
                                },
                                imeAction = ImeAction.Done,
                                onDone = { submit() },
                            )
                            Spacer(Modifier.height(MilkSpace.sm))
                            Text(summary, style = MilkText.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (!compact) {
                                Spacer(Modifier.height(MilkSpace.lg))
                                appearance()
                            }
                        }
                    }
                    if (compact) {
                        Spacer(Modifier.height(MilkSpace.lg))
                        appearance()
                    }
                }
            }
            AnimatedVisibility(
                visible = showAdvanced,
                enter = if (reducedMotion) {
                    fadeIn(tween(MilkMotion.reduced))
                } else {
                    expandVertically(
                        animationSpec = tween(MilkMotion.enter, easing = MilkMotion.EaseOut),
                        expandFrom = Alignment.Top,
                    ) + fadeIn(tween(MilkMotion.color, easing = MilkMotion.EaseOut))
                },
                exit = if (reducedMotion) {
                    fadeOut(tween(MilkMotion.reduced))
                } else {
                    shrinkVertically(
                        animationSpec = tween(MilkMotion.exit, easing = MilkMotion.EaseOut),
                        shrinkTowards = Alignment.Top,
                    ) + fadeOut(tween(MilkMotion.press, easing = MilkMotion.EaseOut))
                },
            ) {
                Column(Modifier.fillMaxWidth().padding(top = MilkSpace.xl)) {
                    MilkHairlineDivider()
                    Spacer(Modifier.height(MilkSpace.lg))
                    NotebookAdvancedOptions(
                        pageSize = pageSize,
                        onPageSize = { pageSize = it },
                        orientation = orientation,
                        onOrientation = { orientation = it },
                        paperColor = paperColor,
                        onPaperColor = { paperColor = it },
                        purpose = purpose,
                        onPurpose = { purpose = it },
                    )
                }
            }
            Spacer(Modifier.height(MilkSpace.xs))
        }
    }
}
