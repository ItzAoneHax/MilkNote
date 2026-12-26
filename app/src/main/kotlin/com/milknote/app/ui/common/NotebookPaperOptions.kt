package com.milknote.app.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.milknote.app.ui.theme.MilkMotion
import com.milknote.app.ui.theme.MilkRadius
import com.milknote.app.ui.theme.MilkText
import com.milknote.ink.model.StrokeGeom
import com.milknote.ink.render.PaperRenderer
import com.milknote.notes.model.COVER_COLORS
import com.milknote.notes.model.PAGE_ORIENTATIONS
import com.milknote.notes.model.PAGE_SIZES_MM
import com.milknote.notes.model.PAPER_COLORS
import com.milknote.notes.model.PAPER_KINDS
import com.milknote.notes.model.PURPOSE_TAGS
import com.milknote.notes.model.PageSpec

/** 小样适度降低纸纹密度，让每种模板的结构在选择器中仍清晰可辨。 */
@Composable
fun NotebookPaperPattern(
    kind: String,
    modifier: Modifier = Modifier,
    miniature: Boolean = false,
    paperColor: Color = Color.White,
    pageSizePx: Size? = null,
) {
    Canvas(modifier) {
        val shortEdge = size.minDimension
        if (shortEdge <= 0f) return@Canvas
        val scale = if (pageSizePx != null) {
            minOf(size.width / pageSizePx.width, size.height / pageSizePx.height)
        } else {
            shortEdge / if (miniature) 190f else 325f
        }
        val pageWidth = pageSizePx?.width ?: size.width / scale
        val pageHeight = pageSizePx?.height ?: size.height / scale
        drawIntoCanvas { composeCanvas ->
            val canvas = composeCanvas.nativeCanvas
            val save = canvas.save()
            try {
                canvas.translate((size.width - pageWidth * scale) / 2, (size.height - pageHeight * scale) / 2)
                canvas.scale(scale, scale)
                PaperRenderer.draw(
                    canvas, kind, pageWidth, pageHeight, paperColor.toArgb(),
                    minimumStrokeWidth = (if (pageSizePx == null) 0.8.dp else 0.5.dp).toPx() / scale,
                )
            } finally {
                canvas.restoreToCount(save)
            }
        }
    }
}

@Composable
internal fun PaperPagePreview(spec: PageSpec, longEdge: Dp, modifier: Modifier = Modifier) {
    val color = paperColorFromHex(spec.paperColor)
    val pageSize = Size(spec.widthMm * StrokeGeom.MM_TO_PX, spec.heightMm * StrokeGeom.MM_TO_PX)
    val ratio = pageSize.width / pageSize.height
    val shape = RoundedCornerShape(MilkRadius.xs)
    NotebookPaperPattern(
        kind = spec.paper,
        paperColor = color,
        pageSizePx = pageSize,
        modifier = modifier
            .width(longEdge * minOf(1f, ratio))
            .aspectRatio(ratio)
            .clip(shape)
            .background(color)
            .border(1.dp, MaterialTheme.colorScheme.outline, shape),
    )
}

