package com.milknote.app.ui.settings

import androidx.compose.runtime.Composable
import com.milknote.ink.input.PenHoldAction

internal const val PEN_HOLD_SECTION = "笔尖长按"
internal const val PEN_HOLD_DESCRIPTION = "用钢笔或圆珠笔一笔画完，在末端停约半秒，抬笔确认。"

internal val PenHoldAction.settingsTitle: String
    get() = when (this) {
        PenHoldAction.LINE -> "拟合直线"
        PenHoldAction.ARC -> "拟合弧线"
        PenHoldAction.ARROW -> "拟合箭头"
        PenHoldAction.OVAL -> "拟合圆和椭圆"
        PenHoldAction.RECTANGLE -> "拟合矩形"
        PenHoldAction.TRIANGLE -> "拟合三角形"
    }

internal val PenHoldAction.settingsDescription: String?
    get() = if (this == PenHoldAction.ARROW) "先画箭杆，再经箭尖连画两翼。" else null

@Composable
internal fun PenHoldSettings(enabled: Set<PenHoldAction>, onChange: (PenHoldAction, Boolean) -> Unit) {
    SettingsGroup {
        SettingsSectionHeader(PEN_HOLD_SECTION, PEN_HOLD_DESCRIPTION)
        SettingsCard {
            PenHoldAction.entries.forEachIndexed { index, action ->
                if (index > 0) Hairline()
                SettingsToggleRow(action.settingsTitle, action in enabled, action.settingsDescription) {
                    onChange(action, it)
                }
            }
        }
    }
}
