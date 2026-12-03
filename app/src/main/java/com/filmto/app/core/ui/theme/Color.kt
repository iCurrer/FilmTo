package com.filmto.app.core.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Filmto 配色：以暗房与银盐胶片为视觉来源。
 *
 * 命名规则：语义色（surface / outline）优先，品牌色按胶片材质命名，禁止出现 `color1` 之类无语义命名。
 * 所有色值只在此处定义，界面代码必须通过 MaterialTheme.colorScheme 取色。
 */

// ---- 基底：暗房环境 ----
val FilmBlack = Color(0xFF0E0E0E)
val FilmBlackDeep = Color(0xFF0A0A0A)
val FilmSurface = Color(0xFF161616)
val FilmSurfaceHigh = Color(0xFF1F1F1F)
val FilmSurfaceHighest = Color(0xFF2A2A2A)

// ---- 品牌色：琥珀色侧向光 ----
val FilmAmber = Color(0xFFD8A657)
val FilmAmberDeep = Color(0xFF8A6420)
val FilmAmberContainer = Color(0xFF3A2C10)

// ---- 辅助色：暗房安全灯红 ----
val DarkroomRed = Color(0xFFD4745C)
val DarkroomRedContainer = Color(0xFF3F1D15)

// ---- 中性色：银盐灰阶 ----
val Silver100 = Color(0xFFEDEAE3)
val Silver200 = Color(0xFFC9C5BC)
val Silver400 = Color(0xFF8E8A82)
val Silver600 = Color(0xFF5A5751)
val OutlineDark = Color(0xFF3A3833)

// ---- 语义色：状态提示 ----
val ErrorRed = Color(0xFFE06C5A)
