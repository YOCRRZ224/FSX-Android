/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package dev.renomerx.fsx.core.model

import kotlinx.serialization.Serializable

@Serializable
data class Album(
    val id: Long,
    val name: String,
    val sortName: String,
    val artist: String?,
    val year: Int?,
    val songCount: Int,
    val totalDuration: Long,
    val artworkUri: String?,
    val dateAdded: Long,
    val isFavorite: Boolean,
)