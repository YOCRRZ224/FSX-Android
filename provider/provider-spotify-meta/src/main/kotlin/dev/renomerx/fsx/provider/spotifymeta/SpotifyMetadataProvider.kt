/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Spotify Metadata Provider — METADATA AND DISCOVERY ONLY.
 *
 * LEGAL NOTICE:
 *   This provider uses the official Spotify Web API (api.spotify.com)
 *   for catalog search and metadata resolution ONLY.
 *
 *   Spotify ToS explicitly PROHIBITS:
 *     - Downloading or ripping Spotify audio content
 *     - Using unofficial endpoints to obtain audio
 *     - Bypassing Spotify's DRM or stream protection
 *     - Using Spotify metadata to facilitate downloads from other sources
 *
 *   This provider therefore sets:
 *     canStream   = false
 *     canDownload = false
 *     streamUrl   = null
 *     downloadUrl = null
 *
 *   Spotify results show metadata/artwork only.
 *   Actions: "Open in Spotify", "Add to FSX Playlist", "Match on Jamendo"
 *
 * AUTHENTICATION:
 *   Uses Spotify Client Credentials flow (no user login required for search).
 *   Set SPOTIFY_CLIENT_ID and SPOTIFY_CLIENT_SECRET in local.properties.
 *   Without credentials, this provider returns isConfigured=false gracefully.
 */
package dev.renomerx.fsx.provider.spotifymeta

import dev.renomerx.fsx.core.common.result.FsxResult
import dev.renomerx.fsx.core.common.result.runCatchingFsx
import dev.renomerx.fsx.core.provider.AudioQuality
import dev.renomerx.fsx.core.provider.MusicProvider
import dev.renomerx.fsx.core.provider.ProviderType
import dev.renomerx.fsx.core.provider.RemoteAlbum
import dev.renomerx.fsx.core.provider.RemoteArtist
import dev.renomerx.fsx.core.provider.RemoteSearchResults
import dev.renomerx.fsx.core.provider.RemoteTrack
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SpotifyMetadataProvider @Inject constructor() : MusicProvider {

    override val providerType     = ProviderType.SPOTIFY
    override val displayName      = "Spotify"
    override val supportsSearch   = true
    override val supportsStream   = false  // NEVER — Spotify ToS
    override val supportsDownload = false  // NEVER — Spotify ToS

    // Set these in local.properties: spotify.client_id and spotify.client_secret
    // Without credentials, provider is gracefully disabled
    private val clientId     = ""  // Set via BuildConfig in production
    private val clientSecret = ""  // Set via BuildConfig in production

    override val isConfigured = clientId.isNotBlank() && clientSecret.isNotBlank()

    private val client = HttpClient(OkHttp) {
        install(ContentNegotiation) {
            json(Json { ignoreUnknownKeys = true; isLenient = true })
        }
    }

    private var accessToken: String? = null
    private var tokenExpiry: Long    = 0L

    private suspend fun ensureToken(): String {
        val now = System.currentTimeMillis()
        if (accessToken != null && now < tokenExpiry) return accessToken!!

        val response: SpotifyTokenResponse = client.post("https://accounts.spotify.com/api/token") {
            contentType(ContentType.Application.FormUrlEncoded)
            setBody("grant_type=client_credentials&client_id=$clientId&client_secret=$clientSecret")
        }.body()

        accessToken = response.access_token
        tokenExpiry = now + (response.expires_in * 1000L) - 30_000L
        return accessToken!!
    }

    override suspend fun search(query: String, offset: Int, limit: Int): FsxResult<RemoteSearchResults> {
        if (!isConfigured) {
            Timber.w("Spotify not configured — returning empty results")
            return FsxResult.Success(RemoteSearchResults(provider = ProviderType.SPOTIFY, query = query))
        }
        return runCatchingFsx {
            val token = ensureToken()
            val response: SpotifySearchResponse = client.get("https://api.spotify.com/v1/search") {
                header("Authorization", "Bearer $token")
                parameter("q",      query)
                parameter("type",   "track,album,artist")
                parameter("limit",  limit)
                parameter("offset", offset)
            }.body()

            val tracks = response.tracks?.items?.map { it.toRemoteTrack() } ?: emptyList()
            val albums = response.albums?.items?.map { it.toRemoteAlbum() } ?: emptyList()
            val artists = response.artists?.items?.map { it.toRemoteArtist() } ?: emptyList()

            Timber.d("Spotify search '$query': ${tracks.size} tracks, ${albums.size} albums, ${artists.size} artists")

            RemoteSearchResults(
                tracks    = tracks,
                albums    = albums,
                artists   = artists,
                provider  = ProviderType.SPOTIFY,
                query     = query,
                hasMore   = (response.tracks?.next != null),
                nextOffset = offset + limit,
            )
        }
    }

    override suspend fun resolveTrack(trackId: String): FsxResult<RemoteTrack> {
        if (!isConfigured) return FsxResult.Error("Spotify not configured")
        return runCatchingFsx {
            val token = ensureToken()
            val track: SpotifyTrack = client.get("https://api.spotify.com/v1/tracks/$trackId") {
                header("Authorization", "Bearer $token")
            }.body()
            track.toRemoteTrack()
        }
    }

    // THESE ALWAYS RETURN ERROR — Spotify does not permit stream/download via API
    override suspend fun getStreamUrl(trackId: String): FsxResult<String> =
        FsxResult.Error("Spotify does not permit streaming through third-party apps. Open in Spotify app instead.")

    override suspend fun getDownloadUrl(trackId: String): FsxResult<String> =
        FsxResult.Error("Spotify does not permit downloading content. This is prohibited by Spotify Terms of Service.")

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
        id         = id,
        name       = name,
        artist     = artists.joinToString(", ") { it.name },
        artworkUrl = images?.maxByOrNull { it.width ?: 0 }?.url,
        year       = release_date?.take(4)?.toIntOrNull(),
        trackCount = total_tracks,
        provider   = ProviderType.SPOTIFY,
        externalUrl = external_urls?.spotify,
    )

    private fun SpotifyArtistItem.toRemoteArtist() = RemoteArtist(
        id         = id,
        name       = name,
        artworkUrl = images?.maxByOrNull { it.width ?: 0 }?.url,
        provider   = ProviderType.SPOTIFY,
        externalUrl = external_urls?.spotify,
    )
}

// ── Spotify API models ─────────────────────────────────────────────

@Serializable data class SpotifyTokenResponse(
    val access_token: String = "",
    val token_type  : String = "",
    val expires_in  : Int    = 3600,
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