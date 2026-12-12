/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.provider

import dev.renomerx.fsx.core.common.result.FsxResult

/**
 * Base interface for all music providers.
 * Each provider declares its capabilities honestly.
 */
interface MusicProvider {
    val providerType  : ProviderType
    val displayName   : String
    val isConfigured  : Boolean        // has API key / is initialized
    val supportsSearch: Boolean
    val supportsStream: Boolean        // can provide stream URLs
    val supportsDownload: Boolean      // can provide download URLs

    suspend fun search(
        query : String,
        offset: Int = 0,
        limit : Int = 20,
    ): FsxResult<RemoteSearchResults>

    /** Resolve full track details including stream/download URLs */
    suspend fun resolveTrack(trackId: String): FsxResult<RemoteTrack>

    /** Get stream URL for a track (only if supportsStream) */
    suspend fun getStreamUrl(trackId: String): FsxResult<String>

    /** Get download URL for a track (only if supportsDownload AND track.canDownload) */
    suspend fun getDownloadUrl(trackId: String): FsxResult<String>
}