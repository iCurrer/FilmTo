package com.filmto.app.core.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

/**
 * 全局主题。
 *
 * 设计决策：Filmto 固定使用深色方案，不跟随系统深浅色切换。
 * 理由：胶片素材的观片环境以暗房/暗背景为准，浅色底会破坏对画面影调的判断。
 * 该决策由 docs/DESIGN_BASELINE.md 记录，如需改为跟随系统，只改本文件即可。
 */
private val FilmtoColorScheme = darkColorScheme(
    primary = FilmAmber,
    onPrimary = FilmBlack,
    primaryContainer = FilmAmberContainer,
    onPrimaryContainer = FilmAmber,
    inversePrimary = FilmAmberDeep,
    secondary = Silver200,
    onSecondary = FilmBlack,
    secondaryContainer = FilmSurfaceHighest,
    onSecondaryContainer = Silver100,
    tertiary = DarkroomRed,
    onTertiary = FilmBlack,
    tertiaryContainer = DarkroomRedContainer,
    onTertiaryContainer = DarkroomRed,
    background = FilmBlack,
    onBackground = Silver100,
    surface = FilmSurface,
    onSurface = Silver100,
    surfaceVariant = FilmSurfaceHigh,
    onSurfaceVariant = Silver400,
    surfaceContainer = FilmSurface,
    surfaceContainerHigh = FilmSurfaceHigh,
    surfaceContainerHighest = FilmSurfaceHighest,
    surfaceContainerLow = FilmBlackDeep,
    surfaceContainerLowest = FilmBlack,
    outline = OutlineDark,
    outlineVariant = Silver600,
    error = ErrorRed,
    onError = FilmBlack,
    errorContainer = DarkroomRedContainer,
    onErrorContainer = ErrorRed,
)

@Composable
fun FilmtoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = FilmtoColorScheme,
        typography = FilmtoTypography,
        content = content,
    )
}
