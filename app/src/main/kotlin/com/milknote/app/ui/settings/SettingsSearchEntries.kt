package com.milknote.app.ui.settings

import android.Manifest
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.milknote.app.di.ServiceLocator
import com.milknote.app.ui.common.MilkChoicePanel
import com.milknote.app.ui.common.MilkOptionRow
import com.milknote.app.ui.common.MilkSegmented
import com.milknote.app.ui.common.MilkSwitch
import com.milknote.app.ui.common.PaperColorSelector
import com.milknote.app.ui.common.softClickable
import com.milknote.app.ui.theme.AccentTone
import com.milknote.app.ui.theme.DarkBase
import com.milknote.app.ui.theme.LocalMilkDark
import com.milknote.app.ui.theme.MilkRadius
import com.milknote.app.ui.theme.MilkSpace
import com.milknote.app.ui.theme.MilkText
import com.milknote.app.ui.theme.UiTextScale
import com.milknote.app.ui.writer.MinorDock
import com.milknote.device.pen.PenAction
import com.milknote.device.pen.PenCapabilities
import com.milknote.device.pen.PenTrigger
import com.milknote.ink.input.PenHoldAction
import com.milknote.ink.model.PressureGamma
import com.milknote.notes.model.PAPER_COLORS
import com.milknote.notes.model.PAPER_KINDS
import kotlinx.coroutines.launch

internal const val THEME_DESCRIPTION = "导出与缩略图恒为浅色纸"
internal const val PRESSURE_DESCRIPTION = "示意笔迹从左到右逐渐加力"
internal const val FRONT_BUFFER_DESCRIPTION = "实验性，可降低部分设备的出墨延迟"
internal const val SWIPE_NEW_PAGE_TITLE = "滑过末页时新建"
internal const val SWIPE_NEW_PAGE_DESCRIPTION = "在末页继续左滑，追加空白页"
internal const val ZOOM_DESCRIPTION = "双指平移或捏合，轻点倍率切换整页与放大"
internal const val TURN_DESCRIPTION = "左滑下一页，右滑上一页。放大后移到边界，松手再滑"
internal const val TRASH_DAYS_DESCRIPTION = "超过天数的笔记本在下次打开书架时自动清理；永久保留则不自动清理"
internal const val EMPTY_TRASH_DESCRIPTION = "书架删除的笔记本会先移入回收站，可随时恢复或永久清空"
internal const val PEN_MAPPING_DESCRIPTION = "MilkNote 按键仅在书写时生效"

internal val trashDaysOptions = listOf(7, 30, 0)
internal fun trashDaysLabel(days: Int) = if (days == 0) "永久" else "$days 天"
internal fun bookshelfViewLabel(list: Boolean) = if (list) "列表" else "网格"

