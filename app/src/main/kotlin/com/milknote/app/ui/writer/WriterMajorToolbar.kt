package com.milknote.app.ui.writer

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.milknote.app.ui.common.MilkAnchoredMenu
import com.milknote.app.ui.common.MilkIcons
import com.milknote.app.ui.common.MilkMenuDivider
import com.milknote.app.ui.common.MilkMenuRow
import com.milknote.app.ui.common.MilkPanelAction
import com.milknote.app.ui.theme.LocalMilkDark
import com.milknote.app.ui.theme.LocalMilkMotion
import com.milknote.app.ui.theme.LocalMilkSurfaceElevated
import com.milknote.app.ui.theme.MilkMotion
import com.milknote.app.ui.theme.MilkRadius
import com.milknote.app.ui.theme.MilkText
import com.milknote.app.ui.theme.PillShape

internal val WriterMajorToolbarHeight = 44.dp

/**
 * 第二代书写页 44dp 单行顶栏（DESIGN-V2 writer-bar）：
 * 返回 | 侧栏开关 | 已打开文档多标签 | 双开分屏 | 录音 | 专注 | 右侧 Studio | 更多（锚定弹出）。
 * 工具全部收纳到悬浮笔匣（[WriterMinorToolbar]）。
 */
@Composable
internal fun WriterMajorToolbar(
    state: WriterUiState,
    railMode: WriterRailMode?,
    onBack: () -> Unit,
    onToggleRail: () -> Unit,
    onRecord: () -> Unit,
    recording: Boolean,
    onAgent: () -> Unit,
    agentOpen: Boolean,
    agentBusy: Boolean,
    onFunctionGraph: () -> Unit,
    functionGraphOpen: Boolean,
    onBilibili: () -> Unit = {},
    bilibiliOpen: Boolean = false,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onToggleSplit: () -> Unit,
    onEnterFocus: () -> Unit,
    moreExpanded: Boolean,
    onMoreToggle: () -> Unit,
    onMoreDismiss: () -> Unit,
    moreContent: @Composable ColumnScope.() -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(WriterMajorToolbarHeight)
            .background(cs.surface)
            .edgeHairline(cs.outline.copy(alpha = 0.65f), bottom = true)
            .semantics { contentDescription = "书写页主工具栏" },
    ) {
        val showRecordingText = maxWidth >= 680.dp
        val showMedia = maxWidth >= 560.dp
        val showSplit = maxWidth >= 470.dp
        val showFocus = showSplit
        val showRecord = maxWidth >= 360.dp
        val showAgent = maxWidth >= 320.dp
        val recordingExtra = if (showRecord && recording && showRecordingText) 48.dp else 0.dp
        val labelBudget = maxWidth - 16.dp - recordingExtra - 36.dp * (
            3 + listOf(showMedia, showMedia, showSplit, showFocus, showRecord, showAgent).count { it }
        )
        val tabSpacing = 3.dp
        val tabMaxWidth = if (state.openTabs.size > 1 && labelBudget < 415.dp) {
            ((labelBudget - 12.dp - tabSpacing) / 2).coerceAtLeast(72.dp)
        } else (labelBudget - 12.dp).coerceIn(72.dp, 200.dp)
        val dark = LocalMilkDark.current
        val reduced = LocalMilkMotion.current
        val elevatedTab = LocalMilkSurfaceElevated.current
        val agentLabel = if (agentOpen) "收起右侧面板" else "AI 与伴随笔记"
        val functionLabel = if (functionGraphOpen) "收起函数图像" else "函数图像"
        val bilibiliLabel = if (bilibiliOpen) "关闭 Bilibili 播放器" else "Bilibili 播放器"
        Row(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BarIcon(MilkIcons.ArrowLeft, "返回书架", false, onBack, "writer-back")
            BarIcon(
                MilkIcons.Sidebar,
                if (railMode != null) "收起侧栏" else "展开侧栏",
                railMode != null,
                onToggleRail,
                "writer-page-toggle",
            )

            // 多文档标签条
            Row(
                Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState())
                    .selectableGroup()
                    .padding(horizontal = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(tabSpacing),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                state.openTabs.forEach { tab ->
                    val selected = tab.id == state.notebook?.id
                    val reveal = remember(tab.id) { BringIntoViewRequester() }
                    LaunchedEffect(selected, labelBudget) { if (selected) reveal.bringIntoView() }
                    val dotColor = runCatching { Color(android.graphics.Color.parseColor(tab.coverColor)) }
                        .getOrDefault(cs.primary)
                    val colorSpec = if (reduced) snap<Color>() else MilkMotion.colorSpec<Color>()
                    val tabBg by animateColorAsState(
                        when {
                            !selected -> Color.Transparent
                            dark -> elevatedTab
                            else -> cs.surfaceVariant
                        },
                        colorSpec, label = "writerTabBg",
                    )
                    val tabFg by animateColorAsState(
                        if (selected) cs.onBackground else cs.onSurfaceVariant,
                        colorSpec, label = "writerTabFg",
                    )
                    Row(
                        Modifier
                            .height(36.dp)
                            .widthIn(max = tabMaxWidth)
                            .bringIntoViewRequester(reveal)
                            .clip(RoundedCornerShape(MilkRadius.sm))
                            .background(tabBg)
                            .then(
                                if (selected && dark) {
                                    Modifier.border(0.5.dp, cs.outline.copy(alpha = 0.85f), RoundedCornerShape(MilkRadius.sm))
                                } else {
                                    Modifier
                                },
                            )
                            .drawBehind {
                                if (selected && state.openTabs.size > 1) {
                                    val barW = (size.width * 0.42f).coerceIn(14.dp.toPx(), 28.dp.toPx())
                                    val barH = 2.dp.toPx()
                                    drawRoundRect(
                                        color = cs.primary,
                                        topLeft = Offset((size.width - barW) / 2f, size.height - barH),
                                        size = Size(barW, barH),
                                        cornerRadius = CornerRadius(barH / 2f, barH / 2f),
                                    )
                                }
                            }
                            .selectable(selected = selected, role = Role.Tab) { onSelectTab(tab.id) }
                            .padding(start = 10.dp, end = if (state.openTabs.size > 1) 2.dp else 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(dotColor))
                        Spacer(Modifier.width(7.dp))
                        Text(
                            tab.name,
                            style = if (selected) MilkText.label else MilkText.label.copy(fontWeight = FontWeight.Normal),
                            color = tabFg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (state.openTabs.size > 1) {
                            Spacer(Modifier.width(3.dp))
                            Box(
                                Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .clickable(role = Role.Button) { onCloseTab(tab.id) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    MilkIcons.Close,
                                    contentDescription = "关闭标签 ${tab.name}",
                                    tint = cs.onSurfaceVariant,
                                    modifier = Modifier.size(12.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (showSplit) {
                BarIcon(
                    MilkIcons.SplitView,
                    if (state.splitEnabled) "关闭双开分屏" else "双开分屏",
                    state.splitEnabled, onToggleSplit, "writer-split",
                )
            }
            if (showRecord) {
                if (recording && showRecordingText) {
                    val pulseAlpha = if (reduced) {
                        1f
                    } else {
                        val inf = rememberInfiniteTransition(label = "recPulse")
                        val a by inf.animateFloat(
                            initialValue = 0.35f,
                            targetValue = 1f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(700, easing = MilkMotion.EaseInOut),
                                repeatMode = RepeatMode.Reverse,
                            ),
                            label = "recPulseAlpha",
                        )
                        a
                    }
                    Row(
                        Modifier
                            .height(32.dp)
                            .clip(PillShape)
                            .background(cs.error.copy(alpha = if (dark) 0.18f else 0.12f))
                            .border(0.75.dp, cs.error.copy(alpha = 0.32f), PillShape)
                            .clickable(role = Role.Button, onClick = onRecord)
                            .testTag("writer-record")
                            .semantics { contentDescription = "录音中" }
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(6.dp).alpha(pulseAlpha).clip(CircleShape).background(cs.error))
                        Spacer(Modifier.width(5.dp))
                        Icon(MilkIcons.Mic, null, Modifier.size(16.dp), tint = cs.error)
                        Spacer(Modifier.width(4.dp))
                        Text("录音中", style = MilkText.micro, color = cs.error, maxLines = 1)
                    }
                } else {
                    BarIcon(
                        MilkIcons.Mic, if (recording) "录音中" else "录音", recording, onRecord,
                        "writer-record", activeTint = cs.error,
                    )
                }
            }
            if (showFocus) BarIcon(MilkIcons.FocusExpand, "专注模式", false, onEnterFocus, "writer-focus")
            if (showAgent) BarIcon(MilkIcons.Sparkle, agentLabel, agentOpen, onAgent, "writer-ai", badge = agentBusy)
            if (showMedia) {
                BarIcon(MilkIcons.FunctionGraph, functionLabel, functionGraphOpen, onFunctionGraph, "writer-function-graph")
                BarIcon(MilkIcons.BilibiliTv, bilibiliLabel, bilibiliOpen, onBilibili, "writer-bilibili")
            }
            Box {
                BarIcon(MilkIcons.MoreDots, "更多", moreExpanded, onMoreToggle, "writer-more")
                MilkAnchoredMenu(
                    expanded = moreExpanded, onDismiss = onMoreDismiss,
                    anchorHeight = WriterMajorToolbarHeight, minWidth = 224.dp, scrollable = true,
                ) {
                    if (!showSplit) {
                        MilkMenuRow(MilkPanelAction(
                            if (state.splitEnabled) "关闭双开分屏" else "双开分屏",
                            icon = MilkIcons.SplitView,
                            onClick = { onMoreDismiss(); onToggleSplit() },
                        ))
                    }
                    if (!showRecord) MilkMenuRow(MilkPanelAction(if (recording) "录音中" else "录音", icon = MilkIcons.Mic, onClick = { onMoreDismiss(); onRecord() }))
                    if (!showFocus) MilkMenuRow(MilkPanelAction("专注模式", icon = MilkIcons.FocusExpand, onClick = { onMoreDismiss(); onEnterFocus() }))
                    if (!showAgent) MilkMenuRow(MilkPanelAction(agentLabel, icon = MilkIcons.Sparkle, onClick = { onMoreDismiss(); onAgent() }))
                    if (!showMedia) {
                        MilkMenuRow(MilkPanelAction(functionLabel, icon = MilkIcons.FunctionGraph, onClick = { onMoreDismiss(); onFunctionGraph() }))
                        MilkMenuRow(MilkPanelAction(bilibiliLabel, icon = MilkIcons.BilibiliTv, onClick = { onMoreDismiss(); onBilibili() }))
                        MilkMenuDivider()
                    }
                    moreContent()
                }
            }
        }
    }
}

@Composable
private fun BarIcon(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    tag: String,
    badge: Boolean = false,
    activeTint: Color = MaterialTheme.colorScheme.primary,
) {
    val cs = MaterialTheme.colorScheme
    val dark = LocalMilkDark.current
    val reduced = LocalMilkMotion.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduced) 0.94f else 1f,
        animationSpec = tween(MilkMotion.press, easing = MilkMotion.EaseOut),
        label = "writerBarIconPress",
    )
    val colorSpec = if (reduced) snap<Color>() else MilkMotion.colorSpec<Color>()
    val container by animateColorAsState(
        if (active) activeTint.copy(alpha = if (dark) 0.18f else 0.12f) else Color.Transparent,
        colorSpec, label = "writerBarIconBg",
    )
    val tint by animateColorAsState(
        if (active) activeTint else cs.onSurfaceVariant,
        colorSpec, label = "writerBarIconTint",
    )
    Box(
        Modifier
            .size(36.dp, WriterMajorToolbarHeight)
            .clip(RoundedCornerShape(MilkRadius.sm))
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick,
            )
            .testTag(tag)
            .semantics {
                contentDescription = label
                if (active) selected = true
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(30.dp)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .clip(RoundedCornerShape(MilkRadius.sm))
                .background(container),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = tint,
            )
        }
        if (badge) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 7.dp, end = 6.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(cs.surface)
                    .padding(1.5.dp)
                    .clip(CircleShape)
                    .background(cs.primary),
            )
        }
    }
}
