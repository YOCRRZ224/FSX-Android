/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.scanner

import com.google.common.truth.Truth.assertThat
import dev.renomerx.fsx.core.database.entity.AlbumEntity
import dev.renomerx.fsx.core.database.entity.ArtistEntity
import dev.renomerx.fsx.core.database.entity.SongEntity
import org.junit.jupiter.api.Test

class LibraryReconcilerTest {

    private fun songEntity(
        id: Long,
        title: String = "Song $id",
        artist: String = "Artist",
        album: String = "Album",
        albumId: Long = 10L,
        filePath: String = "/storage/emulated/0/Music/song_$id.mp3",
        relativePath: String? = "Music/",
        fileName: String = "song_$id.mp3",
        contentUri: String = "content://media/external/audio/media/$id",
        fileSize: Long = 5_000_000L,
        duration: Long = 200_000L,
        playCount: Int = 0,
        isFavorite: Boolean = false,
        favoriteDate: Long? = null,
        isHidden: Boolean = false,
        lyricsStatus: Int = 0,
        isAvailable: Boolean = true,
    ) = SongEntity(
        id = id,
        title = title,
        sortTitle = title.lowercase(),
        albumId = albumId,
        album = album,
        albumArtist = artist,
        artistName = artist,
        artists = null,
        composer = null,
        genre = "Electronic",
        genres = null,
        year = 2024,
        releaseDate = null,
        trackNumber = 1,
        discNumber = 1,
        duration = duration,
        bitrate = 320,
        sampleRate = 44100,
        channelCount = 2,
        codec = "mp3",
        fileSize = fileSize,
        filePath = filePath,
        folderPath = "/storage/emulated/0/Music",
        fileName = fileName,
        contentUri = contentUri,
        artworkUri = "content://media/external/audio/albumart/$albumId",
        hasEmbeddedArt = false,
        hasExternalArt = false,
        lyricsStatus = lyricsStatus,
        hasEmbeddedLyrics = false,
        replayGainTrack = null,
        replayGainAlbum = null,
        replayGainPeak = null,
        bpm = null,
        comment = null,
        grouping = null,
        dateAdded = 1000L,
        dateModified = 2000L,
        playCount = playCount,
        lastPlayed = if (playCount > 0) 3000L else null,
        isFavorite = isFavorite,
        favoriteDate = favoriteDate,
        isHidden = isHidden,
        searchNormalized = "$title $artist $album".lowercase(),
        volumeName = "external_primary",
        relativePath = relativePath,
        isAvailable = isAvailable,
    )

    @Test
    fun `rescan preserves favorite, playCount, lastPlayed, hidden and lyricsStatus`() {
        val existing = listOf(
            songEntity(
                id = 101L,
                playCount = 14,
                isFavorite = true,
                favoriteDate = 9999L,
                isHidden = false,
                lyricsStatus = 3,
            ).copy(sourceProvider = "jamendo", sourceTrackId = "j-1")
        )
        val scanned = listOf(
            songEntity(id = 101L, title = "Song 101 Remastered")
        )

        val plan = LibraryReconciler.reconcile(
            existingSongs = existing,
            scannedSongs = scanned,
            existingAlbums = emptyList(),
            existingArtists = emptyList(),
            nowMillis = 50_000L,
        )

        assertThat(plan.songsToUpsert).hasSize(1)
        val merged = plan.songsToUpsert.first()
        assertThat(merged.title).isEqualTo("Song 101 Remastered")
        assertThat(merged.playCount).isEqualTo(14)
        assertThat(merged.lastPlayed).isEqualTo(3000L)
        assertThat(merged.isFavorite).isTrue()
        assertThat(merged.favoriteDate).isEqualTo(9999L)
        assertThat(merged.lyricsStatus).isEqualTo(3)
        assertThat(merged.sourceProvider).isEqualTo("jamendo")
        assertThat(merged.sourceTrackId).isEqualTo("j-1")
        assertThat(merged.isAvailable).isTrue()
        assertThat(merged.lastSeenAt).isEqualTo(50_000L)
        assertThat(plan.unavailableSongIds).isEmpty()
    }

