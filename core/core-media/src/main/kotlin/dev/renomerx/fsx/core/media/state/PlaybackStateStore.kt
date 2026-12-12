/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.media.state

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.renomerx.fsx.core.model.RepeatMode
import dev.renomerx.fsx.core.model.ShuffleMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.playbackDataStore: DataStore<Preferences>
        by preferencesDataStore(name = "fsx_playback_state")

data class PersistedPlaybackState(
    val currentSongId   : Long        = -1L,
    val currentPosition : Long        = 0L,
    val currentIndex    : Int         = 0,
    val shuffleMode     : ShuffleMode = ShuffleMode.OFF,
    val repeatMode      : RepeatMode  = RepeatMode.OFF,
    val queueSongIds    : List<Long>  = emptyList(),
)

@Singleton
class PlaybackStateStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private object Keys {
        val SONG_ID   = longPreferencesKey("current_song_id")
        val POSITION  = longPreferencesKey("current_position")
        val INDEX     = intPreferencesKey("current_index")
        val SHUFFLE   = stringPreferencesKey("shuffle_mode")
        val REPEAT    = stringPreferencesKey("repeat_mode")
        val QUEUE_IDS = stringPreferencesKey("queue_song_ids")
    }

    suspend fun save(state: PersistedPlaybackState) {
        context.playbackDataStore.edit { prefs ->
            prefs[Keys.SONG_ID]   = state.currentSongId
            prefs[Keys.POSITION]  = state.currentPosition
            prefs[Keys.INDEX]     = state.currentIndex
            prefs[Keys.SHUFFLE]   = state.shuffleMode.name
            prefs[Keys.REPEAT]    = state.repeatMode.name
            prefs[Keys.QUEUE_IDS] = state.queueSongIds.joinToString(",")
        }
    }

    suspend fun load(): PersistedPlaybackState {
        val prefs = context.playbackDataStore.data.first()
        val queueStr = prefs[Keys.QUEUE_IDS] ?: ""
        val queueIds = if (queueStr.isBlank()) emptyList()
        else queueStr.split(",").mapNotNull { it.toLongOrNull() }
        return PersistedPlaybackState(
            currentSongId   = prefs[Keys.SONG_ID]  ?: -1L,
            currentPosition = prefs[Keys.POSITION] ?: 0L,
            currentIndex    = prefs[Keys.INDEX]    ?: 0,
            shuffleMode     = prefs[Keys.SHUFFLE]?.let {
                runCatching { ShuffleMode.valueOf(it) }.getOrNull()
            } ?: ShuffleMode.OFF,
            repeatMode      = prefs[Keys.REPEAT]?.let {
                runCatching { RepeatMode.valueOf(it) }.getOrNull()
            } ?: RepeatMode.OFF,
            queueSongIds    = queueIds,
        )
    }

    suspend fun clear() {
        context.playbackDataStore.edit { it.clear() }
    }
}