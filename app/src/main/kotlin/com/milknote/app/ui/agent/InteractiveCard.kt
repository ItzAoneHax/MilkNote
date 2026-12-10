package com.milknote.app.ui.agent

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.milknote.app.ui.common.MilkFilterChip
import com.milknote.app.ui.common.MilkIcons
import com.milknote.app.ui.common.MilkInlineAction
import com.milknote.app.ui.common.MilkInlineTone
import com.milknote.app.ui.common.MilkSlider
import com.milknote.app.ui.common.MilkStatusBadge
import com.milknote.app.ui.common.MilkStatusTone
import com.milknote.app.ui.theme.LocalMilkWarning
import com.milknote.app.ui.theme.MilkRadius
import com.milknote.app.ui.theme.MilkSpace
import com.milknote.app.ui.theme.MilkText
import kotlin.math.roundToInt

/**
 * 参数化交互实验卡:只渲染 App 内置模板。
 * 控件全部是 Compose 原生 Slider / 胶囊 / 按钮;参数变化只重算当前模型,不执行任意代码。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InteractiveCard(
    block: MarkdownLite.Block.Interactive,
) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(MilkRadius.lg)
    val document = remember(block.source, block.type, block.title, block.params) {
        InteractiveDsl.parse(block.source, block.type, block.title, block.params)
    }
    var params by remember(document) { mutableStateOf(document.params) }
    val result = remember(document, params) {
        InteractiveEngine.build(document.copy(params = params))
    }
    val type = InteractiveType.from(document.type)

    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(1.dp, cs.outline.copy(alpha = 0.75f), shape)
            .background(cs.surface)
            .padding(MilkSpace.md),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = MilkIcons.Play,
                contentDescription = null,
                tint = cs.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(MilkSpace.sm))
            Text(
                text = document.title,
                style = MilkText.rowTitle,
                color = cs.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(MilkSpace.xs))
            MilkStatusBadge(
                text = type?.label ?: document.type,
                tone = MilkStatusTone.ACCENT,
                mono = true,
            )
        }
        Spacer(Modifier.height(MilkSpace.xs))
        Text(
            text = "本地重算 · 不执行模型代码",
            style = MilkText.monoMicro,
            color = cs.onSurfaceVariant,
        )
        Spacer(Modifier.height(MilkSpace.sm))
        HorizontalDivider(color = cs.outline.copy(alpha = 0.35f))
        Spacer(Modifier.height(MilkSpace.sm))

        when (result) {
            is InteractiveResult.Invalid -> {
                result.errors.take(5).forEach { error ->
                    Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.Top) {
                        Icon(
                            imageVector = MilkIcons.ErrorCircle,
                            contentDescription = null,
                            tint = cs.error,
                            modifier = Modifier.size(14.dp).padding(top = 1.dp),
                        )
                        Spacer(Modifier.width(MilkSpace.xxs))
                        Text(error, style = MilkText.caption, color = cs.error)
                    }
                }
            }

            is InteractiveResult.Ready -> InteractiveBody(
                model = result.model,
                onChange = { key, value -> params = params + (key to value) },
            )
        }

        document.issues.take(3).forEach { issue ->
            Spacer(Modifier.height(MilkSpace.xxs))
            Text(
                text = issue.toString(),
                style = MilkText.monoMicro,
                color = if (issue.severity == InteractiveSeverity.ERROR) cs.error else LocalMilkWarning.current,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InteractiveBody(
    model: InteractiveModel,
    onChange: (String, String) -> Unit,
) {
    when (model) {
        is MappingModel -> MappingBody(model, onChange)
        is RealLineModel -> RealLineBody(model, onChange)
        is NaturalNumbersModel -> NaturalBody(model, onChange)
        is PowerSetModel -> PowerSetBody(model, onChange)
        is StarsBarsModel -> StarsBarsBody(model, onChange)
        is PigeonholeModel -> PigeonholeBody(model, onChange)
        is TripleIntersectionModel -> TripleBody(model, onChange)
        is EnumerationModel -> EnumerationBody(model, onChange)
        is CantorModel -> CantorBody(model, onChange)
        is PermutationModel -> PermutationBody(model, onChange)
        is BijectionModel -> BijectionBody(model)
    }
}

@Composable
private fun MappingBody(model: MappingModel, onChange: (String, String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    FlowRow(horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs)) {
        listOf("square" to "平方", "even" to "偶数", "odd" to "奇数").forEach { (id, label) ->
            MilkFilterChip(
                label = label,
                selected = model.target == id,
                onClick = {
                    onChange("target", id)
                    onChange("index", "0")
                },
                small = true,
            )
        }
    }
    Spacer(Modifier.height(MilkSpace.sm))
    Row(verticalAlignment = Alignment.CenterVertically) {
        BigValue(model.current.first.toString(), "n", Modifier.weight(1f))
        Text("→", style = MilkText.sectionTitle, color = cs.primary)
        Spacer(Modifier.width(MilkSpace.sm))
        BigValue(model.current.second.toString(), "f(n)", Modifier.weight(1f))
    }
    Spacer(Modifier.height(MilkSpace.xs))
    Text(
        text = "n ↦ ${model.targetLabel} · 第 ${model.index + 1}/${model.pairs.size} 组",
        style = MilkText.monoMeta,
        color = cs.onSurfaceVariant,
    )
    Spacer(Modifier.height(MilkSpace.sm))
    Row(horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs)) {
        MilkInlineAction(
            label = "上一组",
            onClick = { onChange("index", (model.index - 1).coerceAtLeast(0).toString()) },
            icon = MilkIcons.ChevronLeft,
            enabled = model.index > 0,
        )
        MilkInlineAction(
            label = "下一组",
            onClick = { onChange("index", (model.index + 1).coerceAtMost(model.pairs.lastIndex).toString()) },
            icon = MilkIcons.ChevronRight,
            tone = MilkInlineTone.ACCENT,
            enabled = model.index < model.pairs.lastIndex,
        )
    }
}

@Composable
private fun RealLineBody(model: RealLineModel, onChange: (String, String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(200.dp)
            .clip(RoundedCornerShape(MilkRadius.md))
            .background(cs.surfaceVariant.copy(alpha = 0.25f))
            .border(1.dp, cs.outline.copy(alpha = 0.35f), RoundedCornerShape(MilkRadius.md)),
    ) {
        val left = 34.dp.toPx()
        val top = 12.dp.toPx()
        val right = size.width - 12.dp.toPx()
        val bottom = size.height - 24.dp.toPx()
        fun px(x: Double): Float =
            (left + ((x - model.xMin) / (model.xMax - model.xMin) * (right - left)).toFloat())
                .coerceIn(left, right)
        fun py(y: Double): Float =
            (bottom - ((y - model.yMin) / (model.yMax - model.yMin) * (bottom - top)).toFloat())
                .coerceIn(top, bottom)

        drawLine(cs.outline.copy(alpha = 0.4f), Offset(left, py(0.0)), Offset(right, py(0.0)), 1.5f)
        drawLine(cs.outline.copy(alpha = 0.4f), Offset(px(0.0), top), Offset(px(0.0), bottom), 1.5f)
        model.segments.forEach { segment ->
            val path = Path()
            segment.forEachIndexed { index, point ->
                val x = px(point.x)
                val y = py(point.y)
                if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, cs.primary, style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round))
        }
        val currentX = px(model.x)
        drawLine(
            cs.tertiary.copy(alpha = 0.65f),
            Offset(currentX, top),
            Offset(currentX, bottom),
            1.2f,
        )
        model.y?.let { y ->
            val pyValue = py(y)
            drawCircle(cs.tertiary, 5.dp.toPx(), Offset(currentX, pyValue))
            drawLine(
                cs.tertiary.copy(alpha = 0.65f),
                Offset(left, pyValue),
                Offset(right, pyValue),
                1f,
            )
        }
    }
    Spacer(Modifier.height(MilkSpace.xs))
    Text(
        text = "x = ${fmt(model.x)} · f(x) = ${model.y?.let(::fmt) ?: "无定义"}",
        style = MilkText.monoMeta,
        color = cs.onSurface,
    )
    Spacer(Modifier.height(MilkSpace.xs))
    MilkSlider(
        value = model.x.toFloat(),
        onValueChange = { onChange("x", it.toString()) },
        valueRange = model.xMin.toFloat()..model.xMax.toFloat(),
        modifier = Modifier.semantics { contentDescription = "x 滑块" },
    )
    Text(
        text = model.expression,
        style = MilkText.monoBody,
        color = cs.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NaturalBody(model: NaturalNumbersModel, onChange: (String, String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    BigValue(if (model.current == 0) "∅" else model.current.toString(), "自然数", Modifier.fillMaxWidth())
    Spacer(Modifier.height(MilkSpace.xs))
    Text(
        text = "基数 ${model.cardinality} · 直接元素 ${if (model.directElements.isEmpty()) "∅" else model.directElements.joinToString(", ", "{", "}")}",
        style = MilkText.caption,
        color = cs.onSurfaceVariant,
    )
    Spacer(Modifier.height(MilkSpace.xxs))
    Text(
        text = "嵌套表示 ${model.nested}",
        style = MilkText.monoMeta,
        color = cs.onSurface,
    )
    Spacer(Modifier.height(MilkSpace.sm))
    Row(horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs)) {
        MilkInlineAction(
            label = "重置",
            onClick = { onChange("current", "0") },
            icon = MilkIcons.Refresh,
            enabled = model.current != 0,
        )
        MilkInlineAction(
            label = "+1",
            onClick = { onChange("current", (model.current + 1).coerceAtMost(model.max).toString()) },
            icon = MilkIcons.Add,
            tone = MilkInlineTone.ACCENT,
            enabled = model.current < model.max,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PowerSetBody(model: PowerSetModel, onChange: (String, String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    FlowRow(horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs)) {
        model.items.forEach { item ->
            MilkFilterChip(
                label = item,
                selected = item in model.selected,
                onClick = {
                    val next = model.selected.toMutableSet()
                    if (!next.add(item)) next.remove(item)
                    onChange("selected", next.joinToString(","))
                },
                small = true,
            )
        }
    }
    Spacer(Modifier.height(MilkSpace.sm))
    Text(
        text = "子集 {${model.subset.joinToString(", ")}}",
        style = MilkText.bodyMedium,
        color = cs.onSurface,
    )
    Text(
        text = "二进制 ${model.code} · |P(A)| = ${model.size}",
        style = MilkText.monoMeta,
        color = cs.onSurfaceVariant,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StarsBarsBody(model: StarsBarsModel, onChange: (String, String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        repeat(model.stars) {
            Box(
                Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(cs.primary.copy(alpha = 0.75f)),
            )
            Spacer(Modifier.width(2.dp))
        }
        Text("  共 ${model.stars} 个", style = MilkText.monoMeta, color = cs.onSurfaceVariant)
    }
    Spacer(Modifier.height(MilkSpace.xs))
    model.cuts.forEachIndexed { index, cut ->
        Text(
            text = "隔板 ${index + 1}：$cut",
            style = MilkText.monoMeta,
            color = cs.onSurfaceVariant,
        )
        MilkSlider(
            value = cut.toFloat(),
            onValueChange = { value ->
                val next = model.cuts.toMutableList()
                next[index] = value.roundToInt().coerceIn(0, model.stars)
                onChange("cuts", next.sorted().joinToString(","))
            },
            valueRange = 0f..model.stars.toFloat(),
            modifier = Modifier.semantics { contentDescription = "隔板 ${index + 1}" },
        )
    }
    Spacer(Modifier.height(MilkSpace.xs))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs)) {
        model.counts.forEachIndexed { index, count ->
            MilkStatusBadge(
                text = "${model.labels.getOrElse(index) { "类别${index + 1}" }} $count",
                tone = MilkStatusTone.ACCENT,
                mono = true,
            )
        }
    }
    Spacer(Modifier.height(MilkSpace.xxs))
    Text(
        text = "方案数 C(${model.stars + model.bars},${model.bars}) = ${model.ways}",
        style = MilkText.monoMeta,
        color = cs.onSurface,
    )
}

@Composable
private fun PigeonholeBody(model: PigeonholeModel, onChange: (String, String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs)) {
        model.holeCounts.forEachIndexed { index, count ->
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(MilkRadius.md))
                    .background(cs.surfaceVariant.copy(alpha = 0.35f))
                    .padding(MilkSpace.sm),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("笼${index + 1}", style = MilkText.monoMicro, color = cs.onSurfaceVariant)
                Text("$count", style = MilkText.sectionTitle, color = cs.primary)
            }
        }
    }
    Spacer(Modifier.height(MilkSpace.xs))
    Text(
        text = "已放入 ${model.placed}/${model.pigeons} · 当前最多 ${model.maxPerHole} · ⌈n/m⌉ = ${model.ceiling}",
        style = MilkText.monoMeta,
        color = cs.onSurfaceVariant,
    )
    Spacer(Modifier.height(MilkSpace.sm))
    Row(horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs)) {
        MilkInlineAction(
            label = "放一只",
            onClick = { onChange("placed", (model.placed + 1).coerceAtMost(model.pigeons).toString()) },
            icon = MilkIcons.Add,
            tone = MilkInlineTone.ACCENT,
            enabled = model.placed < model.pigeons,
        )
        MilkInlineAction(
            label = "重置",
            onClick = { onChange("placed", "0") },
            icon = MilkIcons.Refresh,
            enabled = model.placed > 0,
        )
    }
    if (model.placed == model.pigeons && model.pigeons > 0) {
        Spacer(Modifier.height(MilkSpace.xs))
        Text(
            text = "结论：至少一个笼子里有 ${model.maxPerHole} 只，⌈${model.pigeons}/${model.holes}⌉ = ${model.ceiling}。",
            style = MilkText.caption,
            color = cs.primary,
        )
    }
}

@Composable
private fun TripleBody(model: TripleIntersectionModel, onChange: (String, String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    FlowRow(horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs)) {
        listOf(0 to "并集", 1 to "单集合", 2 to "两两", 3 to "三交").forEach { (step, label) ->
            MilkFilterChip(
                label = label,
                selected = model.step == step,
                onClick = { onChange("step", step.toString()) },
                small = true,
            )
        }
    }
    Spacer(Modifier.height(MilkSpace.sm))
    Text(
        text = "${model.currentLabel}：${model.currentValue}",
        style = MilkText.sectionTitle,
        color = cs.primary,
    )
    Spacer(Modifier.height(MilkSpace.xs))
    Text(
        text = "|A∪B∪C| = ${model.a} + ${model.b} + ${model.c} − ${model.ab} − ${model.ac} − ${model.bc} + ${model.abc} = ${model.union}",
        style = MilkText.monoMeta,
        color = cs.onSurface,
    )
    Spacer(Modifier.height(MilkSpace.xxs))
    Text(
        text = "仅A ${model.onlyA} · 仅B ${model.onlyB} · 仅C ${model.onlyC} · 仅AB ${model.onlyAB} · 仅AC ${model.onlyAC} · 仅BC ${model.onlyBC} · 三交 ${model.abc}",
        style = MilkText.monoMicro,
        color = cs.onSurfaceVariant,
    )
}

@Composable
private fun EnumerationBody(model: EnumerationModel, onChange: (String, String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Text(
        text = "对角线枚举 · 已显示 ${model.visible.size}/${model.limit}",
        style = MilkText.monoMeta,
        color = cs.onSurfaceVariant,
    )
    Spacer(Modifier.height(MilkSpace.xs))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs)) {
        model.visible.forEach { value ->
            MilkStatusBadge(text = value, tone = MilkStatusTone.ACCENT, mono = true)
        }
    }
    Spacer(Modifier.height(MilkSpace.sm))
    Row(horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs)) {
        MilkInlineAction(
            label = "继续枚举",
            onClick = { onChange("step", (model.step + 1).coerceAtMost(model.limit).toString()) },
            icon = MilkIcons.Play,
            enabled = model.step < model.limit,
        )
        MilkInlineAction(
            label = "重置",
            onClick = { onChange("step", "0") },
            icon = MilkIcons.Refresh,
            enabled = model.step > 0,
        )
    }
}

@Composable
private fun CantorBody(model: CantorModel, onChange: (String, String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Text(
        text = "逐行列出 0/1 序列，取对角线后逐位取反。",
        style = MilkText.caption,
        color = cs.onSurfaceVariant,
    )
    Spacer(Modifier.height(MilkSpace.xs))
    model.rows.take(model.visibleRows).forEachIndexed { index, row ->
        Text(
            text = "$index  $row",
            style = MilkText.monoBody,
            color = cs.onSurface,
        )
    }
    Spacer(Modifier.height(MilkSpace.xs))
    Text(
        text = "对角线 ${model.diagonal} → 取反 ${model.flipped}",
        style = MilkText.monoMeta,
        color = cs.primary,
    )
    Spacer(Modifier.height(MilkSpace.sm))
    Row(horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs)) {
        MilkInlineAction(
            label = "下一行",
            onClick = { onChange("step", (model.step + 1).coerceAtMost(model.rows.size).toString()) },
            icon = MilkIcons.ChevronRight,
            enabled = model.step < model.rows.size,
        )
        MilkInlineAction(
            label = "重置",
            onClick = { onChange("step", "0") },
            icon = MilkIcons.Refresh,
            enabled = model.step > 0,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PermutationBody(model: PermutationModel, onChange: (String, String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Text("n = ${model.n}，r = ${model.r}", style = MilkText.monoMeta, color = cs.onSurfaceVariant)
    MilkSlider(
        value = model.n.toFloat(),
        onValueChange = {
            val n = it.roundToInt()
            onChange("n", n.toString())
            if (model.r > n) onChange("r", n.toString())
        },
        valueRange = 0f..12f,
        modifier = Modifier.semantics { contentDescription = "n 滑块" },
    )
    MilkSlider(
        value = model.r.toFloat(),
        onValueChange = { onChange("r", it.roundToInt().coerceIn(0, model.n).toString()) },
        valueRange = 0f..model.n.toFloat(),
        modifier = Modifier.semantics { contentDescription = "r 滑块" },
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs)) {
        MilkFilterChip(
            label = "考虑顺序",
            selected = model.ordered,
            onClick = { onChange("ordered", (!model.ordered).toString()) },
            small = true,
        )
        MilkFilterChip(
            label = "允许重复",
            selected = model.repeat,
            onClick = { onChange("repeat", (!model.repeat).toString()) },
            small = true,
        )
    }
    Spacer(Modifier.height(MilkSpace.xs))
    Text(
        text = "${model.modeLabel}：${model.formula}",
        style = MilkText.bodyMedium,
        color = cs.primary,
    )
}

@Composable
private fun BijectionBody(model: BijectionModel) {
    val cs = MaterialTheme.colorScheme
    Text(
        text = "定义域 {${model.domain.joinToString(", ")}} → 陪域 {${model.codomain.joinToString(", ")}}",
        style = MilkText.caption,
        color = cs.onSurfaceVariant,
    )
    Spacer(Modifier.height(MilkSpace.xs))
    if (model.mapping.isEmpty()) {
        Text("在参数里补充 mapping=\"a->x,b->y\" 可判断单射/满射/双射。", style = MilkText.caption, color = cs.onSurfaceVariant)
    } else {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs)) {
            model.mapping.forEach { (from, to) ->
                MilkStatusBadge(text = "$from → $to", tone = MilkStatusTone.ACCENT, mono = true)
            }
        }
        Spacer(Modifier.height(MilkSpace.xs))
        Text(model.summary, style = MilkText.bodyMedium, color = cs.primary)
    }
}

@Composable
private fun BigValue(value: String, label: String, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier
            .clip(RoundedCornerShape(MilkRadius.md))
            .background(cs.surfaceVariant.copy(alpha = 0.35f))
            .padding(vertical = MilkSpace.sm, horizontal = MilkSpace.md),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, style = MilkText.pageTitle, color = cs.primary)
        Text(label, style = MilkText.monoMicro, color = cs.onSurfaceVariant)
    }
}


private fun fmt(value: Double): String {
    if (!value.isFinite()) return "—"
    val rounded = if (kotlin.math.abs(value) >= 100) {
        String.format(java.util.Locale.US, "%.0f", value)
    } else {
        String.format(java.util.Locale.US, "%.3f", value)
    }
    return if (rounded.contains('.')) rounded.trimEnd('0').trimEnd('.') else rounded
}