    @Test
    fun `reindexed MediaStore ID matches by filePath and emits idRemapping`() {
        val existing = listOf(
            songEntity(
                id = 10L,
                filePath = "/storage/emulated/0/Music/FSX/track.mp3",
                contentUri = "content://media/external/audio/media/10",
                playCount = 7,
                isFavorite = true,
            )
        )
        val scanned = listOf(
            songEntity(
                id = 999L,
                filePath = "/storage/emulated/0/Music/FSX/track.mp3",
                contentUri = "content://media/external/audio/media/999",
            )
        )

        val plan = LibraryReconciler.reconcile(
            existingSongs = existing,
            scannedSongs = scanned,
            existingAlbums = emptyList(),
            existingArtists = emptyList(),
            nowMillis = 60_000L,
        )

        assertThat(plan.idRemappings).containsExactly(10L, 999L)
        assertThat(plan.songsToUpsert.single().id).isEqualTo(999L)
        assertThat(plan.songsToUpsert.single().playCount).isEqualTo(7)
        assertThat(plan.songsToUpsert.single().isFavorite).isTrue()
        assertThat(plan.unavailableSongIds).isEmpty()
    }

    @Test
    fun `missing files or unmounted SD card are marked unavailable instead of deleted`() {
        val existing = listOf(
            songEntity(id = 1L, isAvailable = true, isFavorite = true),
            songEntity(id = 2L, filePath = "/storage/ABCD-1234/Music/sd_song.mp3", isAvailable = true, playCount = 5),
        )
        // SD card unmounted: scan only returns internal track 1
        val scanned = listOf(songEntity(id = 1L))

        val plan = LibraryReconciler.reconcile(
            existingSongs = existing,
            scannedSongs = scanned,
            existingAlbums = emptyList(),
            existingArtists = emptyList(),
            nowMillis = 70_000L,
        )

        assertThat(plan.unavailableSongIds).containsExactly(2L)
        assertThat(plan.activeSongsCount).isEqualTo(1)
    }

    @Test
    fun `duplicate files with identical relativePath and size match distinct existing rows`() {
        val existing = listOf(
            songEntity(id = 1L, filePath = "/a/dup.mp3", relativePath = "Music/", fileName = "dup.mp3", playCount = 2),
            songEntity(id = 2L, filePath = "/b/dup.mp3", relativePath = "Music/", fileName = "dup.mp3", playCount = 9),
        )
        val scanned = listOf(
            songEntity(id = 1L, filePath = "/a/dup.mp3", relativePath = "Music/", fileName = "dup.mp3"),
            songEntity(id = 2L, filePath = "/b/dup.mp3", relativePath = "Music/", fileName = "dup.mp3"),
        )

        val plan = LibraryReconciler.reconcile(
            existingSongs = existing,
            scannedSongs = scanned,
            existingAlbums = emptyList(),
            existingArtists = emptyList(),
            nowMillis = 80_000L,
        )

        assertThat(plan.songsToUpsert.map { it.id to it.playCount })
            .containsExactly(1L to 2, 2L to 9)
        assertThat(plan.unavailableSongIds).isEmpty()
    }

    @Test
    fun `albums and artists preserve favorite flags and deterministic artist IDs`() {
        val existingAlbums = listOf(
            AlbumEntity(10L, "Album", "album", "Artist", 2024, 1, 200_000L, null, 1000L, isFavorite = true)
        )
        val existingArtists = listOf(
            ArtistEntity(777L, "Artist", "artist", 1, 1, null, isFavorite = true)
        )
        val scanned = listOf(songEntity(id = 1L, albumId = 10L, artist = "Artist"))

        val plan = LibraryReconciler.reconcile(
            existingSongs = emptyList(),
            scannedSongs = scanned,
            existingAlbums = existingAlbums,
            existingArtists = existingArtists,
            nowMillis = 90_000L,
        )

        assertThat(plan.albumsToUpsert.single().isFavorite).isTrue()
        assertThat(plan.artistsToUpsert.single().id).isEqualTo(777L)
        assertThat(plan.artistsToUpsert.single().isFavorite).isTrue()
    }
}
