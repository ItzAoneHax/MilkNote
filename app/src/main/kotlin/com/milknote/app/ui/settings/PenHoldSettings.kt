package com.milknote.app.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import com.milknote.app.ui.common.MilkIcons
import com.milknote.ink.input.PenHoldAction

internal const val PEN_HOLD_SECTION = "笔尖长按拟合"

internal val PenHoldAction.settingsTitle: String
    get() = when (this) {
        PenHoldAction.LINE -> "直线"
        PenHoldAction.ARC -> "弧线"
        PenHoldAction.ARROW -> "箭头"
        PenHoldAction.OVAL -> "圆与椭圆"
        PenHoldAction.RECTANGLE -> "矩形"
        PenHoldAction.TRIANGLE -> "三角形"
    }

private val PenHoldAction.icon: ImageVector
    get() = when (this) {
        PenHoldAction.LINE -> MilkIcons.ShapeLine
        PenHoldAction.ARC -> MilkIcons.ShapeArc
        PenHoldAction.ARROW -> MilkIcons.ShapeArrow
        PenHoldAction.OVAL -> MilkIcons.ShapeOval
        PenHoldAction.RECTANGLE -> MilkIcons.ShapeRect
        PenHoldAction.TRIANGLE -> MilkIcons.ShapeTriangle
    }

@Composable
internal fun PenHoldSettings(enabled: Set<PenHoldAction>, onChange: (PenHoldAction, Boolean) -> Unit) {
    SettingsGroup {
        SettingsSectionHeader(PEN_HOLD_SECTION)
        SettingsCard {
            PenHoldAction.entries.forEachIndexed { index, action ->
                if (index > 0) Hairline()
                SettingsToggleRow(action.settingsTitle, action in enabled, leadingIcon = action.icon) {
                    onChange(action, it)
                }
            }
        }
    }
}
