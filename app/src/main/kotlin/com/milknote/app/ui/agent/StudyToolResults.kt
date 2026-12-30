package com.milknote.app.ui.agent

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.milknote.agent.BuiltinTools
import com.milknote.agent.DataAnalysis
import com.milknote.agent.SampleStats
import com.milknote.agent.StudyPlan
import com.milknote.agent.ToolTrace
import com.milknote.app.ui.common.MilkHairlineDivider
import com.milknote.app.ui.common.MilkIcons
import com.milknote.app.ui.common.MilkSegmented
import com.milknote.app.ui.common.MilkSurfaceGroup
import com.milknote.app.ui.common.MilkToolTraceList
import com.milknote.app.ui.theme.LocalMilkMotion
import com.milknote.app.ui.theme.LocalMilkSuccess
import com.milknote.app.ui.theme.MilkMotion
import com.milknote.app.ui.theme.MilkSpace
import com.milknote.app.ui.theme.MilkText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal val ToolTrace.isPlanUpdate: Boolean
    get() = toolName == BuiltinTools.UPDATE_PLAN_TOOL_ID && status == ToolTrace.Status.DONE

/** 保留完整工具轨迹。更新同一计划时只在第一次出现的位置显示最新进度。 */
@Composable
internal fun StudyToolResults(
    traces: List<ToolTrace>,
    firstPlan: ToolTrace? = traces.firstOrNull { it.isPlanUpdate },
    latestPlan: ToolTrace? = traces.lastOrNull { it.isPlanUpdate },
) {
    val ordinary = mutableListOf<ToolTrace>()
    traces.forEach { trace ->
        if (trace.toolName == BuiltinTools.REQUEST_INPUT_TOOL_ID && trace.status == ToolTrace.Status.RUNNING) return@forEach
        if (trace.isPlanUpdate && trace.callId != firstPlan?.callId) return@forEach
        val special = trace.isPlanUpdate || trace.status == ToolTrace.Status.DONE &&
            (trace.toolName == BuiltinTools.ANALYZE_DATA_TOOL_ID || trace.toolName == BuiltinTools.REQUEST_INPUT_TOOL_ID)
        if (!special) {
            ordinary.add(trace)
        } else {
            if (ordinary.isNotEmpty()) {
                MilkToolTraceList(ordinary.toList())
                ordinary.clear()
            }
            key(trace.callId) {
                when (trace.toolName) {
                    BuiltinTools.UPDATE_PLAN_TOOL_ID -> {
                        val last = latestPlan ?: trace
                        val plan = remember(last) { StudyPlan.parse(last.argumentsJson) }
                        if (plan != null) PlanResult(plan) else MilkToolTraceList(listOf(last))
                    }
                    BuiltinTools.ANALYZE_DATA_TOOL_ID -> {
                        val result = remember(trace) {
                            runCatching { Json.decodeFromString<DataAnalysis>(trace.output) }.getOrNull()
                        }
                        if (result != null) AnalysisResult(trace, result) else MilkToolTraceList(listOf(trace))
                    }
                    else -> {
                        val answer = trace.output.substringAfter("用户回答了「${trace.actionSummary}」\n", trace.resultSummary)
                        MilkSurfaceGroup {
                            Column(
                                Modifier.fillMaxWidth().padding(horizontal = MilkSpace.md, vertical = MilkSpace.sm),
                                verticalArrangement = Arrangement.spacedBy(MilkSpace.xxs),
                            ) {
                                Text(
                                    trace.actionSummary,
                                    style = MilkText.caption,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    answer,
                                    style = MilkText.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    if (ordinary.isNotEmpty()) MilkToolTraceList(ordinary)
}

@Composable
private fun ResultPanel(
    title: String,
    detail: String,
    initiallyOpen: Boolean,
    content: @Composable () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val reduced = LocalMilkMotion.current
    var open by remember { mutableStateOf(initiallyOpen) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (open) 180f else 0f,
        animationSpec = if (reduced) snap() else MilkMotion.uiSpring(),
        label = "resultPanelChevron",
    )
    MilkSurfaceGroup {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { open = !open }
                .semantics { stateDescription = if (open) "已展开" else "已收起" }
                .heightIn(min = 48.dp).padding(horizontal = MilkSpace.md, vertical = MilkSpace.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MilkSpace.sm),
        ) {
            Text(title, style = MilkText.cardTitle, color = cs.onSurface)
            Text(detail, style = MilkText.caption, color = cs.onSurfaceVariant, modifier = Modifier.weight(1f),
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Icon(
                MilkIcons.ChevronDown,
                null,
                Modifier.size(16.dp).graphicsLayer { rotationZ = chevronRotation },
                tint = cs.onSurfaceVariant,
            )
        }
        AnimatedVisibility(
            visible = open,
            enter = if (reduced) fadeIn(tween(MilkMotion.reduced)) else
                expandVertically(tween(MilkMotion.enter, easing = MilkMotion.EaseOut)) + fadeIn(tween(MilkMotion.color)),
            exit = if (reduced) fadeOut(tween(MilkMotion.reduced)) else
                shrinkVertically(tween(MilkMotion.exit, easing = MilkMotion.EaseOut)) + fadeOut(tween(MilkMotion.press)),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = MilkSpace.md).padding(bottom = MilkSpace.md),
                verticalArrangement = Arrangement.spacedBy(MilkSpace.xs),
            ) { content() }
        }
    }
}

@Composable
private fun PlanResult(plan: StudyPlan) {
    val cs = MaterialTheme.colorScheme
    ResultPanel("任务进度", "${plan.completed}/${plan.steps.size}", plan.current != null) {
        plan.steps.forEachIndexed { index, text ->
            val done = index < plan.completed
            val current = index == plan.completed
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(MilkSpace.sm)) {
                Icon(
                    when {
                        done -> MilkIcons.CheckCircle
                        current -> MilkIcons.Play
                        else -> MilkIcons.Clock
                    },
                    when {
                        done -> "已完成"
                        current -> "进行中"
                        else -> "待处理"
                    },
                    modifier = Modifier.size(16.dp),
                    tint = when {
                        done -> LocalMilkSuccess.current
                        current -> cs.primary
                        else -> cs.onSurfaceVariant
                    },
                )
                Text(text, style = if (current) MilkText.bodyMedium else MilkText.body,
                    color = if (current) cs.primary else cs.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun AnalysisResult(trace: ToolTrace, result: DataAnalysis) {
    val cs = MaterialTheme.colorScheme
    val samples = remember(trace) {
        runCatching {
            val obj = Json.parseToJsonElement(trace.argumentsJson).jsonObject
            val x = obj["x"] as JsonArray
            val y = obj["y"] as? JsonArray
            require(x.size == result.x.count && x.size <= DataAnalysis.MAX_SAMPLES && y?.size == result.y?.count)
            plainTable(
                if (y == null) listOf("序号", "x") else listOf("序号", "x", "y"),
                x.indices.map { i -> listOfNotNull((i + 1).toString(), x[i].jsonPrimitive.content, y?.get(i)?.jsonPrimitive?.content) },
            )
        }.getOrNull()
    }
    ResultPanel("数据分析", trace.resultSummary, initiallyOpen = true) {
        var showSamples by remember { mutableStateOf(false) }
        if (samples != null) {
            MilkSegmented(listOf(false, true), showSamples, { if (it) "样本" else "统计" },
                { showSamples = it }, compact = true)
        }
        if (showSamples && samples != null) {
            StudyTable(samples)
        } else {
            val columns = listOfNotNull(result.x, result.y)
            if (columns.size == 2) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(MilkSpace.xxs)) {
                    Spacer(Modifier.weight(1.1f))
                    listOf("x", "y").forEach { name ->
                        Text(
                            name,
                            style = MilkText.label,
                            color = cs.primary,
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            @Composable fun metric(label: String, read: (SampleStats) -> Double?) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(MilkSpace.xxs)) {
                    Text(label, style = MilkText.caption, color = cs.onSurfaceVariant, modifier = Modifier.weight(1.1f))
                    columns.forEach { stats ->
                        Text(
                            studyNumber(read(stats)),
                            style = MilkText.monoBody,
                            color = cs.onSurface,
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            metric("均值") { it.mean }
            metric("中位数") { it.median }
            metric("合计") { it.sum }
            metric("最小值") { it.min }
            metric("下四分位") { it.q1 }
            metric("上四分位") { it.q3 }
            metric("最大值") { it.max }
            metric("总体标准差") { it.populationStdDev }
            metric("样本标准差") { it.sampleStdDev }
            result.fit?.let { fit ->
                MilkHairlineDivider()
                val slope = fit.slope
                val intercept = fit.intercept
                val line = if (slope == null || intercept == null) "无法拟合直线" else {
                    val tail = if (intercept == 0.0) "" else if (intercept < 0) " − ${studyNumber(-intercept)}"
                        else " + ${studyNumber(intercept)}"
                    "y = ${studyNumber(slope)}x$tail"
                }
                Text(line, style = MilkText.bodyMedium, color = cs.onSurface)
                Text("r = ${studyNumber(fit.pearsonR)}   R² = ${studyNumber(fit.rSquared)}",
                    style = MilkText.monoBody, color = cs.onSurfaceVariant)
            }
        }
    }
}
