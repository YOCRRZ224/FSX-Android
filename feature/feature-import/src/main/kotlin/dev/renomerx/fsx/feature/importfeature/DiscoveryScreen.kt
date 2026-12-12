/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.feature.importfeature

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dev.renomerx.fsx.core.provider.ProviderType
import dev.renomerx.fsx.core.provider.RemoteTrack
import dev.renomerx.fsx.core.ui.artwork.ArtworkUtils
import dev.renomerx.fsx.core.ui.theme.FsxColors

@Composable
fun DiscoveryScreen(modifier: Modifier = Modifier) {
    val viewModel : DiscoveryViewModel = hiltViewModel()
    val uiState   by viewModel.uiState.collectAsStateWithLifecycle()
    val jobs      by viewModel.jobs.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current

    Column(
        modifier = modifier.fillMaxSize().background(Color(0xFF050505)).statusBarsPadding(),
    ) {
        // Header
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text("Discover", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = Color.White)
                Text("Music/FSX — ${uiState.storageInfo?.fileCount ?: 0} tracks", style = MaterialTheme.typography.bodySmall, color = FsxColors.TextTertiary)
            }
            if (jobs.any { it.status == DownloadStatus.DONE }) {
                TextButton(onClick = viewModel::clearCompleted) { Text("Clear done", color = FsxColors.TextTertiary, fontSize = 12.sp) }
            }
        }

        // Error banner
        if (uiState.error != null) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                colors   = CardDefaults.cardColors(containerColor = Color(0xFF3D1A1A)),
                shape    = RoundedCornerShape(8.dp),
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Error, null, tint = Color(0xFFCF6679), modifier = Modifier.size(18.dp))
                    Text(uiState.error!!, style = MaterialTheme.typography.bodySmall, color = Color(0xFFCF6679), modifier = Modifier.weight(1f).padding(start = 8.dp))
                    IconButton(onClick = viewModel::clearError, modifier = Modifier.size(24.dp)) {
                        Icon(Icons.Filled.Clear, null, tint = Color(0xFFCF6679))
                    }
                }
            }
        }

        // Search bar
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
            TextField(
                value = uiState.query, onValueChange = viewModel::onQueryChange,
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)),
                placeholder = { Text("Search Jamendo, Spotify...", color = FsxColors.TextTertiary, fontSize = 14.sp) },
                leadingIcon = { Icon(Icons.Filled.Search, null, tint = FsxColors.ControlInactive) },
                trailingIcon = if (uiState.query.isNotBlank()) {{ IconButton(onClick = { viewModel.onQueryChange("") }) { Icon(Icons.Filled.Clear, null, tint = FsxColors.ControlInactive) } }} else null,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { viewModel.searchRemote(uiState.query) }),
                singleLine = true,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = FsxColors.ElevatedSurface, unfocusedContainerColor = FsxColors.ElevatedSurface,
                    focusedTextColor = FsxColors.TextPrimary, unfocusedTextColor = FsxColors.TextPrimary,
                    cursorColor = FsxColors.ControlActive, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                ),
            )
        }

        // Provider filter chips
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                FilterChip(
                    selected = uiState.activeProvider == null,
                    onClick  = { viewModel.searchRemote(uiState.query, null) },
                    label    = { Text("All") },
                    colors   = FilterChipDefaults.filterChipColors(selectedContainerColor = FsxColors.ControlActive, selectedLabelColor = FsxColors.Black, containerColor = FsxColors.ElevatedSurface, labelColor = FsxColors.TextSecondary),
                )
            }
            items(listOf(ProviderType.JAMENDO, ProviderType.SPOTIFY)) { provider ->
                FilterChip(
                    selected = uiState.activeProvider == provider,
                    onClick  = { viewModel.searchRemote(uiState.query, provider) },
                    label    = { Text(provider.name.lowercase().replaceFirstChar { it.uppercase() }) },
                    colors   = FilterChipDefaults.filterChipColors(selectedContainerColor = FsxColors.ControlActive, selectedLabelColor = FsxColors.Black, containerColor = FsxColors.ElevatedSurface, labelColor = FsxColors.TextSecondary),
                )
            }
        }

        if (uiState.isSearching) {
            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = FsxColors.ControlActive)
            }
        }

        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp)) {

            // Active downloads
            if (jobs.any { it.status in listOf(DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING, DownloadStatus.PROCESSING) }) {
                item { SectionHeader("Downloads") }
                items(jobs.filter { it.status in listOf(DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING, DownloadStatus.PROCESSING) }, key = { it.id }) { job ->
                    DownloadJobCard(job = job, onCancel = { viewModel.cancelJob(job.id) }, onDelete = { viewModel.deleteJob(job.id) })
                }
            }

            // Remote results
            if (uiState.remoteResults.isNotEmpty()) {
                item { SectionHeader("Results (${uiState.remoteResults.size})") }
                items(uiState.remoteResults, key = { it.id }) { track ->
                    RemoteTrackRow(
                        track      = track,
                        onDownload = { viewModel.downloadTrack(track) },
                        onOpen     = { track.externalUrl?.let { uriHandler.openUri(it) } },
                    )
                }
            }

            // Completed/Failed jobs
            val doneJobs = jobs.filter { it.status in listOf(DownloadStatus.DONE, DownloadStatus.FAILED, DownloadStatus.CANCELLED) }
            if (doneJobs.isNotEmpty()) {
                item { SectionHeader("History") }
                items(doneJobs, key = { it.id }) { job ->
                    DownloadJobCard(job = job, onCancel = {}, onDelete = { viewModel.deleteJob(job.id) })
                }
            }

            // Empty state
            if (!uiState.isSearching && uiState.remoteResults.isEmpty() && jobs.isEmpty()) {
                item {
                    Box(Modifier.fillMaxWidth().height(300.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Filled.Search, null, tint = FsxColors.ControlDimmed, modifier = Modifier.size(64.dp))
                            Text("Discover Music", style = MaterialTheme.typography.titleMedium, color = FsxColors.TextSecondary, modifier = Modifier.padding(top = 12.dp))
                            Text("Search Jamendo for free CC music", style = MaterialTheme.typography.bodySmall, color = FsxColors.TextTertiary, modifier = Modifier.padding(top = 4.dp))
                            Text("Spotify for metadata/discovery", style = MaterialTheme.typography.bodySmall, color = FsxColors.TextTertiary, modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = FsxColors.TextPrimary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp))
}

@Composable
private fun RemoteTrackRow(
    track     : RemoteTrack,
    onDownload: () -> Unit,
    onOpen    : () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Artwork
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)).background(FsxColors.CardSurface)) {
            AsyncImage(
                model = ArtworkUtils.resolveArtworkUri(track.artworkUrl), contentDescription = track.title,
                modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                error = coil3.compose.rememberAsyncImagePainter(ArtworkUtils.DEFAULT_ARTWORK_URI),
                fallback = coil3.compose.rememberAsyncImagePainter(ArtworkUtils.DEFAULT_ARTWORK_URI),
            )
        }

        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(track.title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artist, style = MaterialTheme.typography.bodySmall, color = FsxColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 2.dp)) {
                ProviderBadge(track.provider)
                if (track.canDownload) CapabilityBadge("DL", Color(0xFF4CAF50))
                else if (track.canStream) CapabilityBadge("STREAM", Color(0xFF2196F3))
                else CapabilityBadge("META", FsxColors.TextTertiary)
            }
        }

        // Actions
        if (track.canDownload) {
            IconButton(onClick = onDownload, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Filled.Download, "Download", tint = Color(0xFF4CAF50), modifier = Modifier.size(20.dp))
            }
        } else if (track.externalUrl != null) {
            IconButton(onClick = onOpen, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Filled.OpenInNew, "Open", tint = FsxColors.ControlInactive, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun ProviderBadge(provider: ProviderType) {
    val (label, color) = when (provider) {
        ProviderType.JAMENDO  -> "Jamendo" to Color(0xFF4CAF50)
        ProviderType.SPOTIFY  -> "Spotify" to Color(0xFF1DB954)
        ProviderType.SOUNDCLOUD -> "SC" to Color(0xFFFF7700)
        else                  -> "?" to FsxColors.TextTertiary
    }
    Text(label, style = MaterialTheme.typography.labelSmall, color = color, fontSize = 9.sp,
        modifier = Modifier.background(color.copy(alpha = 0.12f), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp, vertical = 1.dp))
}

@Composable
private fun CapabilityBadge(label: String, color: Color) {
    Text(label, style = MaterialTheme.typography.labelSmall, color = color, fontSize = 9.sp,
        modifier = Modifier.background(color.copy(alpha = 0.12f), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp, vertical = 1.dp))
}

@Composable
private fun DownloadJobCard(job: DownloadJob, onCancel: () -> Unit, onDelete: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = FsxColors.ElevatedSurface), shape = RoundedCornerShape(12.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = when (job.status) { DownloadStatus.DONE -> Icons.Filled.CheckCircle; DownloadStatus.FAILED -> Icons.Filled.Error; else -> Icons.Filled.Download },
                contentDescription = job.status.name,
                tint = when (job.status) { DownloadStatus.DONE -> Color(0xFF4CAF50); DownloadStatus.FAILED -> Color(0xFFCF6679); else -> FsxColors.ControlActive },
                modifier = Modifier.size(22.dp),
            )
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(job.title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
                Text(job.artist, style = MaterialTheme.typography.bodySmall, color = FsxColors.TextSecondary)
                Text(job.status.name.lowercase().replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall, color = when (job.status) { DownloadStatus.DONE -> Color(0xFF4CAF50); DownloadStatus.FAILED -> Color(0xFFCF6679); else -> FsxColors.TextTertiary })
                if (job.status == DownloadStatus.DOWNLOADING) {
                    LinearProgressIndicator(progress = { job.progress }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp), color = FsxColors.ControlActive, trackColor = FsxColors.ProgressTrack)
                }
                if (job.errorMessage != null) Text(job.errorMessage, style = MaterialTheme.typography.labelSmall, color = Color(0xFFCF6679), modifier = Modifier.padding(top = 2.dp))
            }
            IconButton(onClick = if (job.status in listOf(DownloadStatus.DONE, DownloadStatus.FAILED, DownloadStatus.CANCELLED)) onDelete else onCancel) {
                Icon(Icons.Filled.Delete, null, tint = FsxColors.TextTertiary, modifier = Modifier.size(18.dp))
            }
        }
    }
}