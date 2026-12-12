/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package dev.renomerx.fsx.core.provider

import dev.renomerx.fsx.core.common.result.FsxResult

data class TrackMetadata(
    val title: String?,
    val artist: String?,
    val album: String?,
    val albumArtist: String?,
    val year: Int?,
    val trackNumber: Int?,
    val discNumber: Int?,
    val genre: String?,
    val artworkUrl: String?,
    val duration: Long?,
    val isrc: String?,
)

interface MetadataProvider {
    val name: String
    val isAvailable: Boolean

    suspend fun lookupTrack(title: String, artist: String): FsxResult<TrackMetadata>
    suspend fun lookupAlbum(album: String, artist: String): FsxResult<List<TrackMetadata>>
}