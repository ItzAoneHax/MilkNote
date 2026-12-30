package com.milknote.app.ui.theme

import androidx.compose.ui.graphics.Color

// ---- 亮色(自然素白纸墨 · DESIGN-V2 §1) ----
val PaperLight = Color(0xFFFFFFFF)
val ChromeLight = Color(0xFFF6F6F8)
val CanvasLight = Color(0xFFEFEFF2)
val SurfaceLight = Color(0xFFFFFFFF)
val InkLight = Color(0xFF18191B)
val MutedLight = Color(0xFF5A5F68)       // 次要文字:对比度 ≥4.5,小字可读
val LineLight = Color(0xFFE2E4E9)
val AccentBlue = Color(0xFF2563EB)
val AccentBlueSoft = Color(0xFF3B7BF8)
val HighlightYellow = Color(0xFFFFD65A)  // 荧光笔(默认 45% alpha)
val RedPen = Color(0xFFD94436)
val GreenOk = Color(0xFF23865F)
val WarnAmber = Color(0xFFD98E04)        // 警示(低电量等)
val DotLight = Color(0xFFD5D7DD)         // 纸面点阵

// ---- 纯黑深色底(OLED) ----
val PaperBlack = Color(0xFF000000)
val SurfaceBlack = Color(0xFF121316)
val SurfaceElevatedBlack = Color(0xFF1C1E24)
val ChromeBlack = Color(0xFF0B0C0E)
val LineBlack = Color(0xFF24262B)

// ---- 暗色(石墨静夜 · DESIGN-V2 §1) ----
val PaperDark = Color(0xFF16171A)
val ChromeDark = Color(0xFF111214)
val CanvasDark = Color(0xFF0D0E10)
val SurfaceDark = Color(0xFF1F2126)
val InkDark = Color(0xFFECEEF0)
val MutedDark = Color(0xFF9DA3AE)        // 次要文字:对比度 ≥4.5
val LineDark = Color(0xFF2A2D34)
val AccentBlueDark = Color(0xFF5B92FF)
val GreenOkDark = Color(0xFF5CC498)
val WarnAmberDark = Color(0xFFE8A838)
val DotDark = Color(0xFF282A30)

// ---- 语义表面 / 浮层(第二代统一 token) ----
/** 暗色模式下的抬升表面:分段滑块 / 悬浮胶囊底,比 SurfaceDark 再亮一阶 */
val SurfaceElevatedDark = Color(0xFF282B32)
/** 中性第三语义色(替代 M3 默认粉紫 tertiary,避免学习卡片与组件串色) */
val TertiaryLight = Color(0xFF475569)
val TertiaryDark = Color(0xFF94A3B8)
/** 开关关闭轨道底色 */
val SwitchOffTrackLight = Color(0xFFD9DCE3)
val SwitchOffTrackDark = Color(0xFF343842)
/** 图表/示意图温纸底色(学习卡片与预览共用) */
val DiagramPaperLight = Color(0xFFFAF9F5)
val DiagramPaperDark = Color(0xFFEAE8E1)
/** hairline 分隔线(比 outline 更克制,仅用于层次暗示) */
val DividerLight = Color(0xFFE8EAEE)
val DividerDark = Color(0xFF2A2D34)
/** 深色浮层(toast / 悬浮提示):亮暗主题共用一套前景,底与描边按主题微调 */
val OverlaySurfaceLight = Color(0xF21C1D20)
val OverlaySurfaceDark = Color(0xF22A2D34)
val OverlayBorderDark = Color(0x2EFFFFFF)
val OverlayText = Color(0xFFF4F5F7)
val OverlayMuted = Color(0xFFB4BAC5)
/** 深色浮层上的危险图标/文字前景(在 OverlaySurfaceLight/Dark 上对比度 >6.5:1) */
val OverlayErrorDark = Color(0xFFF08A80)
/** 框选遮罩:压暗画布但保留纸面可辨 */
val ScrimCanvas = Color(0x8C0E0F14)
/** 纸面固有边界与墨色(封面/纸样恒亮,不随主题反转) */
val PaperBorder = Color(0x1818191B)
val PaperInk = Color(0xFF18191B)
val PaperMeta = Color(0xFF6B7280)

// ---- 诊断终端(不随主题反转的固定深色;A-01) ----
val ConsoleBg = Color(0xFF14161B)       // 终端底:两主题恒深
val ConsoleText = Color(0xFFE8E6E0)     // 正文(14.5:1)
val ConsoleSuccess = Color(0xFF95E6CB)  // KEY/BTN(12.5:1)
val ConsoleWarn = Color(0xFFFFB86B)     // PALM(10.6:1)
val ConsoleAccent = Color(0xFF7D92FF)   // TRIGGER(6.4:1)
val ConsoleExport = Color(0xFFFFD65A)   // EXPORT(12.9:1)

