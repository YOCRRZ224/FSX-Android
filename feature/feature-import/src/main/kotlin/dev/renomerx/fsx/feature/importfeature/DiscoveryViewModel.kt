/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.feature.importfeature

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.renomerx.fsx.core.common.result.FsxResult
import dev.renomerx.fsx.core.database.dao.DownloadJobDao
import dev.renomerx.fsx.core.database.entity.DownloadJobEntity
import dev.renomerx.fsx.core.provider.CompositeTrackResolver
import dev.renomerx.fsx.core.provider.ProviderStatusEntry
import dev.renomerx.fsx.core.provider.ProviderType
import dev.renomerx.fsx.core.provider.RemoteTrack
import dev.renomerx.fsx.core.scanner.download.DownloadJobState
import dev.renomerx.fsx.core.scanner.download.DownloadRepository
import dev.renomerx.fsx.core.scanner.download.DownloadRequest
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
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject

data class DiscoveryUiState(
    val query         : String                        = "",
    val remoteResults : List<RemoteTrack>             = emptyList(),
    val isSearching   : Boolean                       = false,
    val activeProvider: ProviderType?                 = null,
    val error         : String?                       = null,
    val statusNotice  : String?                       = null,
    val providerStatuses: List<ProviderStatusEntry>   = emptyList(),
    val storageInfo   : FsxStorageManager.StorageInfo? = null,
)

@HiltViewModel
class DiscoveryViewModel @Inject constructor(
    private val downloadJobDao    : DownloadJobDao,
    private val storageManager    : FsxStorageManager,
    private val downloadRepository: DownloadRepository,
    private val compositeResolver : CompositeTrackResolver,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DiscoveryUiState())
    val uiState: StateFlow<DiscoveryUiState> = _uiState.asStateFlow()

    val jobs: StateFlow<List<DownloadJob>> = downloadRepository
        .observeAllJobs()
        .map { entities -> entities.map { it.toDomainJob() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        initializeStorageAndProviders()
    }

    private fun initializeStorageAndProviders() {
        viewModelScope.launch(Dispatchers.IO) {
            val activeTempPaths = emptySet<String>()
            storageManager.cleanupTempFiles(activeTempPaths)
            val info = storageManager.getStorageInfo()
            val statuses = runCatching { compositeResolver.providerStatuses() }.getOrDefault(emptyList())
            _uiState.update { it.copy(storageInfo = info, providerStatuses = statuses) }
        }
    }

    private fun loadStorageInfo() {
        viewModelScope.launch(Dispatchers.IO) {
            val info = storageManager.getStorageInfo()
            _uiState.update { it.copy(storageInfo = info) }
        }
    }

    fun onQueryChange(query: String) {
        _uiState.update { it.copy(query = query, error = null) }
    }

    fun searchRemote(query: String, provider: ProviderType? = null) {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true, error = null, statusNotice = null) }
            try {
                val filter = if (provider != null) listOf(provider) else emptyList()
                val results = withContext(Dispatchers.IO) {
                    compositeResolver.search(trimmed, filter)
                }
                val notice = when {
                    results.providerErrors.isNotEmpty() && results.tracks.isEmpty() ->
                        results.providerErrors.values.firstOrNull()?.userMessage()
                    results.providerErrors.isNotEmpty() ->
                        "Some providers unavailable: " + results.providerErrors.keys.joinToString { it.name }
                    else -> null
                }
                _uiState.update {
                    it.copy(
                        remoteResults = results.tracks,
                        isSearching = false,
                        activeProvider = provider,
                        statusNotice = notice,
                    )
                }
                Timber.d("Discovery: ${results.tracks.size} tracks for '$trimmed'")
            } catch (e: Exception) {
                Timber.e(e, "Discovery search failed")
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        error = "Search failed: ${e.message ?: "Network error"}",
                    )
                }
            }
        }
    }

    fun downloadTrack(track: RemoteTrack) {
        if (!track.canDownload) {
            _uiState.update {
                it.copy(error = "${track.provider.name} does not permit downloading '${track.title}'.")
            }
            return
        }
        val url = track.downloadUrl ?: run {
            _uiState.update { it.copy(error = "No authorized download URL for '${track.title}'.") }
            return
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                downloadRepository.queueDownload(
                    DownloadRequest(
                        title = track.title,
                        artist = track.artist,
                        album = track.album,
                        artworkUrl = track.artworkUrl,
                        downloadUrl = url,
                        providerName = track.provider.name,
                        sourceTrackId = track.id,
                        fileFormatHint = track.fileFormat,
                        attribution = track.attribution,
                    )
                )
            }
            when (result) {
                is FsxResult.Success -> {
                    _uiState.update {
                        it.copy(statusNotice = "Queued '${track.title}' for download.")
                    }
                }
                is FsxResult.Error -> {
                    _uiState.update { it.copy(error = result.userMessage()) }
                }
                is FsxResult.Loading -> Unit
            }
        }
    }

    fun retryJob(jobId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            when (val res = downloadRepository.retryJob(jobId)) {
                is FsxResult.Error -> _uiState.update { it.copy(error = res.userMessage()) }
                else -> Unit
            }
        }
    }

    fun cancelJob(jobId: String) {
        viewModelScope.launch(Dispatchers.IO) { downloadRepository.cancelJob(jobId) }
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

    fun clearError() {
        _uiState.update { it.copy(error = null, statusNotice = null) }
    }

    private fun DownloadJobEntity.toDomainJob() = DownloadJob(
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
