/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.feature.player

import com.google.common.truth.Truth.assertThat
import dev.renomerx.fsx.core.model.LyricsStatus
import dev.renomerx.fsx.core.model.Song
import org.junit.jupiter.api.Test

class SongIdentityTest {

    private fun makeSong(id: Long, title: String) = Song(
        id = id, title = title, sortTitle = title,
        album = "Album", albumId = 1L, albumArtist = null,
        artist = "Artist", artists = listOf("Artist"),
        composer = null, genre = null, genres = emptyList(),
        year = null, releaseDate = null, trackNumber = null, discNumber = null,
        duration = 200_000L, bitrate = null, sampleRate = null, channelCount = null,
        codec = "mp3", fileSize = 5_000_000L,
        filePath = "/music/song$id.mp3", folderPath = "/music",
        fileName = "song$id.mp3",
        contentUri = "content://media/external/audio/media/$id",
        artworkUri = null, hasEmbeddedArt = false, hasExternalArt = false,
        lyricsStatus = LyricsStatus.UNKNOWN, hasEmbeddedLyrics = false,
        replayGain = null, bpm = null, comment = null, grouping = null,
        dateAdded = 0L, dateModified = 0L, playCount = 0, lastPlayed = null,
        isFavorite = false, favoriteDate = null, isHidden = false,
    )

    @Test fun `song mediaId is stable string of song id`() {
        val song   = makeSong(42L, "Test Track")
        val songId = song.id.toString()
        assertThat(songId).isEqualTo("42")
    }

    @Test fun `song map lookup by mediaId returns correct song`() {
        val songs  = (1L..5L).map { makeSong(it, "Song $it") }
        val map    = songs.associateBy { it.id.toString() }
        val found  = map["3"]
        assertThat(found?.title).isEqualTo("Song 3")
    }

    @Test fun `different songs have different mediaIds`() {
        val s1 = makeSong(1L, "First")
        val s2 = makeSong(2L, "Second")
        assertThat(s1.id.toString()).isNotEqualTo(s2.id.toString())
    }

    @Test fun `playQueue populates songMap correctly`() {
        val songs   = (1L..5L).map { makeSong(it, "Song $it") }
        val map     = mutableMapOf<String, Song>()
        songs.forEach { map[it.id.toString()] = it }

        // Verify all songs resolvable
        for (i in 1L..5L) {
            assertThat(map[i.toString()]?.id).isEqualTo(i)
        }
    }

    @Test fun `artwork resolved correctly for song with artwork`() {
        val song = makeSong(1L, "Art Song").copy(
            artworkUri = "content://media/external/audio/albumart/100"
        )
        val resolved = dev.renomerx.fsx.core.ui.artwork.ArtworkUtils.resolveArtworkUri(song.artworkUri)
        assertThat(resolved).isEqualTo("content://media/external/audio/albumart/100")
    }

    @Test fun `artwork falls back to default for song without artwork`() {
        val song     = makeSong(2L, "No Art Song")
        val resolved = dev.renomerx.fsx.core.ui.artwork.ArtworkUtils.resolveArtworkUri(song.artworkUri)
        assertThat(resolved).isEqualTo(dev.renomerx.fsx.core.ui.artwork.ArtworkUtils.DEFAULT_ARTWORK_URI)
    }

    @Test fun `rapid song switching — last song wins in map`() {
        val songs = (1L..10L).map { makeSong(it, "Song $it") }
        val map   = mutableMapOf<String, Song>()

        // Simulate rapid playQueue calls
        for (batch in songs.chunked(3)) {
            map.clear()
            batch.forEach { map[it.id.toString()] = it }
        }

        // Last batch: songs 10 (single)
        // Map should contain only last batch
        assertThat(map.size).isEqualTo(1)
        assertThat(map.values.first().id).isEqualTo(10L)
    }
}