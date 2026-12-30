package com.milknote.app.ui.agent

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.milknote.app.ui.common.MilkStatusBadge
import com.milknote.app.ui.common.MilkStatusTone
import com.milknote.app.ui.common.MilkSurfaceGroup
import com.milknote.app.ui.theme.DiagramPaperDark
import com.milknote.app.ui.theme.DiagramPaperLight
import com.milknote.app.ui.theme.LocalMilkDark
import com.milknote.app.ui.theme.MilkRadius
import com.milknote.app.ui.theme.MilkSpace
import com.milknote.app.ui.theme.MilkText
import com.milknote.app.ui.theme.PaperBorder

/**
 * 交互学习卡片统一外壳（OLED 友好抬升面 + 1dp hairline + 统一标题行与可选状态徽标）。
 */
@Composable
internal fun StudyCardShell(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    badgeText: String? = null,
    badgeTone: MilkStatusTone = MilkStatusTone.ACCENT,
    badgeMono: Boolean = true,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    MilkSurfaceGroup(modifier) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(MilkSpace.md),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = cs.primary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(MilkSpace.sm))
                Text(
                    text = title,
                    style = MilkText.cardTitle,
                    color = cs.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (badgeText != null) {
                    Spacer(Modifier.width(MilkSpace.xs))
                    MilkStatusBadge(text = badgeText, tone = badgeTone, mono = badgeMono)
                }
            }
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(MilkSpace.xxs))
                Text(
                    text = subtitle,
                    style = MilkText.monoMeta,
                    color = cs.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            content()
        }
    }
}

/**
 * 示意图 / 图表 / 分步帧共用的温纸画框：亮色纯温纸，暗色柔降亮度防刺眼，保证透明线稿高对比可读。
 */
@Composable
internal fun DiagramPaperFrame(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val dark = LocalMilkDark.current
    val shape = RoundedCornerShape(MilkRadius.md)
    Box(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (dark) DiagramPaperDark else DiagramPaperLight)
            .border(1.dp, if (dark) cs.outline.copy(alpha = 0.55f) else PaperBorder, shape)
            .padding(MilkSpace.sm),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/** 克制静态加载骨架（无刺眼闪光动画，保持卡片稳定占位）。 */
@Composable
internal fun StudyCardLoadingSkeleton(label: String, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(MilkRadius.md)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(cs.surfaceVariant.copy(alpha = 0.32f))
            .border(1.dp, cs.outline.copy(alpha = 0.35f), shape)
            .padding(MilkSpace.md),
        verticalArrangement = Arrangement.spacedBy(MilkSpace.xs),
    ) {
        Box(
            Modifier
                .fillMaxWidth(0.72f)
                .height(10.dp)
                .clip(RoundedCornerShape(MilkRadius.pill))
                .background(cs.outline.copy(alpha = 0.45f)),
        )
        Box(
            Modifier
                .fillMaxWidth(0.46f)
                .height(10.dp)
                .clip(RoundedCornerShape(MilkRadius.pill))
                .background(cs.outline.copy(alpha = 0.30f)),
        )
        Spacer(Modifier.height(MilkSpace.xxs))
        Text(label, style = MilkText.caption, color = cs.onSurfaceVariant)
    }
}
