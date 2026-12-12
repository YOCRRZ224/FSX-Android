/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package dev.renomerx.fsx.core.model

import kotlinx.serialization.Serializable

@Serializable
data class Artist(
    val id: Long,
    val name: String,
    val sortName: String,
    val songCount: Int,
    val albumCount: Int,
    val artworkUri: String?,
    val isFavorite: Boolean,
)