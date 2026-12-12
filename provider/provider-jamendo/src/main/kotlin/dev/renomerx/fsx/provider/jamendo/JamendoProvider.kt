/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Jamendo Provider â€” lawful open music streaming and download.
 *
 * Jamendo API: https://developer.jamendo.com/v3.0
 *
 * LEGAL BASIS:
 *   Jamendo hosts Creative Commons licensed music.
 *   The official API provides:
 *     - /tracks endpoint with audiodownload field (direct MP3 download)
 *     - /tracks with audiodownload_allowed flag per track
 *     - stream URL via audio field
 *   Downloads are only offered when audiodownload_allowed == 1.
 *   Attribution to artist and Jamendo is required (included in RemoteTrack.attribution).
 *
 * API KEY: Jamendo requires a free client_id.
 *   Register at: https://devportal.jamendo.com/
 *   Default demo client_id "b6747d04" is for testing only.
 */
package dev.renomerx.fsx.provider.jamendo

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
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class JamendoProvider @Inject constructor() : MusicProvider {

    override val providerType    = ProviderType.JAMENDO
    override val displayName     = "Jamendo"
    override val isConfigured    = true
    override val supportsSearch  = true
    override val supportsStream  = true
    override val supportsDownload = true

    companion object {
        // Jamendo free demo client_id â€” replace with your own from devportal.jamendo.com
        private const val CLIENT_ID  = "b6747d04"
        private const val BASE_URL   = "https://api.jamendo.com/v3.0"
        private const val ATTRIBUTION = "Music provided by Jamendo (jamendo.com) under Creative Commons license."
    }

    private val client = HttpClient(OkHttp) {
        install(io.ktor.client.plugins.HttpTimeout) {
            requestTimeoutMillis = 10_000
            connectTimeoutMillis = 5_000
        }
        install(ContentNegotiation) {
            json(Json { ignoreUnknownKeys = true; isLenient = true })
        }
        defaultRequest { url(BASE_URL) }
    }

    override suspend fun search(query: String, offset: Int, limit: Int): FsxResult<RemoteSearchResults> =
        runCatchingFsx {
            Timber.d("Jamendo search: '$query' offset=$offset limit=$limit")

            val response: JamendoTracksResponse = client.get("/tracks") {
                parameter("client_id",          CLIENT_ID)
                parameter("format",             "jsonpretty")
                parameter("search",             query)
                parameter("include",            "musicinfo")
                parameter("imagesize",          "500")
                parameter("audioformat",        "mp32")
                parameter("limit",              limit)
                parameter("offset",             offset)
                parameter("order",              "relevance")
            }.body()

            val tracks = response.results.map { it.toRemoteTrack() }

            Timber.d("Jamendo: found ${tracks.size} tracks")

            RemoteSearchResults(
                tracks    = tracks,
                provider  = ProviderType.JAMENDO,
                query     = query,
                hasMore   = tracks.size == limit,
                nextOffset = offset + limit,
            )
        }

    override suspend fun resolveTrack(trackId: String): FsxResult<RemoteTrack> =
        runCatchingFsx {
            val response: JamendoTracksResponse = client.get("/tracks") {
                parameter("client_id", CLIENT_ID)
                parameter("id",        trackId)
                parameter("format",    "jsonpretty")
                parameter("include",   "musicinfo")
                parameter("imagesize", "500")
                parameter("audioformat", "mp32")
            }.body()

            response.results.first().toRemoteTrack()
        }

    override suspend fun getStreamUrl(trackId: String): FsxResult<String> =
        runCatchingFsx {
            val response: JamendoTracksResponse = client.get("/tracks") {
                parameter("client_id",   CLIENT_ID)
                parameter("id",          trackId)
                parameter("format",      "jsonpretty")
                parameter("audioformat", "mp32")
            }.body()

            val track = response.results.firstOrNull()
                ?: throw IllegalArgumentException("Track $trackId not found")

            track.audio.ifBlank { throw IllegalStateException("No stream URL for $trackId") }
        }

    override suspend fun getDownloadUrl(trackId: String): FsxResult<String> =
        runCatchingFsx {
            val response: JamendoTracksResponse = client.get("/tracks") {
                parameter("client_id",   CLIENT_ID)
                parameter("id",          trackId)
                parameter("format",      "jsonpretty")
                parameter("audioformat", "mp32")
            }.body()

            val track = response.results.firstOrNull()
                ?: throw IllegalArgumentException("Track $trackId not found")

            if (track.audiodownload_allowed != 1) {
                throw IllegalStateException("Download not permitted for track $trackId by Jamendo API")
            }

            track.audiodownload.ifBlank { throw IllegalStateException("No download URL for $trackId") }
        }

    private fun JamendoTrack.toRemoteTrack() = RemoteTrack(
        id             = id,
        title          = name,
        artist         = artist_name,
        album          = album_name,
        albumArtist    = artist_name,
        artworkUrl     = image.ifBlank { null },
        duration       = duration?.let { it * 1000L },
        year           = releasedate?.take(4)?.toIntOrNull(),
        genre          = musicinfo?.tags?.genres?.firstOrNull(),
        isrc           = null,
        externalUrl    = shareurl.ifBlank { null },
        provider       = ProviderType.JAMENDO,
        canStream      = audio.isNotBlank(),
        canDownload    = audiodownload_allowed == 1 && audiodownload.isNotBlank(),
        streamUrl      = audio.ifBlank { null },
        downloadUrl    = if (audiodownload_allowed == 1) audiodownload.ifBlank { null } else null,
        quality        = AudioQuality.MEDIUM,
        fileFormat     = "mp3",
        attribution    = "\"$name\" by $artist_name â€” $ATTRIBUTION",
    )
}

// â”€â”€ Jamendo API response models â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

@Serializable
data class JamendoTracksResponse(
    val headers: JamendoHeaders = JamendoHeaders(),
    val results: List<JamendoTrack> = emptyList(),
)

@Serializable
data class JamendoHeaders(
    val status: String = "",
    val code  : Int    = 0,
    val results_count: Int = 0,
)

@Serializable
data class JamendoTrack(
    val id                  : String  = "",
    val name                : String  = "",
    val duration            : Int?    = null,
    val artist_id           : String  = "",
    val artist_name         : String  = "",
    val album_id            : String  = "",
    val album_name          : String  = "",
    val releasedate         : String? = null,
    val album_image         : String  = "",
    val image               : String  = "",
    val audio               : String  = "",
    val audiodownload       : String  = "",
    val audiodownload_allowed: Int    = 0,  // 1 = allowed, 0 = not allowed
    val shareurl            : String  = "",
    val musicinfo           : JamendoMusicInfo? = null,
)

@Serializable
data class JamendoMusicInfo(
    val tags: JamendoTags = JamendoTags(),
)

@Serializable
data class JamendoTags(
    val genres : List<String> = emptyList(),
    val vartags: List<String> = emptyList(),
)