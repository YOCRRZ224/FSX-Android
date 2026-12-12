package dev.renomerx.fsx.core.scanner.download

import android.content.Context
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.renomerx.fsx.core.database.dao.DownloadJobDao
import dev.renomerx.fsx.core.database.entity.DownloadJobEntity
import timber.log.Timber
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Simple data class — no dependency on core-provider RemoteTrack */
data class DownloadRequest(
    val title      : String,
    val artist     : String,
    val album      : String?,
    val artworkUrl : String?,
    val downloadUrl: String,
    val providerName: String,
)

@Singleton
class DownloadManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val downloadJobDao: DownloadJobDao,
) {
    suspend fun queueDownload(request: DownloadRequest): String {
        val jobId = UUID.randomUUID().toString()
        val now   = System.currentTimeMillis()

        downloadJobDao.insert(DownloadJobEntity(
            id         = jobId,
            title      = request.title,
            artist     = request.artist,
            album      = request.album,
            artworkUrl = request.artworkUrl,
            sourceUrl  = request.downloadUrl,
            outputPath = null,
            tempPath   = null,
            status     = "QUEUED",
            progress   = 0f,
            createdAt  = now,
            provider   = request.providerName,
        ))

        val workRequest = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setInputData(
                Data.Builder()
                    .putString(DownloadWorker.KEY_JOB_ID, jobId)
                    .build()
            )
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            "fsx_download_$jobId",
            ExistingWorkPolicy.KEEP,
            workRequest,
        )

        Timber.d("Queued download: ${request.title} by ${request.artist} [${request.providerName}]")
        return jobId
    }

    suspend fun cancelJob(jobId: String) {
        WorkManager.getInstance(context).cancelUniqueWork("fsx_download_$jobId")
        downloadJobDao.updateStatus(jobId, "CANCELLED", System.currentTimeMillis(), null, "Cancelled by user")
    }
}