/** 纸纹选择:7 项 × 50dp 宽一行排齐(纸样 44×54、间距 6),选中描边顺滑过渡 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PaperKindSelector(
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    paperColor: Color = Color.White,
    onPreview: ((String) -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    FlowRow(
        modifier = modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        PAPER_KINDS.forEach { (id, label) ->
            val active = selected == id
            val borderColor by animateColorAsState(
                if (active) cs.primary else cs.outline,
                MilkMotion.colorSpec(), label = "paperKindBorder",
            )
            val borderWidth by animateDpAsState(
                if (active) 1.5.dp else 1.dp,
                MilkMotion.colorSpec(), label = "paperKindBorderWidth",
            )
            Column(
                Modifier
                    .widthIn(min = 50.dp)
                    .clip(RoundedCornerShape(MilkRadius.sm))
                    .combinedClickable(
                        role = Role.RadioButton,
                        onClick = { onSelect(id) },
                        onLongClickLabel = "预览${label}纸纹",
                        onLongClick = onPreview?.let { preview -> { preview(id) } },
                    )
                    .testTag("paper-kind-$id")
                    .semantics {
                        this.selected = active
                        contentDescription = "${label}纸纹${if (active) "，已选中" else ""}"
                    }
                    .padding(3.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .size(width = 44.dp, height = 54.dp)
                        .clip(RoundedCornerShape(MilkRadius.xs))
                        .background(paperColor)
                        .border(borderWidth, borderColor, RoundedCornerShape(MilkRadius.xs)),
                ) {
                    NotebookPaperPattern(id, Modifier.fillMaxSize(), miniature = true, paperColor = paperColor)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    label,
                    style = MilkText.micro.copy(fontWeight = if (active) FontWeight.Medium else FontWeight.Normal),
                    color = if (active) cs.primary else cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 纸色选择:与纸纹一致的 50dp 列宽(纸样 44×48、间距 6),选中描边顺滑过渡 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PaperColorSelector(selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        PAPER_COLORS.forEach { (hex, label) ->
            val active = selected.equals(hex, ignoreCase = true)
            val borderColor by animateColorAsState(
                if (active) cs.primary else cs.outline,
                MilkMotion.colorSpec(), label = "paperColorBorder",
            )
            val borderWidth by animateDpAsState(
                if (active) 1.5.dp else 1.dp,
                MilkMotion.colorSpec(), label = "paperColorBorderWidth",
            )
            Column(
                Modifier
                    .width(50.dp)
                    .clip(RoundedCornerShape(MilkRadius.sm))
                    .clickable(role = Role.RadioButton) { onSelect(hex) }
                    .testTag("paper-color-$hex")
                    .semantics { contentDescription = "纸色 $label${if (active) "，已选中" else ""}" }
                    .padding(3.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .size(width = 44.dp, height = 48.dp)
                        .clip(RoundedCornerShape(MilkRadius.xs))
                        .background(cs.surfaceVariant)
                        .border(borderWidth, borderColor, RoundedCornerShape(MilkRadius.xs))
                        .padding(5.dp),
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color(android.graphics.Color.parseColor(hex)))
                            .border(0.5.dp, Color.Black.copy(alpha = 0.08f)),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    label,
                    style = MilkText.micro.copy(fontWeight = if (active) FontWeight.Medium else FontWeight.Normal),
                    color = if (active) cs.primary else cs.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CoverColorSelector(selected: String, onSelect: (String) -> Unit) {
    MilkSectionLabel("封面色")
    FlowRow(Modifier.fillMaxWidth().selectableGroup()) {
        COVER_COLORS.forEach { hex ->
            MilkColorDot(
                color = Color(android.graphics.Color.parseColor(hex)),
                selected = selected.equals(hex, ignoreCase = true),
                onClick = { onSelect(hex) },
                contentDescription = "封面色 ${coverColorName(hex)}",
                dotSize = 20.dp,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotebookAdvancedOptions(
    pageSize: String,
    onPageSize: (String) -> Unit,
    orientation: String,
    onOrientation: (String) -> Unit,
    paperColor: String,
    onPaperColor: (String) -> Unit,
    purpose: String,
    onPurpose: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        MilkSectionLabel("纸色", description = paperColorName(paperColor))
        Spacer(Modifier.height(8.dp))
        PaperColorSelector(selected = paperColor, onSelect = onPaperColor)
        Spacer(Modifier.height(18.dp))
        val sizePicker: @Composable () -> Unit = {
            MilkSectionLabel("尺寸")
            Spacer(Modifier.height(8.dp))
            MilkSegmented(
                options = PAGE_SIZES_MM.keys.toList(),
                selected = pageSize,
                label = { it },
                onSelect = onPageSize,
            )
        }
        val orientationPicker: @Composable () -> Unit = {
            MilkSectionLabel("方向")
            Spacer(Modifier.height(8.dp))
            MilkSegmented(
                options = PAGE_ORIENTATIONS.map { it.first },
                selected = orientation,
                label = { id -> PAGE_ORIENTATIONS.firstOrNull { it.first == id }?.second ?: id },
                onSelect = onOrientation,
            )
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth < 420.dp) {
                Column {
                    sizePicker()
                    Spacer(Modifier.height(16.dp))
                    orientationPicker()
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.weight(1f)) { sizePicker() }
                    Column(Modifier.weight(1f)) { orientationPicker() }
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        MilkSectionLabel("用途")
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            PURPOSE_TAGS.forEach { tag ->
                MilkChip(label = tag, selected = purpose == tag, onClick = { onPurpose(tag) }, small = true)
            }
        }
    }
}

internal fun paperColorFromHex(hex: String): Color =
    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Color.White)

fun paperColorName(hex: String): String =
    PAPER_COLORS.firstOrNull { it.first.equals(hex, ignoreCase = true) }?.second ?: "自定义"

fun coverColorName(hex: String): String {
    val names = listOf("蓝", "红", "绿", "琥珀", "紫", "青")
    val index = COVER_COLORS.indexOfFirst { it.equals(hex, ignoreCase = true) }
    return names.getOrElse(index) { "自定义" }
}
