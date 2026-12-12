/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package dev.renomerx.fsx.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "queue_items",
    indices = [Index("order_index")]
)
data class QueueItemEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    @ColumnInfo(name = "song_id")
    val songId: Long,

    @ColumnInfo(name = "order_index")
    val orderIndex: Int,

    @ColumnInfo(name = "original_index")
    val originalIndex: Int,

    @ColumnInfo(name = "is_current_track")
    val isCurrentTrack: Boolean = false,
)

@Entity(tableName = "queue_state")
data class QueueStateEntity(
    @PrimaryKey
    val id: Int = 0,

    @ColumnInfo(name = "current_song_id")
    val currentSongId: Long?,

    @ColumnInfo(name = "current_position")
    val currentPosition: Long,

    @ColumnInfo(name = "shuffle_mode")
    val shuffleMode: Int,

    @ColumnInfo(name = "repeat_mode")
    val repeatMode: Int,

    @ColumnInfo(name = "shuffle_seed")
    val shuffleSeed: Long?,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)