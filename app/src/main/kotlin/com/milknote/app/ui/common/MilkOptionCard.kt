package com.milknote.app.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.milknote.app.ui.theme.LocalMilkMotion
import com.milknote.app.ui.theme.MilkMotion
import com.milknote.app.ui.theme.MilkRadius
import com.milknote.app.ui.theme.MilkSpace
import com.milknote.app.ui.theme.MilkText

/**
 * 选中态预览选项的统一外壳(外观设置唯一答案):
 * 按压缩 2.5% → 松手回弹;选中 = 强调色 1.5dp 描边,未选中 = hairline 1dp;
 * 同帧触感只在真的换了选项时震一下。
 */
@Composable
private fun OptionShell(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val reduced = LocalMilkMotion.current
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && !reduced) 0.975f else 1f,
        animationSpec = tween(MilkMotion.press, easing = MilkMotion.EaseOut),
        label = "optionCardPress",
    )
    val borderColor by animateColorAsState(
        if (selected) cs.primary else cs.outline,
        MilkMotion.colorSpec(),
        label = "optionCardBorder",
    )
    val borderWidth by animateDpAsState(
        if (selected) 1.5.dp else 1.dp,
        MilkMotion.colorSpec(),
        label = "optionCardBorderWidth",
    )
    Column(
        modifier
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(RoundedCornerShape(MilkRadius.lg))
            .selectable(
                selected = selected,
                interactionSource = interaction,
                indication = LocalIndication.current,
                role = Role.RadioButton,
            ) {
                if (!selected) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .background(cs.surface)
            .border(borderWidth, borderColor, RoundedCornerShape(MilkRadius.lg))
            .padding(10.dp),
        content = content,
    )
}

/**
 * 大型预览卡:上方预览(调用方决定比例与画法),下方名称 + 可选等宽补充值(如 γ 系数)。
 * 选中 = 强调色描边 + 强调色字,不再额外加圆点占宽度。
 */
@Composable
fun MilkOptionCard(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    meta: String? = null,
    preview: @Composable () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    OptionShell(selected = selected, onClick = onClick, modifier = modifier) {
        preview()
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                style = MilkText.label.copy(
                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                ),
                color = if (selected) cs.primary else cs.onSurface,
                modifier = Modifier.weight(1f, fill = false),
            )
            meta?.let {
                Spacer(Modifier.width(MilkSpace.xs))
                Text(it, style = MilkText.monoMeta, color = cs.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

/**
 * 紧凑预览选项(等宽分栏用):固定高度预览区 + 居中名称。
 * 预览区高度不随卡片宽度变化——宽屏下不会被撑成一大块空白。
 */
@Composable
fun MilkOptionTile(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    previewHeight: Dp = 40.dp,
    preview: @Composable BoxScope.() -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    OptionShell(selected = selected, onClick = onClick, modifier = modifier) {
        Box(
            Modifier.fillMaxWidth().height(previewHeight),
            contentAlignment = Alignment.Center,
            content = preview,
        )
        Spacer(Modifier.height(MilkSpace.xs))
        Text(
            label,
            style = MilkText.label.copy(
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            ),
            color = if (selected) cs.primary else cs.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** 等宽选项，空间不足时换行，末行沿用同一列宽。 */
@Composable
fun MilkOptionRow(
    modifier: Modifier = Modifier,
    itemCount: Int,
    content: @Composable (index: Int) -> Unit,
) {
    if (itemCount == 0) return
    val gap = MilkSpace.sm
    val minItemWidth = 104.dp
    BoxWithConstraints(modifier.fillMaxWidth().selectableGroup()) {
        val columns = if (maxWidth == Dp.Infinity) itemCount else
            ((maxWidth + gap) / (minItemWidth + gap)).toInt().coerceIn(1, itemCount)
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            (0 until itemCount).chunked(columns).forEach { indices ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    indices.forEach { index ->
                        Box(Modifier.weight(1f)) { content(index) }
                    }
                    repeat(columns - indices.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}
