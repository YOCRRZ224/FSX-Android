/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.renomerx.fsx.core.model.Album
import dev.renomerx.fsx.core.model.Artist
import dev.renomerx.fsx.core.model.Folder
import dev.renomerx.fsx.core.model.Genre
import dev.renomerx.fsx.core.model.Song
import dev.renomerx.fsx.core.scanner.ScannerTrigger
import dev.renomerx.fsx.core.scanner.repository.SongRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import javax.inject.Inject

data class LibraryUiState(
    val songs       : List<Song>    = emptyList(),
    val albums      : List<Album>   = emptyList(),
    val artists     : List<Artist>  = emptyList(),
    val genres      : List<Genre>   = emptyList(),
    val folders     : List<Folder>  = emptyList(),
    val isScanning  : Boolean       = false,
    val isLoading   : Boolean       = true,
    val selectedTab : LibraryTab    = LibraryTab.SONGS,
)

enum class LibraryTab { SONGS, ALBUMS, ARTISTS, GENRES, FOLDERS }

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val songRepository : SongRepository,
    private val scannerTrigger : ScannerTrigger,
) : ViewModel() {

    private val _isScanning  = MutableStateFlow(false)
    private val _selectedTab = MutableStateFlow(LibraryTab.SONGS)

    val uiState: StateFlow<LibraryUiState> = combine(
        songRepository.getAllSongs(),
        songRepository.getAllAlbums(),
        songRepository.getAllArtists(),
        songRepository.getAllGenres(),
        songRepository.getAllFolders(),
        _isScanning,
        _selectedTab,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        LibraryUiState(
            songs       = values[0] as List<Song>,
            albums      = values[1] as List<Album>,
            artists     = values[2] as List<Artist>,
            genres      = values[3] as List<Genre>,
            folders     = values[4] as List<Folder>,
            isScanning  = values[5] as Boolean,
            isLoading   = false,
            selectedTab = values[6] as LibraryTab,
        )
    }.stateIn(
        scope        = viewModelScope,
        started      = SharingStarted.WhileSubscribed(5_000),
        initialValue = LibraryUiState(),
    )

    fun selectTab(tab: LibraryTab) {
        _selectedTab.update { tab }
    }

    fun startScan() {
        _isScanning.update { true }
        scannerTrigger.triggerScan()
        _isScanning.update { false }
    }
}