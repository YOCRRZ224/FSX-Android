/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Provider interface for lyrics sources.
 *
 * The original FSX uses LRCLIB with exact lookup (artist+title+album+duration)
 * followed by search fallback, preferring synchronized lyrics before plain text.
 * This interface preserves that philosophy while enabling multiple providers.
 */

package dev.renomerx.fsx.core.provider

import dev.renomerx.fsx.core.common.result.FsxResult
import dev.renomerx.fsx.core.model.Lyrics
import dev.renomerx.fsx.core.model.LyricsSource

data class LyricsQuery(
    val title: String,
    val artist: String,
    val album: String?,
    val duration: Long?,  // seconds, as LRCLIB expects
)

interface LyricsProvider {
    val source: LyricsSource
    val name: String
    val isAvailable: Boolean

    /**
     * Attempt exact lookup by metadata.
     * Following FSX's LRCLIB behavior: try exact match first.
     */
    suspend fun fetchExact(query: LyricsQuery): FsxResult<Lyrics>

    /**
     * Fallback search when exact match fails.
     * Following FSX's LRCLIB behavior: search as fallback.
     */
    suspend fun search(query: LyricsQuery): FsxResult<List<Lyrics>>
}