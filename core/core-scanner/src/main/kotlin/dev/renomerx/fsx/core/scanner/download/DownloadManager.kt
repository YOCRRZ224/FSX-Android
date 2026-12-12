/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.scanner.download

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.renomerx.fsx.core.common.result.ErrorCode
import dev.renomerx.fsx.core.common.result.FsxResult
import dev.renomerx.fsx.core.database.dao.DownloadJobDao
import dev.renomerx.fsx.core.database.entity.DownloadJobEntity
import dev.renomerx.fsx.core.scanner.storage.FsxStorageManager
import kotlinx.coroutines.flow.Flow
import timber.log.Timber
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Download descriptor decoupling core-scanner from core-provider models. */
data class DownloadRequest(
    val title        : String,
    val artist       : String,
    val album        : String?,
    val artworkUrl   : String?,
    val downloadUrl  : String,
    val providerName : String,
    val sourceTrackId: String? = null,
    val fileFormatHint: String? = null,
    val attribution  : String? = null,
    val maxFileSizeMb: Int = 150,
    val allowDuplicate: Boolean = false,
)

interface DownloadRepository {
    fun observeAllJobs(): Flow<List<DownloadJobEntity>>
    fun observeActiveJobs(): Flow<List<DownloadJobEntity>>
    suspend fun queueDownload(request: DownloadRequest): FsxResult<String>
    suspend fun retryJob(jobId: String): FsxResult<String>
    suspend fun cancelJob(jobId: String)
    suspend fun deleteJob(jobId: String)
    suspend fun clearCompleted()
}

