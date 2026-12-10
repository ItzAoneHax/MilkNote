package com.milknote.app.ui.agent

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.milknote.app.agent.LearningStore
import com.milknote.app.diagram.DiagramPreview
import com.milknote.app.diagram.RenderedDiagram
import com.milknote.app.ui.common.MilkIcons
import com.milknote.app.ui.common.MilkInlineAction
import com.milknote.app.ui.common.MilkInlineTone
import com.milknote.app.ui.common.MilkStatusBadge
import com.milknote.app.ui.common.MilkStatusTone
import com.milknote.app.ui.theme.LocalMilkDark
import com.milknote.app.ui.theme.LocalMilkWarning
import com.milknote.app.ui.theme.MilkRadius
import com.milknote.app.ui.theme.MilkSpace
import com.milknote.app.ui.theme.MilkText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * 数据图表卡:`milkchart` → 受控 SVG → 与示意图共用的预览/插入链路。
 * 无数据或 SVG 生成失败时禁用预览/插入;复制与查看源始终可用,避免用户丢内容。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChartCard(
    block: MarkdownLite.Block.Chart,
    notebookId: String? = null,
    learningStore: LearningStore? = null,
    onPreview: ((title: String, subtitle: String, bytes: ByteArray) -> Unit)? = null,
    onInsert: ((svg: String, title: String?) -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    val dark = LocalMilkDark.current
    val shape = RoundedCornerShape(MilkRadius.lg)
    val clipboard = LocalClipboardManager.current
    var copied by remember(block.source) { mutableStateOf(false) }
    var showSource by remember(block.source) { mutableStateOf(false) }

    val chartKey = remember(block.source, block.title, block.type, block.yMin, block.yMax) {
        listOf(block.source, block.title.orEmpty(), block.type.orEmpty(), block.yMin.orEmpty(), block.yMax.orEmpty())
            .joinToString("\u0000")
    }
    val state by produceState<ChartCardState>(
        initialValue = ChartCardState.Loading,
        key1 = chartKey,
    ) {
        value = withContext(Dispatchers.Default) {
            val doc = if (block.sourceKind.equals("quizHistory", ignoreCase = true)) {
                historyChartDocument(block, notebookId, learningStore)
            } else {
                ChartDsl.parse(
                    source = block.source,
                    fallbackTitle = block.title,
                    typeHint = block.type,
                    yMinHint = block.yMin,
                    yMaxHint = block.yMax,
                    seriesHint = block.series,
                    referenceHint = block.reference,
                    referenceLabelHint = block.referenceLabel,
                    formatHint = block.valueFormat,
                    sourceHint = block.sourceKind,
                    courseHint = block.course,
                )
            }
            val built = MiniChartSvgBuilder.build(doc)
            val svg = built.svg
            if (svg == null) {
                ChartCardState.Failed(doc, built.error ?: "图表生成失败", built.warnings)
            } else {
                val preview = DiagramPreview.load(svg, "print")
                val rendered = preview.rendered
                if (!preview.ok || rendered == null) {
                    val detail = preview.validation.errors.firstOrNull()?.toString()
                        ?: preview.error
                        ?: "图表 SVG 校验未通过"
                    ChartCardState.Failed(doc, detail, built.warnings + preview.validation.warnings)
                } else {
                    val bitmap = runCatching {
                        BitmapFactory.decodeByteArray(rendered.png, 0, rendered.png.size)?.asImageBitmap()
                    }.getOrNull()
                    ChartCardState.Ready(
                        doc = doc,
                        svg = svg,
                        rendered = rendered,
                        bitmap = bitmap,
                        warnings = built.warnings + preview.validation.warnings,
                    )
                }
            }
        }
    }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1_500L)
            copied = false
        }
    }

    val doc = when (val current = state) {
        ChartCardState.Loading -> ChartDsl.parse(
            source = block.source,
            fallbackTitle = block.title,
            typeHint = block.type,
            yMinHint = block.yMin,
            yMaxHint = block.yMax,
            seriesHint = block.series,
            referenceHint = block.reference,
            referenceLabelHint = block.referenceLabel,
            formatHint = block.valueFormat,
            sourceHint = block.sourceKind,
            courseHint = block.course,
        )

        is ChartCardState.Failed -> current.doc
        is ChartCardState.Ready -> current.doc
    }
    val readyState = state as? ChartCardState.Ready
    val insertEnabled = readyState != null && !doc.hasError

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
                imageVector = MilkIcons.Blocks,
                contentDescription = null,
                tint = cs.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(MilkSpace.sm))
            Text(
                text = doc.title,
                style = MilkText.rowTitle,
                color = cs.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(MilkSpace.xs))
            MilkStatusBadge(text = doc.type.label, tone = MilkStatusTone.ACCENT, mono = true)
        }

        Spacer(Modifier.height(MilkSpace.xs))
        Text(
            text = buildString {
                append(doc.points.size).append(" 项")
                if (doc.points.isNotEmpty()) {
                    append(" · ")
                    append(MiniChartSvgBuilder.formatValue(doc.minValue))
                    append("–")
                    append(MiniChartSvgBuilder.formatValue(doc.maxValue))
                }
                if (doc.yMin != null || doc.yMax != null) {
                    append(" · 轴 ")
                    append(doc.yMin?.let(MiniChartSvgBuilder::formatValue) ?: "自动")
                    append("–")
                    append(doc.yMax?.let(MiniChartSvgBuilder::formatValue) ?: "自动")
                }
            },
            style = MilkText.monoMeta,
            color = cs.onSurfaceVariant,
        )

        when (val current = state) {
            ChartCardState.Loading -> {
                Spacer(Modifier.height(MilkSpace.sm))
                Text("正在生成图表…", style = MilkText.caption, color = cs.onSurfaceVariant)
            }

            is ChartCardState.Failed -> {
                Spacer(Modifier.height(MilkSpace.sm))
                Row(verticalAlignment = Alignment.Top) {
                    Icon(
                        imageVector = MilkIcons.ErrorCircle,
                        contentDescription = null,
                        tint = cs.error,
                        modifier = Modifier.size(15.dp).padding(top = 1.dp),
                    )
                    Spacer(Modifier.width(MilkSpace.xxs))
                    Text(current.error, style = MilkText.caption, color = cs.error)
                }
                current.warnings.take(2).forEach { warning ->
                    Text(warning, style = MilkText.monoMicro, color = LocalMilkWarning.current)
                }
            }

            is ChartCardState.Ready -> {
                Spacer(Modifier.height(MilkSpace.sm))
                if (current.bitmap != null) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(MilkRadius.md))
                            .background(ChartPaper)
                            .border(1.dp, cs.outline.copy(alpha = 0.35f), RoundedCornerShape(MilkRadius.md))
                            .padding(MilkSpace.sm),
                        contentAlignment = Alignment.Center,
                    ) {
                        Image(
                            bitmap = current.bitmap,
                            contentDescription = doc.title,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp),
                            contentScale = ContentScale.Fit,
                        )
                    }
                } else {
                    Text("预览图解码失败", style = MilkText.caption, color = cs.error)
                }
                Text(
                    text = "${current.rendered.widthPx}×${current.rendered.heightPx} · 受控 SVG",
                    style = MilkText.monoMeta,
                    color = cs.onSurfaceVariant,
                )
                current.warnings.take(3).forEach { warning ->
                    Text(warning, style = MilkText.monoMicro, color = LocalMilkWarning.current)
                }
            }
        }

        doc.issues.take(3).forEach { issue ->
            Spacer(Modifier.height(MilkSpace.xxs))
            Text(
                text = issue.toString(),
                style = MilkText.monoMicro,
                color = if (issue.severity == ChartSeverity.ERROR) cs.error else cs.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(MilkSpace.sm))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs),
            verticalArrangement = Arrangement.spacedBy(MilkSpace.xs),
        ) {
            onPreview?.let { preview ->
                MilkInlineAction(
                    label = "预览",
                    onClick = {
                        val ready = readyState ?: return@MilkInlineAction
                        preview(
                            doc.title,
                            "${doc.points.size} 项 · ${doc.type.label}",
                            ready.rendered.png,
                        )
                    },
                    icon = MilkIcons.ExpandOpen,
                    enabled = readyState != null,
                )
            }
            onInsert?.let { insert ->
                MilkInlineAction(
                    label = "插入当前页",
                    onClick = {
                        val ready = readyState ?: return@MilkInlineAction
                        insert(ready.svg, doc.title)
                    },
                    icon = MilkIcons.NoteInsert,
                    tone = MilkInlineTone.ACCENT,
                    enabled = insertEnabled,
                )
            }
            MilkInlineAction(
                label = if (copied) "已复制" else "复制 DSL",
                onClick = {
                    clipboard.setText(AnnotatedString(chartDsl(block)))
                    copied = true
                },
                icon = if (copied) MilkIcons.Check else MilkIcons.Copy,
                tone = if (copied) MilkInlineTone.SUCCESS else MilkInlineTone.NEUTRAL,
                minWidth = 92.dp,
            )
            MilkInlineAction(
                label = if (showSource) "收起源" else "查看源",
                onClick = { showSource = !showSource },
                icon = MilkIcons.Article,
            )
        }

        if (showSource) {
            Spacer(Modifier.height(MilkSpace.sm))
            HorizontalDivider(color = cs.outline.copy(alpha = 0.5f))
            Spacer(Modifier.height(MilkSpace.xs))
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 200.dp)
                    .clip(RoundedCornerShape(MilkRadius.sm))
                    .background(cs.surfaceVariant.copy(alpha = if (dark) 0.3f else 0.45f))
                    .verticalScroll(rememberScrollState())
                    .padding(MilkSpace.sm),
            ) {
                Text(text = chartDsl(block), style = MilkText.monoBody, color = cs.onSurface)
            }
        }
    }
}

