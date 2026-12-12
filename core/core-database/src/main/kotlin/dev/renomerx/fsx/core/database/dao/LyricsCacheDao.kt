/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package dev.renomerx.fsx.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import dev.renomerx.fsx.core.database.entity.LyricsCacheEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface LyricsCacheDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(lyrics: LyricsCacheEntity)

    @Query("SELECT * FROM lyrics_cache WHERE song_id = :songId")
    suspend fun getLyricsForSong(songId: Long): LyricsCacheEntity?

    @Query("SELECT * FROM lyrics_cache WHERE song_id = :songId")
    fun observeLyricsForSong(songId: Long): Flow<LyricsCacheEntity?>

    @Query("DELETE FROM lyrics_cache WHERE song_id = :songId")
    suspend fun deleteLyricsForSong(songId: Long)

    @Query("SELECT COUNT(*) FROM lyrics_cache")
    fun getCacheCount(): Flow<Int>

    @Query("DELETE FROM lyrics_cache WHERE is_edited = 0")
    suspend fun clearNonEditedCache()
}