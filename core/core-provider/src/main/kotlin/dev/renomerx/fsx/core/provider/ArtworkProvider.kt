/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package dev.renomerx.fsx.core.provider

import dev.renomerx.fsx.core.common.result.FsxResult

interface ArtworkProvider {
    val name: String
    val isAvailable: Boolean

    suspend fun fetchArtwork(
        title: String?,
        artist: String?,
        album: String?,
    ): FsxResult<ByteArray>

    suspend fun fetchArtworkUrl(
        title: String?,
        artist: String?,
        album: String?,
    ): FsxResult<String>
}