/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.feature.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.palette.graphics.Palette
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.renomerx.fsx.core.ui.artwork.ArtworkUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class ArtworkColors(
    val dominant    : Color = Color(0xFF1A1A1A),
    val vibrant     : Color = Color(0xFF2A2A2A),
    val darkVibrant : Color = Color(0xFF0D0D0D),
    val muted       : Color = Color(0xFF1A1A1A),
    val onColor     : Color = Color.White,
) {
    val backgroundGradientTop: Color    get() = darkVibrant.copy(alpha = 0.95f)
    val backgroundGradientBottom: Color get() = Color(0xFF080808)
    val visualizerTint: Color           get() = vibrant.copy(alpha = 0.9f)
    val ambientGlow: Color              get() = dominant.copy(alpha = 0.4f)
}

@Singleton
class ArtworkColorExtractor @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val cache = mutableMapOf<String, ArtworkColors>()

    suspend fun extractColors(artworkUri: String?): ArtworkColors =
        withContext(Dispatchers.IO) {
            val key = artworkUri ?: "default"
            cache[key]?.let { return@withContext it }

            val resolvedUri = ArtworkUtils.resolveArtworkUri(artworkUri)
            val colors      = try {
                val request = ImageRequest.Builder(context)
                    .data(resolvedUri)
                    .size(64, 64)  // Small sample — fast
                    .allowHardware(false)
                    .build()
                val result = context.imageLoader.execute(request)
                val bitmap = (result as? SuccessResult)
                    ?.image
                    ?.let { (it as? BitmapDrawable)?.bitmap }

                if (bitmap != null) extractFromBitmap(bitmap)
                else defaultColors()
            } catch (e: Exception) {
                defaultColors()
            }

            cache[key] = colors
            colors
        }

    private fun extractFromBitmap(bitmap: Bitmap): ArtworkColors {
        val palette  = Palette.from(bitmap).generate()
        val fallback = Color(0xFF1A1A1A).toArgb()

        val dominant    = Color(palette.getDominantColor(fallback))
        val vibrant     = Color(palette.getVibrantColor(
            palette.getDarkVibrantColor(fallback)
        ))
        val darkVibrant = Color(palette.getDarkVibrantColor(fallback))
        val muted       = Color(palette.getMutedColor(fallback))

        // Ensure the vibrant color is dark enough for backgrounds
        val bgColor = darkVibrant.copy(
            red   = darkVibrant.red   * 0.5f,
            green = darkVibrant.green * 0.5f,
            blue  = darkVibrant.blue  * 0.5f,
        )

        return ArtworkColors(
            dominant    = dominant,
            vibrant     = vibrant,
            darkVibrant = bgColor,
            muted       = muted,
        )
    }

    private fun defaultColors() = ArtworkColors()

    fun clearCache() { cache.clear() }
}