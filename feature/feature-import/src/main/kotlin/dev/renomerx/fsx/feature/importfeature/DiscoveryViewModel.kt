package dev.renomerx.fsx.feature.importfeature

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.renomerx.fsx.core.database.dao.DownloadJobDao
import dev.renomerx.fsx.core.database.entity.DownloadJobEntity
import dev.renomerx.fsx.core.provider.CompositeTrackResolver
import dev.renomerx.fsx.core.provider.ProviderType
import dev.renomerx.fsx.core.provider.RemoteTrack
import dev.renomerx.fsx.core.scanner.download.DownloadManager
import dev.renomerx.fsx.core.scanner.download.DownloadRequest
import dev.renomerx.fsx.core.scanner.storage.FsxStorageManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

data class DiscoveryUiState(
    val query         : String            = "",
    val remoteResults : List<RemoteTrack> = emptyList(),
    val isSearching   : Boolean           = false,
    val activeProvider: ProviderType?     = null,
    val error         : String?           = null,
    val storageInfo   : FsxStorageManager.StorageInfo? = null,
)

@HiltViewModel
class DiscoveryViewModel @Inject constructor(
    private val downloadJobDao   : DownloadJobDao,
    private val storageManager   : FsxStorageManager,
    private val downloadManager  : DownloadManager,
    private val compositeResolver: CompositeTrackResolver,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DiscoveryUiState())
    val uiState: StateFlow<DiscoveryUiState> = _uiState.asStateFlow()

    val jobs: StateFlow<List<DownloadJob>> = downloadJobDao
        .getAllJobs()
        .map { entities -> entities.map { it.toDomainJob() } }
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
        _uiState.update { it.copy(query = query, error = null) }
    }

    fun searchRemote(query: String, provider: ProviderType? = null) {
        if (query.isBlank()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true, error = null) }
            try {
                val filter  = if (provider != null) listOf(provider) else emptyList()
                val results = compositeResolver.search(query, filter)
                _uiState.update { it.copy(
                    remoteResults  = results.tracks,
                    isSearching    = false,
                    activeProvider = provider,
                ) }
                Timber.d("Discovery: ${results.tracks.size} tracks for '$query'")
            } catch (e: Exception) {
                Timber.e(e, "Discovery search failed")
                _uiState.update { it.copy(isSearching = false, error = "Search failed: ${e.message}") }
            }
        }
    }

    fun downloadTrack(track: RemoteTrack) {
        if (!track.canDownload) {
            _uiState.update { it.copy(error = "${track.provider.name} does not permit downloading '${track.title}'") }
            return
        }
        val url = track.downloadUrl ?: run {
            _uiState.update { it.copy(error = "No download URL available for '${track.title}'") }
            return
        }
        viewModelScope.launch {
            try {
                val jobId = downloadManager.queueDownload(
                    DownloadRequest(
                        title       = track.title,
                        artist      = track.artist,
                        album       = track.album,
                        artworkUrl  = track.artworkUrl,
                        downloadUrl = url,
                        providerName = track.provider.name,
                    )
                )
                Timber.d("Download queued: $jobId for ${track.title}")
            } catch (e: Exception) {
                Timber.e(e, "Failed to queue download")
                _uiState.update { it.copy(error = e.message) }
            }
        }
    }

    fun cancelJob(jobId: String) {
        viewModelScope.launch { downloadManager.cancelJob(jobId) }
    }

    fun deleteJob(jobId: String) {
        viewModelScope.launch { downloadJobDao.deleteJob(jobId) }
    }

    fun clearCompleted() {
        viewModelScope.launch { downloadJobDao.clearCompleted(); loadStorageInfo() }
    }

    fun clearError() { _uiState.update { it.copy(error = null) } }

    private fun DownloadJobEntity.toDomainJob() = DownloadJob(
        id = id, title = title, artist = artist, album = album, artworkUrl = artworkUrl,
        status = when (status) {
            "QUEUED"      -> DownloadStatus.QUEUED
            "DOWNLOADING" -> DownloadStatus.DOWNLOADING
            "PROCESSING"  -> DownloadStatus.PROCESSING
            "DONE"        -> DownloadStatus.DONE
            "FAILED"      -> DownloadStatus.FAILED
            else          -> DownloadStatus.CANCELLED
        },
        progress     = progress,
        bytesDone    = bytesDone,
        bytesTotal   = bytesTotal,
        errorMessage = errorMessage,
        outputPath   = outputPath,
        createdAt    = createdAt,
    )
}