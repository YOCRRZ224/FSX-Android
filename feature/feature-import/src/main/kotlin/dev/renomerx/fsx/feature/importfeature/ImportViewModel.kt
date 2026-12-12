package dev.renomerx.fsx.feature.importfeature

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.renomerx.fsx.core.database.dao.DownloadJobDao
import dev.renomerx.fsx.core.database.entity.DownloadJobEntity
import dev.renomerx.fsx.core.scanner.storage.FsxStorageManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class DownloadJob(
    val id          : String,
    val title       : String,
    val artist      : String,
    val album       : String?,
    val artworkUrl  : String?,
    val status      : DownloadStatus,
    val progress    : Float,
    val bytesDone   : Long,
    val bytesTotal  : Long,
    val errorMessage: String?,
    val outputPath  : String?,
    val createdAt   : Long,
)

enum class DownloadStatus { QUEUED, DOWNLOADING, PROCESSING, DONE, FAILED, CANCELLED }

data class ImportUiState(
    val query          : String        = "",
    val jobs           : List<DownloadJob> = emptyList(),
    val storageInfo    : FsxStorageManager.StorageInfo? = null,
    val isLoading      : Boolean       = false,
    val providerMessage: String        = "",
)

@HiltViewModel
class ImportViewModel @Inject constructor(
    private val downloadJobDao  : DownloadJobDao,
    private val storageManager  : FsxStorageManager,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ImportUiState())
    val uiState: StateFlow<ImportUiState> = _uiState.asStateFlow()

    val jobs: StateFlow<List<DownloadJob>> = downloadJobDao
        .getAllJobs()
        .map { entities -> entities.map { it.toDomain() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        storageManager.cleanupTempFiles()
        loadStorageInfo()
    }

    private fun loadStorageInfo() {
        viewModelScope.launch {
            _uiState.update { it.copy(storageInfo = storageManager.getStorageInfo()) }
        }
    }

    fun onQueryChange(query: String) {
        _uiState.update { it.copy(query = query) }
    }

    /**
     * Queue a local file import (from SAF/file picker).
     * This creates a job entry and triggers the scanner pipeline.
     *
     * NOTE: Network/Spotify download is NOT implemented â€” we cannot
     * lawfully reproduce the SpotiDown mechanism. This function handles
     * local file imports and metadata enrichment only.
     */
    fun queueLocalImport(filePath: String, title: String, artist: String) {
        viewModelScope.launch {
            val jobId = UUID.randomUUID().toString()
            val now   = System.currentTimeMillis()
            downloadJobDao.insert(DownloadJobEntity(
                id = jobId, title = title, artist = artist, album = null,
                artworkUrl = null, sourceUrl = null,
                outputPath = filePath, tempPath = null,
                status = "DONE", progress = 1f,
                bytesDone = 0, bytesTotal = 0,
                createdAt = now, completedAt = now,
                provider = "local_import",
            ))
        }
    }

    /**
     * Cancel a job.
     */
    fun cancelJob(jobId: String) {
        viewModelScope.launch {
            downloadJobDao.updateStatus(jobId, "CANCELLED", System.currentTimeMillis(), null, "Cancelled by user")
        }
    }

    /**
     * Delete a completed/failed job record.
     */
    fun deleteJob(jobId: String) {
        viewModelScope.launch {
            downloadJobDao.deleteJob(jobId)
        }
    }

    fun clearCompleted() {
        viewModelScope.launch {
            downloadJobDao.clearCompleted()
            loadStorageInfo()
        }
    }

    private fun DownloadJobEntity.toDomain() = DownloadJob(
        id           = id, title = title, artist = artist, album = album,
        artworkUrl   = artworkUrl, status = parseStatus(status),
        progress     = progress, bytesDone = bytesDone, bytesTotal = bytesTotal,
        errorMessage = errorMessage, outputPath = outputPath, createdAt = createdAt,
    )

    private fun parseStatus(s: String) = when (s) {
        "QUEUED"      -> DownloadStatus.QUEUED
        "DOWNLOADING" -> DownloadStatus.DOWNLOADING
        "PROCESSING"  -> DownloadStatus.PROCESSING
        "DONE"        -> DownloadStatus.DONE
        "FAILED"      -> DownloadStatus.FAILED
        else          -> DownloadStatus.CANCELLED
    }

    private fun StateFlow<ImportUiState>.asStateFlow() = this
}

private fun <T> StateFlow<T>.asStateFlow() = this