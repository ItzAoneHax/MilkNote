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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.milknote.app.agent.LearningState
import com.milknote.app.agent.LearningStore
import com.milknote.app.agent.MilkReportBuilder
import com.milknote.app.di.ServiceLocator
import com.milknote.app.diagram.DiagramPreview
import com.milknote.app.ui.common.MilkIcons
import com.milknote.app.ui.common.MilkStatusBadge
import com.milknote.app.ui.common.MilkStatusTone
import com.milknote.app.ui.theme.LocalMilkWarning
import com.milknote.app.ui.theme.MilkRadius
import com.milknote.app.ui.theme.MilkSpace
import com.milknote.app.ui.theme.MilkText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 学情报告:从 LearningStore 读取 attempt,渲染分数卡、逐题网格、题型、模块、趋势与薄弱点。
 * 没有记录时只显示空态,不生成假数据。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StatsCard(
    block: MarkdownLite.Block.Stats,
    notebookId: String?,
    store: LearningStore = ServiceLocator.learningStore,
) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(MilkRadius.lg)
    val doc = remember(block.source, block.title, block.course, block.quiz, block.show) {
        StatsDsl.parse(block.source, block.title, block.course, block.quiz, block.show)
    }
    var state by remember(block.course, notebookId) { mutableStateOf<LearningState?>(null) }
    var loaded by remember(block.course, notebookId) { mutableStateOf(false) }
    val revision by store.revision.collectAsState()
    LaunchedEffect(block.course, notebookId, revision) {
        state = withContext(Dispatchers.IO) { store.load(doc.courseId, notebookId) }
        loaded = true
    }
    val report = remember(doc, state) { MilkReportBuilder.build(doc, state) }
    val show = doc.show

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
                text = report.title,
                style = MilkText.rowTitle,
                color = cs.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(MilkSpace.xs))
            MilkStatusBadge(
                text = if (report.hasData) "${report.attempts} 次" else "无记录",
                tone = if (report.hasData) MilkStatusTone.ACCENT else MilkStatusTone.NEUTRAL,
                mono = true,
            )
        }
        Spacer(Modifier.height(MilkSpace.xxs))
        Text(
            text = "课程 ${report.courseId}" + if (report.quizId.isNotBlank()) " · ${report.quizId}" else "",
            style = MilkText.monoMeta,
            color = cs.onSurfaceVariant,
        )

        if (!loaded) {
            Spacer(Modifier.height(MilkSpace.sm))
            Text("正在读取作答记录…", style = MilkText.caption, color = cs.onSurfaceVariant)
        } else if (!report.hasData) {
            Spacer(Modifier.height(MilkSpace.sm))
            EmptyStats()
        } else {
            if (StatsSection.SCORE in show) {
                Spacer(Modifier.height(MilkSpace.sm))
                ScoreRow(report)
            }
            if (StatsSection.GRID in show && report.grid.isNotEmpty()) {
                SectionTitle("逐题结果")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    report.grid.forEach { cell ->
                        GridCell(cell)
                    }
                }
            }
            if (StatsSection.TYPES in show && report.types.isNotEmpty()) {
                SectionTitle("题型统计")
                report.types.forEach { type -> StatLine(type.name, type.correct, type.total) }
            }
            if (StatsSection.MODULES in show && report.modules.isNotEmpty()) {
                SectionTitle("模块正确率")
                report.modules.forEach { module ->
                    Text(
                        text = "${module.name} · ${module.correct}/${module.total}",
                        style = MilkText.caption,
                        color = cs.onSurface,
                    )
                    Spacer(Modifier.height(3.dp))
                    AccuracyBar(module.accuracy)
                    Spacer(Modifier.height(MilkSpace.xs))
                }
            }
            if (StatsSection.TREND in show && report.trend.size >= 2) {
                SectionTitle("历次趋势")
                TrendChart(report)
            }
            if (StatsSection.WEAKNESS in show) {
                SectionTitle("薄弱点")
                if (report.weakModules.isEmpty()) {
                    Text(
                        text = if (report.modules.isEmpty()) "暂无模块数据" else "暂无明显薄弱模块",
                        style = MilkText.caption,
                        color = cs.onSurfaceVariant,
                    )
                } else {
                    report.weakModules.forEach { module ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = MilkIcons.WarningTriangle,
                                contentDescription = null,
                                tint = LocalMilkWarning.current,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(MilkSpace.xxs))
                            Text(
                                text = "${module.name}：${module.correct}/${module.total}（${(module.accuracy * 100).toInt()}%）",
                                style = MilkText.caption,
                                color = cs.onSurface,
                            )
                        }
                    }
                }
            }
            if (report.advice.isNotBlank()) {
                Spacer(Modifier.height(MilkSpace.sm))
                Text(
                    text = report.advice,
                    style = MilkText.caption,
                    color = cs.onSurfaceVariant,
                )
            }
        }

        doc.issues.take(3).forEach { issue ->
            Spacer(Modifier.height(MilkSpace.xxs))
            Text(
                text = issue.toString(),
                style = MilkText.monoMicro,
                color = if (issue.severity == StatsSeverity.ERROR) cs.error else cs.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ScoreRow(report: StatsReport) {
    val cs = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.Bottom) {
        Text(
            text = report.score.toString(),
            style = MilkText.pageTitle.copy(fontSize = 32.sp, lineHeight = 38.sp),
            color = cs.primary,
        )
        Text(
            text = " / ${report.maxScore}",
            style = MilkText.rowTitle,
            color = cs.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 4.dp),
        )
        Spacer(Modifier.width(MilkSpace.sm))
        val delta = report.delta
        if (delta != null) {
            MilkStatusBadge(
                text = if (delta >= 0) "较上次 +$delta" else "较上次 $delta",
                tone = if (delta >= 0) MilkStatusTone.SUCCESS else MilkStatusTone.DANGER,
                mono = true,
            )
        } else {
            MilkStatusBadge(text = "首次", tone = MilkStatusTone.NEUTRAL, mono = true)
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    val cs = MaterialTheme.colorScheme
    Spacer(Modifier.height(MilkSpace.sm))
    HorizontalDivider(color = cs.outline.copy(alpha = 0.35f))
    Spacer(Modifier.height(MilkSpace.xs))
    Text(text, style = MilkText.label, color = cs.onSurface)
    Spacer(Modifier.height(MilkSpace.xs))
}

@Composable
private fun GridCell(cell: StatsGridCell) {
    val cs = MaterialTheme.colorScheme
    val color = when (cell.state) {
        StatsGridState.CORRECT -> cs.primary
        StatsGridState.WRONG -> cs.error
        StatsGridState.UNANSWERED -> cs.onSurfaceVariant
    }
    val label = when (cell.state) {
        StatsGridState.CORRECT -> "正确"
        StatsGridState.WRONG -> "错误"
        StatsGridState.UNANSWERED -> "未答"
    }
    Box(
        Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(MilkRadius.sm))
            .background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.55f), RoundedCornerShape(MilkRadius.sm)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = cell.number.toString(),
            style = MilkText.monoMicro,
            color = color,
            modifier = Modifier.semantics { contentDescription = "第${cell.number}题 $label" },
        )
    }
}

