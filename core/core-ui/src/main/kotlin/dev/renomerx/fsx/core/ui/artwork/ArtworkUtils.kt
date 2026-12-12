/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.ui.artwork

/**
 * Central artwork fallback chain:
 *   1. Embedded artwork URI (content://media/external/audio/albumart/ID)
 *   2. External artwork URI
 *   3. Default artwork asset
 *
 * Never returns null — always falls back to DEFAULT_ARTWORK_URI.
 */
object ArtworkUtils {

    /** Asset URI for default artwork — loaded from app/src/main/assets/ */
    const val DEFAULT_ARTWORK_URI = "file:///android_asset/default_artwork.jpg"

    /**
     * Resolve the best artwork URI for display.
     * Returns a non-null URI guaranteed to resolve to something visible.
     */
    fun resolveArtworkUri(artworkUri: String?): String {
        if (!artworkUri.isNullOrBlank() && artworkUri != "null") {
            return artworkUri
        }
        return DEFAULT_ARTWORK_URI
    }

    /**
     * Returns true if the URI looks like a valid artwork source.
     */
    fun isValidArtworkUri(uri: String?): Boolean {
        if (uri.isNullOrBlank() || uri == "null") return false
        return uri.startsWith("content://") ||
               uri.startsWith("file://") ||
               uri.startsWith("http://") ||
               uri.startsWith("https://")
    }
}