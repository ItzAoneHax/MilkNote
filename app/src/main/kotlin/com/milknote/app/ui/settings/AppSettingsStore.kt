package com.milknote.app.ui.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.milknote.app.ui.theme.AccentTone
import com.milknote.app.ui.theme.DarkBase
import com.milknote.app.ui.theme.UiTextScale
import com.milknote.app.ui.writer.WriterToolSettings
import com.milknote.app.ui.writer.MinorDock
import com.milknote.app.ui.writer.readWriterTools
import com.milknote.app.ui.writer.updateWriterTools
import com.milknote.ink.input.PenHoldAction
import com.milknote.ink.model.PressureGamma
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsStore by preferencesDataStore(name = "app_settings")

/** 外观模式 */
enum class ThemeMode(val label: String) {
    FOLLOW("跟随系统"), LIGHT("浅色"), DARK("深色");
}

/** 书架封面尺寸(网格最小列宽);列表视图不受影响 */
enum class CoverScale(val label: String, val minCellDp: Int) {
    COMPACT("紧凑", 124),
    STANDARD("标准", 172),
    ROOMY("舒展", 232);
}

/** 应用设置(设置页的数据面) */
data class AppSettings(
    val frontBufferInk: Boolean = false,   // 前置缓冲出墨(实验性,默认关)
    val pressureGamma: PressureGamma = PressureGamma.STANDARD,
    val btPermissionAsked: Boolean = false, // 蓝牙权限只自动弹一次
    val themeMode: ThemeMode = ThemeMode.FOLLOW,
    val accentTone: AccentTone = AccentTone.BLUE, // 强调色(选中/焦点/主按钮)
    val darkBase: DarkBase = DarkBase.GRAPHITE,   // 深色底色
    val uiTextScale: UiTextScale = UiTextScale.STANDARD, // 界面字号
    val reducedMotion: Boolean = false,           // 应用内减弱动效(叠加系统设置)
    val updateServer: String = "",         // 局域网更新服务地址(./gradlew :app:serveUpdates)
    val defaultPaper: String = "dot",      // 新建笔记本默认纸纹
    val defaultPaperColor: String = "#FFFFFF", // 新建笔记本默认纸色
    val bookshelfListView: Boolean = false,    // 书架默认视图:false 网格 / true 列表
    val coverScale: CoverScale = CoverScale.STANDARD, // 网格封面尺寸
    val trashDays: Int = 30,               // 回收站保留天数;0 = 永久保留
    val swipeNewPage: Boolean = true,      // 末页继续右滑自动新建页
    val penPresets: String = "",           // 笔盒收藏(编码字符串,见 WriterToolSettings.PenPreset)
    val eraserPresets: String = "",
    val penHoldActions: Set<PenHoldAction> = PenHoldAction.defaults,
    val writerTools: WriterToolSettings = WriterToolSettings(),
    val writerDock: MinorDock = MinorDock.TOP,
)

/**
 * 设置持久化(DataStore Preferences)。
 * 压感曲线档作用于渲染(笔宽是样式),换档后全页笔迹按新档重绘。
 */
