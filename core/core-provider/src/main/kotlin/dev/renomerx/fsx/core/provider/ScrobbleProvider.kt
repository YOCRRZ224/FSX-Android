/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package dev.renomerx.fsx.core.provider

import dev.renomerx.fsx.core.common.result.FsxResult

data class ScrobbleData(
    val title: String,
    val artist: String,
    val album: String?,
    val albumArtist: String?,
    val duration: Long?,        // seconds
    val trackNumber: Int?,
    val timestamp: Long,        // epoch seconds
)

interface ScrobbleProvider {
    val name: String
    val isAuthenticated: Boolean

    suspend fun authenticate(token: String): FsxResult<Unit>
    suspend fun deauthenticate()
    suspend fun scrobble(data: ScrobbleData): FsxResult<Unit>
    suspend fun updateNowPlaying(data: ScrobbleData): FsxResult<Unit>
}