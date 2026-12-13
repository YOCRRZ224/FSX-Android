/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.provider

import dev.renomerx.fsx.core.common.result.ErrorCode
import dev.renomerx.fsx.core.common.result.FsxResult
import java.net.URI

enum class ProviderCapability {
    SEARCH_TRACKS,
    SEARCH_ALBUMS,
    SEARCH_ARTISTS,
    LINK_RESOLUTION,
    STREAM,
    DOWNLOAD,
    METADATA_ENRICHMENT,
    ISRC_LOOKUP,
}

data class ProviderCapabilities(
    val capabilities: Set<ProviderCapability>,
    val requiresAuthentication: Boolean = false,
    val requiresUserAuthorization: Boolean = false,
    val notes: String? = null,
) {
    fun supports(capability: ProviderCapability): Boolean = capability in capabilities
}

sealed interface ProviderAvailability {
    data object Available : ProviderAvailability

    data class Unconfigured(val reason: String) : ProviderAvailability

    data class Disabled(val reason: String) : ProviderAvailability

    data class FeatureFlaggedOff(
        val flagName: String,
        val reason: String,
    ) : ProviderAvailability

    data class RateLimited(
        val retryAfterSeconds: Long,
        val reason: String,
    ) : ProviderAvailability

    data class Unavailable(
        val reason: String,
        val errorCode: ErrorCode = ErrorCode.PROVIDER_UNAVAILABLE,
    ) : ProviderAvailability

    val isUsable: Boolean get() = this is Available
}

data class ProviderHealth(
    val provider: ProviderType,
    val consecutiveFailures: Int = 0,
    val lastFailureAtMs: Long? = null,
    val rateLimitedUntilMs: Long? = null,
    val lastError: String? = null,
)

/**
 * Strongly typed identifier parsed from user queries, shared links, or URIs.
 */
sealed interface ExternalTrackIdentifier {
    data class SpotifyTrack(val trackId: String, val rawUrl: String) : ExternalTrackIdentifier
    data class SpotifyAlbum(val albumId: String, val rawUrl: String) : ExternalTrackIdentifier
    data class SpotifyPlaylist(val playlistId: String, val rawUrl: String) : ExternalTrackIdentifier
    data class Isrc(val code: String) : ExternalTrackIdentifier
    data class DirectAudioUrl(val url: String) : ExternalTrackIdentifier
    data class FreeTextQuery(val query: String) : ExternalTrackIdentifier
}

/**
 * Extended provider contract built on top of [MusicProvider] that exposes
 * explicit capability flags, runtime availability diagnostics, and structured
 * identifier resolution (Spotify links, ISRCs, provider track IDs).
 */
interface AudioSourceProvider : MusicProvider {
    val capabilities: ProviderCapabilities

    suspend fun availability(): ProviderAvailability

    suspend fun resolveIdentifier(identifier: ExternalTrackIdentifier): FsxResult<RemoteTrack> =
        when (identifier) {
            is ExternalTrackIdentifier.SpotifyTrack -> resolveTrack(identifier.trackId)
            else -> FsxResult.Error(
                message = "$displayName cannot directly resolve $identifier",
                code = ErrorCode.UNSUPPORTED_TRACK,
            )
        }
}

/**
 * Parses Spotify links and URIs plus ISRC strings without making network requests.
 */
object SpotifyLinkParser {
    private val SPOTIFY_ID_REGEX = Regex("^[A-Za-z0-9]{22}$")
    private val SPOTIFY_URI_REGEX = Regex("^spotify:(track|album|playlist):([A-Za-z0-9]{22})(?:\\?.*)?$", RegexOption.IGNORE_CASE)
    private val ISRC_REGEX = Regex("^(?:isrc:)?([A-Z]{2}[A-Z0-9]{3}\\d{7})$", RegexOption.IGNORE_CASE)

    fun parse(input: String): ExternalTrackIdentifier? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null

        SPOTIFY_URI_REGEX.matchEntire(trimmed)?.let { match ->
            val kind = match.groupValues[1].lowercase()
            val id = match.groupValues[2]
            return when (kind) {
                "track" -> ExternalTrackIdentifier.SpotifyTrack(id, trimmed)
                "album" -> ExternalTrackIdentifier.SpotifyAlbum(id, trimmed)
                "playlist" -> ExternalTrackIdentifier.SpotifyPlaylist(id, trimmed)
                else -> null
            }
        }

        ISRC_REGEX.matchEntire(trimmed)?.let { match ->
            return ExternalTrackIdentifier.Isrc(match.groupValues[1].uppercase())
        }

        if (trimmed.startsWith("https://", ignoreCase = true) || trimmed.startsWith("http://", ignoreCase = true)) {
            val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
            val host = uri.host?.lowercase() ?: return null
            if (host == "open.spotify.com" || host == "play.spotify.com") {
                val segments = (uri.path ?: "")
                    .split('/')
                    .filter { it.isNotBlank() }
                    .let { parts ->
                        if (parts.firstOrNull()?.startsWith("intl-") == true) parts.drop(1) else parts
                    }
                if (segments.size >= 2) {
                    val kind = segments[0].lowercase()
                    val id = segments[1]
                    if (SPOTIFY_ID_REGEX.matches(id)) {
                        return when (kind) {
                            "track" -> ExternalTrackIdentifier.SpotifyTrack(id, trimmed)
                            "album" -> ExternalTrackIdentifier.SpotifyAlbum(id, trimmed)
                            "playlist" -> ExternalTrackIdentifier.SpotifyPlaylist(id, trimmed)
                            else -> null
                        }
                    }
                }
            }
        }

        return null
    }

    fun parseOrQuery(input: String): ExternalTrackIdentifier {
        return parse(input) ?: ExternalTrackIdentifier.FreeTextQuery(input.trim())
    }
}
