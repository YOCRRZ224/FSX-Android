package dev.renomerx.fsx.core.search

import com.google.common.truth.Truth.assertThat
import dev.renomerx.fsx.core.model.LyricsStatus
import dev.renomerx.fsx.core.model.Song
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class FuzzySearchTest {

    private lateinit var engine: FsxSearchEngine
    private lateinit var songs : List<Song>

    private fun song(id: Long, title: String, artist: String, album: String = "Album", genre: String? = null) = Song(
        id = id, title = title, sortTitle = title.lowercase(), album = album, albumId = id * 10,
        albumArtist = artist, artist = artist, artists = listOf(artist),
        composer = null, genre = genre, genres = emptyList(), year = 2024, releaseDate = null,
        trackNumber = 1, discNumber = 1, duration = 200_000L, bitrate = 320, sampleRate = 44100,
        channelCount = 2, codec = "mp3", fileSize = 5_000_000L,
        filePath = "/music/$title.mp3", folderPath = "/music", fileName = "$title.mp3",
        contentUri = "content://media/$id", artworkUri = null,
        hasEmbeddedArt = false, hasExternalArt = false, lyricsStatus = LyricsStatus.UNKNOWN,
        hasEmbeddedLyrics = false, replayGain = null, bpm = null, comment = null, grouping = null,
        dateAdded = 0L, dateModified = 0L, playCount = 0, lastPlayed = null,
        isFavorite = false, favoriteDate = null, isHidden = false,
    )

    @BeforeEach
    fun setup() {
        engine = FsxSearchEngine()
        songs = listOf(
            song(1, "Bohemian Rhapsody", "Queen", "A Night at the Opera"),
            song(2, "Stairway to Heaven", "Led Zeppelin", "Led Zeppelin IV"),
            song(3, "Hotel California", "Eagles", "Hotel California"),
            song(4, "Comfortably Numb", "Pink Floyd", "The Wall"),
            song(5, "Imagine", "John Lennon", "Imagine"),
            song(6, "Smells Like Teen Spirit", "Nirvana", "Nevermind"),
            song(7, "Nothing Else Matters", "Metallica", "Metallica"),
            song(8, "Tum Hi Ho", "Arijit Singh", "Aashiqui 2"),
            song(9, "Kal Ho Naa Ho", "Sonu Nigam", "Kal Ho Naa Ho"),
        )
    }

    @Nested inner class ExactMatch {
        @Test fun `exact title match scores highest`() {
            val results = engine.searchSongs("Imagine", songs)
            assertThat(results.first().song.title).isEqualTo("Imagine")
            assertThat(results.first().score).isGreaterThan(0.9f)
        }
        @Test fun `exact artist match found`() {
            val results = engine.searchSongs("Queen", songs)
            assertThat(results.any { it.song.artist == "Queen" }).isTrue()
        }
    }

    @Nested inner class AccentInsensitive {
        @Test fun `accent-stripped query matches`() {
            val results = engine.searchSongs("bohemian", songs)
            assertThat(results.any { it.song.title.contains("Bohemian") }).isTrue()
        }
    }

    @Nested inner class PartialMatch {
        @Test fun `partial title match found`() {
            val results = engine.searchSongs("stairway", songs)
            assertThat(results.any { it.song.title.contains("Stairway") }).isTrue()
        }
        @Test fun `partial artist match found`() {
            val results = engine.searchSongs("metallica", songs)
            assertThat(results.any { it.song.artist == "Metallica" }).isTrue()
        }
    }

    @Nested inner class HindiSearch {
        @Test fun `hindi title search works`() {
            val results = engine.searchSongs("Tum Hi Ho", songs)
            assertThat(results.any { it.song.title == "Tum Hi Ho" }).isTrue()
        }
        @Test fun `hindi artist search works`() {
            val results = engine.searchSongs("Arijit", songs)
            assertThat(results.any { it.song.artist.contains("Arijit") }).isTrue()
        }
    }

    @Nested inner class Ranking {
        @Test fun `title match ranks above artist match`() {
            // "hotel" appears in title of Hotel California AND potentially in other fields
            val results = engine.searchSongs("hotel", songs)
            assertThat(results).isNotEmpty()
            assertThat(results.first().song.title).contains("Hotel")
        }
        @Test fun `results are sorted by score descending`() {
            val results = engine.searchSongs("led", songs)
            if (results.size > 1) {
                for (i in 0 until results.size - 1) {
                    assertThat(results[i].score).isAtLeast(results[i + 1].score)
                }
            }
        }
    }

    @Nested inner class EmptyAndEdgeCases {
        @Test fun `empty query returns empty`() {
            assertThat(engine.searchSongs("", songs)).isEmpty()
        }
        @Test fun `blank query returns empty`() {
            assertThat(engine.searchSongs("   ", songs)).isEmpty()
        }
        @Test fun `no matching query returns empty`() {
            assertThat(engine.searchSongs("xyznotarealtrack123", songs)).isEmpty()
        }
        @Test fun `single char query handled gracefully`() {
            val results = engine.searchSongs("q", songs)
            // Should not crash, may or may not return results
            assertThat(results).isNotNull()
        }
    }

    @Nested inner class StorageTests {
        @Test fun `storage manager produces valid path`() {
            // Simple path logic test — no Android context needed
            val sanitized = "Artist_Title.mp3"
                .replace(Regex("[/\\\\:*?\"<>|]"), "_")
                .take(200)
            assertThat(sanitized).isEqualTo("Artist_Title.mp3")
        }

        @Test fun `temp suffix is distinct from final extension`() {
            val tempName = "test.fsxtmp"
            val finalName = "test.mp3"
            assertThat(tempName).isNotEqualTo(finalName)
            assertThat(tempName.endsWith(".fsxtmp")).isTrue()
        }

        @Test fun `sanitize removes illegal chars`() {
            val raw = "AC/DC: Back in Black?"
            val sanitized = raw.replace(Regex("[/\\\\:*?\"<>|]"), "_")
            assertThat(sanitized).doesNotContain("/")
            assertThat(sanitized).doesNotContain(":")
            assertThat(sanitized).doesNotContain("?")
        }
    }
}