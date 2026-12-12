package dev.renomerx.fsx.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "download_jobs", indices = [Index("status"), Index("created_at")])
data class DownloadJobEntity(
    @PrimaryKey val id: String,                   // UUID
    val title       : String,
    val artist      : String,
    val album       : String?,
    @ColumnInfo(name = "artwork_url")   val artworkUrl  : String?,
    @ColumnInfo(name = "source_url")    val sourceUrl   : String?,
    @ColumnInfo(name = "output_path")   val outputPath  : String?,
    @ColumnInfo(name = "temp_path")     val tempPath    : String?,
    val status      : String,                     // QUEUED, DOWNLOADING, PROCESSING, DONE, FAILED, CANCELLED
    val progress    : Float  = 0f,
    @ColumnInfo(name = "bytes_done")    val bytesDone   : Long = 0,
    @ColumnInfo(name = "bytes_total")   val bytesTotal  : Long = 0,
    @ColumnInfo(name = "error_message") val errorMessage: String? = null,
    @ColumnInfo(name = "created_at")    val createdAt   : Long,
    @ColumnInfo(name = "completed_at")  val completedAt : Long? = null,
    val provider    : String = "local",
)