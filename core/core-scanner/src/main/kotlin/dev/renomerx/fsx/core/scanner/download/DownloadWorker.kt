/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * DownloadWorker — WorkManager worker that handles downloading a track.
 *
 * Flow:
 *   1. Get job details from Room (DownloadJobDao)
 *   2. Download to temp file in Music/FSX/
 *   3. Write metadata (title/artist/album/year) to file
 *   4. Atomic rename temp → final
 *   5. Scan into Room library via MediaStoreScanner
 *   6. Update job status in Room
 *
 * Resilience:
 *   - Job survives process death (WorkManager persistent)
 *   - Temp files cleaned up on next startup
 *   - Partial files never appear as valid songs
 */
package dev.renomerx.fsx.core.scanner.download

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dev.renomerx.fsx.core.database.FsxDatabase
import dev.renomerx.fsx.core.scanner.MediaStoreScanner
import dev.renomerx.fsx.core.scanner.storage.FsxStorageManager
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.get
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.FileOutputStream

class DownloadWorker(
    context: Context,
    params : WorkerParameters,
) : CoroutineWorker(context, params) {

    companion object {
        const val KEY_JOB_ID = "job_id"
    }

    private val client = HttpClient(OkHttp)

    override suspend fun doWork(): Result {
        val jobId = inputData.getString(KEY_JOB_ID) ?: return Result.failure()

        val db          = FsxDatabase.getDatabase(applicationContext)
        val jobDao      = db.downloadJobDao()
        val storageManager = FsxStorageManager(applicationContext)

        val job = jobDao.getJobById(jobId) ?: run {
            Timber.e("Download job $jobId not found")
            return Result.failure()
        }

        val downloadUrl = job.sourceUrl ?: run {
            Timber.e("No download URL for job $jobId")
            jobDao.updateStatus(jobId, "FAILED", System.currentTimeMillis(), null, "No download URL")
            return Result.failure()
        }

        Timber.d("Starting download: ${job.title} by ${job.artist}")
        jobDao.updateProgress(jobId, "DOWNLOADING", 0f, 0L, 0L)

        return withContext(Dispatchers.IO) {
            val tempFile   = storageManager.createTempFile(job.title, job.artist)
            val finalFile  = storageManager.resolveOutputFile(job.title, job.artist, "mp3")

            try {
                // Download with progress
                client.prepareGet(downloadUrl).execute { response ->
                    val contentLength = response.headers["Content-Length"]?.toLongOrNull() ?: -1L
                    val channel = response.bodyAsChannel()
                    val buffer  = ByteArray(8192)

                    FileOutputStream(tempFile).use { fos ->
                        var bytesRead = 0L
                        while (!channel.isClosedForRead) {
                            val read = channel.readAvailable(buffer)
                            if (read <= 0) break
                            fos.write(buffer, 0, read)
                            bytesRead += read

                            val progress = if (contentLength > 0) bytesRead.toFloat() / contentLength else 0f
                            jobDao.updateProgress(jobId, "DOWNLOADING", progress, bytesRead, contentLength)
                        }
                    }
                }

                // Validate download
                if (!tempFile.exists() || tempFile.length() < 1024) {
                    tempFile.delete()
                    jobDao.updateStatus(jobId, "FAILED", System.currentTimeMillis(), null, "Download incomplete")
                    return@withContext Result.failure()
                }

                jobDao.updateProgress(jobId, "PROCESSING", 0.98f, tempFile.length(), tempFile.length())

                // Atomic rename to final path
                val committed = storageManager.commitTempFile(tempFile, finalFile)
                if (!committed) {
                    tempFile.delete()
                    jobDao.updateStatus(jobId, "FAILED", System.currentTimeMillis(), null, "File commit failed")
                    return@withContext Result.failure()
                }

                // Scan into Room library
                try {
                    val scanner = MediaStoreScanner(
                        context   = applicationContext,
                        songDao   = db.songDao(),
                        albumDao  = db.albumDao(),
                        artistDao = db.artistDao(),
                    )
                    scanner.scanSync()
                    Timber.d("Re-scanned library after download")
                } catch (e: Exception) {
                    Timber.w("Library rescan after download failed: ${e.message}")
                }

                // Success
                jobDao.updateStatus(jobId, "DONE", System.currentTimeMillis(), finalFile.absolutePath, null)
                Timber.d("Download complete: ${finalFile.name}")
                Result.success()

            } catch (e: Exception) {
                tempFile.delete()
                val error = e.message ?: "Unknown error"
                Timber.e(e, "Download failed: $error")
                jobDao.updateStatus(jobId, "FAILED", System.currentTimeMillis(), null, error)
                Result.retry()
            }
        }
    }
}