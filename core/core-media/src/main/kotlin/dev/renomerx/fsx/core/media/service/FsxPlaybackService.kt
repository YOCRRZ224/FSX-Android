/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.media.service

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.AndroidEntryPoint
import dev.renomerx.fsx.core.database.dao.SongDao
import dev.renomerx.fsx.core.database.mapper.toDomain
import dev.renomerx.fsx.core.media.queue.QueueManager
import dev.renomerx.fsx.core.media.state.PersistedPlaybackState
import dev.renomerx.fsx.core.media.state.PlaybackStateStore
import dev.renomerx.fsx.core.model.RepeatMode
import dev.renomerx.fsx.core.model.ShuffleMode
import dev.renomerx.fsx.core.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject

/**
 * Single authoritative Media3 [MediaSessionService] for FSX playback.
 * Owns the [ExoPlayer], [MediaSession], audio focus / noisy handling, queue synchronization
 * with [QueueManager], error recovery, and debounced [PlaybackStateStore] persistence.
 */
@OptIn(UnstableApi::class)
@AndroidEntryPoint
class FsxPlaybackService : MediaSessionService() {

    @Inject lateinit var queueManager: QueueManager
    @Inject lateinit var playbackStateStore: PlaybackStateStore
    @Inject lateinit var songDao: SongDao

    private lateinit var player: ExoPlayer
    private lateinit var mediaSession: MediaSession
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val persistScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var persistJob: Job? = null
    private var lastRecordedPlaySongId: Long = -1L

    companion object {
        const val CMD_SET_QUEUE = "fsx_set_queue"
        const val CMD_PLAY_SONG_AT_INDEX = "fsx_play_at_index"
        const val CMD_ADD_TO_QUEUE = "fsx_add_to_queue"
        const val CMD_ADD_NEXT = "fsx_add_next"
        const val CMD_REMOVE_FROM_QUEUE = "fsx_remove_from_queue"
        const val CMD_MOVE_QUEUE_ITEM = "fsx_move_queue_item"
        const val CMD_TOGGLE_SHUFFLE = "fsx_toggle_shuffle"
        const val CMD_SET_REPEAT_MODE = "fsx_set_repeat_mode"
        const val CMD_SAVE_STATE = "fsx_save_state"
        const val CMD_GET_AUDIO_SESSION = "fsx_get_audio_session"

        const val ARG_SONG_IDS = "song_ids"
        const val ARG_INDEX = "index"
        const val ARG_FROM_INDEX = "from_index"
        const val ARG_TO_INDEX = "to_index"
        const val ARG_REPEAT_MODE = "repeat_mode"
        const val ARG_AUDIO_SESSION_ID = "audio_session_id"

        private const val PERSIST_DEBOUNCE_MS = 1_500L

        private val _playbackError = MutableStateFlow<String?>(null)
        val playbackError: StateFlow<String?> = _playbackError.asStateFlow()

        fun clearPlaybackError() {
            _playbackError.value = null
        }
    }

    override fun onCreate() {
        super.onCreate()
        buildPlayer()
        buildMediaSession()
        restorePlaybackState()
        Timber.d("FsxPlaybackService created, audioSessionId=${player.audioSessionId}")
    }

