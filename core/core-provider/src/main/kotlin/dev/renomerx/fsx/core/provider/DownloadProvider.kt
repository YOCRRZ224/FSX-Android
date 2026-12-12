/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.provider

import dev.renomerx.fsx.core.common.result.FsxResult
import kotlinx.coroutines.flow.Flow

data class DownloadRequest(
    val resolvedTrack: ResolvedTrack,
    val outputPath: String,
    val embedArtwork: Boolean = true,
    val embedMetadata: Boolean = true,
)

data class DownloadProgress(
    val trackTitle: String,
    val progress: Float,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val status: DownloadStatus,
)

enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    PROCESSING,
    COMPLETED,
    FAILED,
    CANCELLED,
}

interface DownloadProvider {
    val name: String
    val isAvailable: Boolean
    suspend fun download(request: DownloadRequest): FsxResult<String>
    fun observeProgress(trackTitle: String): Flow<DownloadProgress>
    suspend fun cancel(trackTitle: String)
}