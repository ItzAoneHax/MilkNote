package com.milknote.app.ui.agent

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.milknote.app.agent.LearningState
import com.milknote.app.agent.LearningStore
import com.milknote.app.di.ServiceLocator
import com.milknote.app.ui.common.MilkIcons
import com.milknote.app.ui.common.MilkInlineAction
import com.milknote.app.ui.common.MilkInlineTone
import com.milknote.app.ui.common.MilkStatusBadge
import com.milknote.app.ui.common.MilkStatusTone
import com.milknote.app.ui.theme.LocalMilkWarning
import com.milknote.app.ui.theme.MilkRadius
import com.milknote.app.ui.theme.MilkSpace
import com.milknote.app.ui.theme.MilkText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 课程页:进度、逐讲状态与门控。
 * 状态来自 LearningStore;store 优先于 DSL 的 [x]/[ ]。按钮只有在最近一次 attempt
 * 达到 pass 线时才可点,模型无法伪造通过。
 */
@Composable
internal fun LessonCard(
    block: MarkdownLite.Block.Lesson,
    notebookId: String?,
    store: LearningStore = ServiceLocator.learningStore,
    onGate: ((LessonGateView) -> Unit)? = null,
) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(MilkRadius.lg)
    val doc = remember(block.source, block.title, block.course, block.progress) {
        LessonDsl.parse(block.source, block.title, block.course, block.progress)
    }
    var state by remember(block.course, notebookId) { mutableStateOf<LearningState?>(null) }
    var loaded by remember(block.course, notebookId) { mutableStateOf(false) }
    val revision by store.revision.collectAsState()
    LaunchedEffect(block.course, notebookId, revision) {
        state = withContext(Dispatchers.IO) {
            store.load(doc.courseId, notebookId)
        }
        loaded = true
    }
    val view = remember(doc, state) { LessonDsl.merge(doc, state) }
    val gate = view.gate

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
                imageVector = MilkIcons.Book,
                contentDescription = null,
                tint = cs.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(MilkSpace.sm))
            Text(
                text = view.title,
                style = MilkText.rowTitle,
                color = cs.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(MilkSpace.xs))
            MilkStatusBadge(
                text = if (loaded) "${view.progress}%" else "载入",
                tone = if (view.progress >= 100) MilkStatusTone.SUCCESS else MilkStatusTone.ACCENT,
                mono = true,
            )
        }
        Spacer(Modifier.height(MilkSpace.xxs))
        Text(
            text = "课程 ${view.courseId} · ${view.items.count { it.done }}/${view.items.size} 讲",
            style = MilkText.monoMeta,
            color = cs.onSurfaceVariant,
        )
        Spacer(Modifier.height(MilkSpace.sm))
        ProgressBar(progress = view.progress)
        Spacer(Modifier.height(MilkSpace.sm))

        view.items.forEachIndexed { index, item ->
            if (index > 0) {
                HorizontalDivider(
                    color = cs.outline.copy(alpha = 0.25f),
                    modifier = Modifier.padding(vertical = MilkSpace.xs),
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (item.done) MilkIcons.CheckCircle else MilkIcons.ChevronRight,
                    contentDescription = if (item.done) "已完成" else "未完成",
                    tint = if (item.done) cs.primary else cs.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(MilkSpace.xs))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "${item.id} ${item.title}",
                        style = MilkText.bodyMedium,
                        color = if (item.done) cs.onSurfaceVariant else cs.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (item.status.isNotBlank() || item.minutes != null) {
                        Text(
                            text = buildString {
                                append(item.status)
                                item.minutes?.let {
                                    if (isNotEmpty()) append(" · ")
                                    append("约").append(it).append("分钟")
                                }
                            },
                            style = MilkText.monoMicro,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        view.issues.take(3).forEach { issue ->
            Spacer(Modifier.height(MilkSpace.xxs))
            Text(
                text = issue.toString(),
                style = MilkText.monoMicro,
                color = if (issue.severity == LessonSeverity.ERROR) cs.error else LocalMilkWarning.current,
            )
        }

        gate?.let { gateView ->
            Spacer(Modifier.height(MilkSpace.sm))
            HorizontalDivider(color = cs.outline.copy(alpha = 0.35f))
            Spacer(Modifier.height(MilkSpace.sm))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = gateView.label,
                        style = MilkText.bodyMedium,
                        color = if (gateView.unlocked) cs.onSurface else cs.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = gateView.reason,
                        style = MilkText.monoMicro,
                        color = if (gateView.unlocked) cs.primary else cs.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(MilkSpace.sm))
                MilkInlineAction(
                    label = if (gateView.unlocked) "开始" else "未解锁",
                    onClick = { if (gateView.unlocked) onGate?.invoke(gateView) },
                    icon = if (gateView.unlocked) MilkIcons.Play else MilkIcons.ChevronRight,
                    tone = if (gateView.unlocked) MilkInlineTone.ACCENT else MilkInlineTone.NEUTRAL,
                    enabled = gateView.unlocked && onGate != null,
                    minWidth = 92.dp,
                )
            }
        }
    }
}

@Composable
private fun ProgressBar(progress: Int) {
    val cs = MaterialTheme.colorScheme
    val fraction = (progress.coerceIn(0, 100)) / 100f
    Box(
        Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(MilkRadius.pill))
            .background(cs.outline.copy(alpha = 0.25f)),
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction)
                .height(6.dp)
                .clip(RoundedCornerShape(MilkRadius.pill))
                .background(if (progress >= 100) cs.primary else cs.tertiary),
        )
    }
}
