/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * FSX Music Player — https://github.com/renomerx/FSX-Android
 */

package dev.renomerx.fsx.core.common.result

import kotlinx.coroutines.CancellationException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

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
    ) : FsxResult<Nothing> {
        fun userMessage(): String = code.toUserMessage(message)
        val isRetryable: Boolean get() = code.isRetryable
    }

    data object Loading : FsxResult<Nothing>

    val isSuccess: Boolean get() = this is Success
    val isError: Boolean get() = this is Error
    val isLoading: Boolean get() = this is Loading

    fun getOrNull(): T? = when (this) {
        is Success -> data
        else -> null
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
    UNSUPPORTED_TRACK,
    UNAUTHORIZED,
    RATE_LIMITED,
    INSUFFICIENT_STORAGE,
    INVALID_URL,
    CORRUPT_MEDIA;

    val isRetryable: Boolean
        get() = when (this) {
            NETWORK_ERROR, TIMEOUT, RATE_LIMITED -> true
            PERMISSION_DENIED,
            FILE_NOT_FOUND,
            INVALID_FORMAT,
            PARSE_ERROR,
            DATABASE_ERROR,
            PLAYBACK_ERROR,
            PROVIDER_UNAVAILABLE,
            CANCELLED,
            UNSUPPORTED_TRACK,
            UNAUTHORIZED,
            INSUFFICIENT_STORAGE,
            INVALID_URL,
            CORRUPT_MEDIA,
            UNKNOWN -> false
        }

    fun toUserMessage(detail: String? = null): String {
        val cleanDetail = detail?.takeIf { it.isNotBlank() }
        return when (this) {
            PERMISSION_DENIED -> cleanDetail ?: "Storage or media permission is required to complete this action."
            FILE_NOT_FOUND -> cleanDetail ?: "The requested file or track could not be found."
            INVALID_FORMAT -> cleanDetail ?: "The file format or media container is not supported."
            NETWORK_ERROR -> cleanDetail ?: "Network connection unavailable. Your local library remains offline-ready."
            PARSE_ERROR -> cleanDetail ?: "Received an unreadable response from the provider."
            DATABASE_ERROR -> cleanDetail ?: "Could not save changes to the local music database."
            PLAYBACK_ERROR -> cleanDetail ?: "Unable to play this track. It may be missing or corrupted."
            PROVIDER_UNAVAILABLE -> cleanDetail ?: "This music provider is currently disabled or unavailable."
            TIMEOUT -> cleanDetail ?: "The request timed out. Check your connection and try again."
            CANCELLED -> cleanDetail ?: "Operation cancelled."
            UNSUPPORTED_TRACK -> cleanDetail ?: "This track cannot be streamed or downloaded from this provider."
            UNAUTHORIZED -> cleanDetail ?: "Provider authorization is missing or has expired."
            RATE_LIMITED -> cleanDetail ?: "Provider rate limit reached. Please wait a moment before retrying."
            INSUFFICIENT_STORAGE -> cleanDetail ?: "Not enough free storage space to complete the download."
            INVALID_URL -> cleanDetail ?: "Blocked an invalid or insecure media URL."
            CORRUPT_MEDIA -> cleanDetail ?: "Downloaded audio failed container verification and was discarded."
            UNKNOWN -> cleanDetail ?: "Something went wrong. Please try again."
        }
    }
}

fun <T> FsxResult<T>.getOrDefault(default: T): T = when (this) {
    is FsxResult.Success -> data
    else -> default
}

fun Throwable.toFsxError(defaultMessage: String = "Operation failed"): FsxResult.Error {
    if (this is CancellationException) throw this
    val mappedCode = when (this) {
        is SecurityException -> ErrorCode.PERMISSION_DENIED
        is SocketTimeoutException -> ErrorCode.TIMEOUT
        is UnknownHostException -> ErrorCode.NETWORK_ERROR
        is SSLException -> ErrorCode.NETWORK_ERROR
        is IOException -> {
            val msg = message.orEmpty().lowercase()
            when {
                "no space" in msg || "enospc" in msg -> ErrorCode.INSUFFICIENT_STORAGE
                "not found" in msg || "enoent" in msg -> ErrorCode.FILE_NOT_FOUND
                else -> ErrorCode.NETWORK_ERROR
            }
        }
        is IllegalArgumentException -> {
            val msg = message.orEmpty().lowercase()
            if ("url" in msg || "https" in msg || "redirect" in msg) ErrorCode.INVALID_URL else ErrorCode.PARSE_ERROR
        }
        else -> ErrorCode.UNKNOWN
    }
    return FsxResult.Error(
        message = message?.takeIf { it.isNotBlank() } ?: defaultMessage,
        cause = this,
        code = mappedCode,
    )
}

/**
 * Run a suspending block and wrap the result with structured domain error mapping.
 */
suspend fun <T> runCatchingFsx(block: suspend () -> T): FsxResult<T> {
    return try {
        FsxResult.Success(block())
    } catch (e: CancellationException) {
        throw e // Never catch cancellation
    } catch (e: Exception) {
        e.toFsxError()
    }
}
