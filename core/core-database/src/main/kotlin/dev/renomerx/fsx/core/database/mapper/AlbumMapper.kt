/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package dev.renomerx.fsx.core.database.mapper

import dev.renomerx.fsx.core.database.entity.AlbumEntity
import dev.renomerx.fsx.core.model.Album

fun AlbumEntity.toDomain(): Album = Album(
    id = id,
    name = name,
    sortName = sortName,
    artist = artist,
    year = year,
    songCount = songCount,
    totalDuration = totalDuration,
    artworkUri = artworkUri,
    dateAdded = dateAdded,
    isFavorite = isFavorite,
)