/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.feature.library

import android.Manifest
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import dev.renomerx.fsx.core.model.Song
import dev.renomerx.fsx.core.ui.theme.FsxColors

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun LibraryScreen(
    // Returns (clickedSong, fullSongQueue) so caller can start playback with full queue
    onPlaySongs  : (List<Song>, Int) -> Unit = { _, _ -> },
    onAlbumClick : (Long)            -> Unit = {},
    onArtistClick: (String)          -> Unit = {},
    modifier     : Modifier = Modifier,
) {
    val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
        Manifest.permission.READ_MEDIA_AUDIO
    else
        Manifest.permission.READ_EXTERNAL_STORAGE

    val permissionState = rememberPermissionState(permission)

    if (!permissionState.status.isGranted) {
        PermissionScreen(onPermissionGranted = {}, modifier = modifier)
        return
    }

    val viewModel: LibraryViewModel = hiltViewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        LibraryTabRow(
            selectedTab   = uiState.selectedTab,
            onTabSelected = viewModel::selectTab,
        )

        when (uiState.selectedTab) {
            LibraryTab.SONGS -> SongsTab(
                songs       = uiState.songs,
                isLoading   = uiState.isLoading,
                onSongClick = { songId ->
                    val songs = uiState.songs
                    val index = songs.indexOfFirst { it.id == songId }
                    if (index >= 0) onPlaySongs(songs, index)
                },
                onScanClick = viewModel::startScan,
            )
            LibraryTab.ALBUMS  -> AlbumsTab(
                albums       = uiState.albums,
                isLoading    = uiState.isLoading,
                onAlbumClick = onAlbumClick,
            )
            LibraryTab.ARTISTS -> ArtistsTab(
                artists       = uiState.artists,
                isLoading     = uiState.isLoading,
                onArtistClick = onArtistClick,
            )
            LibraryTab.GENRES  -> GenresTab(
                genres    = uiState.genres,
                isLoading = uiState.isLoading,
            )
            LibraryTab.FOLDERS -> FoldersTab(
                folders   = uiState.folders,
                isLoading = uiState.isLoading,
            )
        }
    }
}

@Composable
private fun LibraryTabRow(
    selectedTab  : LibraryTab,
    onTabSelected: (LibraryTab) -> Unit,
) {
    val tabs          = LibraryTab.entries
    val selectedIndex = tabs.indexOf(selectedTab)

    ScrollableTabRow(
        selectedTabIndex = selectedIndex,
        containerColor   = MaterialTheme.colorScheme.background,
        contentColor     = FsxColors.TextPrimary,
        edgePadding      = 0.dp,
        indicator        = { tabPositions ->
            TabRowDefaults.SecondaryIndicator(
                modifier = Modifier.tabIndicatorOffset(tabPositions[selectedIndex]),
                color    = FsxColors.ControlActive,
            )
        },
        divider = {},
    ) {
        tabs.forEach { tab ->
            val selected = tab == selectedTab
            Tab(
                selected = selected,
                onClick  = { onTabSelected(tab) },
                text     = {
                    Text(
                        text  = tab.name.lowercase().replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) FsxColors.ControlActive else FsxColors.ControlInactive,
                    )
                },
            )
        }
    }
}