/** 复制/查看源都带上围栏头,用户可直接粘回对话或存档。 */
private fun chartDsl(block: MarkdownLite.Block.Chart): String = buildString {
    append("```milkchart")
    block.type?.takeIf { it.isNotBlank() }?.let { append(" type=\"").append(it).append('"') }
    block.title?.takeIf { it.isNotBlank() }?.let {
        append(" title=\"").append(it.replace('"', '\'')).append('"')
    }
    block.yMin?.takeIf { it.isNotBlank() }?.let { append(" yMin=\"").append(it).append('"') }
    block.yMax?.takeIf { it.isNotBlank() }?.let { append(" yMax=\"").append(it).append('"') }
    block.sourceKind?.takeIf { it.isNotBlank() }?.let { append(" source=\"").append(it).append('"') }
    block.course?.takeIf { it.isNotBlank() }?.let { append(" course=\"").append(it).append('"') }
    block.series?.takeIf { it.isNotBlank() }?.let { append(" series=\"").append(it).append('"') }
    block.reference?.takeIf { it.isNotBlank() }?.let { append(" reference=\"").append(it).append('"') }
    block.referenceLabel?.takeIf { it.isNotBlank() }?.let {
        append(" referenceLabel=\"").append(it.replace('"', '\'')).append('"')
    }
    block.valueFormat?.takeIf { it.isNotBlank() }?.let { append(" format=\"").append(it).append('"') }
    append('\n').append(block.source).append("\n```")
}

