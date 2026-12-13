/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.media.queue

import com.google.common.truth.Truth.assertThat
import dev.renomerx.fsx.core.model.LyricsStatus
import dev.renomerx.fsx.core.model.RepeatMode
import dev.renomerx.fsx.core.model.ShuffleMode
import dev.renomerx.fsx.core.model.Song
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test

class QueueManagerTest {

    private lateinit var queueManager: QueueManager

    private fun makeSong(id: Long, title: String = "Song $id") = Song(
        id = id, title = title, sortTitle = title.lowercase(),
        album = "Album", albumId = 1L, albumArtist = "Artist",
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

    @BeforeEach
    fun setup() { queueManager = QueueManager() }

    @Nested
    inner class SetQueue {
        @Test fun `sets queue and index correctly`() {
            val songs = (1L..5L).map { makeSong(it) }
            queueManager.setQueue(songs, startIndex = 2)
            val state = queueManager.state.value
            assertThat(state.activeQueue).hasSize(5)
            assertThat(state.currentIndex).isEqualTo(2)
            assertThat(state.currentSong?.id).isEqualTo(3L)
        }

        @Test fun `empty queue sets index -1 safely`() {
            queueManager.setQueue(emptyList())
            assertThat(queueManager.state.value.isEmpty).isTrue()
            assertThat(queueManager.state.value.currentIndex).isEqualTo(-1)
        }

        @Test fun `out-of-bounds removeAt and moveItem do not throw`() {
            queueManager.setQueue((1L..3L).map { makeSong(it) }, 1)
            queueManager.removeAt(-1)
            queueManager.removeAt(99)
            queueManager.moveItem(-1, 2)
            queueManager.moveItem(0, 99)
            assertThat(queueManager.state.value.activeQueue).hasSize(3)
            assertThat(queueManager.state.value.currentIndex).isEqualTo(1)
        }

        @Test fun `addNext inserts after current track and survives unshuffle`() {
            queueManager.setQueue((1L..3L).map { makeSong(it) }, 0)
            queueManager.toggleShuffle()
            queueManager.addNext(makeSong(50L))
            assertThat(queueManager.state.value.activeQueue[1].id).isEqualTo(50L)

            queueManager.toggleShuffle()
            assertThat(queueManager.state.value.originalQueue.map { it.id }).contains(50L)
        }
    }

    @Nested
    inner class Navigation {
        @Test fun `skipToNext advances index`() {
            queueManager.setQueue((1L..3L).map { makeSong(it) }, 0)
            queueManager.skipToNext()
            assertThat(queueManager.state.value.currentIndex).isEqualTo(1)
        }

        @Test fun `skipToPrevious goes back`() {
            queueManager.setQueue((1L..3L).map { makeSong(it) }, 2)
            queueManager.skipToPrevious()
            assertThat(queueManager.state.value.currentIndex).isEqualTo(1)
        }

        @Test fun `repeat ALL wraps skipToNext at end`() {
            queueManager.setQueue((1L..3L).map { makeSong(it) }, 2)
            queueManager.cycleRepeatMode() // OFF -> ALL
            val next = queueManager.skipToNext()
            assertThat(queueManager.state.value.currentIndex).isEqualTo(0)
        }

        @Test fun `repeat ONE keeps same index`() {
            queueManager.setQueue((1L..3L).map { makeSong(it) }, 1)
            queueManager.cycleRepeatMode() // OFF -> ALL
            queueManager.cycleRepeatMode() // ALL -> ONE
            assertThat(queueManager.state.value.repeatMode).isEqualTo(RepeatMode.ONE)
            assertThat(queueManager.nextIndex()).isEqualTo(1)
        }
    }

    @Nested
    inner class QueueEditing {
        @Test fun `addToQueue appends song`() {
            queueManager.setQueue((1L..3L).map { makeSong(it) }, 0)
            queueManager.addToQueue(makeSong(99L))
            assertThat(queueManager.state.value.activeQueue).hasSize(4)
            assertThat(queueManager.state.value.activeQueue.last().id).isEqualTo(99L)
        }

        @Test fun `removeAt removes correct song`() {
            queueManager.setQueue((1L..3L).map { makeSong(it) }, 0)
            queueManager.removeAt(1) // remove song 2
            val ids = queueManager.state.value.activeQueue.map { it.id }
            assertThat(ids).containsExactly(1L, 3L).inOrder()
        }

        @Test fun `moveItem reorders correctly`() {
            queueManager.setQueue((1L..4L).map { makeSong(it) }, 0)
            queueManager.moveItem(0, 3) // move song 1 to position 3
            val ids = queueManager.state.value.activeQueue.map { it.id }
            assertThat(ids).containsExactly(2L, 3L, 4L, 1L).inOrder()
        }
    }

    @Nested
    inner class ShuffleTests {
        @Test fun `toggle shuffle changes mode`() {
            queueManager.setQueue((1L..5L).map { makeSong(it) }, 0)
            queueManager.toggleShuffle()
            assertThat(queueManager.state.value.shuffleMode).isEqualTo(ShuffleMode.ON)
        }

        @Test fun `toggle shuffle back restores OFF`() {
            queueManager.setQueue((1L..5L).map { makeSong(it) }, 0)
            queueManager.toggleShuffle()
            queueManager.toggleShuffle()
            assertThat(queueManager.state.value.shuffleMode).isEqualTo(ShuffleMode.OFF)
        }

        @Test fun `current song preserved after shuffle`() {
            val songs = (1L..10L).map { makeSong(it) }
            queueManager.setQueue(songs, 3) // start at song 4
            val songBeforeShuffle = queueManager.state.value.currentSong
            queueManager.toggleShuffle()
            val songAfterShuffle = queueManager.state.value.currentSong
            assertThat(songAfterShuffle?.id).isEqualTo(songBeforeShuffle?.id)
        }
    }

    @Nested
    inner class RepeatCycle {
        @Test fun `cycles OFF to ALL to ONE to OFF`() {
            assertThat(queueManager.state.value.repeatMode).isEqualTo(RepeatMode.OFF)
            queueManager.cycleRepeatMode()
            assertThat(queueManager.state.value.repeatMode).isEqualTo(RepeatMode.ALL)
            queueManager.cycleRepeatMode()
            assertThat(queueManager.state.value.repeatMode).isEqualTo(RepeatMode.ONE)
            queueManager.cycleRepeatMode()
            assertThat(queueManager.state.value.repeatMode).isEqualTo(RepeatMode.OFF)
        }
    }

    @Nested
    inner class StateRestore {
        @Test fun `restoreState correctly rebuilds queue`() {
            val songs = (1L..5L).map { makeSong(it) }
            queueManager.restoreState(
                songs        = songs,
                currentIndex = 2,
                shuffleMode  = ShuffleMode.ON,
                repeatMode   = RepeatMode.ALL,
            )
            val state = queueManager.state.value
            assertThat(state.activeQueue).hasSize(5)
            assertThat(state.currentIndex).isEqualTo(2)
            assertThat(state.shuffleMode).isEqualTo(ShuffleMode.ON)
            assertThat(state.repeatMode).isEqualTo(RepeatMode.ALL)
            assertThat(state.currentSong?.id).isEqualTo(3L)
        }
    }
}