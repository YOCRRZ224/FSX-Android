/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.renomerx.fsx.core.model.Album
import dev.renomerx.fsx.core.ui.theme.FsxColors

@Composable
fun AlbumsTab(
    albums: List<Album>,
    isLoading: Boolean,
    onAlbumClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    when {
        isLoading -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = FsxColors.ControlActive)
            }
        }
        albums.isEmpty() -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No albums found", color = FsxColors.TextSecondary)
            }
        }
        else -> {
            LazyVerticalGrid(
                columns             = GridCells.Fixed(2),
                modifier            = modifier.fillMaxSize().padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement   = Arrangement.spacedBy(8.dp),
            ) {
                items(albums, key = { it.id }) { album ->
                    AlbumCard(album = album, onClick = { onAlbumClick(album.id) })
                }
            }
        }
    }
}

@Composable
fun AlbumCard(album: Album, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(4.dp),
    ) {
        Box(
            modifier         = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(8.dp))
                .background(FsxColors.CardSurface),
            contentAlignment = Alignment.Center,
        ) {
            if (album.artworkUri != null) {
                AsyncImage(
                    model              = album.artworkUri,
                    contentDescription = album.name,
                    modifier           = Modifier.fillMaxSize(),
                    contentScale       = ContentScale.Crop,
                )
            } else {
                Icon(
                    imageVector        = Icons.Filled.Album,
                    contentDescription = null,
                    tint               = FsxColors.ControlDimmed,
                    modifier           = Modifier.size(48.dp),
                )
            }
        }

        Text(
            text     = album.name,
            style    = MaterialTheme.typography.bodyMedium,
            color    = FsxColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(
            text     = album.artist ?: "Unknown Artist",
            style    = MaterialTheme.typography.bodySmall,
            color    = FsxColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}