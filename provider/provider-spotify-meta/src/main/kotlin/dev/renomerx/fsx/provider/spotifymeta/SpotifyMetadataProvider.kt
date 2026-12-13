/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Spotify Metadata Provider — METADATA AND LINK IDENTIFICATION ONLY.
 *
 * SECURITY & LEGAL NOTICE:
 *   - No OAuth client_secret is embedded in source code or APKs.
 *   - Spotify track URLs (open.spotify.com/track/<id> or spotify:track:<id>) are
 *     identified via Spotify's official public oEmbed endpoint when no authenticated
 *     API token is supplied, OR via official Web API when an authorized access token
 *     (e.g. PKCE user auth / backend broker) is injected.
 *   - canStream = false, canDownload = false, streamUrl = null, downloadUrl = null ALWAYS.
 */
package dev.renomerx.fsx.provider.spotifymeta

import dev.renomerx.fsx.core.common.result.ErrorCode
import dev.renomerx.fsx.core.common.result.FsxResult
import dev.renomerx.fsx.core.common.result.runCatchingFsx
import dev.renomerx.fsx.core.provider.AudioQuality
import dev.renomerx.fsx.core.provider.AudioSourceProvider
import dev.renomerx.fsx.core.provider.ExternalTrackIdentifier
import dev.renomerx.fsx.core.provider.ProviderAvailability
import dev.renomerx.fsx.core.provider.ProviderCapabilities
import dev.renomerx.fsx.core.provider.ProviderCapability
import dev.renomerx.fsx.core.provider.ProviderType
import dev.renomerx.fsx.core.provider.RemoteAlbum
import dev.renomerx.fsx.core.provider.RemoteArtist
import dev.renomerx.fsx.core.provider.RemoteSearchResults
import dev.renomerx.fsx.core.provider.RemoteTrack
import dev.renomerx.fsx.core.provider.SpotifyLinkParser
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.io.Closeable
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Runtime authorization config for Spotify Web API catalog search.
 * Public-client flows (PKCE or backend token broker) should supply [accessTokenProvider]
 * rather than embedding an OAuth client secret inside a distributable APK.
 */
data class SpotifyAuthConfig(
    val accessTokenProvider: (suspend () -> String?)? = null,
)

