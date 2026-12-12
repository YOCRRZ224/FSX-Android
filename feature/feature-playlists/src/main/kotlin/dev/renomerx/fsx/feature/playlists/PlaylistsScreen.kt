package dev.renomerx.fsx.feature.playlists

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dev.renomerx.fsx.core.common.extensions.formatDuration
import dev.renomerx.fsx.core.model.Playlist
import dev.renomerx.fsx.core.model.Song
import dev.renomerx.fsx.core.ui.artwork.ArtworkUtils
import dev.renomerx.fsx.core.ui.theme.FsxColors

@Composable
fun PlaylistsScreen(
    onPlaySongs: (List<Song>, Int) -> Unit = { _, _ -> },
    modifier   : Modifier = Modifier,
) {
    val viewModel: PlaylistViewModel = hiltViewModel()
    val uiState  by viewModel.uiState.collectAsStateWithLifecycle()

    var showCreateDialog  by remember { mutableStateOf(false) }
    var selectedPlaylist  by remember { mutableStateOf<Playlist?>(null) }

    if (selectedPlaylist != null) {
        PlaylistDetailScreen(
            playlist   = selectedPlaylist!!,
            viewModel  = viewModel,
            onBack     = { selectedPlaylist = null },
            onPlaySongs = onPlaySongs,
        )
        return
    }

    Column(
        modifier = modifier.fillMaxSize().background(Color(0xFF050505)).statusBarsPadding(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment     = Alignment.CenterVertically,
        ) {
            Text("Playlists", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = Color.White)
            IconButton(onClick = { showCreateDialog = true }) {
                Icon(Icons.Filled.Add, "Create", tint = FsxColors.ControlActive)
            }
        }

        if (uiState.playlists.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.MusicNote, null, tint = FsxColors.ControlDimmed, modifier = Modifier.size(72.dp))
                    Text("No playlists yet", style = MaterialTheme.typography.titleMedium, color = FsxColors.TextSecondary, modifier = Modifier.padding(top = 12.dp))
                    OutlinedButton(onClick = { showCreateDialog = true }, modifier = Modifier.padding(top = 16.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = FsxColors.ControlActive)) {
                        Icon(Icons.Filled.Add, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Create Playlist")
                    }
                }
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp)) {
                items(uiState.playlists, key = { it.id }) { playlist ->
                    PlaylistRow(
                        playlist = playlist,
                        onClick  = { selectedPlaylist = playlist },
                        onDelete = { viewModel.deletePlaylist(playlist.id) },
                    )
                }
            }
        }
    }

    if (showCreateDialog) {
        CreatePlaylistDialog(
            onConfirm = { name -> viewModel.createPlaylist(name); showCreateDialog = false },
            onDismiss = { showCreateDialog = false },
        )
    }
}

@Composable
private fun PlaylistDetailScreen(
    playlist   : Playlist,
    viewModel  : PlaylistViewModel,
    onBack     : () -> Unit,
    onPlaySongs: (List<Song>, Int) -> Unit,
) {
    val songs by viewModel.playlistSongs.collectAsStateWithLifecycle()
    val allSongs by viewModel.allSongs.collectAsStateWithLifecycle()

    LaunchedEffect(playlist.id) {
        viewModel.loadPlaylistSongs(playlist.id)
        viewModel.loadAllSongs()
    }

    var showAddSongs by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxSize().background(Color(0xFF050505)).statusBarsPadding(),
    ) {
        // Header
        Row(
            Modifier.fillMaxWidth().padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(playlist.name, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = Color.White, modifier = Modifier.weight(1f))
            IconButton(onClick = { showAddSongs = true }) {
                Icon(Icons.Filled.Add, "Add songs", tint = FsxColors.ControlActive)
            }
        }

        // Play all button
        if (songs.isNotEmpty()) {
            Button(
                onClick  = { onPlaySongs(songs, 0) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                colors   = ButtonDefaults.buttonColors(containerColor = FsxColors.ControlActive),
                shape    = RoundedCornerShape(12.dp),
            ) {
                Icon(Icons.Filled.PlayArrow, null, tint = FsxColors.Black)
                Spacer(Modifier.width(8.dp))
                Text("Play All Ã¢â‚¬â€ ${songs.size} songs", color = FsxColors.Black, fontWeight = FontWeight.Bold)
            }
        }

        // Song list
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 120.dp)) {
            if (songs.isEmpty()) {
                item {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Filled.MusicNote, null, tint = FsxColors.ControlDimmed, modifier = Modifier.size(48.dp))
                            Text("No songs yet", color = FsxColors.TextSecondary, modifier = Modifier.padding(top = 8.dp))
                            TextButton(onClick = { showAddSongs = true }) { Text("Add Songs", color = FsxColors.ControlActive) }
                        }
                    }
                }
            } else {
                items(songs, key = { it.id }) { song ->
                    PlaylistSongRow(
                        song     = song,
                        onClick  = { onPlaySongs(songs, songs.indexOf(song)) },
                        onRemove = { viewModel.removeSongFromPlaylist(playlist.id, song.id) },
                    )
                }
            }
        }
    }

    // Add Songs Sheet
    if (showAddSongs) {
        AddSongsSheet(
            allSongs        = allSongs,
            existingSongIds = songs.map { it.id }.toSet(),
            onAdd           = { songId -> viewModel.addSongToPlaylist(playlist.id, songId) },
            onDismiss       = { showAddSongs = false },
        )
    }
}

