/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package dev.renomerx.fsx.core.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import dev.renomerx.fsx.core.database.entity.PlaylistEntity
import dev.renomerx.fsx.core.database.entity.PlaylistSongEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaylistDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Update
    suspend fun updatePlaylist(playlist: PlaylistEntity)

    @Delete
    suspend fun deletePlaylist(playlist: PlaylistEntity)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deletePlaylistById(id: Long)

    @Query("SELECT * FROM playlists ORDER BY sort_order ASC, name ASC")
    fun getAllPlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT id FROM playlists")
    fun getAllPlaylistIdsSync(): List<Long>

    @Query("SELECT * FROM playlists WHERE id = :id")
    suspend fun getPlaylistById(id: Long): PlaylistEntity?

    @Query("SELECT * FROM playlists WHERE id = :id")
    fun observePlaylistById(id: Long): Flow<PlaylistEntity?>

    // === Playlist Songs ===

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistSongs(songs: List<PlaylistSongEntity>)

    @Query("SELECT song_id FROM playlist_songs WHERE playlist_id = :playlistId ORDER BY order_index ASC")
    fun getPlaylistSongIds(playlistId: Long): Flow<List<Long>>

    @Query("SELECT song_id FROM playlist_songs WHERE playlist_id = :playlistId ORDER BY order_index ASC")
    suspend fun getPlaylistSongIdsSync(playlistId: Long): List<Long>

    @Query("SELECT * FROM playlist_songs WHERE playlist_id = :playlistId ORDER BY order_index ASC")
    suspend fun getPlaylistSongEntriesSync(playlistId: Long): List<PlaylistSongEntity>

    @Query("DELETE FROM playlist_songs WHERE playlist_id = :playlistId AND song_id = :songId")
    suspend fun removeFromPlaylist(playlistId: Long, songId: Long)

    @Query("DELETE FROM playlist_songs WHERE playlist_id = :playlistId")
    suspend fun clearPlaylist(playlistId: Long)

    @Query("SELECT COUNT(*) FROM playlists")
    fun getPlaylistCount(): Flow<Int>

    @Query(
        """
        SELECT COUNT(ps.song_id)
        FROM playlist_songs ps
        INNER JOIN songs s ON s.id = ps.song_id
        WHERE ps.playlist_id = :playlistId AND s.is_hidden = 0 AND s.is_available = 1
        """
    )
    suspend fun getAvailableSongCountSync(playlistId: Long): Int

    @Query(
        """
        SELECT COALESCE(SUM(s.duration), 0)
        FROM playlist_songs ps
        INNER JOIN songs s ON s.id = ps.song_id
        WHERE ps.playlist_id = :playlistId AND s.is_hidden = 0 AND s.is_available = 1
        """
    )
    suspend fun getAvailableTotalDurationSync(playlistId: Long): Long

    @Query(
        """
        SELECT COUNT(ps.song_id)
        FROM playlist_songs ps
        INNER JOIN songs s ON s.id = ps.song_id
        WHERE ps.playlist_id = :playlistId AND s.is_hidden = 0 AND s.is_available = 1
        """
    )
    fun getAvailableSongCountRawSync(playlistId: Long): Int

    @Query(
        """
        SELECT COALESCE(SUM(s.duration), 0)
        FROM playlist_songs ps
        INNER JOIN songs s ON s.id = ps.song_id
        WHERE ps.playlist_id = :playlistId AND s.is_hidden = 0 AND s.is_available = 1
        """
    )
    fun getAvailableTotalDurationRawSync(playlistId: Long): Long

    @Query("UPDATE playlists SET song_count = :songCount, total_duration = :totalDuration, modified_at = :modifiedAt WHERE id = :playlistId")
    suspend fun updatePlaylistStats(playlistId: Long, songCount: Int, totalDuration: Long, modifiedAt: Long)

    @Query("UPDATE playlists SET song_count = :songCount, total_duration = :totalDuration, modified_at = :modifiedAt WHERE id = :playlistId")
    fun updatePlaylistStatsSync(playlistId: Long, songCount: Int, totalDuration: Long, modifiedAt: Long)

    @Transaction
    suspend fun replacePlaylistSongs(playlistId: Long, entries: List<PlaylistSongEntity>) {
        clearPlaylist(playlistId)
        if (entries.isNotEmpty()) {
            insertPlaylistSongs(entries)
        }
    }
}