@Composable
internal fun settingsSearchEntries(
    appSettings: AppSettings,
    mapping: Map<PenTrigger, PenAction>,
    caps: PenCapabilities?,
    battery: Int,
    batterySource: String?,
    permLauncher: ManagedActivityResultLauncher<String, Boolean>,
    onToast: (String) -> Unit,
): List<SettingsSearchEntry> {
    val settings = ServiceLocator.appSettings
    val writes = ServiceLocator.appScope
    val router = ServiceLocator.penRouter
    val agentState by ServiceLocator.agentController.state.collectAsState()
    return buildList {
        add(SettingsSearchEntry("theme", "appearance", "主题模式", THEME_DESCRIPTION, ThemeMode.entries.map { it.label }) {
            ThemeModeOptions(appSettings.themeMode, appSettings.darkBase) { mode ->
                writes.launch { settings.setThemeMode(mode) }
            }
        })
        add(SettingsSearchEntry("paper-kind", "appearance", "默认纸纹", options = PAPER_KINDS.map { it.second }, section = "默认纸张") {
            DefaultPaperKindSelector(
                selected = appSettings.defaultPaper,
                onSelect = { kind -> writes.launch { settings.setDefaultPaper(kind) } },
                paperColor = appSettings.defaultPaperColor,
            )
        })
        add(SettingsSearchEntry("paper-color", "appearance", "默认纸色", options = PAPER_COLORS.map { it.second }, section = "默认纸张") {
            PaperColorSelector(appSettings.defaultPaperColor, { color -> writes.launch { settings.setDefaultPaperColor(color) } })
        })
        add(SettingsSearchEntry("bookshelf-view", "appearance", "书架默认视图", options = listOf(false, true).map(::bookshelfViewLabel)) {
            MilkSegmented(listOf(false, true), appSettings.bookshelfListView, ::bookshelfViewLabel,
                { view -> writes.launch { settings.setBookshelfListView(view) } }, modifier = Modifier.widthIn(max = 224.dp))
        })
        add(SettingsSearchEntry("accent", "appearance", "强调色", options = AccentTone.entries.map { it.label }) {
            AccentToneRow(appSettings.accentTone, { tone -> writes.launch { settings.setAccentTone(tone) } })
        })
        add(SettingsSearchEntry(
            "dark-base", "appearance", "深色背景", options = DarkBase.entries.map { it.label }, section = "界面",
        ) {
            MilkSegmented(
                options = DarkBase.entries,
                selected = appSettings.darkBase,
                label = { it.label },
                onSelect = { base -> writes.launch { settings.setDarkBase(base) } },
                enabled = LocalMilkDark.current,
                modifier = Modifier.widthIn(max = 224.dp),
            )
        })
        add(SettingsSearchEntry(
            "text-scale", "appearance", "字号", options = UiTextScale.entries.map { it.label }, section = "界面",
        ) {
            MilkSegmented(
                options = UiTextScale.entries,
                selected = appSettings.uiTextScale,
                label = { it.label },
                onSelect = { scale -> writes.launch { settings.setUiTextScale(scale) } },
                modifier = Modifier.widthIn(max = 224.dp),
            )
        })
        add(SettingsSearchEntry("reduced-motion", "appearance", "减弱动效", section = "界面") {
            SettingsSearchSwitch("减弱动效", appSettings.reducedMotion) { enabled ->
                writes.launch { settings.setReducedMotion(enabled) }
            }
        })
        add(SettingsSearchEntry(
            "cover-scale", "appearance", "封面尺寸", options = CoverScale.entries.map { it.label }, section = "书架",
        ) {
            MilkOptionRow(itemCount = CoverScale.entries.size) { index ->
                val scale = CoverScale.entries[index]
                CoverScaleOptionTile(scale, appSettings.coverScale == scale, { writes.launch { settings.setCoverScale(scale) } })
            }
        })
        add(SettingsSearchEntry(
            "writer-dock", "appearance", "笔匣停靠", options = MinorDock.entries.map { it.label }, section = "书写页",
        ) {
            MilkOptionRow(itemCount = MinorDock.entries.size) { index ->
                val dock = MinorDock.entries[index]
                DockOptionTile(dock, appSettings.writerDock == dock, { writes.launch { settings.setWriterDock(dock) } })
            }
        })
        add(SettingsSearchEntry("pressure", "writing", "压感曲线", PRESSURE_DESCRIPTION, PressureGamma.entries.map { it.label }) {
            MilkSegmented(PressureGamma.entries, appSettings.pressureGamma, { it.label },
                { gamma -> writes.launch { settings.setPressureGamma(gamma) } })
        })
        add(SettingsSearchEntry("front-buffer", "writing", "前置缓冲出墨", FRONT_BUFFER_DESCRIPTION, section = "出墨与翻页") {
            SearchSwitch("前置缓冲出墨", appSettings.frontBufferInk) { checked ->
                writes.launch { settings.setFrontBufferInk(checked) }
            }
        })
        add(SettingsSearchEntry("swipe-new-page", "writing", SWIPE_NEW_PAGE_TITLE, SWIPE_NEW_PAGE_DESCRIPTION,
            listOf("自动新建页", "末页左滑", "翻页"), section = "出墨与翻页") {
            SearchSwitch(SWIPE_NEW_PAGE_TITLE, appSettings.swipeNewPage) { checked ->
                writes.launch { settings.setSwipeNewPage(checked) }
            }
        })
        PenHoldAction.entries.forEach { action ->
            val title = "拟合${action.settingsTitle}"
            add(SettingsSearchEntry(
                "pen-hold-${action.id}", "writing", title,
                section = PEN_HOLD_SECTION,
            ) {
                SettingsSearchSwitch(title, action in appSettings.penHoldActions) { checked ->
                    writes.launch { settings.setPenHoldAction(action, checked) }
                }
            })
        }
        supportedTriggers(caps?.stylusButtonCount).forEach { trigger ->
            add(SettingsSearchEntry(
                "pen-${trigger.name}", "pen", trigger.label, PEN_MAPPING_DESCRIPTION, PenAction.entries.map { it.label }, "按键映射",
            ) {
                SearchChoice(trigger.label, PenAction.entries, mapping[trigger] ?: PenAction.NONE, { it.label }) {
                    router.rebind(trigger, it)
                }
            })
        }
        add(SettingsSearchEntry("pen-reset", "pen", "恢复默认映射", section = "按键映射") {
            TextAction("恢复默认映射", onClick = router::resetDefault)
        })
        add(SettingsSearchEntry("pen-takeover", "pen", "长按接管", "接管后书写页内长按侧键不触发系统行为（无提示）"))
        add(SettingsSearchEntry("pen-battery", "pen", "笔电量", batteryDescription(batterySource)) {
            PenBatteryValue(battery)
        })
        if (!ServiceLocator.penBattery.permissionGranted) {
            add(SettingsSearchEntry("pen-bluetooth", "pen", "蓝牙权限", "读取笔电量需要蓝牙连接权限") {
                TextAction("授予权限", primary = true) { permLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT) }
            })
        }
        add(SettingsSearchEntry("shortcuts-search", "shortcuts", "搜索与命令面板", "⌘ K", section = "外接键盘"))
        add(SettingsSearchEntry("shortcuts-agent", "shortcuts", "右侧 AI / 伴随笔记面板", "⌥ A", section = "外接键盘"))
        add(SettingsSearchEntry("shortcuts-ask", "shortcuts", "框选提问", "笔键长按 / 笔匣框选", section = "外接键盘"))
        add(SettingsSearchEntry("gestures-zoom", "shortcuts", "手指平移与缩放", ZOOM_DESCRIPTION, section = "触控手势"))
        add(SettingsSearchEntry("gestures-turn", "shortcuts", "滑动翻页", TURN_DESCRIPTION, section = "触控手势"))
        addAll(agentSearchEntries(agentState))
        addAll(capabilitySearchEntries(agentState))
        add(SettingsSearchEntry("storage", "storage", "存储目录", "本地零账号优先 · notebooks/*.milk", section = "本地数据"))
        add(SettingsSearchEntry("trash", "storage", "回收站", EMPTY_TRASH_DESCRIPTION, listOf("清空回收站"), "本地数据") {
            TrashAction(onToast, showCount = true)
        })
        add(SettingsSearchEntry("trash-days", "storage", "回收站保留时长", TRASH_DAYS_DESCRIPTION, trashDaysOptions.map(::trashDaysLabel), "本地数据") {
            MilkSegmented(trashDaysOptions, appSettings.trashDays, ::trashDaysLabel,
                { days -> writes.launch { settings.setTrashDays(days) } }, modifier = Modifier.widthIn(max = 224.dp))
        })
        add(SettingsSearchEntry("update-server", "storage", "更新服务器", "设置电脑地址或 GitHub Releases 地址，用于检查更新", listOf("电脑地址", "检查更新")) {
            UpdateServerControls(appSettings.updateServer)
        })
    }
}

@Composable
internal fun SearchSwitch(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(MilkSpace.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsSearchSwitch(title, checked, onChange)
        Text(
            if (checked) "已开启" else "已关闭",
            style = MilkText.caption,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SettingsSearchSwitch(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    MilkSwitch(
        checked = checked,
        onChange = onChange,
        modifier = Modifier.semantics {
            contentDescription = title
            toggleableState = if (checked) ToggleableState.On else ToggleableState.Off
        },
    )
}

@Composable
internal fun <T> SearchChoice(title: String, items: List<T>, selected: T, label: (T) -> String, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier
            .clip(RoundedCornerShape(MilkRadius.sm))
            .softClickable { open = true }
            .semantics { role = Role.Button }
            .heightIn(min = 48.dp)
            .padding(horizontal = MilkSpace.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowValue(label(selected))
    }
    if (open) {
        MilkChoicePanel(title, items, selected, label, onPick, onDismiss = { open = false })
    }
}