@Composable
private fun PlaylistSongRow(song: Song, onClick: () -> Unit, onRemove: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(6.dp)).background(FsxColors.CardSurface)) {
            AsyncImage(
                model = ArtworkUtils.resolveArtworkUri(song.artworkUri), contentDescription = song.title,
                modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
            )
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(song.title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(song.displayArtist, style = MaterialTheme.typography.bodySmall, color = FsxColors.TextSecondary)
        }
        IconButton(onClick = onRemove, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Filled.Remove, "Remove", tint = FsxColors.TextTertiary, modifier = Modifier.size(18.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddSongsSheet(
    allSongs       : List<Song>,
    existingSongIds: Set<Long>,
    onAdd          : (Long) -> Unit,
    onDismiss      : () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor   = Color(0xFF111111),
    ) {
        Column(Modifier.fillMaxWidth().padding(bottom = 32.dp)) {
            Text("Add Songs", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = Color.White, modifier = Modifier.padding(16.dp))
            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp)) {
                items(allSongs.filter { it.id !in existingSongIds }, key = { it.id }) { song ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onAdd(song.id); onDismiss() }.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(40.dp).clip(RoundedCornerShape(6.dp)).background(FsxColors.CardSurface)) {
                            AsyncImage(ArtworkUtils.resolveArtworkUri(song.artworkUri), song.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        }
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(song.title, style = MaterialTheme.typography.bodyMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(song.displayArtist, style = MaterialTheme.typography.bodySmall, color = FsxColors.TextSecondary)
                        }
                        Icon(Icons.Filled.Add, "Add", tint = FsxColors.ControlActive, modifier = Modifier.size(20.dp))
                    }
                }
                if (allSongs.filter { it.id !in existingSongIds }.isEmpty()) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            Text("All songs already in playlist", color = FsxColors.TextSecondary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistRow(playlist: Playlist, onClick: () -> Unit, onDelete: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)).background(FsxColors.CardSurface), contentAlignment = Alignment.Center) {
            if (playlist.artworkUri != null) {
                AsyncImage(ArtworkUtils.resolveArtworkUri(playlist.artworkUri), playlist.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                Icon(Icons.Filled.MusicNote, null, tint = FsxColors.ControlDimmed, modifier = Modifier.size(28.dp))
            }
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(playlist.name, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${playlist.songCount} songs Ã¢â‚¬Â¢ ${playlist.totalDuration.formatDuration()}", style = MaterialTheme.typography.bodySmall, color = FsxColors.TextSecondary)
        }
        Icon(Icons.Filled.ChevronRight, "Open", tint = FsxColors.TextTertiary, modifier = Modifier.size(20.dp))
        IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, null, tint = FsxColors.TextTertiary, modifier = Modifier.size(18.dp)) }
    }
}

@Composable
private fun CreatePlaylistDialog(onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor   = FsxColors.ElevatedSurface,
        title            = { Text("New Playlist", color = Color.White) },
        text             = {
            OutlinedTextField(
                value = name, onValueChange = { name = it }, label = { Text("Name", color = FsxColors.TextTertiary) },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                    focusedBorderColor = FsxColors.ControlActive, unfocusedBorderColor = FsxColors.ControlDimmed, cursorColor = FsxColors.ControlActive),
            )
        },
        confirmButton = { TextButton(onClick = { if (name.isNotBlank()) onConfirm(name.trim()) }) { Text("Create", color = FsxColors.ControlActive) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = FsxColors.TextTertiary) } },
    )
}