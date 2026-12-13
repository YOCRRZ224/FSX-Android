/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.media.state

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.renomerx.fsx.core.model.RepeatMode
import dev.renomerx.fsx.core.model.ShuffleMode
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

private val Context.playbackDataStore: DataStore<Preferences>
    by preferencesDataStore(name = "fsx_playback_state")

data class PersistedPlaybackState(
    val currentSongId: Long = -1L,
    val currentPosition: Long = 0L,
    val currentIndex: Int = 0,
    val shuffleMode: ShuffleMode = ShuffleMode.OFF,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val queueSongIds: List<Long> = emptyList(),
    val originalQueueSongIds: List<Long> = emptyList(),
    val playbackSpeed: Float = 1.0f,
) {
    /**
     * Returns true when [other] differs meaningfully enough to justify writing to disk,
     * avoiding redundant DataStore writes for small position ticks.
     */
    fun isMeaningfullyDifferentFrom(other: PersistedPlaybackState?, positionThresholdMs: Long = 2_000L): Boolean {
        if (other == null) return true
        return currentSongId != other.currentSongId ||
            currentIndex != other.currentIndex ||
            shuffleMode != other.shuffleMode ||
            repeatMode != other.repeatMode ||
            playbackSpeed != other.playbackSpeed ||
            queueSongIds != other.queueSongIds ||
            originalQueueSongIds != other.originalQueueSongIds ||
            abs(currentPosition - other.currentPosition) >= positionThresholdMs
    }
}

@Singleton
class PlaybackStateStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private object Keys {
        val SONG_ID = longPreferencesKey("current_song_id")
        val POSITION = longPreferencesKey("current_position")
        val INDEX = intPreferencesKey("current_index")
        val SHUFFLE = stringPreferencesKey("shuffle_mode")
        val REPEAT = stringPreferencesKey("repeat_mode")
        val QUEUE_IDS = stringPreferencesKey("queue_song_ids")
        val ORIG_QUEUE_IDS = stringPreferencesKey("original_queue_song_ids")
        val SPEED = floatPreferencesKey("playback_speed")
    }

    @Volatile
    private var lastSaved: PersistedPlaybackState? = null

    suspend fun save(state: PersistedPlaybackState, force: Boolean = false) {
        if (!force && !state.isMeaningfullyDifferentFrom(lastSaved)) return

        context.playbackDataStore.edit { prefs ->
            prefs[Keys.SONG_ID] = state.currentSongId
            prefs[Keys.POSITION] = state.currentPosition.coerceAtLeast(0L)
            prefs[Keys.INDEX] = state.currentIndex
            prefs[Keys.SHUFFLE] = state.shuffleMode.name
            prefs[Keys.REPEAT] = state.repeatMode.name
            prefs[Keys.QUEUE_IDS] = state.queueSongIds.joinToString(",")
            prefs[Keys.ORIG_QUEUE_IDS] = state.originalQueueSongIds.joinToString(",")
            prefs[Keys.SPEED] = state.playbackSpeed.coerceIn(0.25f, 3.0f)
        }
        lastSaved = state
    }

    suspend fun load(): PersistedPlaybackState {
        val prefs = context.playbackDataStore.data.first()
        val queueIds = parseIds(prefs[Keys.QUEUE_IDS].orEmpty())
        val origIds = parseIds(prefs[Keys.ORIG_QUEUE_IDS].orEmpty()).ifEmpty { queueIds }
        return PersistedPlaybackState(
            currentSongId = prefs[Keys.SONG_ID] ?: -1L,
            currentPosition = (prefs[Keys.POSITION] ?: 0L).coerceAtLeast(0L),
            currentIndex = (prefs[Keys.INDEX] ?: 0).coerceAtLeast(0),
            shuffleMode = prefs[Keys.SHUFFLE]?.let {
                runCatching { ShuffleMode.valueOf(it) }.getOrNull()
            } ?: ShuffleMode.OFF,
            repeatMode = prefs[Keys.REPEAT]?.let {
                runCatching { RepeatMode.valueOf(it) }.getOrNull()
            } ?: RepeatMode.OFF,
            queueSongIds = queueIds,
            originalQueueSongIds = origIds,
            playbackSpeed = (prefs[Keys.SPEED] ?: 1.0f).coerceIn(0.25f, 3.0f),
        ).also { lastSaved = it }
    }

    suspend fun clear() {
        lastSaved = null
        context.playbackDataStore.edit { it.clear() }
    }

    private fun parseIds(raw: String): List<Long> =
        if (raw.isBlank()) emptyList()
        else raw.split(",").mapNotNull { it.toLongOrNull() }
}
