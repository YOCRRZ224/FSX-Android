/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import dev.renomerx.fsx.core.model.FsxThemeMode

data class FsxExtendedColors(
    val miniPlayerBackground: Color = FsxColors.MiniPlayerBackground,
    val miniPlayerBorder: Color     = FsxColors.MiniPlayerBorder,
    val glassOverlay: Color         = FsxColors.GlassOverlay,
    val glassDark: Color            = FsxColors.GlassDark,
    val scrim: Color                = FsxColors.Scrim,
    val progressTrack: Color        = FsxColors.ProgressTrack,
    val progressBuffered: Color     = FsxColors.ProgressBuffered,
    val favoriteActive: Color       = FsxColors.FavoriteActive,
    val favoriteInactive: Color     = FsxColors.FavoriteInactive,
    val controlActive: Color        = FsxColors.ControlActive,
    val controlInactive: Color      = FsxColors.ControlInactive,
    val textSecondary: Color        = FsxColors.TextSecondary,
    val textTertiary: Color         = FsxColors.TextTertiary,
    val divider: Color              = FsxColors.Divider,
)

val LocalFsxColors = staticCompositionLocalOf { FsxExtendedColors() }

private val DarkScheme = darkColorScheme(
    primary                 = FsxColors.AccentDefault,
    onPrimary               = FsxColors.Black,
    primaryContainer        = FsxColors.HighSurface,
    onPrimaryContainer      = FsxColors.TextPrimary,
    secondary               = FsxColors.AccentSecondary,
    onSecondary             = FsxColors.Black,
    background              = FsxColors.NearBlack,
    onBackground            = FsxColors.TextPrimary,
    surface                 = FsxColors.Surface,
    onSurface               = FsxColors.TextPrimary,
    surfaceVariant          = FsxColors.ElevatedSurface,
    onSurfaceVariant        = FsxColors.TextSecondary,
    surfaceContainerLowest  = FsxColors.Black,
    surfaceContainerLow     = FsxColors.NearBlack,
    surfaceContainer        = FsxColors.DarkSurface,
    surfaceContainerHigh    = FsxColors.Surface,
    surfaceContainerHighest = FsxColors.ElevatedSurface,
    error                   = FsxColors.Error,
    onError                 = FsxColors.Black,
    outline                 = FsxColors.ControlInactive,
    outlineVariant          = FsxColors.ControlDimmed,
    scrim                   = FsxColors.Scrim,
)

private val AmoledScheme = DarkScheme.copy(
    background              = FsxColors.AmoledBackground,
    surface                 = FsxColors.AmoledSurface,
    surfaceVariant          = FsxColors.AmoledElevated,
    surfaceContainerLowest  = FsxColors.AmoledBackground,
    surfaceContainerLow     = FsxColors.AmoledBackground,
    surfaceContainer        = FsxColors.AmoledSurface,
    surfaceContainerHigh    = FsxColors.AmoledElevated,
    surfaceContainerHighest = FsxColors.DarkSurface,
)

private val LightScheme = lightColorScheme(
    primary          = Color(0xFF1A1A1A),
    onPrimary        = Color.White,
    background       = Color(0xFFFAFAFA),
    onBackground     = Color(0xFF1A1A1A),
    surface          = Color.White,
    onSurface        = Color(0xFF1A1A1A),
    surfaceVariant   = Color(0xFFF5F5F5),
    onSurfaceVariant = Color(0xFF666666),
)

@Composable
fun FsxTheme(
    themeMode: FsxThemeMode = FsxThemeMode.DARK,
    reducedMotion: Boolean = false,
    lowPowerRendering: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val view    = LocalView.current

    val isDark = themeMode != FsxThemeMode.LIGHT &&
            !(themeMode == FsxThemeMode.SYSTEM && !isSystemInDarkTheme())

    val colorScheme = when (themeMode) {
        FsxThemeMode.DARK         -> DarkScheme
        FsxThemeMode.AMOLED       -> AmoledScheme
        FsxThemeMode.LIGHT        -> LightScheme
        FsxThemeMode.SYSTEM       -> if (isSystemInDarkTheme()) DarkScheme else LightScheme
        FsxThemeMode.DYNAMIC_DARK ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) dynamicDarkColorScheme(context)
            else DarkScheme
        FsxThemeMode.DYNAMIC_LIGHT ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) dynamicDarkColorScheme(context)
            else LightScheme
    }

    val ext = if (themeMode == FsxThemeMode.AMOLED)
        FsxExtendedColors(
            miniPlayerBackground = FsxColors.AmoledBackground,
            miniPlayerBorder     = FsxColors.AmoledSurface,
        )
    else FsxExtendedColors()

    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context as? Activity ?: return@SideEffect
            WindowCompat.getInsetsController(activity.window, view).apply {
                isAppearanceLightStatusBars     = !isDark
                isAppearanceLightNavigationBars = !isDark
            }
        }
    }

    CompositionLocalProvider(
        LocalFsxColors provides ext,
        LocalFsxMotion provides FsxMotionConfig(
            reducedMotion = reducedMotion,
            lowPowerRendering = lowPowerRendering,
        ),
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography  = FsxTypography,
            shapes      = FsxMaterialShapes,
            content     = content,
        )
    }
}

object FsxTheme {
    val extendedColors: FsxExtendedColors
        @Composable get() = LocalFsxColors.current
}