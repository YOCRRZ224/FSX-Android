package dev.renomerx.fsx.core.media.service

import android.app.PendingIntent
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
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
import dev.renomerx.fsx.core.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

@OptIn(UnstableApi::class)
@AndroidEntryPoint
class FsxPlaybackService : MediaSessionService() {

    @Inject lateinit var queueManager      : QueueManager
    @Inject lateinit var playbackStateStore: PlaybackStateStore
    @Inject lateinit var songDao           : SongDao

    private lateinit var player      : ExoPlayer
    private lateinit var mediaSession: MediaSession
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    companion object {
        const val CMD_SET_QUEUE          = "fsx_set_queue"
        const val CMD_PLAY_SONG_AT_INDEX = "fsx_play_at_index"
        const val CMD_ADD_TO_QUEUE       = "fsx_add_to_queue"
        const val CMD_REMOVE_FROM_QUEUE  = "fsx_remove_from_queue"
        const val CMD_MOVE_QUEUE_ITEM    = "fsx_move_queue_item"
        const val CMD_SAVE_STATE         = "fsx_save_state"
        const val CMD_GET_AUDIO_SESSION  = "fsx_get_audio_session"
        const val ARG_SONG_IDS           = "song_ids"
        const val ARG_INDEX              = "index"
        const val ARG_FROM_INDEX         = "from_index"
        const val ARG_TO_INDEX           = "to_index"
        const val ARG_AUDIO_SESSION_ID   = "audio_session_id"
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
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                queueManager.setCurrentIndex(player.currentMediaItemIndex)
                persistDebounced()
            }
            override fun onPlaybackStateChanged(s: Int) { persistDebounced() }
            override fun onIsPlayingChanged(p: Boolean) { persistDebounced() }
        })
    }

    private fun buildMediaSession() {
        val intent = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
        mediaSession = MediaSession.Builder(this, player)
            .also { b -> intent?.let { b.setSessionActivity(it) } }
            .setCallback(Callback())
            .build()
    }

    private fun restorePlaybackState() {
        serviceScope.launch {
            try {
                val state = playbackStateStore.load()
                if (state.queueSongIds.isEmpty()) return@launch
                val songs = songDao.getSongsByIds(state.queueSongIds).map { it.toDomain() }
                    .sortedBy { state.queueSongIds.indexOf(it.id) }
                if (songs.isEmpty()) return@launch
                queueManager.restoreState(songs, state.currentIndex, state.shuffleMode, state.repeatMode)
                player.setMediaItems(songs.map { it.toMediaItem() }, state.currentIndex, state.currentPosition)
                player.prepare()
                player.repeatMode = when (state.repeatMode) {
                    RepeatMode.ALL -> Player.REPEAT_MODE_ALL
                    RepeatMode.ONE -> Player.REPEAT_MODE_ONE
                    else -> Player.REPEAT_MODE_OFF
                }
                Timber.d("Restored ${songs.size} songs")
            } catch (e: Exception) { Timber.e(e, "Restore failed") }
        }
    }

    private var persistJob: kotlinx.coroutines.Job? = null
    private fun persistDebounced() {
        persistJob?.cancel()
        persistJob = serviceScope.launch { delay(500); persistState() }
    }

    private suspend fun persistState() {
        try {
            val q = queueManager.state.value
            playbackStateStore.save(PersistedPlaybackState(
                currentSongId = q.currentSong?.id ?: -1L,
                currentPosition = player.currentPosition,
                currentIndex = player.currentMediaItemIndex,
                shuffleMode = q.shuffleMode,
                repeatMode = q.repeatMode,
                queueSongIds = q.activeQueue.map { it.id },
            ))
        } catch (e: Exception) { Timber.e(e, "Persist failed") }
    }

    private fun Song.toMediaItem(): MediaItem = MediaItem.Builder()
        .setMediaId(id.toString())
        .setUri(contentUri)
        .setMediaMetadata(MediaMetadata.Builder()
            .setTitle(title).setArtist(displayArtist).setAlbumTitle(album)
            .setArtworkUri(artworkUri?.let { android.net.Uri.parse(it) })
            .build())
        .build()

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = mediaSession

    override fun onDestroy() {
        serviceScope.launch { persistState() }
        mediaSession.release(); player.release(); serviceScope.cancel()
        super.onDestroy()
    }

    inner class Callback : MediaSession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            val cmds = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                .add(SessionCommand(CMD_SET_QUEUE, Bundle()))
                .add(SessionCommand(CMD_PLAY_SONG_AT_INDEX, Bundle()))
                .add(SessionCommand(CMD_ADD_TO_QUEUE, Bundle()))
                .add(SessionCommand(CMD_REMOVE_FROM_QUEUE, Bundle()))
                .add(SessionCommand(CMD_MOVE_QUEUE_ITEM, Bundle()))
                .add(SessionCommand(CMD_SAVE_STATE, Bundle()))
                .add(SessionCommand(CMD_GET_AUDIO_SESSION, Bundle()))
                .build()
            return MediaSession.ConnectionResult.accept(cmds, MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS)
        }

        override fun onCustomCommand(
            session: MediaSession, controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand, args: Bundle,
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                CMD_SET_QUEUE -> {
                    val ids = args.getLongArray(ARG_SONG_IDS) ?: return ok()
                    val idx = args.getInt(ARG_INDEX, 0)
                    serviceScope.launch {
                        val songs = songDao.getSongsByIds(ids.toList()).map { it.toDomain() }
                            .sortedBy { ids.indexOf(it.id) }
                        queueManager.setQueue(songs, idx)
                        player.setMediaItems(songs.map { it.toMediaItem() }, idx, 0)
                        player.prepare(); player.play()
                    }
                }
                CMD_PLAY_SONG_AT_INDEX -> {
                    val i = args.getInt(ARG_INDEX, 0)
                    player.seekTo(i, 0); player.play(); queueManager.setCurrentIndex(i)
                }
                CMD_ADD_TO_QUEUE -> {
                    val ids = args.getLongArray(ARG_SONG_IDS) ?: return ok()
                    serviceScope.launch {
                        songDao.getSongsByIds(ids.toList()).map { it.toDomain() }.forEach { song ->
                            queueManager.addToQueue(song); player.addMediaItem(song.toMediaItem())
                        }
                    }
                }
                CMD_REMOVE_FROM_QUEUE -> {
                    val i = args.getInt(ARG_INDEX, -1)
                    if (i >= 0) { queueManager.removeAt(i); player.removeMediaItem(i) }
                }
                CMD_MOVE_QUEUE_ITEM -> {
                    val f = args.getInt(ARG_FROM_INDEX, -1); val t = args.getInt(ARG_TO_INDEX, -1)
                    if (f >= 0 && t >= 0) { queueManager.moveItem(f, t); player.moveMediaItem(f, t) }
                }
                CMD_SAVE_STATE -> serviceScope.launch { persistState() }

                // KEY FIX — return audio session ID to the controller
                CMD_GET_AUDIO_SESSION -> {
                    val result = Bundle().apply { putInt(ARG_AUDIO_SESSION_ID, player.audioSessionId) }
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS, result))
                }
            }
            return ok()
        }

        private fun ok() = Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
    }
}