/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.feature.importfeature

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.renomerx.fsx.core.common.extensions.formatFileSize
import dev.renomerx.fsx.core.ui.theme.FsxColors

@Composable
fun ImportScreen(modifier: Modifier = Modifier) {
    val viewModel: ImportViewModel = hiltViewModel()
    val jobs by viewModel.jobs.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Column(
        modifier = modifier.fillMaxSize().background(FsxColors.Black).statusBarsPadding(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text("Music Import", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = Color.White)
                Text("Music/FSX — ${uiState.storageInfo?.fileCount ?: 0} tracks", style = MaterialTheme.typography.bodySmall, color = FsxColors.TextTertiary)
            }
            if (jobs.any { it.status == DownloadStatus.COMPLETED }) {
                TextButton(onClick = viewModel::clearCompleted) {
                    Text("Clear done", color = FsxColors.TextTertiary, fontSize = 12.sp)
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            colors = CardDefaults.cardColors(containerColor = FsxColors.ElevatedSurface),
            shape = RoundedCornerShape(12.dp),
        ) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Filled.FolderOpen, null, tint = FsxColors.EmeraldAccent, modifier = Modifier.size(20.dp).padding(top = 2.dp))
                Column(Modifier.padding(start = 10.dp)) {
                    Text("Local & Provider Imports", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
                    Text(
                        "Verified audio files are published atomically into Music/FSX/ and indexed into your offline FSX library.",
                        style = MaterialTheme.typography.bodySmall,
                        color = FsxColors.TextSecondary,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    Text(
                        "Provider policy: SpotiDown remains disabled until an authorized integration contract is configured.",
                        style = MaterialTheme.typography.labelSmall,
                        color = FsxColors.TextTertiary,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        if (jobs.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.Download, null, tint = FsxColors.ControlDimmed, modifier = Modifier.size(64.dp))
                    Text("No import history", style = MaterialTheme.typography.titleMedium, color = FsxColors.TextSecondary, modifier = Modifier.padding(top = 12.dp))
                    Text("Use Discovery or the file picker to add music to FSX", style = MaterialTheme.typography.bodySmall, color = FsxColors.TextTertiary, modifier = Modifier.padding(top = 4.dp))
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(jobs, key = { it.id }) { job ->
                    ImportDownloadJobCard(
                        job = job,
                        onDelete = { viewModel.deleteJob(job.id) },
                        onCancel = { viewModel.cancelJob(job.id) },
                        onRetry = { viewModel.retryJob(job.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ImportDownloadJobCard(
    job: DownloadJob,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = FsxColors.ElevatedSurface),
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = when (job.status) {
                    DownloadStatus.COMPLETED -> Icons.Filled.CheckCircle
                    DownloadStatus.FAILED    -> Icons.Filled.Error
                    else                     -> Icons.Filled.Download
                },
                contentDescription = job.status.name,
                tint = when (job.status) {
                    DownloadStatus.COMPLETED -> FsxColors.EmeraldAccent
                    DownloadStatus.FAILED    -> FsxColors.Error
                    else                     -> FsxColors.ControlActive
                },
                modifier = Modifier.size(24.dp),
            )

            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(job.title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(job.artist, style = MaterialTheme.typography.bodySmall, color = FsxColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val label = buildString {
                    append(job.status.name.lowercase().replaceFirstChar { it.uppercase() })
                    if (job.status == DownloadStatus.DOWNLOADING && job.transferSpeedBps > 0) {
                        append(" · ${job.transferSpeedBps.formatFileSize()}/s")
                    }
                }
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = when (job.status) {
                        DownloadStatus.COMPLETED -> FsxColors.EmeraldAccent
                        DownloadStatus.FAILED    -> FsxColors.Error
                        else                     -> FsxColors.TextTertiary
                    },
                )
                if (job.status == DownloadStatus.DOWNLOADING) {
                    LinearProgressIndicator(
                        progress = { job.progress },
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        color = FsxColors.EmeraldAccent,
                        trackColor = FsxColors.ProgressTrack,
                    )
                }
                if (job.errorMessage != null) {
                    Text(job.errorMessage, style = MaterialTheme.typography.labelSmall, color = FsxColors.Error, modifier = Modifier.padding(top = 2.dp))
                }
            }

            if (job.status == DownloadStatus.FAILED) {
                IconButton(onClick = onRetry, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.Refresh, "Retry", tint = FsxColors.EmeraldAccent, modifier = Modifier.size(18.dp))
                }
            }
            IconButton(onClick = if (job.status.isTerminal) onDelete else onCancel, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = if (job.status.isTerminal) Icons.Filled.Delete else Icons.Filled.Clear,
                    contentDescription = if (job.status.isTerminal) "Delete" else "Cancel",
                    tint = FsxColors.TextTertiary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