@Composable
private fun AccuracyBar(fraction: Float) {
    val cs = MaterialTheme.colorScheme
    val safe = fraction.coerceIn(0f, 1f)
    Box(
        Modifier
            .fillMaxWidth()
            .height(5.dp)
            .clip(RoundedCornerShape(MilkRadius.pill))
            .background(cs.outline.copy(alpha = 0.25f)),
    ) {
        Box(
            Modifier
                .fillMaxWidth(safe)
                .height(5.dp)
                .clip(RoundedCornerShape(MilkRadius.pill))
                .background(
                    when {
                        safe >= 0.8f -> cs.primary
                        safe >= 0.6f -> cs.tertiary
                        else -> LocalMilkWarning.current
                    },
                ),
        )
    }
}

@Composable
private fun StatLine(name: String, correct: Int, total: Int) {
    val cs = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = name,
            style = MilkText.caption,
            color = cs.onSurface,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "$correct/$total",
            style = MilkText.monoMeta,
            color = cs.onSurfaceVariant,
        )
    }
}

@Composable
private fun EmptyStats() {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MilkRadius.md))
            .background(cs.surfaceVariant.copy(alpha = 0.35f))
            .padding(MilkSpace.md),
    ) {
        Text("暂无作答记录", style = MilkText.bodyMedium, color = cs.onSurface)
        Spacer(Modifier.height(MilkSpace.xxs))
        Text(
            "先在上方测验卡提交一次,这里会自动生成分数、逐题网格与模块分析。",
            style = MilkText.caption,
            color = cs.onSurfaceVariant,
        )
    }
}

@Composable
private fun TrendChart(report: StatsReport) {
    val doc = remember(report.trend) {
        ChartDocument(
            title = "历次成绩",
            type = ChartType.LINE,
            yMin = 0f,
            yMax = 100f,
            points = report.trend,
            issues = emptyList(),
            valueFormat = ChartValueFormat.NUMBER,
        )
    }
    val svg = remember(doc) { MiniChartSvgBuilder.build(doc).svg }
    val bitmap by produceState<ImageBitmap?>(initialValue = null, key1 = svg) {
        value = withContext(Dispatchers.Default) {
            val bytes = svg?.let { DiagramPreview.load(it, "print").rendered?.png } ?: return@withContext null
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap!!,
            contentDescription = "历次成绩趋势",
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 160.dp)
                .clip(RoundedCornerShape(MilkRadius.md))
                .background(Color(0xFFFAF9F5)),
            contentScale = ContentScale.Fit,
        )
    } else {
        Text("趋势图生成中…", style = MilkText.caption, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
