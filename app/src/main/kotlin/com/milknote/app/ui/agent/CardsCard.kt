package com.milknote.app.ui.agent

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.milknote.app.ui.common.MilkHairlineDivider
import com.milknote.app.ui.common.MilkIcons
import com.milknote.app.ui.common.MilkStatusTone
import com.milknote.app.ui.theme.LocalMilkSuccess
import com.milknote.app.ui.theme.LocalMilkWarning
import com.milknote.app.ui.theme.MilkRadius
import com.milknote.app.ui.theme.MilkSpace
import com.milknote.app.ui.theme.MilkText

/**
 * 富卡片:得分卡、模块卡、对比卡、下一讲预览卡。
 * tone 决定边框/底色;窄屏单列,宽屏按 columns 排。
 */
@Composable
internal fun CardsCard(block: MarkdownLite.Block.Cards) {
    val cs = MaterialTheme.colorScheme
    val doc = remember(block.source, block.title, block.columns) {
        CardsDsl.parseCards(block.source, block.title, block.columns)
    }
    StudyCardShell(
        icon = MilkIcons.Bookmark,
        title = doc.title,
        badgeText = "${doc.cards.size} 张",
        badgeTone = MilkStatusTone.NEUTRAL,
    ) {
        Spacer(Modifier.height(MilkSpace.sm))
        if (doc.cards.isEmpty()) {
            Text("没有卡片内容", style = MilkText.caption, color = cs.onSurfaceVariant)
        } else {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val columns = minOf(doc.columns, when {
                    maxWidth < 380.dp -> 1
                    maxWidth < 570.dp -> 2
                    else -> 3
                })
                Column(verticalArrangement = Arrangement.spacedBy(MilkSpace.xs)) {
                    doc.cards.chunked(columns).forEach { rowCards ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs)) {
                            rowCards.forEach { card -> MilkCardView(card, Modifier.weight(1f)) }
                            repeat(columns - rowCards.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
        doc.issues.take(3).forEach { issue ->
            Spacer(Modifier.height(MilkSpace.xxs))
            Text(
                text = issue.toString(),
                style = MilkText.monoMicro,
                color = if (issue.severity == CardsSeverity.ERROR) cs.error else LocalMilkWarning.current,
            )
        }
    }
}

@Composable
private fun MilkCardView(card: MilkCard, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val success = LocalMilkSuccess.current
    val accent = when (card.tone) {
        CardTone.SUCCESS -> success
        CardTone.ERROR -> cs.error
        CardTone.ACCENT -> cs.primary
        CardTone.NEUTRAL -> cs.onSurfaceVariant
    }
    val valueColor = if (card.tone == CardTone.NEUTRAL) cs.onSurface else accent
    val bgColor = if (card.tone == CardTone.NEUTRAL) cs.surfaceVariant.copy(alpha = 0.28f) else accent.copy(alpha = 0.08f)
    val borderColor = if (card.tone == CardTone.NEUTRAL) cs.outline.copy(alpha = 0.7f) else accent.copy(alpha = 0.45f)
    val icon = when (card.icon?.lowercase()) {
        "check", "success", "done" -> MilkIcons.CheckCircle
        "error", "warning", "danger" -> MilkIcons.ErrorCircle
        "play" -> MilkIcons.Play
        "book" -> MilkIcons.Book
        else -> null
    }
    Column(
        modifier
            .clip(RoundedCornerShape(MilkRadius.md))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(MilkRadius.md))
            .padding(MilkSpace.sm),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            icon?.let {
                Icon(
                    imageVector = it,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(MilkSpace.xxs))
            }
            Text(
                text = card.title,
                style = MilkText.monoMicro,
                color = cs.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        card.value?.let {
            Spacer(Modifier.height(MilkSpace.xxs))
            Text(
                text = it,
                style = MilkText.sectionTitle,
                color = valueColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (card.description.isNotBlank()) {
            Spacer(Modifier.height(MilkSpace.xxs))
            Text(
                text = card.description,
                style = MilkText.caption,
                color = cs.onSurface,
            )
        }
    }
}

/**
 * 公式推导链:`<>` 渲染为 ⇕ 箭头,`=>` 渲染为绿色结论;公式走 KaTeX。
 */
@Composable
internal fun DerivationCard(block: MarkdownLite.Block.Derivation) {
    val cs = MaterialTheme.colorScheme
    val success = LocalMilkSuccess.current
    val doc = remember(block.source, block.title) {
        CardsDsl.parseDerivation(block.source, block.title)
    }
    StudyCardShell(
        icon = MilkIcons.ListBullet,
        title = doc.title,
        badgeText = "${doc.steps.size} 步",
        badgeTone = MilkStatusTone.NEUTRAL,
    ) {
        Spacer(Modifier.height(MilkSpace.sm))
        doc.steps.forEach { step ->
            when (step) {
                is DerivationStep.Formula -> {
                    val fShape = RoundedCornerShape(MilkRadius.md)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(fShape)
                            .background(cs.surfaceVariant.copy(alpha = 0.28f))
                            .border(1.dp, cs.outline.copy(alpha = 0.45f), fShape)
                            .padding(MilkSpace.sm),
                    ) {
                        MilkMarkdownView(text = "$$${step.latex}$$")
                    }
                }

                is DerivationStep.Arrow -> {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = MilkSpace.xxs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MilkHairlineDivider(Modifier.weight(1f))
                        Column(
                            Modifier.padding(horizontal = MilkSpace.sm),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text("⇕", style = MilkText.sectionTitle, color = cs.primary)
                            if (step.label.isNotBlank()) {
                                Text(
                                    step.label,
                                    style = MilkText.monoMicro,
                                    color = cs.onSurfaceVariant,
                                )
                            }
                        }
                        MilkHairlineDivider(Modifier.weight(1f))
                    }
                }

                is DerivationStep.Conclusion -> {
                    val cShape = RoundedCornerShape(MilkRadius.md)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(cShape)
                            .background(success.copy(alpha = 0.08f))
                            .border(1.dp, success.copy(alpha = 0.45f), cShape)
                            .padding(MilkSpace.sm),
                    ) {
                        Text(step.text, style = MilkText.bodyMedium, color = success)
                    }
                }
            }
        }
        doc.issues.take(3).forEach { issue ->
            Spacer(Modifier.height(MilkSpace.xxs))
            Text(
                text = issue.toString(),
                style = MilkText.monoMicro,
                color = if (issue.severity == CardsSeverity.ERROR) cs.error else LocalMilkWarning.current,
            )
        }
    }
}
