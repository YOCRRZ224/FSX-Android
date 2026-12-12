package dev.renomerx.fsx.feature.importfeature

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.renomerx.fsx.core.ui.theme.FsxColors

@Composable
fun ImportScreen(modifier: Modifier = Modifier) {
    val viewModel: ImportViewModel = hiltViewModel()
    val jobs by viewModel.jobs.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Column(
        modifier = modifier.fillMaxSize().background(Color(0xFF050505)).statusBarsPadding(),
    ) {
        // Header
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("Music Import", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = Color.White)
                Text("Music/FSX — ${uiState.storageInfo?.fileCount ?: 0} tracks", style = MaterialTheme.typography.bodySmall, color = FsxColors.TextTertiary)
            }
            if (jobs.any { it.status == DownloadStatus.DONE }) {
                TextButton(onClick = viewModel::clearCompleted) { Text("Clear done", color = FsxColors.TextTertiary, fontSize = 12.sp) }
            }
        }

        // Provider notice
        Card(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            colors   = CardDefaults.cardColors(containerColor = FsxColors.ElevatedSurface),
            shape    = RoundedCornerShape(12.dp),
        ) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Filled.FolderOpen, null, tint = FsxColors.ControlActive, modifier = Modifier.size(20.dp).padding(top = 2.dp))
                Column(Modifier.padding(start = 10.dp)) {
                    Text("Local Import", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
                    Text(
                        "Import audio files from your device directly into the FSX library at Music/FSX/. " +
                        "Files land in the FSX storage area and are immediately indexed and playable.",
                        style = MaterialTheme.typography.bodySmall, color = FsxColors.TextSecondary,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    Text(
                        "Note: Online download requires a lawful provider. The FSX legacy SpotiDown endpoint cannot be reproduced in the native app.",
                        style = MaterialTheme.typography.labelSmall, color = FsxColors.TextTertiary,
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
                    Text("Use the file picker to import music into FSX", style = MaterialTheme.typography.bodySmall, color = FsxColors.TextTertiary, modifier = Modifier.padding(top = 4.dp))
                }
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(jobs, key = { it.id }) { job ->
                    DownloadJobCard(job = job, onDelete = { viewModel.deleteJob(job.id) }, onCancel = { viewModel.cancelJob(job.id) })
                }
            }
        }
    }
}

@Composable
private fun DownloadJobCard(job: DownloadJob, onDelete: () -> Unit, onCancel: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = FsxColors.ElevatedSurface), shape = RoundedCornerShape(12.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            // Status icon
            Icon(
                imageVector = when (job.status) {
                    DownloadStatus.DONE     -> Icons.Filled.CheckCircle
                    DownloadStatus.FAILED   -> Icons.Filled.Error
                    else                   -> Icons.Filled.Download
                },
                contentDescription = job.status.name,
                tint = when (job.status) {
                    DownloadStatus.DONE   -> Color(0xFF4CAF50)
                    DownloadStatus.FAILED -> Color(0xFFCF6679)
                    else                 -> FsxColors.ControlActive
                },
                modifier = Modifier.size(24.dp),
            )

            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(job.title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
                Text(job.artist, style = MaterialTheme.typography.bodySmall, color = FsxColors.TextSecondary)
                Text(job.status.name.lowercase().replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall, color = when (job.status) {
                    DownloadStatus.DONE     -> Color(0xFF4CAF50)
                    DownloadStatus.FAILED   -> Color(0xFFCF6679)
                    else                   -> FsxColors.TextTertiary
                })
                if (job.status == DownloadStatus.DOWNLOADING) {
                    LinearProgressIndicator(progress = { job.progress }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp), color = FsxColors.ControlActive, trackColor = FsxColors.ProgressTrack)
                }
            }

            IconButton(onClick = if (job.status in listOf(DownloadStatus.DONE, DownloadStatus.FAILED, DownloadStatus.CANCELLED)) onDelete else onCancel) {
                Icon(Icons.Filled.Delete, null, tint = FsxColors.TextTertiary, modifier = Modifier.size(18.dp))
            }
        }
    }
}