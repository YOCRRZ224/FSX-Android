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
    tableName = "artists",
    indices = [Index("name")]
)
data class ArtistEntity(
    @PrimaryKey
    val id: Long,

    val name: String,

    @ColumnInfo(name = "sort_name")
    val sortName: String,

    @ColumnInfo(name = "song_count")
    val songCount: Int,

    @ColumnInfo(name = "album_count")
    val albumCount: Int,

    @ColumnInfo(name = "artwork_uri")
    val artworkUri: String?,

    @ColumnInfo(name = "is_favorite")
    val isFavorite: Boolean = false,
)