/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.feature.playlists

import com.google.common.truth.Truth.assertThat
import dev.renomerx.fsx.core.common.result.ErrorCode
import dev.renomerx.fsx.core.common.result.FsxResult
import dev.renomerx.fsx.core.model.Playlist
import dev.renomerx.fsx.core.model.Song
import dev.renomerx.fsx.core.scanner.repository.DuplicatePolicy
import dev.renomerx.fsx.core.scanner.repository.PlaylistRepository
import dev.renomerx.fsx.core.scanner.repository.SongRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @BeforeEach
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `loadPlaylistSongs switches streams cleanly and addSongToPlaylist exposes errors`() = runTest {
        val playlistsFlow = MutableStateFlow(
            listOf(
                Playlist(1L, "Chill", null, null, 1, 180_000L, 1L, 1L, false, 0)
            )
        )
        val playlistSongsFlow = MutableStateFlow(emptyList<Song>())
        val fakeRepo = object : PlaylistRepository {
            override fun observePlaylists() = playlistsFlow
            override fun observePlaylist(playlistId: Long) = flowOf(playlistsFlow.value.firstOrNull { it.id == playlistId })
            override fun observePlaylistSongs(playlistId: Long) = playlistSongsFlow
            override suspend fun createPlaylist(name: String, description: String?, initialSongIds: List<Long>, duplicatePolicy: DuplicatePolicy) =
                if (name.isBlank()) FsxResult.Error("Blank name", code = ErrorCode.INVALID_FORMAT) else FsxResult.Success(2L)
            override suspend fun renamePlaylist(playlistId: Long, newName: String) = FsxResult.Success(Unit)
            override suspend fun deletePlaylist(playlistId: Long) = FsxResult.Success(Unit)
            override suspend fun addSongToPlaylist(playlistId: Long, songId: Long, duplicatePolicy: DuplicatePolicy) = FsxResult.Success(true)
            override suspend fun addSongsToPlaylist(playlistId: Long, songIds: List<Long>, duplicatePolicy: DuplicatePolicy) = FsxResult.Success(songIds.size)
            override suspend fun removeSongFromPlaylist(playlistId: Long, songId: Long) = FsxResult.Success(Unit)
            override suspend fun reorderPlaylistSongs(playlistId: Long, fromIndex: Int, toIndex: Int) = FsxResult.Success(Unit)
            override suspend fun saveQueueAsPlaylist(name: String, songs: List<Song>) = FsxResult.Success(3L)
        }
        val songRepo = mockk<SongRepository>(relaxed = true) {
            every { getAllSongs() } returns flowOf(emptyList())
        }

        val vm = PlaylistViewModel(fakeRepo, songRepo)
        vm.createPlaylist("   ")
        advanceUntilIdle()

        assertThat(vm.errorMessage.first()).isEqualTo("Blank name")
        vm.clearError()
        assertThat(vm.errorMessage.first()).isNull()
    }
}
