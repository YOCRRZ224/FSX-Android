/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * DownloadWorker — Persistent, hardened WorkManager worker for authorized downloads.
 *
 * Lifecycle:
 *   QUEUED -> RESOLVING -> DOWNLOADING -> VERIFYING -> IMPORTING -> COMPLETED | FAILED | CANCELLED
 */
package dev.renomerx.fsx.core.scanner.download

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dev.renomerx.fsx.core.common.result.ErrorCode
import dev.renomerx.fsx.core.common.result.FsxResult
import dev.renomerx.fsx.core.database.FsxDatabase
import dev.renomerx.fsx.core.scanner.MediaStoreScanner
import dev.renomerx.fsx.core.scanner.storage.FsxStorageManager
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.FileOutputStream

class DownloadWorker(
    context: Context,
    params : WorkerParameters,
) : CoroutineWorker(context, params) {

    companion object {
        const val KEY_JOB_ID = "job_id"
        const val KEY_MAX_SIZE_MB = "max_size_mb"
        private const val PROGRESS_THROTTLE_MS = 250L
        private const val PROGRESS_MIN_DELTA = 0.02f
        private const val BUFFER_BYTES = 16_384

        private val sharedClient: HttpClient by lazy {
            HttpClient(OkHttp) {
                followRedirects = false
                install(HttpTimeout) {
                    connectTimeoutMillis = 15_000
                    socketTimeoutMillis = 30_000
                    requestTimeoutMillis = 300_000
                }
            }
        }
    }

    override suspend fun doWork(): Result {
        val jobId = inputData.getString(KEY_JOB_ID) ?: return Result.failure()
        val maxSizeMb = inputData.getInt(KEY_MAX_SIZE_MB, 150).coerceIn(10, 2048)
        val maxBytes = maxSizeMb.toLong() * 1024L * 1024L

        val db = FsxDatabase.getDatabase(applicationContext)
        val jobDao = db.downloadJobDao()
        val storageManager = FsxStorageManager(applicationContext)

        val job = jobDao.getJobById(jobId) ?: run {
            Timber.e("Download job $jobId not found")
            return Result.failure()
        }

        if (DownloadJobState.fromRaw(job.status) == DownloadJobState.CANCELLED || isStopped) {
            return Result.success()
        }

        val initialUrl = job.sourceUrl ?: run {
            jobDao.updateStatus(
                id = jobId,
                status = DownloadJobState.FAILED.name,
                time = System.currentTimeMillis(),
                path = null,
                error = "No download URL provided",
                errorCode = ErrorCode.INVALID_URL.name,
            )
            return Result.failure()
        }

        when (val urlCheck = UrlSecurityValidator.validate(initialUrl)) {
            is FsxResult.Error -> {
                jobDao.updateStatus(
                    id = jobId,
                    status = DownloadJobState.FAILED.name,
                    time = System.currentTimeMillis(),
                    path = null,
                    error = urlCheck.userMessage(),
                    errorCode = ErrorCode.INVALID_URL.name,
                )
                return Result.failure()
            }
            else -> Unit
        }

        val tempFile = job.tempPath?.let { File(it) } ?: storageManager.createStagedTempFile(jobId)
        val nextAttempt = job.attemptCount + 1
        jobDao.incrementAttempt(jobId)
        jobDao.updateProgress(jobId, DownloadJobState.RESOLVING.name, 0f, 0L, 0L, 0L, null)
        jobDao.updateTempInfo(jobId, job.etag, tempFile.absolutePath)

        return withContext(Dispatchers.IO) {
            var deleteTempOnExit = true
            try {
                var targetUrl = initialUrl
                var redirectsRemaining = UrlSecurityValidator.MAX_REDIRECT_HOPS
                var finalResult: Result? = null

                while (finalResult == null) {
                    currentCoroutineContext().ensureActive()

                    val existingBytes = if (tempFile.exists()) tempFile.length() else 0L
                    val jobEtag = job.etag
                    val canOfferRange = existingBytes > 0L && !jobEtag.isNullOrBlank() && !jobEtag.startsWith("W/")

                    sharedClient.prepareGet(targetUrl) {
                        if (canOfferRange) {
                            header(HttpHeaders.Range, "bytes=$existingBytes-")
                        }
                    }.execute { response ->
                        val status = response.status

                        if (status.value in 300..399) {
                            if (redirectsRemaining <= 0) {
                                throw DownloadWorkerException(
                                    ErrorCode.INVALID_URL,
                                    "Too many HTTP redirects while resolving media",
                                )
                            }
                            redirectsRemaining--
                            val nextUrlResult = UrlSecurityValidator.resolveAndValidateRedirect(
                                currentUrl = targetUrl,
                                locationHeader = response.headers[HttpHeaders.Location],
                            )
                            when (nextUrlResult) {
                                is FsxResult.Success -> targetUrl = nextUrlResult.data
                                is FsxResult.Error -> throw DownloadWorkerException(ErrorCode.INVALID_URL, nextUrlResult.message)
                                is FsxResult.Loading -> throw DownloadWorkerException(ErrorCode.INVALID_URL, "Redirect resolution failed")
                            }
                            return@execute
                        }

                        finalResult = handleMediaResponse(
                            jobId = jobId,
                            title = job.title,
                            artist = job.artist,
                            album = job.album,
                            previousEtag = job.etag,
                            existingBytes = existingBytes,
                            maxBytes = maxBytes,
                            attemptCount = nextAttempt,
                            sourceUrl = targetUrl,
                            tempFile = tempFile,
                            response = response,
                            jobDao = jobDao,
                            storageManager = storageManager,
                            db = db,
                        ) { keepTemp ->
                            deleteTempOnExit = !keepTemp
                        }
                    }
                }

                finalResult ?: Result.failure()
            } catch (ce: CancellationException) {
                if (isStopped) {
                    // Explicit worker stop/cancel: keep no orphan temp file if cancelled
                    val refreshed = jobDao.getJobById(jobId)
                    if (refreshed?.status == DownloadJobState.CANCELLED.name) {
                        deleteTempOnExit = true
                    } else {
                        // System constraint interruption (e.g. lost network): preserve temp for resume
                        deleteTempOnExit = false
                        jobDao.updateProgress(
                            jobId,
                            DownloadJobState.QUEUED.name,
                            0f,
                            if (tempFile.exists()) tempFile.length() else 0L,
                            job.bytesTotal,
                            0L,
                            null,
                        )
                    }
                }
                throw ce
            } catch (dwe: DownloadWorkerException) {
                val retry = DownloadStateMachine.shouldRetry(dwe.code, nextAttempt)
                deleteTempOnExit = !retry
                if (retry) {
                    jobDao.updateProgress(
                        jobId,
                        DownloadJobState.QUEUED.name,
                        0f,
                        if (tempFile.exists()) tempFile.length() else 0L,
                        job.bytesTotal,
                        0L,
                        null,
                    )
                    Timber.w(dwe, "Transient download failure for $jobId (attempt $nextAttempt); scheduling retry")
                    Result.retry()
                } else {
                    jobDao.updateStatus(
                        id = jobId,
                        status = DownloadJobState.FAILED.name,
                        time = System.currentTimeMillis(),
                        path = null,
                        error = dwe.code.toUserMessage(dwe.message),
                        errorCode = dwe.code.name,
                    )
                    Timber.e(dwe, "Permanent download failure for $jobId")
                    Result.failure()
                }
            } catch (e: Exception) {
                val mapped = ErrorCode.NETWORK_ERROR
                val retry = DownloadStateMachine.shouldRetry(mapped, nextAttempt)
                deleteTempOnExit = !retry
                if (retry) {
                    Timber.w(e, "Unexpected network error for $jobId (attempt $nextAttempt); scheduling retry")
                    Result.retry()
                } else {
                    jobDao.updateStatus(
                        id = jobId,
                        status = DownloadJobState.FAILED.name,
                        time = System.currentTimeMillis(),
                        path = null,
                        error = mapped.toUserMessage(e.message),
                        errorCode = mapped.name,
                    )
                    Timber.e(e, "Download failed permanently for $jobId")
                    Result.failure()
                }
            } finally {
                if (deleteTempOnExit && tempFile.exists()) {
                    runCatching { tempFile.delete() }
                }
                runCatching { DownloadManager.Enqueuer.promoteNextQueued(applicationContext, jobDao) }
            }
        }
    }

    private suspend fun handleMediaResponse(
        jobId: String,
        title: String,
        artist: String,
        album: String?,
        previousEtag: String?,
        existingBytes: Long,
        maxBytes: Long,
        attemptCount: Int,
        sourceUrl: String,
        tempFile: File,
        response: HttpResponse,
        jobDao: dev.renomerx.fsx.core.database.dao.DownloadJobDao,
        storageManager: FsxStorageManager,
        db: FsxDatabase,
        setKeepTemp: (Boolean) -> Unit,
    ): Result {
        val status = response.status
        if (status == HttpStatusCode.TooManyRequests) {
            throw DownloadWorkerException(ErrorCode.RATE_LIMITED, "Provider rate limit (HTTP 429)")
        }
        if (status == HttpStatusCode.Unauthorized || status == HttpStatusCode.Forbidden) {
            throw DownloadWorkerException(ErrorCode.UNAUTHORIZED, "Server rejected request (HTTP ${status.value})")
        }
        if (status == HttpStatusCode.NotFound || status == HttpStatusCode.Gone) {
            throw DownloadWorkerException(ErrorCode.FILE_NOT_FOUND, "Remote media not found (HTTP ${status.value})")
        }
        if (status.value >= 500) {
            throw DownloadWorkerException(ErrorCode.PROVIDER_UNAVAILABLE, "Server error (HTTP ${status.value})")
        }
        if (status.value !in 200..299) {
            throw DownloadWorkerException(ErrorCode.NETWORK_ERROR, "Unexpected HTTP status ${status.value}")
        }

        val reportedMime = response.headers[HttpHeaders.ContentType]
        val cleanMime = reportedMime?.substringBefore(';')?.trim()?.lowercase()
        if (cleanMime != null && (cleanMime.startsWith("text/") || cleanMime.contains("html") || cleanMime.contains("json"))) {
            throw DownloadWorkerException(ErrorCode.INVALID_FORMAT, "Server returned non-audio MIME type ($cleanMime)")
        }

        val contentLength = response.headers[HttpHeaders.ContentLength]?.toLongOrNull() ?: -1L
        val etag = response.headers[HttpHeaders.ETag]
        val acceptRanges = response.headers[HttpHeaders.AcceptRanges]

        val isResuming = status == HttpStatusCode.PartialContent &&
            DownloadStateMachine.canResumeDownload(
                existingTempBytes = existingBytes,
                acceptRangesHeader = acceptRanges,
                previousEtag = previousEtag,
                currentEtag = etag,
            )

        val baseOffset = if (isResuming) existingBytes else 0L
        val totalExpectedBytes = if (contentLength > 0L) baseOffset + contentLength else -1L

        if (totalExpectedBytes > maxBytes) {
            throw DownloadWorkerException(
                ErrorCode.INVALID_FORMAT,
                "File exceeds configured download size limit (${maxBytes / (1024 * 1024)} MB)",
            )
        }

        if (totalExpectedBytes > 0L && !storageManager.hasSufficientSpace(totalExpectedBytes - baseOffset)) {
            throw DownloadWorkerException(ErrorCode.INSUFFICIENT_STORAGE, "Not enough free device storage")
        }

        if (!etag.isNullOrBlank()) {
            jobDao.updateTempInfo(jobId, etag, tempFile.absolutePath)
        }

        val startTimeMs = System.currentTimeMillis()
        var lastUpdateMs = 0L
        var lastProgress = -1f
        var bytesWrittenTotal = baseOffset

        jobDao.updateProgress(
            id = jobId,
            status = DownloadJobState.DOWNLOADING.name,
            progress = if (totalExpectedBytes > 0) baseOffset.toFloat() / totalExpectedBytes else 0f,
            done = baseOffset,
            total = totalExpectedBytes.coerceAtLeast(0L),
            speedBps = 0L,
            etaSeconds = null,
        )

        val channel = response.bodyAsChannel()
        val buffer = ByteArray(BUFFER_BYTES)

        FileOutputStream(tempFile, isResuming).use { fos ->
            while (!channel.isClosedForRead) {
                currentCoroutineContext().ensureActive()
                val read = channel.readAvailable(buffer)
                if (read <= 0) break

                bytesWrittenTotal += read
                if (bytesWrittenTotal > maxBytes) {
                    throw DownloadWorkerException(
                        ErrorCode.INVALID_FORMAT,
                        "Stream exceeded maximum allowed download size",
                    )
                }

                fos.write(buffer, 0, read)

                val now = System.currentTimeMillis()
                val metrics = DownloadStateMachine.computeMetrics(
                    bytesDownloaded = bytesWrittenTotal - baseOffset,
                    totalBytes = if (totalExpectedBytes > 0) totalExpectedBytes - baseOffset else 0L,
                    elapsedMs = now - startTimeMs,
                )
                val overallProgress = if (totalExpectedBytes > 0L) {
                    (bytesWrittenTotal.toFloat() / totalExpectedBytes.toFloat()).coerceIn(0f, 1f)
                } else 0f

                if (now - lastUpdateMs >= PROGRESS_THROTTLE_MS ||
                    (overallProgress - lastProgress) >= PROGRESS_MIN_DELTA
                ) {
                    lastUpdateMs = now
                    lastProgress = overallProgress
                    jobDao.updateProgress(
                        id = jobId,
                        status = DownloadJobState.DOWNLOADING.name,
                        progress = overallProgress,
                        done = bytesWrittenTotal,
                        total = totalExpectedBytes.coerceAtLeast(0L),
                        speedBps = metrics.speedBytesPerSec,
                        etaSeconds = metrics.etaSeconds,
                        updatedAt = now,
                    )
                }
            }
            fos.flush()
        }

        if (totalExpectedBytes > 0L && bytesWrittenTotal < totalExpectedBytes) {
            setKeepTemp(true) // Allow next retry attempt to resume cleanly
            throw DownloadWorkerException(
                ErrorCode.NETWORK_ERROR,
                "Transfer ended early ($bytesWrittenTotal / $totalExpectedBytes bytes)",
            )
        }

        // VERIFYING stage
        jobDao.updateProgress(
            id = jobId,
            status = DownloadJobState.VERIFYING.name,
            progress = 0.96f,
            done = bytesWrittenTotal,
            total = bytesWrittenTotal,
            speedBps = 0L,
            etaSeconds = 0,
        )

        val validatedFormat = when (val inspection = AudioFormatValidator.inspectFile(tempFile, reportedMime, sourceUrl)) {
            is FsxResult.Success -> inspection.data
            is FsxResult.Error -> throw DownloadWorkerException(inspection.code, inspection.message)
            is FsxResult.Loading -> throw DownloadWorkerException(ErrorCode.CORRUPT_MEDIA, "Verification incomplete")
        }

        // IMPORTING stage: Scoped Storage publication + library scan
        jobDao.updateProgress(
            id = jobId,
            status = DownloadJobState.IMPORTING.name,
            progress = 0.99f,
            done = bytesWrittenTotal,
            total = bytesWrittenTotal,
            speedBps = 0L,
            etaSeconds = 0,
        )

        val publication = storageManager.publishAudioFile(
            tempFile = tempFile,
            title = title,
            artist = artist,
            album = album,
            extension = validatedFormat.extension,
            mimeType = validatedFormat.mimeType,
        )

        try {
            val scanner = MediaStoreScanner(
                context = applicationContext,
                songDao = db.songDao(),
                albumDao = db.albumDao(),
                artistDao = db.artistDao(),
            )
            scanner.scanSync()
        } catch (e: Exception) {
            Timber.w(e, "Post-download MediaStore reconciliation failed for $jobId")
        }

        jobDao.updateStatus(
            id = jobId,
            status = DownloadJobState.COMPLETED.name,
            time = System.currentTimeMillis(),
            path = publication.displayPath,
            error = null,
            errorCode = null,
            mediaStoreUri = publication.mediaStoreUri,
            mimeType = validatedFormat.mimeType,
            fileFormat = validatedFormat.extension,
        )
        Timber.d("Download COMPLETED [$jobId]: ${publication.displayPath} (${validatedFormat.extension})")
        return Result.success()
    }
}

private class DownloadWorkerException(
    val code: ErrorCode,
    message: String,
) : Exception(message)
