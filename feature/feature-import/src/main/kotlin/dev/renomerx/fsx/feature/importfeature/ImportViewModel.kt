/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.feature.importfeature

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.renomerx.fsx.core.database.dao.DownloadJobDao
import dev.renomerx.fsx.core.database.entity.DownloadJobEntity
import dev.renomerx.fsx.core.scanner.download.DownloadJobState
import dev.renomerx.fsx.core.scanner.download.DownloadRepository
import dev.renomerx.fsx.core.scanner.storage.FsxStorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class DownloadJob(
    val id              : String,
    val title           : String,
    val artist          : String,
    val album           : String?,
    val artworkUrl      : String?,
    val status          : DownloadStatus,
    val progress        : Float,
    val bytesDone       : Long,
    val bytesTotal      : Long,
    val transferSpeedBps: Long = 0L,
    val etaSeconds      : Int? = null,
    val errorMessage    : String?,
    val outputPath      : String?,
    val createdAt       : Long,
    val provider        : String = "local",
    val fileFormat      : String? = null,
)

enum class DownloadStatus {
    QUEUED,
    RESOLVING,
    DOWNLOADING,
    VERIFYING,
    IMPORTING,
    COMPLETED,
    FAILED,
    CANCELLED;

    val isActive: Boolean
        get() = this == QUEUED || this == RESOLVING || this == DOWNLOADING || this == VERIFYING || this == IMPORTING

    val isTerminal: Boolean get() = !isActive
}

internal fun DownloadJobState.toUiStatus(): DownloadStatus = when (this) {
    DownloadJobState.QUEUED -> DownloadStatus.QUEUED
    DownloadJobState.RESOLVING -> DownloadStatus.RESOLVING
    DownloadJobState.DOWNLOADING -> DownloadStatus.DOWNLOADING
    DownloadJobState.VERIFYING -> DownloadStatus.VERIFYING
    DownloadJobState.IMPORTING -> DownloadStatus.IMPORTING
    DownloadJobState.COMPLETED -> DownloadStatus.COMPLETED
    DownloadJobState.FAILED -> DownloadStatus.FAILED
    DownloadJobState.CANCELLED -> DownloadStatus.CANCELLED
}

data class ImportUiState(
    val query          : String                        = "",
    val jobs           : List<DownloadJob>             = emptyList(),
    val storageInfo    : FsxStorageManager.StorageInfo? = null,
    val isLoading      : Boolean                       = false,
    val providerMessage: String                        = "",
)

@HiltViewModel
class ImportViewModel @Inject constructor(
    private val downloadJobDao    : DownloadJobDao,
    private val storageManager    : FsxStorageManager,
    private val downloadRepository: DownloadRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ImportUiState())
    val uiState: StateFlow<ImportUiState> = _uiState.asStateFlow()

    val jobs: StateFlow<List<DownloadJob>> = downloadRepository
        .observeAllJobs()
        .map { entities -> entities.map { it.toDomain() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch(Dispatchers.IO) {
            storageManager.cleanupTempFiles()
            val info = storageManager.getStorageInfo()
            _uiState.update { it.copy(storageInfo = info) }
        }
    }

    private fun loadStorageInfo() {
        viewModelScope.launch(Dispatchers.IO) {
            val info = storageManager.getStorageInfo()
            _uiState.update { it.copy(storageInfo = info) }
        }
    }

    fun onQueryChange(query: String) {
        _uiState.update { it.copy(query = query) }
    }

    fun queueLocalImport(filePath: String, title: String, artist: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val jobId = UUID.randomUUID().toString()
            val now = System.currentTimeMillis()
            downloadJobDao.insert(
                DownloadJobEntity(
                    id = jobId,
                    title = title,
                    artist = artist,
                    album = null,
                    artworkUrl = null,
                    sourceUrl = null,
                    outputPath = filePath,
                    tempPath = null,
                    status = DownloadJobState.COMPLETED.name,
                    progress = 1f,
                    bytesDone = 0L,
                    bytesTotal = 0L,
                    createdAt = now,
                    completedAt = now,
                    provider = "local_import",
                    updatedAt = now,
                )
            )
            loadStorageInfo()
        }
    }

    fun retryJob(jobId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            downloadRepository.retryJob(jobId)
        }
    }

    fun cancelJob(jobId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            downloadRepository.cancelJob(jobId)
        }
    }

    fun deleteJob(jobId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            downloadRepository.deleteJob(jobId)
            loadStorageInfo()
        }
    }

    fun clearCompleted() {
        viewModelScope.launch(Dispatchers.IO) {
            downloadRepository.clearCompleted()
            loadStorageInfo()
        }
    }

    private fun DownloadJobEntity.toDomain() = DownloadJob(
        id = id,
        title = title,
        artist = artist,
        album = album,
        artworkUrl = artworkUrl,
        status = DownloadJobState.fromRaw(status).toUiStatus(),
        progress = progress,
        bytesDone = bytesDone,
        bytesTotal = bytesTotal,
        transferSpeedBps = transferSpeedBps,
        etaSeconds = etaSeconds,
        errorMessage = errorMessage,
        outputPath = outputPath,
        createdAt = createdAt,
        provider = provider,
        fileFormat = fileFormat,
    )
}
