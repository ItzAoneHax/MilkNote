package com.milknote.app.ui.writer

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.milknote.app.ui.common.MilkIcons
import com.milknote.app.ui.theme.LocalMilkDark
import com.milknote.app.ui.theme.LocalMilkMotion
import com.milknote.app.ui.theme.MilkMotion
import com.milknote.ink.model.InkTool

@Composable
internal fun InkColorDot(
    color: Long,
    label: String,
    active: Boolean,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClickLabel: String? = null,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val reduced = LocalMilkMotion.current
    val haptic = LocalHapticFeedback.current
    val selection by animateFloatAsState(
        if (active) 1f else 0f,
        if (reduced) snap() else MilkMotion.colorSpec(),
        label = "inkSelection",
    )
    val pressScale by animateFloatAsState(
        if (pressed && enabled && !reduced) 0.94f else 1f,
        if (reduced) snap() else tween(MilkMotion.press, easing = MilkMotion.EaseOut),
        label = "inkPress",
    )
    val focused by interaction.collectIsFocusedAsState()
    val cs = MaterialTheme.colorScheme
    val ink = Color(color.toInt())
    val dark = LocalMilkDark.current
    val outline = if (dark) cs.onSurfaceVariant.copy(alpha = 0.62f) else cs.outline
    val needsInnerEdge = !dark && (ink.luminance() > 0.85f || ink.alpha < 0.25f)
    Box(
        modifier.size(44.dp).clip(CircleShape).writerFocusRing(focused && enabled)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.RadioButton,
                onClickLabel = onClickLabel,
            ) {
                if (!active) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .semantics {
                contentDescription = label
                selected = active
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(26.dp).graphicsLayer { alpha = if (enabled) 1f else 0.35f }) {
            val progress = selection
            val radius = size.minDimension / 2
            val stroke = (1f + progress).dp.toPx()
            val core = (radius - stroke - 1.5.dp.toPx() * progress) * pressScale
            // 暗色面板给间隙加浅色衬底，黑墨与外圈仍可分辨；透明墨色中心保留真实背景。
            if (dark && progress > 0f) {
                val gap = radius - core - stroke
                drawCircle(Color.White.copy(alpha = progress * 0.82f), core + gap / 2, style = Stroke(gap))
            }
            drawCircle(ink, core)
            if (needsInnerEdge && progress > 0f) {
                val hairline = 0.6.dp.toPx()
                drawCircle(outline.copy(alpha = progress), core - hairline / 2, style = Stroke(hairline))
            }
            drawCircle(lerp(outline, Color.Black, progress), radius - stroke / 2, style = Stroke(stroke))
        }
    }
}

@Composable
private fun Modifier.writerFocusRing(focused: Boolean): Modifier =
    if (focused) border(1.5.dp, MaterialTheme.colorScheme.primary, CircleShape) else this

@Composable
internal fun WriterControl(
    label: String,
    enabled: Boolean,
    active: Boolean,
    tag: String,
    onClick: () -> Unit,
    selectedSemantics: Boolean? = active,
    content: @Composable () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val reduced = LocalMilkMotion.current
    val haptic = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && enabled && !reduced) 0.94f else 1f,
        animationSpec = if (reduced) snap() else tween(MilkMotion.press, easing = MilkMotion.EaseOut),
        label = "writerControlPress",
    )
    val container by animateColorAsState(
        targetValue = if (active) cs.primary.copy(alpha = 0.16f) else Color.Transparent,
        animationSpec = if (reduced) snap() else MilkMotion.colorSpec(),
        label = "writerControlSelection",
    )
    val indication = LocalIndication.current
    val handleClick: () -> Unit = {
        if (selectedSemantics == false) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onClick()
    }
    val input = if (selectedSemantics == null) {
        Modifier.clickable(interaction, indication, enabled, role = Role.Button, onClick = handleClick)
    } else {
        Modifier.selectable(selectedSemantics, interaction, indication, enabled, role = Role.RadioButton, onClick = handleClick)
    }
    Box(
        Modifier
            .size(WriterMinorToolbarHeight)
            .clip(CircleShape)
            .writerFocusRing(focused && enabled)
            .then(input)
            .testTag(tag)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(38.dp)
                .graphicsLayer { scaleX = pressScale; scaleY = pressScale }
                .alpha(if (enabled) 1f else 0.38f)
                .background(container, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}

/** 统一双层线性矢量笔图标：笔身随主题前景色，笔尖/笔头随当前墨色着色（暗色下自动提亮深墨）。 */
@Composable
internal fun RealPenIcon(
    tool: InkTool,
    color: Long,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    bodyTint: Color = MaterialTheme.colorScheme.onSurface,
) {
    val cs = MaterialTheme.colorScheme
    val dark = LocalMilkDark.current
    val baseIcon = when (tool) {
        InkTool.PEN -> MilkIcons.FountainPen
        InkTool.BALL -> MilkIcons.BallpointPen
        InkTool.HIGHLIGHTER -> MilkIcons.Highlighter
        InkTool.ERASER -> MilkIcons.Eraser
        InkTool.DOODLE -> MilkIcons.PatternBrush
        InkTool.LASER -> MilkIcons.LaserPointer
        else -> MilkIcons.FountainPen
    }
    val accentIcon = when (tool) {
        InkTool.PEN -> MilkIcons.FountainPenNibAccent
        InkTool.BALL -> MilkIcons.BallpointPenTipAccent
        InkTool.HIGHLIGHTER -> MilkIcons.HighlighterTipAccent
        InkTool.DOODLE -> MilkIcons.PatternBrushAccent
        InkTool.LASER -> MilkIcons.LaserTipAccent
        else -> null
    }
    val rawColor = Color(color.toInt())
    val accentTint = when {
        dark && rawColor.luminance() < 0.08f -> bodyTint
        !dark && rawColor.luminance() > 0.88f -> cs.onSurfaceVariant
        else -> rawColor
    }
    val alpha = if (enabled) 1f else 0.45f
    Box(modifier, contentAlignment = Alignment.Center) {
        Icon(
            imageVector = baseIcon,
            contentDescription = null,
            modifier = Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha },
            tint = bodyTint,
        )
        accentIcon?.let {
            Icon(
                imageVector = it,
                contentDescription = null,
                modifier = Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha },
                tint = accentTint,
            )
        }
    }
}
