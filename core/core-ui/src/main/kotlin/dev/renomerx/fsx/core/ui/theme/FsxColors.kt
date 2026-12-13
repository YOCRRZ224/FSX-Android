/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * FSX Music Player — Premium monochrome visual identity
 * Inspired by the FSX web application's black/near-black aesthetic
 */

package dev.renomerx.fsx.core.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * FSX's distinctive color palette.
 *
 * The original FSX web app uses a deeply black foundation with
 * monochrome controls and album-art-driven accents. This palette
 * preserves that premium, audiophile-grade visual identity.
 */
object FsxColors {

    // === Foundation ===
    val Black = Color(0xFF000000)
    val NearBlack = Color(0xFF0A0A0A)
    val DarkSurface = Color(0xFF111111)
    val Surface = Color(0xFF141414)
    val ElevatedSurface = Color(0xFF1A1A1A)
    val CardSurface = Color(0xFF1E1E1E)
    val HighSurface = Color(0xFF242424)

    // === Text ===
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFFB3B3B3)
    val TextTertiary = Color(0xFF808080)
    val TextDisabled = Color(0xFF4D4D4D)

    // === Controls ===
    val ControlActive = Color(0xFFFFFFFF)
    val ControlInactive = Color(0xFF666666)
    val ControlDimmed = Color(0xFF404040)

    // === Accent (FSX signature emerald-green + OLED-safe neutrals) ===
    val AccentDefault = Color(0xFFFFFFFF)
    val AccentSecondary = Color(0xFFB3B3B3)
    val EmeraldAccent = Color(0xFF1DB954)
    val EmeraldBright = Color(0xFF1ED760)
    val EmeraldSubtle = Color(0x261DB954)

    // === Semantic ===
    val FavoriteActive = Color(0xFFFF4081)
    val FavoriteInactive = Color(0xFF666666)
    val Error = Color(0xFFCF6679)
    val Success = Color(0xFF81C784)
    val Warning = Color(0xFFFFB74D)

    // === Glass/Overlay ===
    val GlassOverlay = Color(0x33FFFFFF)
    val GlassDark = Color(0x80000000)
    val GlassUltraDark = Color(0xCC000000)
    val Scrim = Color(0xB3000000)

    // === Progress/Slider ===
    val ProgressTrack = Color(0xFF333333)
    val ProgressActive = Color(0xFFFFFFFF)
    val ProgressBuffered = Color(0xFF555555)

    // === Divider ===
    val Divider = Color(0xFF1F1F1F)
    val DividerSubtle = Color(0xFF161616)

    // === Mini Player ===
    val MiniPlayerBackground = Color(0xFF0D0D0D)
    val MiniPlayerBorder = Color(0xFF1A1A1A)

    // === AMOLED Pure ===
    val AmoledBackground = Color(0xFF000000)
    val AmoledSurface = Color(0xFF060606)
    val AmoledElevated = Color(0xFF0C0C0C)
}