/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.scanner.download

import dev.renomerx.fsx.core.common.result.ErrorCode

enum class DownloadJobState {
    QUEUED,
    RESOLVING,
    DOWNLOADING,
    VERIFYING,
    IMPORTING,
    COMPLETED,
    FAILED,
    CANCELLED;

    val isTerminal: Boolean get() = this == COMPLETED || this == FAILED || this == CANCELLED
    val isActive: Boolean get() = !isTerminal

    companion object {
        fun fromRaw(raw: String): DownloadJobState = when (raw.uppercase()) {
            "QUEUED" -> QUEUED
            "RESOLVING" -> RESOLVING
            "DOWNLOADING" -> DOWNLOADING
            "VERIFYING", "PROCESSING" -> VERIFYING
            "IMPORTING" -> IMPORTING
            "COMPLETED", "DONE" -> COMPLETED
            "FAILED" -> FAILED
            "CANCELLED" -> CANCELLED
            else -> FAILED
        }
    }
}

data class TransferMetrics(
    val progress: Float,
    val speedBytesPerSec: Long,
    val etaSeconds: Int?,
)

/**
 * Pure domain state machine and progress/retry rules for persistent downloads.
 */
object DownloadStateMachine {

    const val MAX_RETRY_ATTEMPTS = 3

    fun canTransition(from: DownloadJobState, to: DownloadJobState): Boolean {
        if (from == to) return true
        return when (from) {
            DownloadJobState.QUEUED -> to in setOf(DownloadJobState.RESOLVING, DownloadJobState.CANCELLED, DownloadJobState.FAILED)
            DownloadJobState.RESOLVING -> to in setOf(DownloadJobState.DOWNLOADING, DownloadJobState.QUEUED, DownloadJobState.FAILED, DownloadJobState.CANCELLED)
            DownloadJobState.DOWNLOADING -> to in setOf(DownloadJobState.VERIFYING, DownloadJobState.FAILED, DownloadJobState.CANCELLED, DownloadJobState.QUEUED)
            DownloadJobState.VERIFYING -> to in setOf(DownloadJobState.IMPORTING, DownloadJobState.FAILED, DownloadJobState.CANCELLED)
            DownloadJobState.IMPORTING -> to in setOf(DownloadJobState.COMPLETED, DownloadJobState.FAILED, DownloadJobState.CANCELLED)
            DownloadJobState.FAILED -> to == DownloadJobState.QUEUED // explicit retry
            DownloadJobState.COMPLETED, DownloadJobState.CANCELLED -> false
        }
    }

    fun shouldRetry(errorCode: ErrorCode, currentAttemptCount: Int): Boolean =
        errorCode.isRetryable && currentAttemptCount < MAX_RETRY_ATTEMPTS

    fun computeMetrics(
        bytesDownloaded: Long,
        totalBytes: Long,
        elapsedMs: Long,
    ): TransferMetrics {
        val safeElapsedMs = elapsedMs.coerceAtLeast(1L)
        val speedBps = (bytesDownloaded * 1000L) / safeElapsedMs
        val progress = if (totalBytes > 0L) {
            (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        val eta = if (totalBytes > bytesDownloaded && speedBps > 0L) {
            val remainingBytes = totalBytes - bytesDownloaded
            ((remainingBytes + speedBps - 1L) / speedBps).toInt().coerceAtLeast(1)
        } else {
            null
        }
        return TransferMetrics(
            progress = progress,
            speedBytesPerSec = speedBps,
            etaSeconds = eta,
        )
    }

    fun canResumeDownload(
        existingTempBytes: Long,
        acceptRangesHeader: String?,
        previousEtag: String?,
        currentEtag: String?,
    ): Boolean {
        if (existingTempBytes <= 0L) return false
        val acceptsBytes = acceptRangesHeader?.contains("bytes", ignoreCase = true) == true
        if (!acceptsBytes) return false
        if (previousEtag.isNullOrBlank() || currentEtag.isNullOrBlank()) return false
        if (previousEtag.startsWith("W/") || currentEtag.startsWith("W/")) return false
        return previousEtag == currentEtag
    }
}
