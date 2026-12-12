/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package dev.renomerx.fsx.core.model

/**
 * Represents the current playback state observable by the UI.
 */
data class PlayerState(
    val currentSong: Song? = null,
    val isPlaying: Boolean = false,
    val position: Long = 0L,
    val duration: Long = 0L,
    val bufferedPosition: Long = 0L,
    val shuffleMode: ShuffleMode = ShuffleMode.OFF,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val playbackSpeed: Float = 1.0f,
    val isLoading: Boolean = false,
    val error: String? = null,
    val queueSize: Int = 0,
    val currentQueueIndex: Int = -1,
) {
    val progress: Float
        get() = if (duration > 0) position.toFloat() / duration.toFloat() else 0f

    val hasNext: Boolean
        get() = currentQueueIndex < queueSize - 1 || repeatMode == RepeatMode.ALL

    val hasPrevious: Boolean
        get() = currentQueueIndex > 0 || repeatMode == RepeatMode.ALL
}