package com.milknote.app.ui.agent

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.milknote.app.ui.common.MilkCenterPanel
import com.milknote.app.ui.common.MilkIconBadge
import com.milknote.app.ui.common.MilkIcons
import com.milknote.app.ui.common.softClickable
import com.milknote.app.ui.theme.LocalMilkDark
import com.milknote.app.ui.theme.LocalMilkSurfaceElevated
import com.milknote.app.ui.theme.MilkRadius
import com.milknote.app.ui.theme.MilkSpace
import com.milknote.app.ui.theme.MilkText

internal data class StudioAction(val icon: ImageVector, val title: String, val prompt: String) {
    /** 只替换上一条工具前缀，保留用户的原文和附件提及。 */
    fun withDraft(text: String): String {
        val prefix = studioActions.firstOrNull { text == it.prompt || text.startsWith(it.prompt + "\n") }
        val body = if (prefix == null) text else text.removePrefix(prefix.prompt).removePrefix("\n")
        return if (body.isBlank()) prompt else "$prompt\n$body"
    }
}

internal val studioActions by lazy {
    listOf(
        StudioAction(MilkIcons.CheckBoxChecked, "出测验", "根据这些内容出一组可提交判分的测验题，每题附解析。"),
        StudioAction(MilkIcons.Cards, "复习闪卡", "把重点做成可逐张翻看的复习闪卡，每张只问一个知识点。"),
        StudioAction(MilkIcons.ListBullet, "公式推导", "按步骤推导公式，标明每一步的依据和最终结论。"),
        StudioAction(MilkIcons.Shapes, "画示意图", "为这些内容画一张带标注的示意图，先在对话中预览。"),
        StudioAction(MilkIcons.FunctionGraph, "函数图", "绘制可读数的函数图，适用时加参数滑块，先在对话中预览。"),
        StudioAction(MilkIcons.Play, "分步演示", "把关键过程做成可以逐帧播放的分步演示。"),
        StudioAction(MilkIcons.Sliders, "交互实验", "用合适的交互实验展示参数变化怎样影响结果。"),
        StudioAction(MilkIcons.SplitView, "对比卡片", "用并排卡片对比各项的关键差异。"),
        StudioAction(MilkIcons.GridView, "数据分析", "分析这些数据，验算统计量，说明主要规律和局限。"),
        StudioAction(MilkIcons.Blocks, "数据图表", "选合适的图表展示这些数据，保留原始数值和单位。"),
        StudioAction(MilkIcons.Book, "课程页", "整理成分讲课程页，列出学习顺序和每讲的达标要求。"),
        StudioAction(MilkIcons.PulseDiag, "学情报告", "根据已有作答记录生成学情报告，找出薄弱点。"),
    )
}

@Composable
internal fun StudioMenu(onDismiss: () -> Unit, onChoose: (StudioAction) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val dark = LocalMilkDark.current
    val tileBg = if (dark) LocalMilkSurfaceElevated.current.copy(alpha = 0.72f) else cs.surfaceVariant.copy(alpha = 0.35f)
    val tileShape = RoundedCornerShape(MilkRadius.md)
    MilkCenterPanel(title = "创作", onDismiss = onDismiss, maxWidth = 540.dp) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val itemWidth = 148.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
            val columns = (maxWidth / itemWidth).toInt().coerceIn(1, 3)
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(MilkSpace.xs),
            ) {
                studioActions.chunked(columns).forEach { row ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs),
                    ) {
                        row.forEach { item ->
                            Row(
                                Modifier
                                    .weight(1f)
                                    .clip(tileShape)
                                    .background(tileBg)
                                    .border(1.dp, cs.outline.copy(alpha = 0.55f), tileShape)
                                    .softClickable { onChoose(item) }
                                    .heightIn(min = 52.dp)
                                    .padding(horizontal = MilkSpace.sm, vertical = MilkSpace.xs),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                MilkIconBadge(
                                    icon = item.icon,
                                    boxSize = 32.dp,
                                    iconSize = 17.dp,
                                    tint = cs.primary,
                                )
                                Spacer(Modifier.width(MilkSpace.sm))
                                Text(
                                    item.title,
                                    style = MilkText.rowTitle,
                                    color = cs.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}
