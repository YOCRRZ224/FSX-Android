/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.feature.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.renomerx.fsx.core.common.extensions.formatDuration
import dev.renomerx.fsx.core.model.Song
import dev.renomerx.fsx.core.ui.theme.FsxColors

@Composable
fun QueueSheet(
    queue        : List<Song>,
    currentIndex : Int,
    onSongClick  : (Int) -> Unit,
    modifier     : Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .fillMaxHeight(0.7f)
            .background(FsxColors.DarkSurface),
    ) {
        // Handle
        Box(
            modifier         = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(width = 40.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(FsxColors.ControlDimmed),
            )
        }

        Text(
            text     = "Queue  •  ${queue.size} songs",
            style    = MaterialTheme.typography.titleSmall,
            color    = FsxColors.TextSecondary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )

        LazyColumn(modifier = Modifier.fillMaxWidth()) {
            itemsIndexed(queue, key = { i, song -> "${song.id}_$i" }) { index, song ->
                val isCurrentSong = index == currentIndex
                QueueItem(
                    song          = song,
                    isCurrentSong = isCurrentSong,
                    onClick       = { onSongClick(index) },
                )
            }
        }
    }
}

@Composable
private fun QueueItem(
    song          : Song,
    isCurrentSong : Boolean,
    onClick       : () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (isCurrentSong) FsxColors.ElevatedSurface
                else FsxColors.DarkSurface
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier         = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(FsxColors.CardSurface),
            contentAlignment = Alignment.Center,
        ) {
            if (song.artworkUri != null) {
                AsyncImage(
                    model              = song.artworkUri,
                    contentDescription = song.title,
                    modifier           = Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)),
                    contentScale       = ContentScale.Crop,
                )
            } else {
                Icon(
                    imageVector        = Icons.Filled.MusicNote,
                    contentDescription = null,
                    tint               = FsxColors.ControlDimmed,
                    modifier           = Modifier.size(22.dp),
                )
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text       = song.title,
                style      = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (isCurrentSong) FontWeight.Bold else FontWeight.Normal
                ),
                color      = if (isCurrentSong) FsxColors.ControlActive else FsxColors.TextPrimary,
                maxLines   = 1,
                overflow   = TextOverflow.Ellipsis,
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

        Spacer(Modifier.width(8.dp))

        Icon(
            imageVector        = Icons.Filled.DragHandle,
            contentDescription = "Drag to reorder",
            tint               = FsxColors.ControlDimmed,
            modifier           = Modifier.size(20.dp),
        )
    }
}