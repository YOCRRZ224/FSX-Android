/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.provider

import dev.renomerx.fsx.core.common.extensions.normalizeForSearch
import dev.renomerx.fsx.core.common.result.ErrorCode
import dev.renomerx.fsx.core.common.result.FsxResult
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

data class CompositeSearchResults(
    val tracks    : List<RemoteTrack>                    = emptyList(),
    val albums    : List<RemoteAlbum>                    = emptyList(),
    val artists   : List<RemoteArtist>                   = emptyList(),
    val byProvider: Map<ProviderType, List<RemoteTrack>> = emptyMap(),
    val providerErrors: Map<ProviderType, FsxResult.Error> = emptyMap(),
)

data class ResolvedLinkResult(
    val identifier: ExternalTrackIdentifier,
    val primaryTrack: RemoteTrack?,
    val authorizedDownloadCandidates: List<TrackMatchResult> = emptyList(),
    val message: String? = null,
)

/**
 * Coordinates multi-provider search, link identification (Spotify track links/URIs),
 * capability-based routing, health tracking, and TrackMatcher deduplication/ranking.
 */
class CompositeTrackResolver(
    val registry: ProviderRegistry,
) {
    constructor(providers: List<MusicProvider>) : this(ProviderRegistry(providers))

    suspend fun search(
        query          : String,
        providerFilter : List<ProviderType> = emptyList(),
    ): CompositeSearchResults = coroutineScope {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@coroutineScope CompositeSearchResults()

        // Check if query is actually a Spotify track URL / URI / ISRC
        when (val parsed = SpotifyLinkParser.parse(trimmed)) {
            is ExternalTrackIdentifier.SpotifyTrack -> {
                val resolved = resolveSpotifyTrack(parsed)
                if (resolved.primaryTrack != null) {
                    val tracks = buildList {
                        add(resolved.primaryTrack)
                        addAll(resolved.authorizedDownloadCandidates.map { it.candidate })
                    }
                    return@coroutineScope CompositeSearchResults(
                        tracks = tracks,
                        byProvider = tracks.groupBy { it.provider },
                    )
                }
            }
            else -> Unit
        }

        val activeProviders = registry.resolveSearchProviders(providerFilter)
        val errors = mutableMapOf<ProviderType, FsxResult.Error>()

        val perProviderResults = activeProviders.map { provider ->
            provider.providerType to async { provider.search(trimmed) }
        }.map { (type, deferred) ->
            when (val r = deferred.await()) {
                is FsxResult.Success -> {
                    registry.reportSuccess(type)
                    r.data
                }
                is FsxResult.Error -> {
                    registry.reportFailure(type, r.code, r.message)
                    errors[type] = r
                    RemoteSearchResults(provider = type, query = trimmed)
                }
                is FsxResult.Loading -> RemoteSearchResults(provider = type, query = trimmed)
            }
        }

        val allTracks  = perProviderResults.flatMap { it.tracks }
        val allAlbums  = perProviderResults.flatMap { it.albums }
        val allArtists = perProviderResults.flatMap { it.artists }

        val dedupedTracks = deduplicateTracks(allTracks)
        val rankedTracks  = rankTracks(trimmed, dedupedTracks)
        val byProvider    = rankedTracks.groupBy { it.provider }

        CompositeSearchResults(
            tracks     = rankedTracks,
            albums     = allAlbums.distinctBy { "${it.provider}:${it.id}" },
            artists    = allArtists.distinctBy { "${it.provider}:${it.id}" },
            byProvider = byProvider,
            providerErrors = errors,
        )
    }

    /**
     * Resolves a Spotify track link/URI via link-capable providers (e.g., SpotifyMetadataProvider)
     * and optionally searches authorized downloadable providers using [TrackMatcher] to find
     * lawful candidates without misidentifying covers or remixes.
     */
    suspend fun resolveSpotifyTrack(
        identifier: ExternalTrackIdentifier.SpotifyTrack,
        findAuthorizedCandidates: Boolean = true,
    ): ResolvedLinkResult {
        val linkProviders = registry.resolveLinkProviders()
        var primaryTrack: RemoteTrack? = null

        for (provider in linkProviders) {
            when (val res = provider.resolveIdentifier(identifier)) {
                is FsxResult.Success -> {
                    registry.reportSuccess(provider.providerType)
                    primaryTrack = res.data.copy(matchConfidence = MatchConfidence.HIGH)
                    break
                }
                is FsxResult.Error -> {
                    registry.reportFailure(provider.providerType, res.code, res.message)
                }
                is FsxResult.Loading -> Unit
            }
        }

        if (primaryTrack == null) {
            return ResolvedLinkResult(
                identifier = identifier,
                primaryTrack = null,
                message = "Could not identify Spotify track (${identifier.trackId}). Check Spotify configuration or connection.",
            )
        }

        val candidates = if (findAuthorizedCandidates && primaryTrack.title.isNotBlank()) {
            val dlProviders = registry.resolveDownloadProviders()
            val queryText = "${primaryTrack.title} ${primaryTrack.artist}".trim()
            val rawCandidates = dlProviders.flatMap { p ->
                when (val s = p.search(queryText, limit = 10)) {
                    is FsxResult.Success -> s.data.tracks.filter { it.canDownload }
                    else -> emptyList()
                }
            }
            TrackMatcher.rankAndFilter(
                query = TrackQuery(
                    title = primaryTrack.title,
                    artist = primaryTrack.artist,
                    album = primaryTrack.album,
                    durationMs = primaryTrack.duration,
                    isrc = primaryTrack.isrc,
                ),
                candidates = rawCandidates,
                includeUncertain = false,
            )
        } else {
            emptyList()
        }

        return ResolvedLinkResult(
            identifier = identifier,
            primaryTrack = primaryTrack,
            authorizedDownloadCandidates = candidates,
        )
    }

    suspend fun getBestDownloadProvider(): MusicProvider? =
        registry.resolveDownloadProviders().firstOrNull()

    suspend fun providerStatuses(): List<ProviderStatusEntry> =
        registry.statusSnapshot()

    private fun deduplicateTracks(tracks: List<RemoteTrack>): List<RemoteTrack> {
        val result         = mutableListOf<RemoteTrack>()
        val seenIsrc       = mutableSetOf<String>()
        val seenNormalized = mutableSetOf<String>()

        val sorted = tracks.sortedWith(
            compareByDescending<RemoteTrack> { it.canDownload }
                .thenByDescending { it.canStream }
        )

        for (track in sorted) {
            val isrc = track.isrc?.trim()?.uppercase()
            if (!isrc.isNullOrBlank()) {
                if (seenIsrc.add(isrc)) result.add(track)
            } else {
                val key = "${track.title.normalizeForSearch()}||${track.artist.normalizeForSearch()}"
                if (seenNormalized.add(key)) result.add(track)
            }
        }
        return result
    }

    private fun rankTracks(query: String, tracks: List<RemoteTrack>): List<RemoteTrack> {
        val q = query.normalizeForSearch()
        return tracks.sortedWith(
            compareByDescending<RemoteTrack> { it.score }
                .thenByDescending { it.canDownload }
                .thenByDescending { it.canStream }
                .thenByDescending { it.title.normalizeForSearch().startsWith(q) }
        )
    }
}
