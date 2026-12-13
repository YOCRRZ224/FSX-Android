/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import dev.renomerx.fsx.core.database.entity.ArtistEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ArtistDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(artists: List<ArtistEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun insertAllSync(artists: List<ArtistEntity>)
    @Query("SELECT * FROM artists ORDER BY sort_name ASC") fun getAllArtists(): Flow<List<ArtistEntity>>
    @Query("SELECT * FROM artists") fun getAllArtistsSync(): List<ArtistEntity>
    @Query("SELECT * FROM artists WHERE id = :id") suspend fun getArtistById(id: Long): ArtistEntity?
    @Query("SELECT * FROM artists WHERE is_favorite = 1 ORDER BY sort_name ASC") fun getFavoriteArtists(): Flow<List<ArtistEntity>>
    @Query("UPDATE artists SET is_favorite = :isFav WHERE id = :id") suspend fun setFavorite(id: Long, isFav: Boolean)
    @Query("SELECT COUNT(*) FROM artists") fun getArtistCount(): Flow<Int>
    @Query("DELETE FROM artists WHERE id IN (:ids)") fun deleteByIdsSync(ids: List<Long>)
    @Query("DELETE FROM artists") suspend fun deleteAll()
    @Query("DELETE FROM artists") fun deleteAllSync()
}