/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package dev.renomerx.fsx.core.database.mapper

import dev.renomerx.fsx.core.database.entity.ArtistEntity
import dev.renomerx.fsx.core.model.Artist

fun ArtistEntity.toDomain(): Artist = Artist(
    id = id,
    name = name,
    sortName = sortName,
    songCount = songCount,
    albumCount = albumCount,
    artworkUri = artworkUri,
    isFavorite = isFavorite,
)