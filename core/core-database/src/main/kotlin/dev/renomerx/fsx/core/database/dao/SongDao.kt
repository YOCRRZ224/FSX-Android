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
import androidx.room.Update
import dev.renomerx.fsx.core.database.entity.SongEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SongDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(songs: List<SongEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertAllSync(songs: List<SongEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(song: SongEntity)

    @Query("SELECT * FROM songs WHERE is_hidden = 0 ORDER BY sort_title ASC")
    fun getAllSongs(): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE is_hidden = 0 ORDER BY sort_title ASC")
    suspend fun getAllSongsSync(): List<SongEntity>

    @Query("SELECT * FROM songs WHERE id = :id")
    suspend fun getSongById(id: Long): SongEntity?

    @Query("SELECT * FROM songs WHERE id = :id")
    fun observeSongById(id: Long): Flow<SongEntity?>

    @Query("SELECT * FROM songs WHERE id IN (:ids)")
    suspend fun getSongsByIds(ids: List<Long>): List<SongEntity>

    @Query("SELECT COUNT(*) FROM songs WHERE is_hidden = 0")
    fun getSongCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM songs WHERE is_hidden = 0")
    suspend fun getSongCountSync(): Int

    @Query("SELECT * FROM songs WHERE album_id = :albumId AND is_hidden = 0 ORDER BY disc_number ASC, track_number ASC")
    fun getSongsByAlbumId(albumId: Long): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE artist_name = :artistName AND is_hidden = 0 ORDER BY sort_title ASC")
    fun getSongsByArtistName(artistName: String): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE genre = :genre AND is_hidden = 0 ORDER BY sort_title ASC")
    fun getSongsByGenre(genre: String): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE folder_path = :folderPath AND is_hidden = 0 ORDER BY file_name ASC")
    fun getSongsByFolder(folderPath: String): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE is_favorite = 1 AND is_hidden = 0 ORDER BY favorite_date DESC")
    fun getFavoriteSongs(): Flow<List<SongEntity>>

    @Query("UPDATE songs SET is_favorite = :isFav, favorite_date = :date WHERE id = :id")
    suspend fun setFavorite(id: Long, isFav: Boolean, date: Long?)

    @Query("SELECT * FROM songs WHERE is_hidden = 0 ORDER BY date_added DESC LIMIT :limit")
    fun getRecentlyAdded(limit: Int = 50): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE last_played IS NOT NULL AND is_hidden = 0 ORDER BY last_played DESC LIMIT :limit")
    fun getRecentlyPlayed(limit: Int = 50): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE play_count > 0 AND is_hidden = 0 ORDER BY play_count DESC LIMIT :limit")
    fun getMostPlayed(limit: Int = 50): Flow<List<SongEntity>>

    @Query("UPDATE songs SET play_count = play_count + 1, last_played = :ts WHERE id = :id")
    suspend fun incrementPlayCount(id: Long, ts: Long)

    @Query("SELECT * FROM songs WHERE is_hidden = 0 AND (search_normalized LIKE '%' || :q || '%' OR title LIKE '%' || :q || '%' OR artist_name LIKE '%' || :q || '%') ORDER BY sort_title ASC LIMIT :limit")
    suspend fun searchSongs(q: String, limit: Int = 100): List<SongEntity>

    @Update
    suspend fun update(song: SongEntity)

    @Delete
    suspend fun delete(song: SongEntity)

    @Query("DELETE FROM songs WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("DELETE FROM songs")
    suspend fun deleteAll()

    @Query("DELETE FROM songs")
    fun deleteAllSync()

    @Query("SELECT id FROM songs")
    suspend fun getAllSongIds(): List<Long>

    @Query("SELECT DISTINCT folder_path FROM songs WHERE is_hidden = 0 ORDER BY folder_path ASC")
    fun getAllFolders(): Flow<List<String>>

    @Query("SELECT SUM(file_size) FROM songs WHERE is_hidden = 0")
    fun getTotalSize(): Flow<Long?>

    @Query("SELECT SUM(duration) FROM songs WHERE is_hidden = 0")
    fun getTotalDuration(): Flow<Long?>
}