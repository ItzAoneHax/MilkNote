package com.milknote.app.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.milknote.app.ui.theme.LocalMilkDark
import com.milknote.app.ui.theme.LocalMilkMotion
import com.milknote.app.ui.theme.MilkMotion
import com.milknote.app.ui.theme.MilkSpace
import com.milknote.app.ui.theme.MilkText
import com.milknote.app.ui.theme.PillShape

private data class NavItem(val key: String, val label: String, val icon: ImageVector)

/**
 * 库底部导航(笔记 / 卡片):surface 延展至底部手势区 + 顶部 hairline;选中 = 强调淡底胶囊 + 主色图标与文字。
 * 68dp 基准高,每项 ≥112×48dp 命中并支持分屏窄窗。
 */
@Composable
fun LibraryBottomNav(selected: String, onNotes: () -> Unit, onCards: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val dark = LocalMilkDark.current
    val reduced = LocalMilkMotion.current
    val colorSpec = if (reduced) snap<Color>() else MilkMotion.colorSpec<Color>()
    val items = listOf(
        NavItem("笔记", "笔记", MilkIcons.Book),
        NavItem("卡片", "卡片", MilkIcons.Cards),
    )
    val actions: Map<String, () -> Unit> = mapOf("笔记" to onNotes, "卡片" to onCards)
    Row(
        Modifier
            .fillMaxWidth()
            .background(cs.surface)
            .milkEdgeHairline(cs.outline.copy(alpha = if (dark) 1f else 0.65f), top = true)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .heightIn(min = 64.dp)
            .padding(horizontal = MilkSpace.lg, vertical = MilkSpace.sm)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(MilkSpace.sm, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { item ->
            val active = item.key == selected
            val interaction = remember(item.key) { MutableInteractionSource() }
            val pressed by interaction.collectIsPressedAsState()
            val scale by animateFloatAsState(
                targetValue = if (pressed && !reduced) 0.97f else 1f,
                animationSpec = tween(MilkMotion.press, easing = MilkMotion.EaseOut),
                label = "navPillScale",
            )
            val pillBg by animateColorAsState(
                targetValue = if (active) cs.primary.copy(alpha = if (dark) 0.16f else 0.12f) else Color.Transparent,
                animationSpec = colorSpec,
                label = "navPillBg",
            )
            val fg by animateColorAsState(
                targetValue = if (active) cs.primary else cs.onSurfaceVariant,
                animationSpec = colorSpec,
                label = "navPillFg",
            )
            Row(
                Modifier
                    .graphicsLayer { scaleX = scale; scaleY = scale }
                    .clip(PillShape)
                    .background(pillBg)
                    .selectable(
                        selected = active,
                        interactionSource = interaction,
                        indication = LocalIndication.current,
                        role = Role.Tab,
                        onClick = actions.getValue(item.key),
                    )
                    .defaultMinSize(minWidth = 112.dp, minHeight = 48.dp)
                    .padding(horizontal = MilkSpace.xl),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    item.icon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.size(MilkSpace.sm))
                Text(
                    item.label,
                    style = MilkText.rowTitle,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                    color = fg,
                    maxLines = 1,
                )
            }
        }
    }
}
