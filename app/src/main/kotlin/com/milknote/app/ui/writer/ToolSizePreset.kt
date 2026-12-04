package com.milknote.app.ui.writer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.milknote.app.ui.common.MilkButton
import com.milknote.app.ui.common.MilkButtonVariant
import com.milknote.app.ui.common.MilkIconButton
import com.milknote.app.ui.common.MilkIcons
import com.milknote.app.ui.common.MilkSlider
import com.milknote.app.ui.common.MilkTextField
import com.milknote.app.ui.theme.MilkRadius
import com.milknote.app.ui.theme.MilkSpace
import com.milknote.app.ui.theme.MilkText
import com.milknote.ink.model.InkTool
import kotlin.math.roundToInt

@Composable
internal fun ToolSizePresetRow(
    label: String,
    selected: Boolean,
    onSelect: () -> Unit,
    editLabel: String,
    editTag: String,
    onEdit: () -> Unit,
    preview: @Composable () -> Unit,
    enabled: Boolean = true,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).clip(RoundedCornerShape(MilkRadius.sm))
                .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
                .heightIn(min = 52.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MilkSpace.sm),
        ) {
            preview()
            Column {
                Text(label, style = MilkText.bodyMedium, color = if (selected) colors.primary else colors.onSurface)
                if (selected) Text("当前使用", style = MilkText.caption, color = colors.onSurfaceVariant)
            }
        }
        MilkIconButton(MilkIcons.Edit, editLabel, onEdit, modifier = Modifier.testTag(editTag), iconSize = 16.dp)
        trailing()
    }
}

@Composable
internal fun ToolSizePresetEditor(
    title: String,
    tool: InkTool,
    color: Long,
    sizeLabel: String,
    inputLabel: String,
    testTag: String,
    initialSize: Float,
    range: ClosedFloatingPointRange<Float>,
    sliderScale: Int,
    onClose: () -> Unit,
    onSave: (Float) -> Unit,
    preview: @Composable (Float) -> Unit,
    rangeHint: String? = null,
    footerLeading: @Composable RowScope.() -> Unit = {},
) {
    var input by rememberSaveable { mutableStateOf(toolSizeText(initialSize)) }
    val value = input.trim().replace(',', '.').toFloatOrNull()?.takeIf { it in range }
    val previewSize = value ?: initialSize
    val rangeText = "${toolSizeText(range.start)}–${toolSizeText(range.endInclusive)} mm"
    val save = { value?.let(onSave); Unit }
    ToolSettingsPanel(
        title = title, tool = tool, color = color, onDismiss = onClose,
        animateBodySize = true,
        footer = {
            footerLeading()
            Spacer(Modifier.weight(1f))
            MilkButton(label = "取消", variant = MilkButtonVariant.TEXT, onClick = onClose)
            MilkButton(label = "保存", enabled = value != null, onClick = save)
        },
    ) {
        ToolSettingsSection(sizeLabel, trailing = { preview(previewSize) }) {
            MilkTextField(
                value = input, onValueChange = { input = it },
                label = inputLabel, inputModifier = Modifier.testTag("$testTag-input"),
                keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done, onDone = save,
            )
            MilkSlider(
                value = previewSize,
                onValueChange = { input = toolSizeText((it * sliderScale).roundToInt() / sliderScale.toFloat()) },
                valueRange = range,
                modifier = Modifier.testTag("$testTag-slider").semantics { contentDescription = sizeLabel },
            )
            val invalid = value == null && input.isNotBlank()
            Text(
                if (invalid) "请输入 $rangeText 之间的数值" else rangeHint ?: rangeText,
                style = MilkText.caption,
                color = if (invalid) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

internal fun toolSizeText(mm: Float): String = mm.toString().removeSuffix(".0")
