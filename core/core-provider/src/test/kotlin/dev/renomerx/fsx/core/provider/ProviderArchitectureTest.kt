package dev.renomerx.fsx.core.provider

import com.google.common.truth.Truth.assertThat
import dev.renomerx.fsx.core.common.result.ErrorCode
import dev.renomerx.fsx.core.common.result.FsxResult
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class ProviderArchitectureTest {

    private fun sampleTrack(
        id: String = "t1",
        title: String = "Midnight City",
        artist: String = "M83",
        album: String? = "Hurry Up, We're Dreaming",
        duration: Long? = 243_000L,
        isrc: String? = null,
        provider: ProviderType = ProviderType.JAMENDO,
        canDownload: Boolean = true,
        downloadUrl: String? = if (canDownload) "https://cdn.example.com/track.mp3" else null,
    ) = RemoteTrack(
        id = id,
        title = title,
        artist = artist,
        album = album,
        albumArtist = artist,
        artworkUrl = "https://cdn.example.com/cover.jpg",
        duration = duration,
        year = 2011,
        genre = "Synthpop",
        isrc = isrc,
        externalUrl = "https://example.com/$id",
        provider = provider,
        canStream = canDownload,
        canDownload = canDownload,
        streamUrl = downloadUrl,
        downloadUrl = downloadUrl,
        quality = AudioQuality.HIGH,
        fileFormat = "mp3",
        attribution = "Test Attribution",
    )

    private class FakeMusicProvider(
        override val providerType: ProviderType,
        override val displayName: String,
        override val isConfigured: Boolean = true,
        override val supportsSearch: Boolean = true,
        override val supportsStream: Boolean = true,
        override val supportsDownload: Boolean = true,
        override val capabilities: ProviderCapabilities = ProviderCapabilities(
            setOf(
                ProviderCapability.SEARCH_TRACKS,
                ProviderCapability.DOWNLOAD,
                ProviderCapability.LINK_RESOLUTION,
            )
        ),
        private val searchHandler: suspend (String) -> FsxResult<RemoteSearchResults> = {
            FsxResult.Success(RemoteSearchResults(provider = providerType, query = it))
        },
        private val idHandler: suspend (ExternalTrackIdentifier) -> FsxResult<RemoteTrack> = {
            FsxResult.Error("Not found", code = ErrorCode.FILE_NOT_FOUND)
        },
    ) : AudioSourceProvider {
        override suspend fun availability(): ProviderAvailability =
            if (isConfigured) ProviderAvailability.Available
            else ProviderAvailability.Unconfigured("Missing credentials")

        override suspend fun resolveIdentifier(identifier: ExternalTrackIdentifier): FsxResult<RemoteTrack> =
            idHandler(identifier)

        override suspend fun search(query: String, offset: Int, limit: Int): FsxResult<RemoteSearchResults> =
            searchHandler(query)

        override suspend fun resolveTrack(trackId: String): FsxResult<RemoteTrack> =
            FsxResult.Error("Unused", code = ErrorCode.UNSUPPORTED_TRACK)

        override suspend fun getStreamUrl(trackId: String): FsxResult<String> =
            FsxResult.Error("Unused", code = ErrorCode.UNSUPPORTED_TRACK)

        override suspend fun getDownloadUrl(trackId: String): FsxResult<String> =
            FsxResult.Error("Unused", code = ErrorCode.UNSUPPORTED_TRACK)
    }

    @Nested
    inner class SpotifyLinkParserTests {
        @Test
        fun `parses canonical and intl Spotify track URLs and URIs`() {
            val url1 = SpotifyLinkParser.parse("https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT?si=abc123")
            val url2 = SpotifyLinkParser.parse("https://open.spotify.com/intl-de/track/4cOdK2wGLETKBW3PvgPWqT")
            val uri = SpotifyLinkParser.parse("spotify:track:4cOdK2wGLETKBW3PvgPWqT")

            assertThat(url1).isInstanceOf(ExternalTrackIdentifier.SpotifyTrack::class.java)
            assertThat((url1 as ExternalTrackIdentifier.SpotifyTrack).trackId).isEqualTo("4cOdK2wGLETKBW3PvgPWqT")
            assertThat((url2 as ExternalTrackIdentifier.SpotifyTrack).trackId).isEqualTo("4cOdK2wGLETKBW3PvgPWqT")
            assertThat((uri as ExternalTrackIdentifier.SpotifyTrack).trackId).isEqualTo("4cOdK2wGLETKBW3PvgPWqT")
        }

        @Test
        fun `parses playlist and album URLs plus ISRC and rejects invalid IDs`() {
            val playlist = SpotifyLinkParser.parse("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M")
            val isrc = SpotifyLinkParser.parse("isrc:USRC17607839")
            val malformed = SpotifyLinkParser.parse("https://open.spotify.com/track/not_a_valid_id")

            assertThat(playlist).isInstanceOf(ExternalTrackIdentifier.SpotifyPlaylist::class.java)
            assertThat((isrc as ExternalTrackIdentifier.Isrc).code).isEqualTo("USRC17607839")
            assertThat(malformed).isNull()
        }
    }

    @Nested
    inner class TrackMatcherTests {
        @Test
        fun `matches exact ISRC as EXACT_ISRC and rejects conflicting ISRC`() {
            val query = TrackQuery(title = "Song", artist = "Artist", isrc = "USRC17607839")
            val exact = TrackMatcher.evaluate(query, sampleTrack(isrc = "usrc17607839"))
            val wrong = TrackMatcher.evaluate(query, sampleTrack(isrc = "GBAYE0601498"))

            assertThat(exact.confidence).isEqualTo(MatchConfidence.EXACT_ISRC)
            assertThat(exact.score).isEqualTo(1.0f)
            assertThat(wrong.confidence).isEqualTo(MatchConfidence.REJECTED)
        }

        @Test
        fun `rejects unexpected remix live cover and slowed versions`() {
            val query = TrackQuery(title = "Midnight City", artist = "M83", durationMs = 243_000L)
            val remix = sampleTrack(title = "Midnight City (Slowed + Reverb Remix)", artist = "M83")
            val live = sampleTrack(title = "Midnight City (Live at Coachella)", artist = "M83")
            val karaoke = sampleTrack(title = "Midnight City (Karaoke Instrumental)", artist = "Cover Band")
            val official = sampleTrack(title = "Midnight City (Official Audio)", artist = "M83", duration = 244_000L)

            assertThat(TrackMatcher.evaluate(query, remix).confidence).isEqualTo(MatchConfidence.REJECTED)
            assertThat(TrackMatcher.evaluate(query, live).confidence).isEqualTo(MatchConfidence.REJECTED)
            assertThat(TrackMatcher.evaluate(query, karaoke).confidence).isEqualTo(MatchConfidence.REJECTED)
            assertThat(TrackMatcher.evaluate(query, official).confidence).isEqualTo(MatchConfidence.HIGH)
        }

        @Test
        fun `flags large duration divergence as CANDIDATE_UNCERTAIN`() {
            val query = TrackQuery(title = "Midnight City", artist = "M83", durationMs = 243_000L)
            val longSnippet = sampleTrack(title = "Midnight City", artist = "M83", duration = 45_000L)

            val result = TrackMatcher.evaluate(query, longSnippet)
            assertThat(result.confidence).isEqualTo(MatchConfidence.CANDIDATE_UNCERTAIN)
        }
    }

    @Nested
    inner class RegistryAndResolverTests {
        @Test
        fun `respects priority ordering enablement and failure cooldown`() = runBlocking {
            var now = 1_000L
            val jamendo = FakeMusicProvider(ProviderType.JAMENDO, "Jamendo")
            val soundcloud = FakeMusicProvider(ProviderType.SOUNDCLOUD, "SoundCloud")

            val registry = ProviderRegistry(
                providers = listOf(soundcloud, jamendo),
                initialPriorityOrder = listOf(ProviderType.JAMENDO, ProviderType.SOUNDCLOUD),
                clockMs = { now },
            )

            assertThat(registry.resolveDownloadProviders().map { it.providerType })
                .containsExactly(ProviderType.JAMENDO, ProviderType.SOUNDCLOUD)
                .inOrder()

            registry.setProviderEnabled(ProviderType.JAMENDO, false)
            assertThat(registry.resolveDownloadProviders().map { it.providerType })
                .containsExactly(ProviderType.SOUNDCLOUD)

            registry.setProviderEnabled(ProviderType.JAMENDO, true)
            registry.reportFailure(ProviderType.SOUNDCLOUD, ErrorCode.RATE_LIMITED, "429", retryAfterSeconds = 30)
            val scAvailability = registry.getAvailability(ProviderType.SOUNDCLOUD)
            assertThat(scAvailability).isInstanceOf(ProviderAvailability.RateLimited::class.java)

            now += 31_000L
            assertThat(registry.getAvailability(ProviderType.SOUNDCLOUD)).isEqualTo(ProviderAvailability.Available)
        }

        @Test
        fun `CompositeTrackResolver isolates failing provider and falls back to working provider`() = runBlocking {
            val brokenProvider = FakeMusicProvider(
                providerType = ProviderType.SOUNDCLOUD,
                displayName = "Broken",
                searchHandler = { FsxResult.Error("Service down", code = ErrorCode.PROVIDER_UNAVAILABLE) },
            )
            val workingProvider = FakeMusicProvider(
                providerType = ProviderType.JAMENDO,
                displayName = "Jamendo",
                searchHandler = {
                    FsxResult.Success(
                        RemoteSearchResults(
                            tracks = listOf(sampleTrack(id = "j1", provider = ProviderType.JAMENDO)),
                            provider = ProviderType.JAMENDO,
                            query = it,
                        )
                    )
                },
            )
            val resolver = CompositeTrackResolver(listOf(brokenProvider, workingProvider))
            val result = resolver.search("Midnight City")

            assertThat(result.tracks).hasSize(1)
            assertThat(result.tracks.first().id).isEqualTo("j1")
            assertThat(result.providerErrors).containsKey(ProviderType.SOUNDCLOUD)
        }
    }

    @Nested
    inner class SpotiDownBoundaryTests {
        @Test
        fun `SpotiDownCandidateProvider is disabled by default and never crashes app`() = runBlocking {
            val provider = SpotiDownCandidateProvider()
            assertThat(provider.isConfigured).isFalse()
            assertThat(provider.availability()).isInstanceOf(ProviderAvailability.FeatureFlaggedOff::class.java)

            val res = provider.resolveIdentifier(
                ExternalTrackIdentifier.SpotifyTrack("4cOdK2wGLETKBW3PvgPWqT", "https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT")
            )
            assertThat(res).isInstanceOf(FsxResult.Error::class.java)
            assertThat((res as FsxResult.Error).code).isEqualTo(ErrorCode.PROVIDER_UNAVAILABLE)
        }

        @Test
        fun `SpotiDownCandidateProvider resolves via injected mock gateway when enabled and rejects http URLs`() = runBlocking {
            val mockGateway = object : SpotiDownGateway {
                override suspend fun resolveSpotifyTrackUrl(spotifyUrlOrId: String) =
                    FsxResult.Success(sampleTrack(id = "sd1", provider = ProviderType.SPOTIDOWN))

                override suspend fun fetchDownloadUrl(trackId: String) =
                    FsxResult.Success("http://insecure.example.com/file.mp3")
            }

            val provider = SpotiDownCandidateProvider(
                config = SpotiDownCandidateConfig(
                    enabled = true,
                    authorizedEndpointBaseUrl = "https://authorized-gateway.example.org",
                ),
                gateway = mockGateway,
            )

            assertThat(provider.availability()).isEqualTo(ProviderAvailability.Available)
            val trackRes = provider.resolveIdentifier(
                ExternalTrackIdentifier.SpotifyTrack("4cOdK2wGLETKBW3PvgPWqT", "https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT")
            )
            assertThat(trackRes).isInstanceOf(FsxResult.Success::class.java)

            val dlRes = provider.getDownloadUrl("sd1")
            assertThat(dlRes).isInstanceOf(FsxResult.Error::class.java)
            assertThat((dlRes as FsxResult.Error).code).isEqualTo(ErrorCode.INVALID_URL)
        }
    }
}
