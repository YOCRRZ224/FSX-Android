/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Track resolution interface.
 *
 * The original FSX uses SpotiDown to resolve Spotify links to downloadable
 * MP3s. This interface abstracts that concept into a lawful, pluggable
 * provider that can resolve external links to track metadata and optionally
 * provide download capability through lawful mechanisms.
 *
 * IMPORTANT: Implementations MUST NOT circumvent DRM, violate Terms of Service,
 * use private APIs, bypass CAPTCHA/anti-bot measures, or steal credentials.
 */

package dev.renomerx.fsx.core.provider

import dev.renomerx.fsx.core.common.result.FsxResult

data class ResolvedTrack(
    val title: String,
    val artist: String,
    val album: String?,
    val artworkUrl: String?,
    val duration: Long?,
    val sourceUrl: String?,         // Only if lawfully obtainable
    val isDownloadable: Boolean,
    val sourceId: String?,          // External service track ID
)

interface TrackResolver {
    val name: String
    val isAvailable: Boolean
    val supportedLinkPatterns: List<Regex>

    suspend fun resolveLink(url: String): FsxResult<List<ResolvedTrack>>
    suspend fun resolveTrack(title: String, artist: String): FsxResult<ResolvedTrack>
}