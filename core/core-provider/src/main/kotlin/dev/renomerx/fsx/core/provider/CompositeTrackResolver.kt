package dev.renomerx.fsx.core.provider

import dev.renomerx.fsx.core.common.extensions.normalizeForSearch
import dev.renomerx.fsx.core.common.result.FsxResult
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

data class CompositeSearchResults(
    val tracks    : List<RemoteTrack>              = emptyList(),
    val albums    : List<RemoteAlbum>              = emptyList(),
    val artists   : List<RemoteArtist>             = emptyList(),
    val byProvider: Map<ProviderType, List<RemoteTrack>> = emptyMap(),
)

class CompositeTrackResolver(
    private val providers: List<MusicProvider>,
) {
    suspend fun search(
        query            : String,
        providerFilter   : List<ProviderType> = emptyList(),
    ): CompositeSearchResults = coroutineScope {

        val activeProviders = providers.filter { p ->
            p.isConfigured && p.supportsSearch &&
            (providerFilter.isEmpty() || p.providerType in providerFilter)
        }

        val results = activeProviders.map { provider ->
            async {
                when (val r = provider.search(query)) {
                    is FsxResult.Success -> r.data
                    else -> RemoteSearchResults(
                        provider = provider.providerType,
                        query    = query,
                    )
                }
            }
        }.map { it.await() }

        val allTracks  = results.flatMap { it.tracks }
        val allAlbums  = results.flatMap { it.albums }
        val allArtists = results.flatMap { it.artists }

        val dedupedTracks = deduplicateTracks(allTracks)
        val rankedTracks  = rankTracks(query, dedupedTracks)
        val byProvider    = rankedTracks.groupBy { it.provider }

        CompositeSearchResults(
            tracks     = rankedTracks,
            albums     = allAlbums.distinctBy { "${it.provider}:${it.id}" },
            artists    = allArtists.distinctBy { "${it.provider}:${it.id}" },
            byProvider = byProvider,
        )
    }

    private fun deduplicateTracks(tracks: List<RemoteTrack>): List<RemoteTrack> {
        val result         = mutableListOf<RemoteTrack>()
        val seenIsrc       = mutableSetOf<String>()
        val seenNormalized = mutableSetOf<String>()

        val sorted = tracks.sortedWith(
            compareByDescending<RemoteTrack> { it.canDownload }
                .thenByDescending { it.canStream }
        )

        for (track in sorted) {
            val isrc = track.isrc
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

    fun getBestDownloadProvider(): MusicProvider? =
        providers.filter { it.isConfigured && it.supportsDownload }.firstOrNull()
}