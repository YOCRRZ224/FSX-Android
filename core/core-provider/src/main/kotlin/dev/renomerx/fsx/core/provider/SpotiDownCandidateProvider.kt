/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * SpotiDown Optional Candidate Provider Boundary.
 *
 * Legacy FSX versions resolved Spotify track links through spotidown.app website endpoints.
 * Because spotidown.app does not publish an authorized public API with stable contracts or
 * terms permitting automated client redistribution, this boundary remains DISABLED by default
 * behind [SpotiDownCandidateConfig.enabled] and [SpotiDownGateway].
 *
 * No unofficial HTML scraping, CAPTCHA bypassing, DRM circumvention, or hardcoded website
 * endpoints exist in this adapter.
 */
package dev.renomerx.fsx.core.provider

import dev.renomerx.fsx.core.common.result.ErrorCode
import dev.renomerx.fsx.core.common.result.FsxResult

data class SpotiDownCandidateConfig(
    val enabled: Boolean = false,
    val authorizedEndpointBaseUrl: String? = null,
    val authorizationNotice: String =
        "SpotiDown is an optional candidate provider and remains disabled until an authorized integration contract is configured.",
) {
    val hasValidEndpoint: Boolean
        get() = !authorizedEndpointBaseUrl.isNullOrBlank() &&
            authorizedEndpointBaseUrl.startsWith("https://", ignoreCase = true)
}

/**
 * Abstraction representing a future authorized backend/gateway for SpotiDown resolution.
 * Implementations are tested in isolation with mock gateways or authorized fixtures.
 */
interface SpotiDownGateway {
    suspend fun resolveSpotifyTrackUrl(spotifyUrlOrId: String): FsxResult<RemoteTrack>
    suspend fun fetchDownloadUrl(trackId: String): FsxResult<String>
}

class SpotiDownCandidateProvider(
    private val config: SpotiDownCandidateConfig = SpotiDownCandidateConfig(),
    private val gateway: SpotiDownGateway? = null,
) : AudioSourceProvider {

    override val providerType: ProviderType = ProviderType.SPOTIDOWN
    override val displayName: String = "SpotiDown (Candidate)"
    override val supportsSearch: Boolean = false
    override val supportsStream: Boolean = false
    override val supportsDownload: Boolean = true

    override val capabilities = ProviderCapabilities(
        capabilities = setOf(
            ProviderCapability.LINK_RESOLUTION,
            ProviderCapability.DOWNLOAD,
        ),
        requiresAuthentication = false,
        requiresUserAuthorization = true,
        notes = "Optional candidate boundary. Disabled unless explicitly enabled with an authorized HTTPS gateway.",
    )

    override val isConfigured: Boolean
        get() = config.enabled && config.hasValidEndpoint && gateway != null

    override suspend fun availability(): ProviderAvailability {
        if (!config.enabled) {
            return ProviderAvailability.FeatureFlaggedOff(
                flagName = "SPOTIDOWN_CANDIDATE",
                reason = config.authorizationNotice,
            )
        }
        if (!config.hasValidEndpoint || gateway == null) {
            return ProviderAvailability.Unconfigured(
                "SpotiDown candidate enabled without a verified HTTPS gateway contract.",
            )
        }
        return ProviderAvailability.Available
    }

    override suspend fun search(
        query: String,
        offset: Int,
        limit: Int,
    ): FsxResult<RemoteSearchResults> = FsxResult.Error(
        message = "SpotiDown resolves Spotify track links rather than free-text searches.",
        code = ErrorCode.UNSUPPORTED_TRACK,
    )

    override suspend fun resolveIdentifier(identifier: ExternalTrackIdentifier): FsxResult<RemoteTrack> {
        val currentAvailability = availability()
        if (!currentAvailability.isUsable) {
            return FsxResult.Error(
                message = availabilityMessage(currentAvailability),
                code = ErrorCode.PROVIDER_UNAVAILABLE,
            )
        }
        return when (identifier) {
            is ExternalTrackIdentifier.SpotifyTrack -> {
                val resolved = gateway!!.resolveSpotifyTrackUrl(identifier.rawUrl)
                validateTrackResult(resolved)
            }
            else -> FsxResult.Error(
                message = "SpotiDown candidate only accepts Spotify track links or URIs.",
                code = ErrorCode.UNSUPPORTED_TRACK,
            )
        }
    }

    override suspend fun resolveTrack(trackId: String): FsxResult<RemoteTrack> {
        val currentAvailability = availability()
        if (!currentAvailability.isUsable) {
            return FsxResult.Error(
                message = availabilityMessage(currentAvailability),
                code = ErrorCode.PROVIDER_UNAVAILABLE,
            )
        }
        val cleanId = trackId.trim()
        if (cleanId.isEmpty()) {
            return FsxResult.Error("Track ID is blank", code = ErrorCode.INVALID_FORMAT)
        }
        return validateTrackResult(gateway!!.resolveSpotifyTrackUrl(cleanId))
    }

    override suspend fun getStreamUrl(trackId: String): FsxResult<String> =
        FsxResult.Error(
            message = "SpotiDown candidate does not expose direct streaming.",
            code = ErrorCode.UNSUPPORTED_TRACK,
        )

    override suspend fun getDownloadUrl(trackId: String): FsxResult<String> {
        val currentAvailability = availability()
        if (!currentAvailability.isUsable) {
            return FsxResult.Error(
                message = availabilityMessage(currentAvailability),
                code = ErrorCode.PROVIDER_UNAVAILABLE,
            )
        }
        return when (val result = gateway!!.fetchDownloadUrl(trackId)) {
            is FsxResult.Success -> {
                val url = result.data.trim()
                if (!url.startsWith("https://", ignoreCase = true)) {
                    FsxResult.Error(
                        message = "Rejected non-HTTPS download URL from SpotiDown gateway.",
                        code = ErrorCode.INVALID_URL,
                    )
                } else {
                    FsxResult.Success(url)
                }
            }
            is FsxResult.Error -> result
            is FsxResult.Loading -> FsxResult.Error("Gateway busy", code = ErrorCode.PROVIDER_UNAVAILABLE)
        }
    }

    private fun validateTrackResult(result: FsxResult<RemoteTrack>): FsxResult<RemoteTrack> {
        return when (result) {
            is FsxResult.Success -> {
                val track = result.data
                val dl = track.downloadUrl
                if (dl != null && !dl.startsWith("https://", ignoreCase = true)) {
                    FsxResult.Error(
                        message = "Rejected insecure non-HTTPS download URL from gateway.",
                        code = ErrorCode.INVALID_URL,
                    )
                } else {
                    FsxResult.Success(track.copy(provider = ProviderType.SPOTIDOWN))
                }
            }
            is FsxResult.Error -> result
            is FsxResult.Loading -> FsxResult.Error("Resolution pending", code = ErrorCode.PROVIDER_UNAVAILABLE)
        }
    }

    private fun availabilityMessage(availability: ProviderAvailability): String = when (availability) {
        is ProviderAvailability.FeatureFlaggedOff -> availability.reason
        is ProviderAvailability.Unconfigured -> availability.reason
        is ProviderAvailability.Disabled -> availability.reason
        is ProviderAvailability.RateLimited -> availability.reason
        is ProviderAvailability.Unavailable -> availability.reason
        ProviderAvailability.Available -> ""
    }
}