@Singleton
class SpotifyMetadataProvider internal constructor(
    private val authConfig: SpotifyAuthConfig,
    private val client: HttpClient,
) : AudioSourceProvider, Closeable {

    @Inject
    constructor() : this(
        authConfig = SpotifyAuthConfig(),
        client = createDefaultClient(),
    )

    override val providerType     = ProviderType.SPOTIFY
    override val displayName      = "Spotify"
    override val supportsSearch: Boolean get() = hasWebApiTokenProvider
    override val supportsStream   = false // NEVER — Spotify ToS
    override val supportsDownload = false // NEVER — Spotify ToS

    private val hasWebApiTokenProvider: Boolean
        get() = authConfig.accessTokenProvider != null

    // Public Spotify oEmbed track link identification works without secrets,
    // while Web API search requires an authorized runtime token.
    override val isConfigured: Boolean = true

    override val capabilities: ProviderCapabilities
        get() = ProviderCapabilities(
            capabilities = buildSet {
                add(ProviderCapability.LINK_RESOLUTION)
                add(ProviderCapability.METADATA_ENRICHMENT)
                if (hasWebApiTokenProvider) {
                    add(ProviderCapability.SEARCH_TRACKS)
                    add(ProviderCapability.SEARCH_ALBUMS)
                    add(ProviderCapability.SEARCH_ARTISTS)
                    add(ProviderCapability.ISRC_LOOKUP)
                }
            },
            requiresAuthentication = hasWebApiTokenProvider,
            requiresUserAuthorization = false,
            notes = "Public oEmbed identifies Spotify track links without secrets; search/ISRC requires authorized Web API token.",
        )

    companion object {
        private fun createDefaultClient(): HttpClient = HttpClient(OkHttp) {
            install(HttpTimeout) {
                requestTimeoutMillis = 12_000
                connectTimeoutMillis = 6_000
                socketTimeoutMillis = 12_000
            }
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true; isLenient = true })
            }
        }
    }

    override suspend fun availability(): ProviderAvailability {
        return ProviderAvailability.Available
    }

    override suspend fun search(query: String, offset: Int, limit: Int): FsxResult<RemoteSearchResults> {
        val parsed = SpotifyLinkParser.parse(query)
        if (parsed is ExternalTrackIdentifier.SpotifyTrack) {
            return when (val single = resolveIdentifier(parsed)) {
                is FsxResult.Success -> FsxResult.Success(
                    RemoteSearchResults(
                        tracks = listOf(single.data),
                        provider = ProviderType.SPOTIFY,
                        query = query,
                    )
                )
                is FsxResult.Error -> single
                is FsxResult.Loading -> FsxResult.Loading
            }
        }

        val token = authConfig.accessTokenProvider?.invoke()?.takeIf { it.isNotBlank() }
        if (token == null) {
            Timber.d("Spotify Web API token absent; paste a Spotify track link for metadata identification")
            return FsxResult.Error(
                message = "Spotify catalog search requires a configured authorized token. Paste a Spotify track link instead.",
                code = ErrorCode.UNAUTHORIZED,
            )
        }

        return safeCall {
            val httpResp = client.get("https://api.spotify.com/v1/search") {
                header("Authorization", "Bearer $token")
                parameter("q",      query)
                parameter("type",   "track,album,artist")
                parameter("limit",  limit.coerceIn(1, 50))
                parameter("offset", offset.coerceAtLeast(0))
            }
            if (!httpResp.status.isSuccess()) {
                val err = when (httpResp.status) {
                    HttpStatusCode.Unauthorized -> ErrorCode.UNAUTHORIZED
                    HttpStatusCode.TooManyRequests -> ErrorCode.RATE_LIMITED
                    else -> ErrorCode.PROVIDER_UNAVAILABLE
                }
                throw SpotifyApiException("Spotify search HTTP ${httpResp.status.value}", err)
            }
            val response: SpotifySearchResponse = httpResp.body()
            val tracks = response.tracks?.items?.map { it.toRemoteTrack() } ?: emptyList()
            val albums = response.albums?.items?.map { it.toRemoteAlbum() } ?: emptyList()
            val artists = response.artists?.items?.map { it.toRemoteArtist() } ?: emptyList()

            RemoteSearchResults(
                tracks     = tracks,
                albums     = albums,
                artists    = artists,
                provider   = ProviderType.SPOTIFY,
                query      = query,
                hasMore    = (response.tracks?.next != null),
                nextOffset = offset + limit,
            )
        }
    }

    override suspend fun resolveIdentifier(identifier: ExternalTrackIdentifier): FsxResult<RemoteTrack> {
        return when (identifier) {
            is ExternalTrackIdentifier.SpotifyTrack -> resolveTrack(identifier.trackId)
            else -> FsxResult.Error(
                message = "Spotify metadata provider supports Spotify track URLs/IDs.",
                code = ErrorCode.UNSUPPORTED_TRACK,
            )
        }
    }

    override suspend fun resolveTrack(trackId: String): FsxResult<RemoteTrack> {
        val cleanId = when (val parsed = SpotifyLinkParser.parse(trackId)) {
            is ExternalTrackIdentifier.SpotifyTrack -> parsed.trackId
            else -> trackId.trim()
        }
        if (cleanId.isEmpty()) {
            return FsxResult.Error("Spotify track ID is blank", code = ErrorCode.INVALID_FORMAT)
        }

        val token = authConfig.accessTokenProvider?.invoke()?.takeIf { it.isNotBlank() }
        if (token != null) {
            val apiResult = safeCall {
                val httpResp = client.get("https://api.spotify.com/v1/tracks/$cleanId") {
                    header("Authorization", "Bearer $token")
                }
                if (!httpResp.status.isSuccess()) {
                    throw SpotifyApiException(
                        "Spotify track lookup failed (${httpResp.status.value})",
                        if (httpResp.status == HttpStatusCode.NotFound) ErrorCode.FILE_NOT_FOUND else ErrorCode.PROVIDER_UNAVAILABLE,
                    )
                }
                httpResp.body<SpotifyTrack>().toRemoteTrack()
            }
            if (apiResult is FsxResult.Success) return apiResult
        }

        // Public Spotify oEmbed endpoint — zero secrets required, lawful track identification
        return safeCall {
            val canonicalUrl = "https://open.spotify.com/track/$cleanId"
            val httpResp = client.get("https://open.spotify.com/oembed") {
                parameter("url", canonicalUrl)
            }
            if (!httpResp.status.isSuccess()) {
                val code = when (httpResp.status) {
                    HttpStatusCode.NotFound -> ErrorCode.FILE_NOT_FOUND
                    HttpStatusCode.TooManyRequests -> ErrorCode.RATE_LIMITED
                    else -> ErrorCode.PROVIDER_UNAVAILABLE
                }
                throw SpotifyApiException("Spotify oEmbed HTTP ${httpResp.status.value}", code)
            }
            val oembed: SpotifyOEmbedResponse = httpResp.body()
            val (parsedTitle, parsedArtist) = parseOEmbedTitle(oembed.title)
            RemoteTrack(
                id          = cleanId,
                title       = parsedTitle,
                artist      = parsedArtist,
                album       = null,
                albumArtist = null,
                artworkUrl  = oembed.thumbnail_url?.takeIf { it.startsWith("https://") },
                duration    = null,
                year        = null,
                genre       = null,
                isrc        = null,
                externalUrl = canonicalUrl,
                provider    = ProviderType.SPOTIFY,
                canStream   = false,
                canDownload = false,
                streamUrl   = null,
                downloadUrl = null,
                quality     = AudioQuality.UNKNOWN,
                fileFormat  = null,
                attribution = "\"$parsedTitle\" — Identified via Spotify metadata",
            )
        }
    }

    override suspend fun getStreamUrl(trackId: String): FsxResult<String> =
        FsxResult.Error(
            "Spotify does not permit streaming through third-party apps. Open in Spotify instead.",
            code = ErrorCode.UNSUPPORTED_TRACK,
        )

    override suspend fun getDownloadUrl(trackId: String): FsxResult<String> =
        FsxResult.Error(
            "Spotify does not permit downloading audio content.",
            code = ErrorCode.UNSUPPORTED_TRACK,
        )

    private suspend fun <T> safeCall(block: suspend () -> T): FsxResult<T> {
        return try {
            FsxResult.Success(block())
        } catch (e: SpotifyApiException) {
            FsxResult.Error(message = e.message ?: "Spotify API error", cause = e, code = e.code)
        } catch (e: Exception) {
            runCatchingFsx { throw e }
        }
    }

    private fun parseOEmbedTitle(raw: String): Pair<String, String> {
        val clean = raw.trim().ifBlank { "Unknown Track" }
        // Spotify oEmbed typically returns "Title" (or occasionally "Title - Artist" / "Title · Artist")
        val sep = when {
            " · " in clean -> " · "
            " - " in clean -> " - "
            else -> null
        }
        return if (sep != null) {
            val parts = clean.split(sep, limit = 2)
            parts[0].trim() to parts.getOrNull(1)?.trim().orEmpty().ifBlank { "Spotify Artist" }
        } else {
            clean to "Spotify Artist"
        }
    }

    private fun SpotifyTrack.toRemoteTrack() = RemoteTrack(
        id          = id,
        title       = name,
        artist      = artists.joinToString(", ") { it.name },
        album       = album?.name,
        albumArtist = album?.artists?.firstOrNull()?.name,
        artworkUrl  = album?.images?.maxByOrNull { it.width ?: 0 }?.url,
        duration    = duration_ms,
        year        = album?.release_date?.take(4)?.toIntOrNull(),
        genre       = null,
        isrc        = external_ids?.isrc,
        externalUrl = external_urls?.spotify,
        provider    = ProviderType.SPOTIFY,
        canStream   = false,   // NEVER
        canDownload = false,   // NEVER
        streamUrl   = null,    // NEVER
        downloadUrl = null,    // NEVER
        quality     = AudioQuality.UNKNOWN,
        fileFormat  = null,
        attribution = "\"$name\" by ${artists.joinToString { it.name }} — Available on Spotify",
    )

    private fun SpotifyAlbum.toRemoteAlbum() = RemoteAlbum(
        id          = id,
        name        = name,
        artist      = artists.joinToString(", ") { it.name },
        artworkUrl  = images?.maxByOrNull { it.width ?: 0 }?.url,
        year        = release_date?.take(4)?.toIntOrNull(),
        trackCount  = total_tracks,
        provider    = ProviderType.SPOTIFY,
        externalUrl = external_urls?.spotify,
    )

    private fun SpotifyArtistItem.toRemoteArtist() = RemoteArtist(
        id          = id,
        name        = name,
        artworkUrl  = images?.maxByOrNull { it.width ?: 0 }?.url,
        provider    = ProviderType.SPOTIFY,
        externalUrl = external_urls?.spotify,
    )

    override fun close() {
        client.close()
    }
}

