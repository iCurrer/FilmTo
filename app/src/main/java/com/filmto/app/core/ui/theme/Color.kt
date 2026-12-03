package com.filmto.app.core.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Filmto 配色：摄影画廊式黑白极简（docs/DESIGN_BASELINE.md V2）。
 *
 * 原则：界面上唯一的彩色应来自用户照片本身，UI 不使用品牌色与装饰性色彩；
 * 强调靠黑色实心与字号层级，不靠颜色。
 *
 * 命名规则：语义优先（Canvas / Surface / Ink / Hairline），禁止 `color1` 之类无语义命名。
 * 所有色值只在此处定义，界面代码必须通过 MaterialTheme.colorScheme 取色。
 */

// ---- 管理页基底（浅色）----
/** 页面背景：近白，与纯白卡片区分层次 */
val CanvasWhite = Color(0xFFFAFAFA)

/** 卡片 / 弹层 / Dock 底 */
val SurfaceWhite = Color(0xFFFFFFFF)

/** 分组底、输入框、标签胶囊 */
val SurfaceSunken = Color(0xFFF2F2F2)

// ---- 墨色文字 ----
/** 主文字、主按钮底、选中态。不用纯黑，避免 OLED 硬边 */
val Ink = Color(0xFF111111)
val InkSecondary = Color(0xFF6E6E6E)
val InkTertiary = Color(0xFF9A9A9A)

// ---- 分隔与占位 ----
val Hairline = Color(0xFFE8E8E8)
val HairlineStrong = Color(0xFFDCDCDC)

/** 图片加载中的容器底，避免露出纯白/纯黑块 */
val Placeholder = Color(0xFFEFEFEF)

// ---- 语义色 ----
val Danger = Color(0xFFB3261E)
val DangerContainer = Color(0xFFFCE8E6)