private fun historyChartDocument(
    block: MarkdownLite.Block.Chart,
    notebookId: String?,
    store: LearningStore?,
): ChartDocument {
    val course = block.course?.takeIf { it.isNotBlank() } ?: "default"
    val state = store?.load(course, notebookId)
    val attempts = state?.attempts.orEmpty()
    val points = attempts.mapIndexed { index, attempt ->
        ChartPoint(
            label = "第${index + 1}次",
            value = if (attempt.maxScore > 0) attempt.score * 100f / attempt.maxScore else 0f,
        )
    }
    val issues = when {
        store == null -> listOf(ChartIssue(1, ChartSeverity.ERROR, "学情存储未接入"))
        points.isEmpty() -> listOf(ChartIssue(1, ChartSeverity.ERROR, "暂无作答记录"))
        else -> emptyList()
    }
    return ChartDocument(
        title = block.title?.takeIf { it.isNotBlank() } ?: "历次成绩",
        type = ChartType.LINE,
        yMin = 0f,
        yMax = 100f,
        points = points,
        issues = issues,
        valueFormat = ChartValueFormat.NUMBER,
        source = "quizHistory",
        courseId = course,
    )
}

private sealed interface ChartCardState {
    data object Loading : ChartCardState
    data class Failed(
        val doc: ChartDocument,
        val error: String,
        val warnings: List<String>,
    ) : ChartCardState

    data class Ready(
        val doc: ChartDocument,
        val svg: String,
        val rendered: RenderedDiagram,
        val bitmap: ImageBitmap?,
        val warnings: List<String>,
    ) : ChartCardState
}

/** 与示意图卡一致的纸色底。 */
private val ChartPaper = Color(0xFFFAF9F5)
