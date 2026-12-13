/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.provider

data class RemoteTrack(
    val id          : String,
    val title       : String,
    val artist      : String,
    val album       : String?,
    val albumArtist : String?,
    val artworkUrl  : String?,
    val duration    : Long?,
    val year        : Int?,
    val genre       : String?,
    val isrc        : String?,
    val externalUrl : String?,
    val provider    : ProviderType,
    val canStream   : Boolean,
    val canDownload : Boolean,
    val streamUrl   : String?,
    val downloadUrl : String?,
    val quality     : AudioQuality,
    val fileFormat  : String?,
    val attribution : String,
    val score       : Float = 0f,
    val trackNumber : Int? = null,
    val explicit    : Boolean = false,
    val matchConfidence: MatchConfidence = MatchConfidence.UNVERIFIED,
)

enum class ProviderType {
    SPOTIFY,
    JAMENDO,
    SPOTIDOWN,
    SOUNDCLOUD,
    LOCAL,
    UNKNOWN,
}

enum class AudioQuality {
    LOW, MEDIUM, HIGH, LOSSLESS, UNKNOWN,
}

data class RemoteSearchResults(
    val tracks    : List<RemoteTrack>  = emptyList(),
    val albums    : List<RemoteAlbum>  = emptyList(),
    val artists   : List<RemoteArtist> = emptyList(),
    val provider  : ProviderType,
    val query     : String,
    val hasMore   : Boolean = false,
    val nextOffset: Int     = 0,
)

data class RemoteAlbum(
    val id         : String,
    val name       : String,
    val artist     : String,
    val artworkUrl : String?,
    val year       : Int?,
    val trackCount : Int?,
    val provider   : ProviderType,
    val externalUrl: String?,
)

data class RemoteArtist(
    val id         : String,
    val name       : String,
    val artworkUrl : String?,
    val provider   : ProviderType,
    val externalUrl: String?,
)
