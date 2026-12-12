/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package dev.renomerx.fsx.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import dev.renomerx.fsx.core.database.entity.PlayHistoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface HistoryDao {

    @Insert
    suspend fun insertHistory(entry: PlayHistoryEntity)

    @Query("SELECT * FROM play_history ORDER BY played_at DESC LIMIT :limit")
    fun getRecentHistory(limit: Int = 100): Flow<List<PlayHistoryEntity>>

    @Query("""
        SELECT song_id, COUNT(*) as count 
        FROM play_history 
        GROUP BY song_id 
        ORDER BY count DESC 
        LIMIT :limit
    """)
    suspend fun getMostPlayedSongIds(limit: Int = 50): List<SongPlayCount>

    @Query("SELECT SUM(duration) FROM play_history WHERE played_at >= :since")
    suspend fun getTotalListeningTime(since: Long): Long?

    @Query("SELECT COUNT(DISTINCT song_id) FROM play_history WHERE played_at >= :since")
    suspend fun getUniqueTracksPlayed(since: Long): Int

    @Query("DELETE FROM play_history")
    suspend fun clearHistory()
}

data class SongPlayCount(
    val song_id: Long,
    val count: Int,
)