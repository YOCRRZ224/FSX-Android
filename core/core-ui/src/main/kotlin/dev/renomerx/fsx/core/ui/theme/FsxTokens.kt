/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.dp

object FsxSpacing {
    val Xxs = 4.dp
    val Xs = 8.dp
    val Sm = 12.dp
    val Md = 16.dp
    val Lg = 20.dp
    val Xl = 24.dp
    val Xxl = 32.dp
    val MinTouchTarget = 48.dp
    val MiniPlayerHeight = 64.dp
    val MiniPlayerClearance = 136.dp
}

object FsxShapes {
    val Small = RoundedCornerShape(8.dp)
    val Medium = RoundedCornerShape(12.dp)
    val Large = RoundedCornerShape(16.dp)
    val ExtraLarge = RoundedCornerShape(24.dp)
    val Pill = RoundedCornerShape(50)
}

val FsxMaterialShapes = Shapes(
    extraSmall = FsxShapes.Small,
    small = FsxShapes.Small,
    medium = FsxShapes.Medium,
    large = FsxShapes.Large,
    extraLarge = FsxShapes.ExtraLarge,
)

data class FsxMotionConfig(
    val reducedMotion: Boolean = false,
    val lowPowerRendering: Boolean = false,
)

val LocalFsxMotion = compositionLocalOf { FsxMotionConfig() }
