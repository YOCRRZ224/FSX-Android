/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.ui.artwork

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import dev.renomerx.fsx.core.ui.theme.FsxColors

/**
 * FSX artwork image with guaranteed fallback to default_artwork.jpg.
 *
 * Fallback chain:
 *   artworkUri (primary) → DEFAULT_ARTWORK_URI (fallback)
 *
 * Never shows a blank/empty area — always shows something.
 */
@Composable
fun ArtworkImage(
    artworkUri         : String?,
    contentDescription : String?,
    modifier           : Modifier      = Modifier,
    contentScale       : ContentScale  = ContentScale.Crop,
) {
    val primaryUri  = ArtworkUtils.resolveArtworkUri(artworkUri)
    val fallbackUri = ArtworkUtils.DEFAULT_ARTWORK_URI

    Box(modifier = modifier.background(FsxColors.CardSurface)) {
        AsyncImage(
            model = primaryUri,
            contentDescription = contentDescription,
            modifier           = modifier,
            contentScale       = contentScale,
            onError            = null, // Coil handles fallback via error placeholder
            error              = rememberAsyncImagePainter(
                model = fallbackUri
            ),
            fallback           = rememberAsyncImagePainter(
                model = fallbackUri
            ),
        )
    }
}

/**
 * Simpler version that just returns the resolved URI for use with AsyncImage directly.
 */
fun resolveArtwork(artworkUri: String?): Any {
    return if (ArtworkUtils.isValidArtworkUri(artworkUri)) artworkUri!!
    else ArtworkUtils.DEFAULT_ARTWORK_URI
}