@Singleton
class DownloadManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val downloadJobDao: DownloadJobDao,
    private val storageManager: FsxStorageManager,
) : DownloadRepository {

    companion object {
        const val MAX_CONCURRENT_DOWNLOADS = 3
        const val WORK_TAG_DOWNLOAD = "fsx_download"
    }

    override fun observeAllJobs(): Flow<List<DownloadJobEntity>> =
        downloadJobDao.getAllJobs()

    override fun observeActiveJobs(): Flow<List<DownloadJobEntity>> =
        downloadJobDao.getActiveJobs()

    override suspend fun queueDownload(request: DownloadRequest): FsxResult<String> {
        when (val urlCheck = UrlSecurityValidator.validate(request.downloadUrl)) {
            is FsxResult.Error -> return urlCheck
            is FsxResult.Loading -> return FsxResult.Error("Invalid URL", code = ErrorCode.INVALID_URL)
            is FsxResult.Success -> Unit
        }

        if (!storageManager.hasSufficientSpace(requiredBytes = 5L * 1024L * 1024L)) {
            return FsxResult.Error(
                message = "Insufficient storage space to queue '${request.title}'.",
                code = ErrorCode.INSUFFICIENT_STORAGE,
            )
        }

        if (!request.allowDuplicate) {
            val existing = downloadJobDao.findExistingBySourceUrl(request.downloadUrl)
            if (existing != null) {
                val state = DownloadJobState.fromRaw(existing.status)
                if (state.isActive || state == DownloadJobState.COMPLETED) {
                    Timber.d("Skipping duplicate download for ${request.title}; reusing job ${existing.id}")
                    return FsxResult.Success(existing.id)
                }
            }
        }

        val jobId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val tempFile = storageManager.createStagedTempFile(jobId)

        downloadJobDao.insert(
            DownloadJobEntity(
                id = jobId,
                title = request.title.trim().ifBlank { "Untitled Track" },
                artist = request.artist.trim().ifBlank { "Unknown Artist" },
                album = request.album?.takeIf { it.isNotBlank() },
                artworkUrl = request.artworkUrl,
                sourceUrl = request.downloadUrl,
                outputPath = null,
                tempPath = tempFile.absolutePath,
                status = DownloadJobState.QUEUED.name,
                progress = 0f,
                createdAt = now,
                provider = request.providerName,
                sourceTrackId = request.sourceTrackId,
                fileFormat = request.fileFormatHint,
                attribution = request.attribution,
                updatedAt = now,
            )
        )

        enqueueIfCapacityAvailable(jobId, request.maxFileSizeMb)
        Timber.d("Queued download $jobId: ${request.title} by ${request.artist} [${request.providerName}]")
        return FsxResult.Success(jobId)
    }

    override suspend fun retryJob(jobId: String): FsxResult<String> {
        val job = downloadJobDao.getJobById(jobId)
            ?: return FsxResult.Error("Download job not found", code = ErrorCode.FILE_NOT_FOUND)
        val url = job.sourceUrl
            ?: return FsxResult.Error("No source URL recorded for retry", code = ErrorCode.INVALID_URL)
        val urlCheck = UrlSecurityValidator.validate(url)
        if (urlCheck is FsxResult.Error) return urlCheck

        val now = System.currentTimeMillis()
        downloadJobDao.update(
            job.copy(
                status = DownloadJobState.QUEUED.name,
                progress = 0f,
                errorMessage = null,
                errorCode = null,
                attemptCount = 0,
                updatedAt = now,
            )
        )
        enqueueIfCapacityAvailable(jobId, 150)
        return FsxResult.Success(jobId)
    }

    private suspend fun enqueueIfCapacityAvailable(jobId: String, maxFileSizeMb: Int) {
        val running = downloadJobDao.getRunningCount()
        if (running >= MAX_CONCURRENT_DOWNLOADS) {
            Timber.d("Concurrency limit ($MAX_CONCURRENT_DOWNLOADS) reached; keeping $jobId QUEUED")
            return
        }
        enqueueWork(context, jobId, maxFileSizeMb)
    }

    override suspend fun cancelJob(jobId: String) {
        WorkManager.getInstance(context).cancelUniqueWork("fsx_download_$jobId")
        val job = downloadJobDao.getJobById(jobId)
        job?.tempPath?.let { path ->
            runCatching { File(path).delete() }
        }
        downloadJobDao.updateStatus(
            id = jobId,
            status = DownloadJobState.CANCELLED.name,
            time = System.currentTimeMillis(),
            path = null,
            error = "Cancelled by user",
            errorCode = ErrorCode.CANCELLED.name,
        )
        promoteNextQueued(context, downloadJobDao)
    }

    override suspend fun deleteJob(jobId: String) {
        val job = downloadJobDao.getJobById(jobId)
        val state = job?.status?.let(DownloadJobState::fromRaw)
        if (state?.isActive == true) {
            WorkManager.getInstance(context).cancelUniqueWork("fsx_download_$jobId")
        }
        job?.tempPath?.let { path -> runCatching { File(path).delete() } }
        downloadJobDao.deleteJob(jobId)
    }

    override suspend fun clearCompleted() {
        downloadJobDao.clearCompleted()
    }

    internal suspend fun promoteNextQueued() {
        promoteNextQueued(context, downloadJobDao)
    }

    internal object Enqueuer {
        fun enqueueWork(context: Context, jobId: String, maxFileSizeMb: Int) {
            val workRequest = OneTimeWorkRequestBuilder<DownloadWorker>()
                .addTag(WORK_TAG_DOWNLOAD)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .setRequiresStorageNotLow(true)
                        .build()
                )
                .setBackoffCriteria(
                    BackoffPolicy.EXPONENTIAL,
                    15L,
                    TimeUnit.SECONDS,
                )
                .setInputData(
                    Data.Builder()
                        .putString(DownloadWorker.KEY_JOB_ID, jobId)
                        .putInt(DownloadWorker.KEY_MAX_SIZE_MB, maxFileSizeMb)
                        .build()
                )
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                "fsx_download_$jobId",
                ExistingWorkPolicy.KEEP,
                workRequest,
            )
        }

        suspend fun promoteNextQueued(context: Context, dao: DownloadJobDao) {
            val running = dao.getRunningCount()
            if (running >= MAX_CONCURRENT_DOWNLOADS) return
            val next = dao.getNextQueuedJob() ?: return
            enqueueWork(context, next.id, 150)
        }
    }

    private fun enqueueWork(context: Context, jobId: String, maxFileSizeMb: Int) =
        Enqueuer.enqueueWork(context, jobId, maxFileSizeMb)

    private suspend fun promoteNextQueued(context: Context, dao: DownloadJobDao) =
        Enqueuer.promoteNextQueued(context, dao)
}
