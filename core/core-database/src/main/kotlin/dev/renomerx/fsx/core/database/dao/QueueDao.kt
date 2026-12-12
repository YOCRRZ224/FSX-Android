/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package dev.renomerx.fsx.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import dev.renomerx.fsx.core.database.entity.QueueItemEntity
import dev.renomerx.fsx.core.database.entity.QueueStateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface QueueDao {

    // === Queue Items ===

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQueueItems(items: List<QueueItemEntity>)

    @Query("SELECT * FROM queue_items ORDER BY order_index ASC")
    fun getQueueItems(): Flow<List<QueueItemEntity>>

    @Query("SELECT * FROM queue_items ORDER BY order_index ASC")
    suspend fun getQueueItemsSync(): List<QueueItemEntity>

    @Query("DELETE FROM queue_items")
    suspend fun clearQueue()

    // === Queue State ===

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveQueueState(state: QueueStateEntity)

    @Query("SELECT * FROM queue_state WHERE id = 0")
    suspend fun getQueueState(): QueueStateEntity?

    @Query("SELECT * FROM queue_state WHERE id = 0")
    fun observeQueueState(): Flow<QueueStateEntity?>

    // === Atomic Operations ===

    @Transaction
    suspend fun replaceQueue(items: List<QueueItemEntity>, state: QueueStateEntity) {
        clearQueue()
        insertQueueItems(items)
        saveQueueState(state)
    }
}