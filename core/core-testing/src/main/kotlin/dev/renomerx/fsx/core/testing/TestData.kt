/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package dev.renomerx.fsx.core.testing

import dev.renomerx.fsx.core.model.Album
import dev.renomerx.fsx.core.model.Artist
import dev.renomerx.fsx.core.model.LyricsStatus
import dev.renomerx.fsx.core.model.Song

/**
 * Standardized test fixtures for use across all test suites.
 */
object TestData {

    fun createSong(
        id: Long = 1L,
        title: String = "Test Song",
        artist: String = "Test Artist",
        album: String = "Test Album",
        duration: Long = 240_000L,
        isFavorite: Boolean = false,
    ): Song = Song(
        id = id,
        title = title,
        sortTitle = title.lowercase(),
        album = album,
        albumId = id * 100,
        albumArtist = artist,
        artist = artist,
        artists = listOf(artist),
        composer = null,
        genre = "Rock",
        genres = listOf("Rock"),
        year = 2024,
        releaseDate = null,
        trackNumber = 1,
        discNumber = 1,
        duration = duration,
        bitrate = 320,
        sampleRate = 44100,
        channelCount = 2,
        codec = "mp3",
        fileSize = 8_000_000L,
        filePath = "/storage/emulated/0/Music/$title.mp3",
        folderPath = "/storage/emulated/0/Music",
        fileName = "$title.mp3",
        contentUri = "content://media/external/audio/media/$id",
        artworkUri = "content://media/external/audio/albums/${id * 100}",
        hasEmbeddedArt = true,
        hasExternalArt = false,
        lyricsStatus = LyricsStatus.UNKNOWN,
        hasEmbeddedLyrics = false,
        replayGain = null,
        bpm = null,
        comment = null,
        grouping = null,
        dateAdded = System.currentTimeMillis() / 1000,
        dateModified = System.currentTimeMillis() / 1000,
        playCount = 0,
        lastPlayed = null,
        isFavorite = isFavorite,
        favoriteDate = null,
        isHidden = false,
    )

    fun createAlbum(
        id: Long = 100L,
        name: String = "Test Album",
        artist: String = "Test Artist",
    ): Album = Album(
        id = id,
        name = name,
        sortName = name.lowercase(),
        artist = artist,
        year = 2024,
        songCount = 12,
        totalDuration = 3_600_000L,
        artworkUri = "content://media/external/audio/albums/$id",
        dateAdded = System.currentTimeMillis() / 1000,
        isFavorite = false,
    )

    fun createArtist(
        id: Long = 1L,
        name: String = "Test Artist",
    ): Artist = Artist(
        id = id,
        name = name,
        sortName = name.lowercase(),
        songCount = 25,
        albumCount = 3,
        artworkUri = null,
        isFavorite = false,
    )

    val sampleSongs = listOf(
        createSong(1, "Bohemian Rhapsody", "Queen", "A Night at the Opera"),
        createSong(2, "Stairway to Heaven", "Led Zeppelin", "Led Zeppelin IV"),
        createSong(3, "Hotel California", "Eagles", "Hotel California"),
        createSong(4, "Comfortably Numb", "Pink Floyd", "The Wall"),
        createSong(5, "Imagine", "John Lennon", "Imagine"),
        createSong(6, "Yesterday", "The Beatles", "Help!"),
        createSong(7, "Smells Like Teen Spirit", "Nirvana", "Nevermind"),
        createSong(8, "Sweet Child O' Mine", "Guns N' Roses", "Appetite for Destruction"),
        createSong(9, "Back in Black", "AC/DC", "Back in Black"),
        createSong(10, "Nothing Else Matters", "Metallica", "Metallica"),
    )
}