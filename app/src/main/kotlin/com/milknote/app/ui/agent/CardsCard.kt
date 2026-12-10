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
import androidx.compose.material3.HorizontalDivider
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
import com.milknote.app.ui.common.MilkIcons
import com.milknote.app.ui.common.MilkStatusBadge
import com.milknote.app.ui.common.MilkStatusTone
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
    val shape = RoundedCornerShape(MilkRadius.lg)
    val doc = remember(block.source, block.title, block.columns) {
        CardsDsl.parseCards(block.source, block.title, block.columns)
    }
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
                imageVector = MilkIcons.Bookmark,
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
            MilkStatusBadge(
                text = "${doc.cards.size} 张",
                tone = MilkStatusTone.NEUTRAL,
                mono = true,
            )
        }
        Spacer(Modifier.height(MilkSpace.sm))
        if (doc.cards.isEmpty()) {
            Text("没有卡片内容", style = MilkText.caption, color = cs.onSurfaceVariant)
        } else {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val singleColumn = doc.columns <= 1 || maxWidth < 380.dp
                if (singleColumn) {
                    doc.cards.forEach { card ->
                        MilkCardView(card, Modifier.fillMaxWidth())
                        Spacer(Modifier.height(MilkSpace.xs))
                    }
                } else {
                    doc.cards.chunked(doc.columns).forEach { rowCards ->
                        Row(horizontalArrangement = Arrangement.spacedBy(MilkSpace.xs)) {
                            rowCards.forEach { card ->
                                MilkCardView(card, Modifier.weight(1f))
                            }
                            repeat(doc.columns - rowCards.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                        Spacer(Modifier.height(MilkSpace.xs))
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
    val color = when (card.tone) {
        CardTone.SUCCESS -> cs.primary
        CardTone.ERROR -> cs.error
        CardTone.ACCENT -> cs.tertiary
        CardTone.NEUTRAL -> cs.outline
    }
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
            .background(color.copy(alpha = if (card.tone == CardTone.NEUTRAL) 0.04f else 0.07f))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(MilkRadius.md))
            .padding(MilkSpace.sm),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            icon?.let {
                Icon(
                    imageVector = it,
                    contentDescription = null,
                    tint = color,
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
                color = color,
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
    val shape = RoundedCornerShape(MilkRadius.lg)
    val doc = remember(block.source, block.title) {
        CardsDsl.parseDerivation(block.source, block.title)
    }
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
                imageVector = MilkIcons.Article,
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
        }
        Spacer(Modifier.height(MilkSpace.sm))
        doc.steps.forEach { step ->
            when (step) {
                is DerivationStep.Formula -> {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(MilkRadius.md))
                            .background(cs.surfaceVariant.copy(alpha = 0.28f))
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
                        HorizontalDivider(
                            Modifier.weight(1f),
                            color = cs.outline.copy(alpha = 0.35f),
                        )
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("⇕", style = MilkText.sectionTitle, color = cs.primary)
                            if (step.label.isNotBlank()) {
                                Text(
                                    step.label,
                                    style = MilkText.monoMicro,
                                    color = cs.onSurfaceVariant,
                                )
                            }
                        }
                        HorizontalDivider(
                            Modifier.weight(1f),
                            color = cs.outline.copy(alpha = 0.35f),
                        )
                    }
                }

                is DerivationStep.Conclusion -> {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(MilkRadius.md))
                            .background(cs.primary.copy(alpha = 0.08f))
                            .border(1.dp, cs.primary.copy(alpha = 0.45f), RoundedCornerShape(MilkRadius.md))
                            .padding(MilkSpace.sm),
                    ) {
                        Text(step.text, style = MilkText.bodyMedium, color = cs.primary)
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
