/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.scanner.repository

import dev.renomerx.fsx.core.common.result.FsxResult
import dev.renomerx.fsx.core.model.Playlist
import dev.renomerx.fsx.core.model.Song
import kotlinx.coroutines.flow.Flow

enum class DuplicatePolicy {
    SKIP,
    ALLOW,
}

interface PlaylistRepository {
    fun observePlaylists(): Flow<List<Playlist>>
    fun observePlaylist(playlistId: Long): Flow<Playlist?>
    fun observePlaylistSongs(playlistId: Long): Flow<List<Song>>

    suspend fun createPlaylist(
        name: String,
        description: String? = null,
        initialSongIds: List<Long> = emptyList(),
        duplicatePolicy: DuplicatePolicy = DuplicatePolicy.SKIP,
    ): FsxResult<Long>

    suspend fun renamePlaylist(playlistId: Long, newName: String): FsxResult<Unit>

    suspend fun deletePlaylist(playlistId: Long): FsxResult<Unit>

    suspend fun addSongToPlaylist(
        playlistId: Long,
        songId: Long,
        duplicatePolicy: DuplicatePolicy = DuplicatePolicy.SKIP,
    ): FsxResult<Boolean>

    suspend fun addSongsToPlaylist(
        playlistId: Long,
        songIds: List<Long>,
        duplicatePolicy: DuplicatePolicy = DuplicatePolicy.SKIP,
    ): FsxResult<Int>

    suspend fun removeSongFromPlaylist(playlistId: Long, songId: Long): FsxResult<Unit>

    suspend fun reorderPlaylistSongs(playlistId: Long, fromIndex: Int, toIndex: Int): FsxResult<Unit>

    suspend fun saveQueueAsPlaylist(name: String, songs: List<Song>): FsxResult<Long>
}
