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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import dev.renomerx.fsx.core.common.extensions.formatDuration
import dev.renomerx.fsx.core.model.Song
import dev.renomerx.fsx.core.ui.theme.FsxColors

@Composable
fun SongsTab(
    songs      : List<Song>,
    isLoading  : Boolean,
    onSongClick: (Long) -> Unit,
    onScanClick: () -> Unit,
    modifier   : Modifier = Modifier,
) {
    when {
        isLoading -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = FsxColors.ControlActive)
            }
        }
        songs.isEmpty() -> EmptyLibrary(onScanClick = onScanClick)
        else -> {
            Column(modifier = modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment     = Alignment.CenterVertically,
                ) {
                    Text(
                        text  = "${songs.size} songs",
                        style = MaterialTheme.typography.bodySmall,
                        color = FsxColors.TextSecondary,
                    )
                    IconButton(onClick = onScanClick) {
                        Icon(
                            imageVector        = Icons.Filled.Refresh,
                            contentDescription = "Rescan",
                            tint               = FsxColors.ControlInactive,
                        )
                    }
                }

                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    itemsIndexed(songs, key = { _, song -> song.id }) { index, song ->
                        SongRow(
                            song    = song,
                            onClick = { onSongClick(song.id) },
                        )
                        if (index < songs.lastIndex) {
                            HorizontalDivider(
                                color     = FsxColors.DividerSubtle,
                                thickness = 0.5.dp,
                                modifier  = Modifier.padding(start = 72.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SongRow(
    song    : Song,
    onClick : () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier          = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier         = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(FsxColors.CardSurface),
            contentAlignment = Alignment.Center,
        ) {
            if (song.artworkUri != null) {
                AsyncImage(
                    model              = song.artworkUri,
                    contentDescription = song.title,
                    modifier           = Modifier.fillMaxSize(),
                    contentScale       = ContentScale.Crop,
                )
            } else {
                Icon(
                    imageVector        = Icons.Filled.MusicNote,
                    contentDescription = null,
                    tint               = FsxColors.ControlDimmed,
                    modifier           = Modifier.size(24.dp),
                )
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text     = song.title,
                style    = MaterialTheme.typography.bodyMedium,
                color    = FsxColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text     = song.displayArtist,
                style    = MaterialTheme.typography.bodySmall,
                color    = FsxColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Text(
            text  = song.duration.formatDuration(),
            style = MaterialTheme.typography.labelSmall,
            color = FsxColors.TextTertiary,
        )
    }
}

@Composable
private fun EmptyLibrary(onScanClick: () -> Unit) {
    Column(
        modifier            = Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector        = Icons.Filled.MusicNote,
            contentDescription = null,
            modifier           = Modifier.size(80.dp),
            tint               = FsxColors.ControlDimmed,
        )
        Text(
            text     = "No music found",
            style    = MaterialTheme.typography.headlineSmall,
            color    = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(top = 16.dp),
        )
        Text(
            text     = "Tap scan to find music on your device",
            style    = MaterialTheme.typography.bodyMedium,
            color    = FsxColors.TextSecondary,
            modifier = Modifier.padding(top = 8.dp),
        )
        Button(
            onClick  = onScanClick,
            modifier = Modifier.padding(top = 24.dp),
            colors   = ButtonDefaults.buttonColors(
                containerColor = FsxColors.ControlActive,
                contentColor   = FsxColors.Black,
            ),
        ) { Text("Scan Library") }
    }
}