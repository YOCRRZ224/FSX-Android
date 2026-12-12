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
    tableName = "albums",
    indices = [Index("name"), Index("artist"), Index("year")]
)
data class AlbumEntity(
    @PrimaryKey
    val id: Long,

    val name: String,

    @ColumnInfo(name = "sort_name")
    val sortName: String,

    val artist: String?,

    val year: Int?,

    @ColumnInfo(name = "song_count")
    val songCount: Int,

    @ColumnInfo(name = "total_duration")
    val totalDuration: Long,

    @ColumnInfo(name = "artwork_uri")
    val artworkUri: String?,

    @ColumnInfo(name = "date_added")
    val dateAdded: Long,

    @ColumnInfo(name = "is_favorite")
    val isFavorite: Boolean = false,
)