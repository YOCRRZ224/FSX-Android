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
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insert(job: DownloadJobEntity)
    @Update suspend fun update(job: DownloadJobEntity)
    @Query("SELECT * FROM download_jobs ORDER BY created_at DESC") fun getAllJobs(): Flow<List<DownloadJobEntity>>
    @Query("SELECT * FROM download_jobs WHERE status IN ('QUEUED','DOWNLOADING','PROCESSING') ORDER BY created_at ASC") fun getActiveJobs(): Flow<List<DownloadJobEntity>>
    @Query("SELECT * FROM download_jobs WHERE id = :id") suspend fun getJobById(id: String): DownloadJobEntity?
    @Query("UPDATE download_jobs SET status = :status, progress = :progress, bytes_done = :done, bytes_total = :total WHERE id = :id")
    suspend fun updateProgress(id: String, status: String, progress: Float, done: Long, total: Long)
    @Query("UPDATE download_jobs SET status = :status, completed_at = :time, output_path = :path, error_message = :error WHERE id = :id")
    suspend fun updateStatus(id: String, status: String, time: Long?, path: String?, error: String?)
    @Query("DELETE FROM download_jobs WHERE id = :id") suspend fun deleteJob(id: String)
    @Query("DELETE FROM download_jobs WHERE status = 'DONE'") suspend fun clearCompleted()
    @Query("SELECT COUNT(*) FROM download_jobs WHERE status IN ('QUEUED','DOWNLOADING')") suspend fun getActiveCount(): Int
}