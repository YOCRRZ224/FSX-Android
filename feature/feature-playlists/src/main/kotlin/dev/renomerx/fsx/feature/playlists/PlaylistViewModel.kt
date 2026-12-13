package dev.renomerx.fsx.feature.playlists

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.renomerx.fsx.core.common.result.FsxResult
import dev.renomerx.fsx.core.model.Playlist
import dev.renomerx.fsx.core.model.Song
import dev.renomerx.fsx.core.scanner.repository.PlaylistRepository
import dev.renomerx.fsx.core.scanner.repository.SongRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PlaylistsUiState(
    val playlists: List<Playlist> = emptyList(),
    val selectedSongs: List<Song> = emptyList(),
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PlaylistViewModel @Inject constructor(
    private val playlistRepository: PlaylistRepository,
    songRepository: SongRepository,
) : ViewModel() {

    private val _selectedPlaylistId = MutableStateFlow<Long?>(null)
    private val _errorMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<PlaylistsUiState> = playlistRepository
        .observePlaylists()
        .map { playlists ->
            PlaylistsUiState(
                playlists = playlists,
                isLoading = false,
                errorMessage = _errorMessage.value,
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlaylistsUiState())

    val allSongs: StateFlow<List<Song>> = songRepository
        .getAllSongs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playlistSongs: StateFlow<List<Song>> = _selectedPlaylistId
        .flatMapLatest { playlistId ->
            if (playlistId == null) flowOf(emptyList())
            else playlistRepository.observePlaylistSongs(playlistId)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    fun loadAllSongs() {
        // Observed reactively via [allSongs]; kept as a no-op for caller compatibility.
    }

    fun loadPlaylistSongs(playlistId: Long) {
        _selectedPlaylistId.value = playlistId
    }

    fun clearError() {
        _errorMessage.update { null }
    }

    fun createPlaylist(name: String) {
        viewModelScope.launch {
            handleResult(playlistRepository.createPlaylist(name))
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            if (_selectedPlaylistId.value == playlistId) {
                _selectedPlaylistId.value = null
            }
            handleResult(playlistRepository.deletePlaylist(playlistId))
        }
    }

    fun renamePlaylist(playlistId: Long, newName: String) {
        viewModelScope.launch {
            handleResult(playlistRepository.renamePlaylist(playlistId, newName))
        }
    }

    fun addSongToPlaylist(playlistId: Long, songId: Long) {
        viewModelScope.launch {
            handleResult(playlistRepository.addSongToPlaylist(playlistId, songId))
        }
    }

    fun addSongsToPlaylist(playlistId: Long, songIds: List<Long>) {
        viewModelScope.launch {
            handleResult(playlistRepository.addSongsToPlaylist(playlistId, songIds))
        }
    }

    fun removeSongFromPlaylist(playlistId: Long, songId: Long) {
        viewModelScope.launch {
            handleResult(playlistRepository.removeSongFromPlaylist(playlistId, songId))
        }
    }

    fun reorderPlaylistSongs(playlistId: Long, fromIndex: Int, toIndex: Int) {
        viewModelScope.launch {
            handleResult(playlistRepository.reorderPlaylistSongs(playlistId, fromIndex, toIndex))
        }
    }

    fun saveQueueAsPlaylist(name: String, songs: List<Song>) {
        viewModelScope.launch {
            handleResult(playlistRepository.saveQueueAsPlaylist(name, songs))
        }
    }

    private fun <T> handleResult(result: FsxResult<T>) {
        if (result is FsxResult.Error) {
            _errorMessage.update { result.message }
        }
    }
}
