/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package dev.renomerx.fsx.core.model

import kotlinx.serialization.Serializable

@Serializable
data class QueueState(
    val items: List<QueueItem>,
    val currentIndex: Int,
    val currentPosition: Long,
    val shuffleMode: ShuffleMode,
    val repeatMode: RepeatMode,
    val shuffleSeed: Long?,
)

@Serializable
data class QueueItem(
    val id: Long,
    val song: Song,
    val orderIndex: Int,
    val originalIndex: Int,
    val isCurrentTrack: Boolean,
)

@Serializable
enum class ShuffleMode {
    OFF,
    ON,
    WEIGHTED,
}

@Serializable
enum class RepeatMode {
    OFF,
    ALL,
    ONE,
}