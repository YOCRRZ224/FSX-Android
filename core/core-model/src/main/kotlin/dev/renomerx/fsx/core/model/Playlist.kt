/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package dev.renomerx.fsx.core.model

import kotlinx.serialization.Serializable

@Serializable
data class Playlist(
    val id: Long,
    val name: String,
    val description: String?,
    val artworkUri: String?,
    val songCount: Int,
    val totalDuration: Long,
    val createdAt: Long,
    val modifiedAt: Long,
    val isSmart: Boolean,
    val sortOrder: Int,
)