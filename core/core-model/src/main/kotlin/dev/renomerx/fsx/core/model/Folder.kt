/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package dev.renomerx.fsx.core.model

import kotlinx.serialization.Serializable

@Serializable
data class Folder(
    val id: Long,
    val path: String,
    val name: String,
    val songCount: Int,
    val isExcluded: Boolean,
    val isPinned: Boolean,
)