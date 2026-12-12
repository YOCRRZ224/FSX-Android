package dev.renomerx.fsx.feature.playlists

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.renomerx.fsx.core.database.dao.PlaylistDao
import dev.renomerx.fsx.core.database.dao.SongDao
import dev.renomerx.fsx.core.database.entity.PlaylistEntity
import dev.renomerx.fsx.core.database.entity.PlaylistSongEntity
import dev.renomerx.fsx.core.database.mapper.toDomain
import dev.renomerx.fsx.core.model.Playlist
import dev.renomerx.fsx.core.model.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PlaylistsUiState(
    val playlists     : List<Playlist> = emptyList(),
    val selectedSongs : List<Song>     = emptyList(),
    val isLoading     : Boolean        = true,
)

@HiltViewModel
class PlaylistViewModel @Inject constructor(
    private val playlistDao: PlaylistDao,
    private val songDao    : SongDao,
) : ViewModel() {

    val uiState: StateFlow<PlaylistsUiState> = playlistDao
        .getAllPlaylists()
        .map { entities ->
            PlaylistsUiState(
                playlists = entities.map { e ->
                    Playlist(
                        id            = e.id,
                        name          = e.name,
                        description   = e.description,
                        artworkUri    = e.artworkUri,
                        songCount     = e.songCount,
                        totalDuration = e.totalDuration,
                        createdAt     = e.createdAt,
                        modifiedAt    = e.modifiedAt,
                        isSmart       = e.isSmart,
                        sortOrder     = e.sortOrder,
                    )
                },
                isLoading = false,
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlaylistsUiState())

    // â”€â”€ Playlist songs â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

    private val _allSongs = MutableStateFlow<List<Song>>(emptyList())
    val allSongs: StateFlow<List<Song>> = _allSongs

    private val _playlistSongs = MutableStateFlow<List<Song>>(emptyList())
    val playlistSongs: StateFlow<List<Song>> = _playlistSongs

    fun loadAllSongs() {
        viewModelScope.launch {
            songDao.getAllSongs().collect { entities ->
                _allSongs.update { entities.map { it.toDomain() } }
            }
        }
    }

    fun loadPlaylistSongs(playlistId: Long) {
        viewModelScope.launch {
            playlistDao.getPlaylistSongIds(playlistId).collect { ids ->
                if (ids.isEmpty()) { _playlistSongs.update { emptyList() }; return@collect }
                val songs = songDao.getSongsByIds(ids).map { it.toDomain() }
                    .sortedBy { ids.indexOf(it.id) }
                _playlistSongs.update { songs }
            }
        }
    }

    // â”€â”€ CRUD â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

    fun createPlaylist(name: String) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            playlistDao.insertPlaylist(PlaylistEntity(
                name = name, description = null, artworkUri = null,
                createdAt = now, modifiedAt = now,
            ))
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            val entity = playlistDao.getPlaylistById(playlistId) ?: return@launch
            playlistDao.deletePlaylist(entity)
        }
    }

    fun renamePlaylist(playlistId: Long, newName: String) {
        viewModelScope.launch {
            val entity = playlistDao.getPlaylistById(playlistId) ?: return@launch
            playlistDao.updatePlaylist(entity.copy(name = newName, modifiedAt = System.currentTimeMillis()))
        }
    }

    fun addSongToPlaylist(playlistId: Long, songId: Long) {
        viewModelScope.launch {
            val existing = songDao.getSongsByIds(listOf(songId))
            if (existing.isEmpty()) return@launch

            // Get current song count for ordering
            val currentIds = mutableListOf<Long>()
            playlistDao.getPlaylistSongIds(playlistId).collect { ids -> currentIds.addAll(ids) }

            // Check duplicate
            if (currentIds.contains(songId)) return@launch

            val orderIndex = currentIds.size
            playlistDao.insertPlaylistSongs(listOf(
                PlaylistSongEntity(playlistId = playlistId, songId = songId, orderIndex = orderIndex, addedAt = System.currentTimeMillis())
            ))

            // Update song count
            val entity = playlistDao.getPlaylistById(playlistId) ?: return@launch
            val song   = existing.first().toDomain()
            playlistDao.updatePlaylist(entity.copy(
                songCount     = entity.songCount + 1,
                totalDuration = entity.totalDuration + song.duration,
                modifiedAt    = System.currentTimeMillis(),
            ))
        }
    }

    fun removeSongFromPlaylist(playlistId: Long, songId: Long) {
        viewModelScope.launch {
            playlistDao.removeFromPlaylist(playlistId, songId)
            val entity = playlistDao.getPlaylistById(playlistId) ?: return@launch
            val song   = songDao.getSongById(songId)?.toDomain()
            playlistDao.updatePlaylist(entity.copy(
                songCount     = (entity.songCount - 1).coerceAtLeast(0),
                totalDuration = (entity.totalDuration - (song?.duration ?: 0)).coerceAtLeast(0),
                modifiedAt    = System.currentTimeMillis(),
            ))
        }
    }

    fun addSongsToPlaylist(playlistId: Long, songIds: List<Long>) {
        viewModelScope.launch {
            val currentIds = mutableListOf<Long>()
            playlistDao.getPlaylistSongIds(playlistId).collect { ids ->
                currentIds.clear()
                currentIds.addAll(ids)
            }
            val newSongs = songIds.filter { !currentIds.contains(it) }
            if (newSongs.isEmpty()) return@launch

            val entities = newSongs.mapIndexed { i, id ->
                PlaylistSongEntity(
                    playlistId = playlistId, songId = id,
                    orderIndex = currentIds.size + i,
                    addedAt    = System.currentTimeMillis(),
                )
            }
            playlistDao.insertPlaylistSongs(entities)

            val songs  = songDao.getSongsByIds(newSongs).map { it.toDomain() }
            val entity = playlistDao.getPlaylistById(playlistId) ?: return@launch
            playlistDao.updatePlaylist(entity.copy(
                songCount     = entity.songCount + songs.size,
                totalDuration = entity.totalDuration + songs.sumOf { it.duration },
                modifiedAt    = System.currentTimeMillis(),
            ))
        }
    }

    fun saveQueueAsPlaylist(name: String, songs: List<Song>) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val playlistId = playlistDao.insertPlaylist(PlaylistEntity(
                name = name, description = "Saved from queue",
                artworkUri = songs.firstOrNull()?.artworkUri,
                songCount = songs.size,
                totalDuration = songs.sumOf { it.duration },
                createdAt = now, modifiedAt = now,
            ))
            val entities = songs.mapIndexed { i, s ->
                PlaylistSongEntity(playlistId = playlistId, songId = s.id, orderIndex = i, addedAt = now)
            }
            playlistDao.insertPlaylistSongs(entities)
        }
    }
}