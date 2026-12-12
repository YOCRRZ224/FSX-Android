/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * FSX Music Player — https://github.com/renomerx/fsx
 */

package dev.renomerx.fsx.core.common.result

/**
 * A sealed result type for operations that can succeed or fail,
 * providing structured error handling throughout the application.
 */
sealed interface FsxResult<out T> {

    data class Success<T>(val data: T) : FsxResult<T>

    data class Error(
        val message: String,
        val cause: Throwable? = null,
        val code: ErrorCode = ErrorCode.UNKNOWN,
    ) : FsxResult<Nothing>

    data object Loading : FsxResult<Nothing>

    val isSuccess: Boolean get() = this is Success
    val isError: Boolean get() = this is Error
    val isLoading: Boolean get() = this is Loading

    fun getOrNull(): T? = when (this) {
        is Success -> data
        else -> null
    }

    fun getOrDefault(default: @UnsafeVariance T): T = when (this) {
        is Success -> data
        else -> default
    }

    fun <R> map(transform: (T) -> R): FsxResult<R> = when (this) {
        is Success -> Success(transform(data))
        is Error -> this
        is Loading -> Loading
    }

    suspend fun <R> suspendMap(transform: suspend (T) -> R): FsxResult<R> = when (this) {
        is Success -> Success(transform(data))
        is Error -> this
        is Loading -> Loading
    }
}

enum class ErrorCode {
    UNKNOWN,
    PERMISSION_DENIED,
    FILE_NOT_FOUND,
    INVALID_FORMAT,
    NETWORK_ERROR,
    PARSE_ERROR,
    DATABASE_ERROR,
    PLAYBACK_ERROR,
    PROVIDER_UNAVAILABLE,
    TIMEOUT,
    CANCELLED,
}

/**
 * Run a suspending block and wrap the result.
 */
suspend fun <T> runCatchingFsx(block: suspend () -> T): FsxResult<T> {
    return try {
        FsxResult.Success(block())
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e // Never catch cancellation
    } catch (e: Exception) {
        FsxResult.Error(
            message = e.message ?: "Unknown error",
            cause = e,
        )
    }
}