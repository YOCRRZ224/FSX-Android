package dev.renomerx.fsx.feature.player

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.renomerx.fsx.core.media.queue.QueueManager
import dev.renomerx.fsx.core.media.service.FsxPlaybackService
import dev.renomerx.fsx.core.model.RepeatMode
import dev.renomerx.fsx.core.model.ShuffleMode
import dev.renomerx.fsx.core.model.Song
import dev.renomerx.fsx.core.scanner.repository.SongRepository
import dev.renomerx.fsx.feature.player.visualizer.LiquidVisualizerState
import dev.renomerx.fsx.feature.player.visualizer.VisualizerEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

data class PlayerUiState(
    val currentSong: Song? = null, val isPlaying: Boolean = false,
    val position: Long = 0L, val duration: Long = 0L, val bufferedPosition: Long = 0L,
    val shuffleMode: ShuffleMode = ShuffleMode.OFF, val repeatMode: RepeatMode = RepeatMode.OFF,
    val queue: List<Song> = emptyList(), val currentIndex: Int = -1,
    val playbackSpeed: Float = 1.0f, val isConnected: Boolean = false,
) {
    val progress: Float get() = if (duration > 0L) position.toFloat() / duration.toFloat() else 0f
}

@HiltViewModel
class PlayerViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val queueManager: QueueManager,
    private val songRepository: SongRepository,
    private val artworkColorExtractor: ArtworkColorExtractor,
) : ViewModel() {

    private val _uiState       = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val _artworkColors = MutableStateFlow(ArtworkColors())
    val artworkColors: StateFlow<ArtworkColors> = _artworkColors.asStateFlow()

    val visualizerState    = LiquidVisualizerState()
    private val visualizerEngine = VisualizerEngine(visualizerState)
    private var visualizerAttached = false

    private var controller: MediaController? = null
    private val songMap = mutableMapOf<String, Song>()

    init {
        visualizerEngine.startIdle()
        visualizerState.tintColor = android.graphics.Color.argb(255, 80, 160, 255)
        connectToService()
        startPolling()
    }

    private fun connectToService() {
        try {
            val token  = SessionToken(context, ComponentName(context, FsxPlaybackService::class.java))
            val future = MediaController.Builder(context, token).buildAsync()
            future.addListener({
                try {
                    val ctrl = future.get()
                    controller = ctrl
                    attachListener(ctrl)
                    syncFromController(ctrl)
                    _uiState.update { it.copy(isConnected = true) }

                    // REQUEST AUDIO SESSION ID â†’ ATTACH VISUALIZER
                    requestAudioSessionAndAttachVisualizer(ctrl)

                    Timber.d("MediaController connected")
                } catch (e: Exception) { Timber.e(e, "Connect failed") }
            }, MoreExecutors.directExecutor())
        } catch (e: Exception) { Timber.e(e, "buildAsync failed") }
    }

    private fun requestAudioSessionAndAttachVisualizer(ctrl: MediaController) {
        viewModelScope.launch {
            // Small delay to let service fully initialize player
            delay(500)
            try {
                val result = ctrl.sendCustomCommand(
                    SessionCommand(FsxPlaybackService.CMD_GET_AUDIO_SESSION, Bundle()),
                    Bundle()
                ).get()
                val sessionId = result.extras.getInt(FsxPlaybackService.ARG_AUDIO_SESSION_ID, 0)
                if (sessionId != 0 && !visualizerAttached) {
                    Timber.d("Attaching visualizer to audioSessionId=$sessionId")
                    visualizerEngine.attach(sessionId)
                    visualizerAttached = true
                } else {
                    Timber.w("audioSessionId=$sessionId, attached=$visualizerAttached")
                }
            } catch (e: Exception) {
                Timber.e(e, "Failed to get audio session ID")
            }
        }
    }

    private fun attachListener(ctrl: MediaController) {
        ctrl.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _uiState.update { it.copy(isPlaying = isPlaying) }
                visualizerState.isPlaying = isPlaying
                visualizerEngine.setPlaying(isPlaying)

                // Try to attach visualizer when first play starts
                if (isPlaying && !visualizerAttached) {
                    requestAudioSessionAndAttachVisualizer(ctrl)
                }
            }
            override fun onPlaybackStateChanged(state: Int) { _uiState.update { it.copy(isPlaying = ctrl.isPlaying) } }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { updateCurrentSong(ctrl) }
            override fun onRepeatModeChanged(mode: Int) { _uiState.update { it.copy(repeatMode = toRepeat(mode)) } }
            override fun onShuffleModeEnabledChanged(e: Boolean) { _uiState.update { it.copy(shuffleMode = if (e) ShuffleMode.ON else ShuffleMode.OFF) } }
        })
    }

    private fun updateCurrentSong(ctrl: MediaController) {
        val mediaId = ctrl.currentMediaItem?.mediaId ?: return
        val song = songMap[mediaId] ?: return
        _uiState.update { it.copy(currentSong = song, currentIndex = ctrl.currentMediaItemIndex,
            isPlaying = ctrl.isPlaying, duration = ctrl.duration.coerceAtLeast(0)) }
        viewModelScope.launch {
            val colors = artworkColorExtractor.extractColors(song.artworkUri)
            _artworkColors.update { colors }
            val c = colors.vibrant
            visualizerState.tintColor = android.graphics.Color.argb(255,
                (c.red * 255).toInt().coerceIn(0, 255), (c.green * 255).toInt().coerceIn(0, 255), (c.blue * 255).toInt().coerceIn(0, 255))
        }
    }

    private fun syncFromController(ctrl: MediaController) {
        updateCurrentSong(ctrl)
        _uiState.update { it.copy(isPlaying = ctrl.isPlaying, repeatMode = toRepeat(ctrl.repeatMode),
            shuffleMode = if (ctrl.shuffleModeEnabled) ShuffleMode.ON else ShuffleMode.OFF) }
    }

    private fun startPolling() {
        viewModelScope.launch {
            while (isActive) {
                controller?.let { ctrl ->
                    _uiState.update { st -> st.copy(
                        position = ctrl.currentPosition.coerceAtLeast(0),
                        bufferedPosition = ctrl.bufferedPosition.coerceAtLeast(0),
                        duration = ctrl.duration.let { if (it > 0) it else st.duration },
                        isPlaying = ctrl.isPlaying) }
                }
                delay(250)
            }
        }
    }

    // â”€â”€ Controls â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€

    fun playQueue(songs: List<Song>, startIndex: Int = 0) {
        val ctrl = controller ?: return
        songMap.clear(); songs.forEach { songMap[it.id.toString()] = it }
        queueManager.setQueue(songs, startIndex)
        _uiState.update { it.copy(queue = songs, currentIndex = startIndex, currentSong = songs.getOrNull(startIndex)) }
        ctrl.sendCustomCommand(SessionCommand(FsxPlaybackService.CMD_SET_QUEUE, Bundle()), Bundle().apply {
            putLongArray(FsxPlaybackService.ARG_SONG_IDS, songs.map { it.id }.toLongArray())
            putInt(FsxPlaybackService.ARG_INDEX, startIndex)
        })
        songs.getOrNull(startIndex)?.let { song ->
            viewModelScope.launch {
                val colors = artworkColorExtractor.extractColors(song.artworkUri)
                _artworkColors.update { colors }
                val c = colors.vibrant
                visualizerState.tintColor = android.graphics.Color.argb(255,
                    (c.red * 255).toInt().coerceIn(0, 255), (c.green * 255).toInt().coerceIn(0, 255), (c.blue * 255).toInt().coerceIn(0, 255))
            }
        }
    }

    fun togglePlayPause() { controller?.let { if (it.isPlaying) it.pause() else it.play() } }
    fun skipToNext() { controller?.seekToNextMediaItem() }
    fun skipToPrevious() { controller?.let { if (it.currentPosition > 3000) it.seekTo(0) else it.seekToPreviousMediaItem() } }
    fun seekTo(pos: Long) { controller?.seekTo(pos); _uiState.update { it.copy(position = pos) } }
    fun seekToFraction(f: Float) { val d = _uiState.value.duration; if (d > 0) seekTo((d * f).toLong()) }

    fun toggleShuffle() {
        val ctrl = controller ?: return
        val new = !ctrl.shuffleModeEnabled; ctrl.shuffleModeEnabled = new
        queueManager.toggleShuffle()
        _uiState.update { it.copy(shuffleMode = if (new) ShuffleMode.ON else ShuffleMode.OFF) }
    }

    fun cycleRepeatMode() {
        val ctrl = controller ?: return
        val new = when (_uiState.value.repeatMode) { RepeatMode.OFF -> RepeatMode.ALL; RepeatMode.ALL -> RepeatMode.ONE; RepeatMode.ONE -> RepeatMode.OFF }
        ctrl.repeatMode = when (new) { RepeatMode.OFF -> Player.REPEAT_MODE_OFF; RepeatMode.ALL -> Player.REPEAT_MODE_ALL; RepeatMode.ONE -> Player.REPEAT_MODE_ONE }
        queueManager.cycleRepeatMode(); _uiState.update { it.copy(repeatMode = new) }
    }

    fun playAtIndex(index: Int) {
        controller?.sendCustomCommand(SessionCommand(FsxPlaybackService.CMD_PLAY_SONG_AT_INDEX, Bundle()), Bundle().apply { putInt(FsxPlaybackService.ARG_INDEX, index) })
        _uiState.value.queue.getOrNull(index)?.let { song -> _uiState.update { it.copy(currentSong = song, currentIndex = index) } }
    }

    fun addToQueue(song: Song) {
        songMap[song.id.toString()] = song
        controller?.sendCustomCommand(SessionCommand(FsxPlaybackService.CMD_ADD_TO_QUEUE, Bundle()), Bundle().apply { putLongArray(FsxPlaybackService.ARG_SONG_IDS, longArrayOf(song.id)) })
        queueManager.addToQueue(song); _uiState.update { it.copy(queue = it.queue + song) }
    }

    fun removeFromQueue(index: Int) {
        controller?.sendCustomCommand(SessionCommand(FsxPlaybackService.CMD_REMOVE_FROM_QUEUE, Bundle()), Bundle().apply { putInt(FsxPlaybackService.ARG_INDEX, index) })
        queueManager.removeAt(index); _uiState.update { st -> st.copy(queue = st.queue.toMutableList().also { if (index < it.size) it.removeAt(index) }) }
    }

    fun toggleFavorite(song: dev.renomerx.fsx.core.model.Song?) {
        if (song == null) return
        viewModelScope.launch {
            songRepository.setFavorite(song.id, !song.isFavorite)
            // Update current song state
            _uiState.update { st ->
                if (st.currentSong?.id == song.id) {
                    st.copy(currentSong = st.currentSong.copy(isFavorite = !song.isFavorite))
                } else st
            }
        }
    }

    fun setPlaybackSpeed(speed: Float) { controller?.setPlaybackSpeed(speed); _uiState.update { it.copy(playbackSpeed = speed) } }

    private fun toRepeat(mode: Int) = when (mode) { Player.REPEAT_MODE_ONE -> RepeatMode.ONE; Player.REPEAT_MODE_ALL -> RepeatMode.ALL; else -> RepeatMode.OFF }

    override fun onCleared() { visualizerEngine.release(); controller?.release(); super.onCleared() }
}