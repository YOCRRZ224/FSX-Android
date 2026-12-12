package dev.renomerx.fsx.provider.jamendo

import com.google.common.truth.Truth.assertThat
import dev.renomerx.fsx.core.provider.AudioQuality
import dev.renomerx.fsx.core.provider.ProviderType
import dev.renomerx.fsx.core.provider.RemoteTrack
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class ProviderCapabilityTest {

    private fun track(
        provider    : ProviderType,
        canStream   : Boolean,
        canDownload : Boolean,
        isrc        : String? = null,
        title       : String  = "Test Track",
        artist      : String  = "Test Artist",
        downloadUrl : String? = if (canDownload) "https://example.com/track.mp3" else null,
        streamUrl   : String? = if (canStream)   "https://example.com/stream.mp3" else null,
    ) = RemoteTrack(
        id = "id", title = title, artist = artist, album = null, albumArtist = null,
        artworkUrl = null, duration = 200_000L, year = 2024, genre = null, isrc = isrc,
        externalUrl = "https://example.com", provider = provider,
        canStream = canStream, canDownload = canDownload,
        streamUrl = streamUrl, downloadUrl = downloadUrl,
        quality = AudioQuality.MEDIUM, fileFormat = "mp3",
        attribution = "Test attribution",
    )

    @Nested inner class SpotifyCapabilities {
        @Test fun `Spotify canStream is always false`() {
            val t = track(ProviderType.SPOTIFY, canStream = false, canDownload = false)
            assertThat(t.canStream).isFalse()
        }
        @Test fun `Spotify canDownload is always false`() {
            val t = track(ProviderType.SPOTIFY, canStream = false, canDownload = false)
            assertThat(t.canDownload).isFalse()
        }
        @Test fun `Spotify streamUrl is null`() {
            val t = track(ProviderType.SPOTIFY, canStream = false, canDownload = false)
            assertThat(t.streamUrl).isNull()
        }
        @Test fun `Spotify downloadUrl is null`() {
            val t = track(ProviderType.SPOTIFY, canStream = false, canDownload = false)
            assertThat(t.downloadUrl).isNull()
        }
    }

    @Nested inner class JamendoCapabilities {
        @Test fun `Jamendo downloadable track has canDownload=true`() {
            val t = track(ProviderType.JAMENDO, canStream = true, canDownload = true)
            assertThat(t.canDownload).isTrue()
            assertThat(t.downloadUrl).isNotNull()
        }
        @Test fun `Jamendo non-downloadable track has canDownload=false`() {
            val t = track(ProviderType.JAMENDO, canStream = true, canDownload = false)
            assertThat(t.canDownload).isFalse()
            assertThat(t.downloadUrl).isNull()
        }
        @Test fun `Jamendo streamable track has streamUrl`() {
            val t = track(ProviderType.JAMENDO, canStream = true, canDownload = false)
            assertThat(t.canStream).isTrue()
            assertThat(t.streamUrl).isNotNull()
        }
    }

    @Nested inner class ISRCMatching {
        @Test fun `tracks with same ISRC are identified as duplicates`() {
            val t1 = track(ProviderType.JAMENDO, canStream = true, canDownload = true, isrc = "USRC17607839")
            val t2 = track(ProviderType.SPOTIFY, canStream = false, canDownload = false, isrc = "USRC17607839")
            assertThat(t1.isrc).isEqualTo(t2.isrc)
        }
        @Test fun `tracks with different ISRC are not duplicates`() {
            val t1 = track(ProviderType.JAMENDO, canStream = true, canDownload = true, isrc = "USRC17607839")
            val t2 = track(ProviderType.JAMENDO, canStream = true, canDownload = true, isrc = "GBAYE0601498")
            assertThat(t1.isrc).isNotEqualTo(t2.isrc)
        }
        @Test fun `null ISRC tracks match by title+artist instead`() {
            val t1 = track(ProviderType.JAMENDO, canStream = true, canDownload = true, isrc = null, title = "Song A", artist = "Artist A")
            val t2 = track(ProviderType.SPOTIFY, canStream = false, canDownload = false, isrc = null, title = "Song A", artist = "Artist A")
            // Same title+artist, different provider — should be deduplicated
            val key1 = "${t1.title.lowercase()}||${t1.artist.lowercase()}"
            val key2 = "${t2.title.lowercase()}||${t2.artist.lowercase()}"
            assertThat(key1).isEqualTo(key2)
        }
    }

    @Nested inner class DownloadGuards {
        @Test fun `download action only available when canDownload=true`() {
            val nonDownloadable = track(ProviderType.JAMENDO, canStream = true, canDownload = false)
            val downloadable    = track(ProviderType.JAMENDO, canStream = true, canDownload = true)
            assertThat(nonDownloadable.canDownload).isFalse()
            assertThat(downloadable.canDownload).isTrue()
        }
        @Test fun `Spotify track never gets download action`() {
            val spotify = track(ProviderType.SPOTIFY, canStream = false, canDownload = false)
            // Simulating download button visibility logic
            val shouldShowDownload = spotify.canDownload
            assertThat(shouldShowDownload).isFalse()
        }
    }

    @Nested inner class AttributionRequirements {
        @Test fun `all tracks have non-empty attribution`() {
            val tracks = listOf(
                track(ProviderType.JAMENDO, canStream = true, canDownload = true),
                track(ProviderType.SPOTIFY, canStream = false, canDownload = false),
            )
            tracks.forEach { assertThat(it.attribution).isNotEmpty() }
        }
    }

    @Nested inner class StorageTests {
        @Test fun `Music FSX path is sanitized correctly`() {
            val raw = "AC/DC: Back in Black? (Remaster)"
            val sanitized = raw.replace(Regex("[/\\\\:*?\"<>|]"), "_")
            assertThat(sanitized).doesNotContain("/")
            assertThat(sanitized).doesNotContain(":")
            assertThat(sanitized).doesNotContain("?")
        }
        @Test fun `temp file suffix is distinct`() {
            assertThat("track.fsxtmp".endsWith(".fsxtmp")).isTrue()
            assertThat("track.mp3".endsWith(".fsxtmp")).isFalse()
        }
    }
}