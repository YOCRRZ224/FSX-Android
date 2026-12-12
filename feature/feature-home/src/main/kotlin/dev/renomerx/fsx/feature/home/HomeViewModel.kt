package dev.renomerx.fsx.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.renomerx.fsx.core.model.Song
import dev.renomerx.fsx.core.scanner.repository.SongRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HomeUiState(
    val recentlyPlayed : List<Song> = emptyList(),
    val recentlyAdded  : List<Song> = emptyList(),
    val mostPlayed     : List<Song> = emptyList(),
    val favorites      : List<Song> = emptyList(),
    val totalSongs     : Int        = 0,
    val totalArtists   : Int        = 0,
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val songRepository: SongRepository,
) : ViewModel() {

    val uiState: StateFlow<HomeUiState> = combine(
        songRepository.getRecentlyPlayed(20),
        songRepository.getRecentlyAdded(20),
        songRepository.getMostPlayed(20),
        songRepository.getFavoriteSongs(),
        songRepository.getSongCount(),
        songRepository.getArtistCount(),
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        HomeUiState(
            recentlyPlayed = values[0] as List<Song>,
            recentlyAdded  = values[1] as List<Song>,
            mostPlayed     = values[2] as List<Song>,
            favorites      = (values[3] as List<Song>).take(10),
            totalSongs     = values[4] as Int,
            totalArtists   = values[5] as Int,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun toggleFavorite(song: Song) {
        viewModelScope.launch {
            songRepository.setFavorite(song.id, !song.isFavorite)
        }
    }

    fun recordPlay(song: Song) {
        viewModelScope.launch {
            songRepository.incrementPlayCount(song.id)
        }
    }
}