private class SpotifyApiException(
    message: String,
    val code: ErrorCode,
) : Exception(message)

// ── Spotify API models ─────────────────────────────────────────────

@Serializable
data class SpotifyOEmbedResponse(
    val title: String = "",
    val thumbnail_url: String? = null,
    val provider_name: String = "Spotify",
    val type: String = "rich",
)

@Serializable data class SpotifySearchResponse(
    val tracks : SpotifyTrackPage?  = null,
    val albums : SpotifyAlbumPage?  = null,
    val artists: SpotifyArtistPage? = null,
)

@Serializable data class SpotifyTrackPage(val items: List<SpotifyTrack> = emptyList(), val next: String? = null)
@Serializable data class SpotifyAlbumPage(val items: List<SpotifyAlbum> = emptyList(), val next: String? = null)
@Serializable data class SpotifyArtistPage(val items: List<SpotifyArtistItem> = emptyList())

@Serializable data class SpotifyTrack(
    val id           : String = "",
    val name         : String = "",
    val duration_ms  : Long   = 0L,
    val artists      : List<SpotifyArtistSimple> = emptyList(),
    val album        : SpotifyAlbum? = null,
    val external_ids : SpotifyExternalIds? = null,
    val external_urls: SpotifyExternalUrls? = null,
    val preview_url  : String? = null,
)

@Serializable data class SpotifyAlbum(
    val id           : String = "",
    val name         : String = "",
    val release_date : String? = null,
    val total_tracks : Int? = null,
    val images       : List<SpotifyImage>? = null,
    val artists      : List<SpotifyArtistSimple> = emptyList(),
    val external_urls: SpotifyExternalUrls? = null,
)

@Serializable data class SpotifyArtistItem(
    val id           : String = "",
    val name         : String = "",
    val images       : List<SpotifyImage>? = null,
    val external_urls: SpotifyExternalUrls? = null,
)

@Serializable data class SpotifyArtistSimple(val id: String = "", val name: String = "")
@Serializable data class SpotifyImage(val url: String = "", val width: Int? = null, val height: Int? = null)
@Serializable data class SpotifyExternalIds(val isrc: String? = null)
@Serializable data class SpotifyExternalUrls(val spotify: String? = null)
