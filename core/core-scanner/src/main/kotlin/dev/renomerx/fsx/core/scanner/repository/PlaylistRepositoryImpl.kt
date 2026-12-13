/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.scanner.repository

import dev.renomerx.fsx.core.common.result.ErrorCode
import dev.renomerx.fsx.core.common.result.FsxResult
import dev.renomerx.fsx.core.database.DbTransactionRunner
import dev.renomerx.fsx.core.database.dao.PlaylistDao
import dev.renomerx.fsx.core.database.dao.SongDao
import dev.renomerx.fsx.core.database.entity.PlaylistEntity
import dev.renomerx.fsx.core.database.entity.PlaylistSongEntity
import dev.renomerx.fsx.core.database.mapper.toDomain
import dev.renomerx.fsx.core.model.Playlist
import dev.renomerx.fsx.core.model.Song
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlaylistRepositoryImpl @Inject constructor(
    private val playlistDao: PlaylistDao,
    private val songDao: SongDao,
    private val txRunner: DbTransactionRunner,
) : PlaylistRepository {

    override fun observePlaylists(): Flow<List<Playlist>> =
        playlistDao.getAllPlaylists().map { entities ->
            entities.map { it.toDomain() }
        }

    override fun observePlaylist(playlistId: Long): Flow<Playlist?> =
        playlistDao.observePlaylistById(playlistId).map { it?.toDomain() }

    override fun observePlaylistSongs(playlistId: Long): Flow<List<Song>> =
        combine(
            playlistDao.getPlaylistSongIds(playlistId),
            songDao.getAllSongs(),
        ) { orderedIds, availableSongs ->
            if (orderedIds.isEmpty()) return@combine emptyList()
            val byId = availableSongs.associateBy { it.id }
            orderedIds.mapNotNull { id -> byId[id]?.toDomain() }
        }

    override suspend fun createPlaylist(
        name: String,
        description: String?,
        initialSongIds: List<Long>,
        duplicatePolicy: DuplicatePolicy,
    ): FsxResult<Long> {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            return FsxResult.Error("Playlist name cannot be blank", code = ErrorCode.INVALID_FORMAT)
        }
        return runCatchingOp {
            txRunner.runInTransaction {
                val now = System.currentTimeMillis()
                val existingSongs = if (initialSongIds.isEmpty()) emptyList()
                else songDao.getSongsByIds(initialSongIds.distinct())
                val validById = existingSongs.filter { !it.isHidden && it.isAvailable }.associateBy { it.id }

                val filteredIds = when (duplicatePolicy) {
                    DuplicatePolicy.SKIP -> initialSongIds.distinct().filter { it in validById }
                    DuplicatePolicy.ALLOW -> initialSongIds.filter { it in validById }
                }

                val playlistId = playlistDao.insertPlaylist(
                    PlaylistEntity(
                        name = trimmed,
                        description = description?.trim()?.takeIf { it.isNotEmpty() },
                        artworkUri = filteredIds.firstOrNull()?.let { validById[it]?.artworkUri },
                        songCount = filteredIds.size,
                        totalDuration = filteredIds.sumOf { validById[it]?.duration ?: 0L },
                        createdAt = now,
                        modifiedAt = now,
                    )
                )

                if (filteredIds.isNotEmpty()) {
                    val entries = filteredIds.mapIndexed { index, songId ->
                        PlaylistSongEntity(
                            playlistId = playlistId,
                            songId = songId,
                            orderIndex = index,
                            addedAt = now,
                        )
                    }
                    playlistDao.insertPlaylistSongs(entries)
                }

                playlistId
            }
        }
    }

    override suspend fun renamePlaylist(playlistId: Long, newName: String): FsxResult<Unit> {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) {
            return FsxResult.Error("Playlist name cannot be blank", code = ErrorCode.INVALID_FORMAT)
        }
        return runCatchingOp {
            txRunner.runInTransaction {
                val entity = playlistDao.getPlaylistById(playlistId)
                    ?: throw IllegalArgumentException("Playlist $playlistId not found")
                playlistDao.updatePlaylist(
                    entity.copy(
                        name = trimmed,
                        modifiedAt = System.currentTimeMillis(),
                    )
                )
            }
        }
    }

    override suspend fun deletePlaylist(playlistId: Long): FsxResult<Unit> =
        runCatchingOp {
            txRunner.runInTransaction {
                playlistDao.deletePlaylistById(playlistId)
            }
        }

    override suspend fun addSongToPlaylist(
        playlistId: Long,
        songId: Long,
        duplicatePolicy: DuplicatePolicy,
    ): FsxResult<Boolean> =
        when (val result = addSongsToPlaylist(playlistId, listOf(songId), duplicatePolicy)) {
            is FsxResult.Success -> FsxResult.Success(result.data > 0)
            is FsxResult.Error -> result
            is FsxResult.Loading -> FsxResult.Loading
        }

    override suspend fun addSongsToPlaylist(
        playlistId: Long,
        songIds: List<Long>,
        duplicatePolicy: DuplicatePolicy,
    ): FsxResult<Int> {
        if (songIds.isEmpty()) return FsxResult.Success(0)
        return runCatchingOp {
            txRunner.runInTransaction {
                val playlist = playlistDao.getPlaylistById(playlistId)
                    ?: throw IllegalArgumentException("Playlist $playlistId not found")

                val validSongIds = songDao.getSongsByIds(songIds.distinct())
                    .filter { !it.isHidden && it.isAvailable }
                    .map { it.id }
                    .toSet()

                val existingEntries = playlistDao.getPlaylistSongEntriesSync(playlistId)
                val existingIds = existingEntries.map { it.songId }.toSet()

                val toInsertIds = when (duplicatePolicy) {
                    DuplicatePolicy.SKIP -> songIds.distinct().filter { it in validSongIds && it !in existingIds }
                    DuplicatePolicy.ALLOW -> songIds.filter { it in validSongIds }
                }

                if (toInsertIds.isEmpty()) return@runInTransaction 0

                val now = System.currentTimeMillis()
                val startOrder = (existingEntries.maxOfOrNull { it.orderIndex } ?: -1) + 1
                val newEntries = toInsertIds.mapIndexed { offset, id ->
                    PlaylistSongEntity(
                        playlistId = playlistId,
                        songId = id,
                        orderIndex = startOrder + offset,
                        addedAt = now,
                    )
                }
                playlistDao.insertPlaylistSongs(newEntries)

                refreshPlaylistMetadata(playlist, now)
                toInsertIds.size
            }
        }
    }

    override suspend fun removeSongFromPlaylist(playlistId: Long, songId: Long): FsxResult<Unit> =
        runCatchingOp {
            txRunner.runInTransaction {
                val playlist = playlistDao.getPlaylistById(playlistId)
                    ?: throw IllegalArgumentException("Playlist $playlistId not found")

                val remaining = playlistDao.getPlaylistSongEntriesSync(playlistId)
                    .filterNot { it.songId == songId }
                    .mapIndexed { index, entry -> entry.copy(orderIndex = index) }

                playlistDao.replacePlaylistSongs(playlistId, remaining)
                refreshPlaylistMetadata(playlist, System.currentTimeMillis())
            }
        }

    override suspend fun reorderPlaylistSongs(
        playlistId: Long,
        fromIndex: Int,
        toIndex: Int,
    ): FsxResult<Unit> =
        runCatchingOp {
            txRunner.runInTransaction {
                val playlist = playlistDao.getPlaylistById(playlistId)
                    ?: throw IllegalArgumentException("Playlist $playlistId not found")

                val entries = playlistDao.getPlaylistSongEntriesSync(playlistId).toMutableList()
                if (fromIndex !in entries.indices || toIndex !in entries.indices) {
                    throw IndexOutOfBoundsException("Invalid reorder indices $fromIndex -> $toIndex for size ${entries.size}")
                }
                if (fromIndex == toIndex) return@runInTransaction

                val moved = entries.removeAt(fromIndex)
                entries.add(toIndex, moved)

                val reindexed = entries.mapIndexed { index, entry ->
                    entry.copy(orderIndex = index)
                }
                playlistDao.replacePlaylistSongs(playlistId, reindexed)
                playlistDao.updatePlaylist(playlist.copy(modifiedAt = System.currentTimeMillis()))
            }
        }

    override suspend fun saveQueueAsPlaylist(name: String, songs: List<Song>): FsxResult<Long> =
        createPlaylist(
            name = name,
            description = "Saved from queue",
            initialSongIds = songs.map { it.id },
            duplicatePolicy = DuplicatePolicy.SKIP,
        )

    private suspend fun refreshPlaylistMetadata(playlist: PlaylistEntity, now: Long) {
        val count = playlistDao.getAvailableSongCountSync(playlist.id)
        val totalDuration = playlistDao.getAvailableTotalDurationSync(playlist.id)
        val firstSongId = playlistDao.getPlaylistSongIdsSync(playlist.id).firstOrNull()
        val artworkUri = playlist.artworkUri
            ?: firstSongId?.let { songDao.getSongById(it)?.artworkUri }

        playlistDao.updatePlaylist(
            playlist.copy(
                artworkUri = artworkUri,
                songCount = count,
                totalDuration = totalDuration,
                modifiedAt = now,
            )
        )
    }

    private suspend fun <T> runCatchingOp(block: suspend () -> T): FsxResult<T> =
        try {
            FsxResult.Success(block())
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: IllegalArgumentException) {
            FsxResult.Error(e.message ?: "Invalid operation", cause = e, code = ErrorCode.INVALID_FORMAT)
        } catch (e: IndexOutOfBoundsException) {
            FsxResult.Error(e.message ?: "Index out of bounds", cause = e, code = ErrorCode.INVALID_FORMAT)
        } catch (e: Exception) {
            FsxResult.Error(e.message ?: "Database error", cause = e, code = ErrorCode.DATABASE_ERROR)
        }

    private fun PlaylistEntity.toDomain() = Playlist(
        id = id,
        name = name,
        description = description,
        artworkUri = artworkUri,
        songCount = songCount,
        totalDuration = totalDuration,
        createdAt = createdAt,
        modifiedAt = modifiedAt,
        isSmart = isSmart,
        sortOrder = sortOrder,
    )
}