class AppSettingsStore internal constructor(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.settingsStore)

    val flow: Flow<AppSettings> = store.data.map { prefs ->
        val disabledPenHoldActions = prefs[KEY_DISABLED_PEN_HOLD_ACTIONS].orEmpty()
        AppSettings(
            frontBufferInk = prefs[KEY_FRONT_BUFFER] ?: false,
            pressureGamma = prefs[KEY_GAMMA]?.let { runCatching { PressureGamma.valueOf(it) }.getOrNull() }
                ?: PressureGamma.STANDARD,
            btPermissionAsked = prefs[KEY_BT_ASKED] ?: false,
            themeMode = prefs[KEY_THEME]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.FOLLOW,
            accentTone = prefs[KEY_ACCENT]?.let { runCatching { AccentTone.valueOf(it) }.getOrNull() }
                ?: AccentTone.BLUE,
            darkBase = prefs[KEY_DARK_BASE]?.let { runCatching { DarkBase.valueOf(it) }.getOrNull() }
                ?: DarkBase.GRAPHITE,
            uiTextScale = prefs[KEY_TEXT_SCALE]?.let { runCatching { UiTextScale.valueOf(it) }.getOrNull() }
                ?: UiTextScale.STANDARD,
            reducedMotion = prefs[KEY_REDUCED_MOTION] ?: false,
            updateServer = prefs[KEY_UPDATE_SERVER] ?: "",
            defaultPaper = prefs[KEY_DEFAULT_PAPER] ?: "dot",
            defaultPaperColor = prefs[KEY_DEFAULT_PAPER_COLOR] ?: "#FFFFFF",
            bookshelfListView = prefs[KEY_BOOKSHELF_LIST] ?: false,
            coverScale = prefs[KEY_COVER_SCALE]?.let { runCatching { CoverScale.valueOf(it) }.getOrNull() }
                ?: CoverScale.STANDARD,
            trashDays = prefs[KEY_TRASH_DAYS] ?: 30,
            swipeNewPage = prefs[KEY_SWIPE_NEW_PAGE] ?: true,
            penPresets = prefs[KEY_PEN_PRESETS] ?: "",
            eraserPresets = prefs[KEY_ERASER_PRESETS] ?: "",
            penHoldActions = PenHoldAction.entries.filterNot { it.id in disabledPenHoldActions }.toSet(),
            writerTools = prefs.readWriterTools(),
            writerDock = MinorDock.entries.firstOrNull { it.name == prefs[KEY_WRITER_DOCK] } ?: MinorDock.TOP,
        )
    }

    suspend fun setUpdateServer(addr: String) {
        store.edit { it[KEY_UPDATE_SERVER] = addr }
    }

    suspend fun setFrontBufferInk(enabled: Boolean) {
        store.edit { it[KEY_FRONT_BUFFER] = enabled }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        store.edit { it[KEY_THEME] = mode.name }
    }

    suspend fun setAccentTone(tone: AccentTone) {
        store.edit { it[KEY_ACCENT] = tone.name }
    }

    suspend fun setDarkBase(base: DarkBase) {
        store.edit { it[KEY_DARK_BASE] = base.name }
    }

    suspend fun setUiTextScale(scale: UiTextScale) {
        store.edit { it[KEY_TEXT_SCALE] = scale.name }
    }

    suspend fun setReducedMotion(enabled: Boolean) {
        store.edit { it[KEY_REDUCED_MOTION] = enabled }
    }

    suspend fun setCoverScale(scale: CoverScale) {
        store.edit { it[KEY_COVER_SCALE] = scale.name }
    }

    suspend fun setPressureGamma(gamma: PressureGamma) {
        store.edit { it[KEY_GAMMA] = gamma.name }
    }

    suspend fun setBtPermissionAsked() {
        store.edit { it[KEY_BT_ASKED] = true }
    }

    suspend fun setDefaultPaper(paper: String) {
        store.edit { it[KEY_DEFAULT_PAPER] = paper }
    }

    suspend fun setDefaultPaperColor(hex: String) {
        store.edit { it[KEY_DEFAULT_PAPER_COLOR] = hex }
    }

    suspend fun setBookshelfListView(list: Boolean) {
        store.edit { it[KEY_BOOKSHELF_LIST] = list }
    }

    suspend fun setTrashDays(days: Int) {
        store.edit { it[KEY_TRASH_DAYS] = days.coerceAtLeast(0) }
    }

    suspend fun setSwipeNewPage(enabled: Boolean) {
        store.edit { it[KEY_SWIPE_NEW_PAGE] = enabled }
    }

    suspend fun updatePenPresets(transform: (String) -> String) {
        store.edit { it[KEY_PEN_PRESETS] = transform(it[KEY_PEN_PRESETS].orEmpty()) }
    }

    suspend fun updateWriterTools(transform: (WriterToolSettings) -> WriterToolSettings) {
        store.edit { it.updateWriterTools(transform) }
    }

    suspend fun setWriterDock(dock: MinorDock) {
        store.edit { it[KEY_WRITER_DOCK] = dock.name }
    }

    suspend fun updateEraserPresets(transform: (String) -> String) {
        store.edit { it[KEY_ERASER_PRESETS] = transform(it[KEY_ERASER_PRESETS].orEmpty()) }
    }

    suspend fun setPenHoldAction(action: PenHoldAction, enabled: Boolean) {
        store.edit {
            val disabled = it[KEY_DISABLED_PEN_HOLD_ACTIONS].orEmpty()
            it[KEY_DISABLED_PEN_HOLD_ACTIONS] = if (enabled) disabled - action.id else disabled + action.id
        }
    }

    private companion object {
        val KEY_FRONT_BUFFER = booleanPreferencesKey("front_buffer_ink")
        val KEY_GAMMA = stringPreferencesKey("pressure_gamma")
        val KEY_BT_ASKED = booleanPreferencesKey("bt_permission_asked")
        val KEY_THEME = stringPreferencesKey("theme_mode")
        val KEY_ACCENT = stringPreferencesKey("accent_tone")
        val KEY_DARK_BASE = stringPreferencesKey("dark_base")
        val KEY_TEXT_SCALE = stringPreferencesKey("ui_text_scale")
        val KEY_REDUCED_MOTION = booleanPreferencesKey("reduced_motion")
        val KEY_COVER_SCALE = stringPreferencesKey("bookshelf_cover_scale")
        val KEY_UPDATE_SERVER = stringPreferencesKey("update_server")
        val KEY_DEFAULT_PAPER = stringPreferencesKey("default_paper")
        val KEY_DEFAULT_PAPER_COLOR = stringPreferencesKey("default_paper_color")
        val KEY_BOOKSHELF_LIST = booleanPreferencesKey("bookshelf_list_view")
        val KEY_TRASH_DAYS = intPreferencesKey("trash_days")
        val KEY_SWIPE_NEW_PAGE = booleanPreferencesKey("swipe_new_page")
        val KEY_PEN_PRESETS = stringPreferencesKey("pen_presets")
        val KEY_ERASER_PRESETS = stringPreferencesKey("eraser_presets")
        val KEY_DISABLED_PEN_HOLD_ACTIONS = stringSetPreferencesKey("disabled_pen_hold_actions")
        val KEY_WRITER_DOCK = stringPreferencesKey("writer_dock")
    }
}
