package com.filmto.app.core.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

/**
 * 全局主题（管理页）。
 *
 * 设计决策（docs/DECISIONS.md D01 / D10）：固定浅色方案，不跟随系统深浅色切换。
 * 理由：本应用是照片的容器，界面的任务是退到照片背后；浅色中性底不会与照片的影调争夺注意力。
 * 编辑器使用独立的深色主题（FilmtoEditorTheme），M4 实现，见 docs/DESIGN_BASELINE.md §2。
 */
private val FilmtoLightColorScheme = lightColorScheme(
    primary = Ink,
    onPrimary = SurfaceWhite,
    primaryContainer = SurfaceSunken,
    onPrimaryContainer = Ink,
    inversePrimary = InkSecondary,
    secondary = InkSecondary,
    onSecondary = SurfaceWhite,
    secondaryContainer = SurfaceSunken,
    onSecondaryContainer = Ink,
    tertiary = InkTertiary,
    onTertiary = SurfaceWhite,
    background = CanvasWhite,
    onBackground = Ink,
    surface = SurfaceWhite,
    onSurface = Ink,
    surfaceVariant = SurfaceSunken,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = SurfaceWhite,
    surfaceContainerLow = CanvasWhite,
    surfaceContainer = SurfaceWhite,
    surfaceContainerHigh = SurfaceSunken,
    surfaceContainerHighest = Hairline,
    outline = HairlineStrong,
    outlineVariant = Hairline,
    error = Danger,
    onError = SurfaceWhite,
    errorContainer = DangerContainer,
    onErrorContainer = Danger,
    scrim = Ink,
)

@Composable
fun FilmtoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = FilmtoLightColorScheme,
        typography = FilmtoTypography,
        content = content,
    )
}
