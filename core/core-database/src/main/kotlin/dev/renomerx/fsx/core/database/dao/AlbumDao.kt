/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import dev.renomerx.fsx.core.database.entity.AlbumEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AlbumDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(albums: List<AlbumEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun insertAllSync(albums: List<AlbumEntity>)
    @Query("SELECT * FROM albums ORDER BY sort_name ASC") fun getAllAlbums(): Flow<List<AlbumEntity>>
    @Query("SELECT * FROM albums") fun getAllAlbumsSync(): List<AlbumEntity>
    @Query("SELECT * FROM albums WHERE id = :id") suspend fun getAlbumById(id: Long): AlbumEntity?
    @Query("SELECT * FROM albums WHERE id = :id") fun observeAlbumById(id: Long): Flow<AlbumEntity?>
    @Query("SELECT * FROM albums WHERE artist = :artist ORDER BY year DESC, sort_name ASC") fun getAlbumsByArtist(artist: String): Flow<List<AlbumEntity>>
    @Query("SELECT * FROM albums WHERE is_favorite = 1 ORDER BY sort_name ASC") fun getFavoriteAlbums(): Flow<List<AlbumEntity>>
    @Query("UPDATE albums SET is_favorite = :isFav WHERE id = :id") suspend fun setFavorite(id: Long, isFav: Boolean)
    @Query("SELECT COUNT(*) FROM albums") fun getAlbumCount(): Flow<Int>
    @Query("DELETE FROM albums WHERE id IN (:ids)") fun deleteByIdsSync(ids: List<Long>)
    @Query("DELETE FROM albums") suspend fun deleteAll()
    @Query("DELETE FROM albums") fun deleteAllSync()
}