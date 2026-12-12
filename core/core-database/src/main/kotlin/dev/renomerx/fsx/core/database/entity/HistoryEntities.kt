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
    tableName = "play_history",
    indices = [Index("song_id"), Index("played_at")]
)
data class PlayHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    @ColumnInfo(name = "song_id")
    val songId: Long,

    @ColumnInfo(name = "played_at")
    val playedAt: Long,

    val duration: Long,

    @ColumnInfo(name = "completed_percent")
    val completedPercent: Float,
)

@Entity(
    tableName = "lyrics_cache",
    indices = [Index("song_id", unique = true)]
)
data class LyricsCacheEntity(
    @PrimaryKey
    @ColumnInfo(name = "song_id")
    val songId: Long,

    @ColumnInfo(name = "plain_text")
    val plainText: String?,

    @ColumnInfo(name = "synced_text")
    val syncedText: String?,

    @ColumnInfo(name = "sync_type")
    val syncType: String?,

    val source: String?,

    @ColumnInfo(name = "has_translation")
    val hasTranslation: Boolean = false,

    @ColumnInfo(name = "translation_text")
    val translationText: String?,

    val offset: Long = 0,

    @ColumnInfo(name = "fetched_at")
    val fetchedAt: Long,

    @ColumnInfo(name = "is_edited")
    val isEdited: Boolean = false,
)