// ---- 封面色板(新建弹窗 6 色,与 note-domain COVER_COLORS 对齐) ----
val CoverPalette = listOf(
    Color(0xFF3B5BEC), Color(0xFFD2483C), Color(0xFF2E9E6B),
    Color(0xFFD98E04), Color(0xFF7C5CE0), Color(0xFF2C8CC8),
)

// 封面「用途标签」小字前景:A-03 实测原色对比不足(亮 2.4–4.5 / 暗 2.5–3.8),
// 同色相加深/提亮变体,在 cover 12% 淡底上全部 ≥4.5:1(WCAG,数值见 design-review)
private val CoverFgLight = listOf(
    Color(0xFF3453D8), Color(0xFFB03A2F), Color(0xFF1F7A4F),
    Color(0xFF8A5A02), Color(0xFF5F3FC0), Color(0xFF1F6E9C),
)
private val CoverFgDark = listOf(
    Color(0xFF9DADFF), Color(0xFFF0958C), Color(0xFF7FD6AC),
    Color(0xFFF2B45C), Color(0xFFB7A4F2), Color(0xFF8CCBE8),
)

/** 封面用途标签/封面系小字前景:亮色用同色相加深变体,暗色用提亮变体;色点仍用原色 */
fun coverForeground(cover: Color, dark: Boolean): Color {
    var best = 0
    var bestDist = Long.MAX_VALUE
    CoverPalette.forEachIndexed { i, c ->
        // RGB 加权距离找最近基色(封面创建自 CoverPalette,正常路径精确命中)
        val dr = (c.red - cover.red); val dg = (c.green - cover.green); val db = (c.blue - cover.blue)
        val d = (dr * 3 + dg * 6 + db).toLong()
        if (d < bestDist) { bestDist = d; best = i }
    }
    val table = if (dark) CoverFgDark else CoverFgLight
    return if (bestDist == 0L) table[best]
    else table[best].copy(  // 未知封面色:向白/黑对半混合保底
        red = if (dark) (cover.red + 1f) / 2 else cover.red / 2,
        green = if (dark) (cover.green + 1f) / 2 else cover.green / 2,
        blue = if (dark) (cover.blue + 1f) / 2 else cover.blue / 2,
    )
}

/**
 * 界面强调色:选中/焦点/主按钮取 [primary],[onPrimary] 保证前景始终压得住。
 * 亮色系取同色相加深版(白底 ≥5:1),暗色系提亮(深底 ≥7:1)。
 */
enum class AccentTone(
    val label: String,
    private val lightArgb: Long,
    private val darkArgb: Long,
    private val onLightArgb: Long,
    private val onDarkArgb: Long,
) {
    BLUE("湖蓝", 0xFF2563EB, 0xFF5B92FF, 0xFFFFFFFF, 0xFF101223),
    GREEN("松绿", 0xFF1F7A55, 0xFF5CC498, 0xFFFFFFFF, 0xFF06120C),
    CORAL("朱砂", 0xFFC2413A, 0xFFF08A80, 0xFFFFFFFF, 0xFF20100E),
    VIOLET("藤紫", 0xFF6D4BC7, 0xFFB49CFF, 0xFFFFFFFF, 0xFF140E22),
    AMBER("琥珀", 0xFF8F5A00, 0xFFF0B54A, 0xFFFFFFFF, 0xFF1B1305);

    fun primary(dark: Boolean): Color = Color(if (dark) darkArgb else lightArgb)

    fun onPrimary(dark: Boolean): Color = Color(if (dark) onDarkArgb else onLightArgb)
}

// 书写工具默认 ARGB;每种笔的独立色板由 WriterToolSettings 组合
const val InkBlackArgb = 0xFF23221E
const val InkBlueArgb = 0xFF3B5BEC
const val InkRedArgb = 0xFFD2483C
const val InkGreenArgb = 0xFF2E9E6B
const val InkPurpleArgb = 0xFF7C5CE0
const val BallBlueArgb = 0xFF2C8CC8
const val HighlightYellowArgb = 0xFFFFD65A
const val HighlightPinkArgb = 0xFFFF8FA3
const val HighlightGreenArgb = 0xFF8FDC97
const val HighlightBlueArgb = 0xFF83C5FF

// 兼容其他界面的基础墨色板
val InkPalette = listOf(Color(InkBlackArgb), Color(InkBlueArgb), Color(InkRedArgb), Color(HighlightYellowArgb))
