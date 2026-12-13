package dev.renomerx.fsx.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import dev.renomerx.fsx.core.database.entity.DownloadJobEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadJobDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(job: DownloadJobEntity)

    @Update
    suspend fun update(job: DownloadJobEntity)

    @Query("SELECT * FROM download_jobs ORDER BY created_at DESC")
    fun getAllJobs(): Flow<List<DownloadJobEntity>>

    @Query("SELECT * FROM download_jobs WHERE status IN ('QUEUED','RESOLVING','DOWNLOADING','VERIFYING','IMPORTING') ORDER BY created_at ASC")
    fun getActiveJobs(): Flow<List<DownloadJobEntity>>

    @Query("SELECT * FROM download_jobs WHERE id = :id")
    suspend fun getJobById(id: String): DownloadJobEntity?

    @Query(
        """
        SELECT * FROM download_jobs
        WHERE source_url = :sourceUrl
          AND status IN ('QUEUED','RESOLVING','DOWNLOADING','VERIFYING','IMPORTING','COMPLETED')
        LIMIT 1
        """
    )
    suspend fun findExistingBySourceUrl(sourceUrl: String): DownloadJobEntity?

    @Query(
        """
        UPDATE download_jobs
        SET status = :status,
            progress = :progress,
            bytes_done = :done,
            bytes_total = :total,
            transfer_speed_bps = :speedBps,
            eta_seconds = :etaSeconds,
            updated_at = :updatedAt
        WHERE id = :id
        """
    )
    suspend fun updateProgress(
        id: String,
        status: String,
        progress: Float,
        done: Long,
        total: Long,
        speedBps: Long = 0L,
        etaSeconds: Int? = null,
        updatedAt: Long = System.currentTimeMillis(),
    )

    @Query(
        """
        UPDATE download_jobs
        SET status = :status,
            completed_at = :time,
            output_path = :path,
            error_message = :error,
            error_code = :errorCode,
            media_store_uri = :mediaStoreUri,
            mime_type = :mimeType,
            file_format = :fileFormat,
            updated_at = :updatedAt
        WHERE id = :id
        """
    )
    suspend fun updateStatus(
        id: String,
        status: String,
        time: Long?,
        path: String?,
        error: String?,
        errorCode: String? = null,
        mediaStoreUri: String? = null,
        mimeType: String? = null,
        fileFormat: String? = null,
        updatedAt: Long = System.currentTimeMillis(),
    )

    @Query("UPDATE download_jobs SET attempt_count = attempt_count + 1, updated_at = :updatedAt WHERE id = :id")
    suspend fun incrementAttempt(id: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE download_jobs SET etag = :etag, temp_path = :tempPath, updated_at = :updatedAt WHERE id = :id")
    suspend fun updateTempInfo(
        id: String,
        etag: String?,
        tempPath: String?,
        updatedAt: Long = System.currentTimeMillis(),
    )

    @Query("DELETE FROM download_jobs WHERE id = :id")
    suspend fun deleteJob(id: String)

    @Query("DELETE FROM download_jobs WHERE status IN ('COMPLETED','DONE')")
    suspend fun clearCompleted()

    @Query("SELECT COUNT(*) FROM download_jobs WHERE status IN ('QUEUED','RESOLVING','DOWNLOADING','VERIFYING','IMPORTING')")
    suspend fun getActiveCount(): Int

    @Query("SELECT COUNT(*) FROM download_jobs WHERE status IN ('RESOLVING','DOWNLOADING','VERIFYING','IMPORTING')")
    suspend fun getRunningCount(): Int

    @Query("SELECT * FROM download_jobs WHERE status = 'QUEUED' ORDER BY created_at ASC LIMIT 1")
    suspend fun getNextQueuedJob(): DownloadJobEntity?
}