    private fun buildPlayer() {
        player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val index = player.currentMediaItemIndex
                if (index >= 0) {
                    queueManager.setCurrentIndex(index)
                }
                _playbackError.value = null
                recordPlayIfStarted(mediaItem)
                persistDebounced()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    _playbackError.value = null
                }
                persistDebounced()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    recordPlayIfStarted(player.currentMediaItem)
                }
                persistDebounced()
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                val mapped = when (repeatMode) {
                    Player.REPEAT_MODE_ONE -> RepeatMode.ONE
                    Player.REPEAT_MODE_ALL -> RepeatMode.ALL
                    else -> RepeatMode.OFF
                }
                queueManager.setRepeatMode(mapped)
                persistDebounced()
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                // Keep QueueManager authoritative for shuffled order while reflecting UI toggle
                val target = if (shuffleModeEnabled) ShuffleMode.ON else ShuffleMode.OFF
                if (queueManager.state.value.shuffleMode != target) {
                    applyShuffleToQueueAndPlayer(target)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val songTitle = player.currentMediaItem?.mediaMetadata?.title?.toString()
                val msg = buildString {
                    append("Unable to play")
                    if (!songTitle.isNullOrBlank()) append(" \"$songTitle\"")
                    append(": ${error.errorCodeName}")
                }
                Timber.e(error, "Playback error at index ${player.currentMediaItemIndex}")
                _playbackError.value = msg

                // Safe error recovery: advance to next playable item if available, otherwise stop cleanly
                val currentIdx = player.currentMediaItemIndex
                val count = player.mediaItemCount
                if (count > 1 && currentIdx in 0 until (count - 1)) {
                    player.seekTo(currentIdx + 1, 0L)
                    player.prepare()
                } else {
                    player.stop()
                }
            }
        })
    }

    private fun buildMediaSession() {
        val intent = packageManager.getLaunchIntentForPackage(packageName)?.let { launchIntent ->
            PendingIntent.getActivity(
                this,
                0,
                launchIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
        mediaSession = MediaSession.Builder(this, player)
            .also { builder -> intent?.let { builder.setSessionActivity(it) } }
            .setCallback(Callback())
            .build()
    }

    private fun restorePlaybackState() {
        serviceScope.launch {
            try {
                val state = playbackStateStore.load()
                if (state.queueSongIds.isEmpty()) return@launch

                val allNeededIds = (state.queueSongIds + state.originalQueueSongIds).distinct()
                val songsById = withContext(Dispatchers.IO) {
                    songDao.getSongsByIds(allNeededIds)
                        .map { it.toDomain() }
                        .filter { it.isAvailable }
                        .associateBy { it.id }
                }

                val activeSongs = state.queueSongIds.mapNotNull { songsById[it] }
                if (activeSongs.isEmpty()) return@launch
                val origSongs = state.originalQueueSongIds.mapNotNull { songsById[it] }.ifEmpty { activeSongs }

                val resolvedIndex = if (state.currentSongId != -1L) {
                    activeSongs.indexOfFirst { it.id == state.currentSongId }
                        .takeIf { it >= 0 }
                        ?: state.currentIndex.coerceIn(0, activeSongs.lastIndex)
                } else {
                    state.currentIndex.coerceIn(0, activeSongs.lastIndex)
                }

                queueManager.restoreState(
                    songs = activeSongs,
                    currentIndex = resolvedIndex,
                    shuffleMode = state.shuffleMode,
                    repeatMode = state.repeatMode,
                    originalSongs = origSongs,
                )

                player.setMediaItems(
                    activeSongs.map { it.toMediaItem() },
                    resolvedIndex,
                    state.currentPosition.coerceAtLeast(0L),
                )
                player.repeatMode = toPlayerRepeatMode(state.repeatMode)
                player.setPlaybackSpeed(state.playbackSpeed)
                player.prepare()
                Timber.d("Restored ${activeSongs.size} songs at index $resolvedIndex pos=${state.currentPosition}")
            } catch (e: Exception) {
                Timber.e(e, "Playback restore failed")
            }
        }
    }

    private fun recordPlayIfStarted(mediaItem: MediaItem?) {
        val songId = mediaItem?.mediaId?.toLongOrNull() ?: return
        if (!player.isPlaying || songId == lastRecordedPlaySongId) return
        lastRecordedPlaySongId = songId
        persistScope.launch {
            runCatching { songDao.incrementPlayCount(songId, System.currentTimeMillis()) }
                .onFailure { Timber.w(it, "Failed to increment play count for $songId") }
        }
    }

    private fun applyShuffleToQueueAndPlayer(targetMode: ShuffleMode) {
        val prevQueue = queueManager.state.value.activeQueue
        queueManager.setShuffleMode(targetMode)
        val newState = queueManager.state.value
        val newQueue = newState.activeQueue
        if (newQueue.isEmpty() || newQueue == prevQueue) return

        val playingIdx = player.currentMediaItemIndex
        val currentId = player.currentMediaItem?.mediaId
        val newCurrentIdx = newState.currentIndex

        if (playingIdx >= 0 && currentId != null && newCurrentIdx in newQueue.indices && newQueue[newCurrentIdx].id.toString() == currentId) {
            // Replace items around the currently playing item without interrupting audio
            val beforeItems = newQueue.subList(0, newCurrentIdx).map { it.toMediaItem() }
            val afterItems = newQueue.subList(newCurrentIdx + 1, newQueue.size).map { it.toMediaItem() }
            if (playingIdx < player.mediaItemCount) {
                player.replaceMediaItems(playingIdx + 1, player.mediaItemCount, afterItems)
                player.replaceMediaItems(0, playingIdx, beforeItems)
            }
        } else {
            val pos = player.currentPosition.coerceAtLeast(0L)
            val wasPlaying = player.isPlaying
            player.setMediaItems(newQueue.map { it.toMediaItem() }, newCurrentIdx.coerceAtLeast(0), pos)
            player.prepare()
            if (wasPlaying) player.play()
        }
        persistDebounced()
    }

    private fun persistDebounced() {
        persistJob?.cancel()
        persistJob = serviceScope.launch {
            delay(PERSIST_DEBOUNCE_MS)
            persistState(force = false)
        }
    }

    private suspend fun persistState(force: Boolean) {
        val snapshot = captureStateSnapshot() ?: return
        withContext(Dispatchers.IO) {
            try {
                playbackStateStore.save(snapshot, force = force)
            } catch (e: Exception) {
                Timber.e(e, "Persist failed")
            }
        }
    }

    private fun captureStateSnapshot(): PersistedPlaybackState? {
        if (!::player.isInitialized) return null
        val q = queueManager.state.value
        return PersistedPlaybackState(
            currentSongId = q.currentSong?.id ?: -1L,
            currentPosition = player.currentPosition.coerceAtLeast(0L),
            currentIndex = player.currentMediaItemIndex.coerceAtLeast(0),
            shuffleMode = q.shuffleMode,
            repeatMode = q.repeatMode,
            queueSongIds = q.activeQueue.map { it.id },
            originalQueueSongIds = q.originalQueue.map { it.id },
            playbackSpeed = player.playbackParameters.speed,
        )
    }

    private fun Song.toMediaItem(): MediaItem = MediaItem.Builder()
        .setMediaId(id.toString())
        .setUri(contentUri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(displayArtist)
                .setAlbumTitle(album)
                .setArtworkUri(artworkUri?.let { Uri.parse(it) })
                .build()
        )
        .build()

    private fun toPlayerRepeatMode(mode: RepeatMode): Int = when (mode) {
        RepeatMode.ALL -> Player.REPEAT_MODE_ALL
        RepeatMode.ONE -> Player.REPEAT_MODE_ONE
        RepeatMode.OFF -> Player.REPEAT_MODE_OFF
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val snapshot = captureStateSnapshot()
        if (snapshot != null) {
            persistScope.launch(NonCancellable) {
                runCatching { playbackStateStore.save(snapshot, force = true) }
            }
        }
        if (!player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        persistJob?.cancel()
        val snapshot = captureStateSnapshot()
        if (snapshot != null) {
            persistScope.launch(NonCancellable) {
                runCatching { playbackStateStore.save(snapshot, force = true) }
            }
        }
        mediaSession.release()
        player.release()
        serviceScope.cancel()
        super.onDestroy()
    }

    inner class Callback : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val cmds = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                .add(SessionCommand(CMD_SET_QUEUE, Bundle.EMPTY))
                .add(SessionCommand(CMD_PLAY_SONG_AT_INDEX, Bundle.EMPTY))
                .add(SessionCommand(CMD_ADD_TO_QUEUE, Bundle.EMPTY))
                .add(SessionCommand(CMD_ADD_NEXT, Bundle.EMPTY))
                .add(SessionCommand(CMD_REMOVE_FROM_QUEUE, Bundle.EMPTY))
                .add(SessionCommand(CMD_MOVE_QUEUE_ITEM, Bundle.EMPTY))
                .add(SessionCommand(CMD_TOGGLE_SHUFFLE, Bundle.EMPTY))
                .add(SessionCommand(CMD_SET_REPEAT_MODE, Bundle.EMPTY))
                .add(SessionCommand(CMD_SAVE_STATE, Bundle.EMPTY))
                .add(SessionCommand(CMD_GET_AUDIO_SESSION, Bundle.EMPTY))
                .build()
            return MediaSession.ConnectionResult.accept(
                cmds,
                MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS,
            )
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                CMD_SET_QUEUE -> {
                    val ids = args.getLongArray(ARG_SONG_IDS) ?: return ok()
                    val idx = args.getInt(ARG_INDEX, 0)
                    serviceScope.launch {
                        val songsById = withContext(Dispatchers.IO) {
                            songDao.getSongsByIds(ids.toList())
                                .map { it.toDomain() }
                                .filter { it.isAvailable }
                                .associateBy { it.id }
                        }
                        val orderedSongs = ids.toList().mapNotNull { songsById[it] }
                        if (orderedSongs.isEmpty()) return@launch
                        queueManager.setQueue(orderedSongs, idx)
                        val active = queueManager.state.value
                        player.setMediaItems(
                            active.activeQueue.map { it.toMediaItem() },
                            active.currentIndex.coerceAtLeast(0),
                            0L,
                        )
                        player.prepare()
                        player.play()
                        persistDebounced()
                    }
                }

                CMD_PLAY_SONG_AT_INDEX -> {
                    val i = args.getInt(ARG_INDEX, 0)
                    if (i in 0 until player.mediaItemCount) {
                        player.seekTo(i, 0L)
                        player.play()
                        queueManager.setCurrentIndex(i)
                        persistDebounced()
                    }
                }

                CMD_ADD_TO_QUEUE -> {
                    val ids = args.getLongArray(ARG_SONG_IDS) ?: return ok()
                    serviceScope.launch {
                        val songsById = withContext(Dispatchers.IO) {
                            songDao.getSongsByIds(ids.toList()).map { it.toDomain() }.associateBy { it.id }
                        }
                        ids.toList().mapNotNull { songsById[it] }.forEach { song ->
                            queueManager.addToQueue(song)
                            player.addMediaItem(song.toMediaItem())
                        }
                        if (player.playbackState == Player.STATE_IDLE && player.mediaItemCount > 0) {
                            player.prepare()
                        }
                        persistDebounced()
                    }
                }

                CMD_ADD_NEXT -> {
                    val ids = args.getLongArray(ARG_SONG_IDS) ?: return ok()
                    serviceScope.launch {
                        val songsById = withContext(Dispatchers.IO) {
                            songDao.getSongsByIds(ids.toList()).map { it.toDomain() }.associateBy { it.id }
                        }
                        val song = ids.firstOrNull()?.let { songsById[it] } ?: return@launch
                        val insertAt = (player.currentMediaItemIndex + 1).coerceIn(0, player.mediaItemCount)
                        queueManager.addNext(song)
                        player.addMediaItem(insertAt, song.toMediaItem())
                        persistDebounced()
                    }
                }

                CMD_REMOVE_FROM_QUEUE -> {
                    val i = args.getInt(ARG_INDEX, -1)
                    if (i in 0 until player.mediaItemCount) {
                        queueManager.removeAt(i)
                        player.removeMediaItem(i)
                        persistDebounced()
                    }
                }

                CMD_MOVE_QUEUE_ITEM -> {
                    val from = args.getInt(ARG_FROM_INDEX, -1)
                    val to = args.getInt(ARG_TO_INDEX, -1)
                    if (from in 0 until player.mediaItemCount && to in 0 until player.mediaItemCount && from != to) {
                        queueManager.moveItem(from, to)
                        player.moveMediaItem(from, to)
                        persistDebounced()
                    }
                }

                CMD_TOGGLE_SHUFFLE -> {
                    val target = if (queueManager.state.value.shuffleMode == ShuffleMode.OFF) {
                        ShuffleMode.ON
                    } else {
                        ShuffleMode.OFF
                    }
                    applyShuffleToQueueAndPlayer(target)
                }

                CMD_SET_REPEAT_MODE -> {
                    val modeOrdinal = args.getInt(ARG_REPEAT_MODE, RepeatMode.OFF.ordinal)
                    val mode = RepeatMode.entries.getOrElse(modeOrdinal) { RepeatMode.OFF }
                    queueManager.setRepeatMode(mode)
                    player.repeatMode = toPlayerRepeatMode(mode)
                    persistDebounced()
                }

                CMD_SAVE_STATE -> {
                    serviceScope.launch { persistState(force = true) }
                }

                CMD_GET_AUDIO_SESSION -> {
                    val result = Bundle().apply {
                        putInt(ARG_AUDIO_SESSION_ID, player.audioSessionId)
                    }
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS, result))
                }
            }
            return ok()
        }

        private fun ok(): ListenableFuture<SessionResult> =
            Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
    }
}
