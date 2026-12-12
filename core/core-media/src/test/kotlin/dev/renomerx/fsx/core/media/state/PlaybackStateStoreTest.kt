/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.media.state

import com.google.common.truth.Truth.assertThat
import dev.renomerx.fsx.core.model.RepeatMode
import dev.renomerx.fsx.core.model.ShuffleMode
import org.junit.jupiter.api.Test

class PlaybackStateStoreTest {

    @Test fun `PersistedPlaybackState default values are sane`() {
        val state = PersistedPlaybackState()
        assertThat(state.currentSongId).isEqualTo(-1L)
        assertThat(state.currentPosition).isEqualTo(0L)
        assertThat(state.currentIndex).isEqualTo(0)
        assertThat(state.shuffleMode).isEqualTo(ShuffleMode.OFF)
        assertThat(state.repeatMode).isEqualTo(RepeatMode.OFF)
        assertThat(state.queueSongIds).isEmpty()
    }

    @Test fun `PersistedPlaybackState holds correct data`() {
        val state = PersistedPlaybackState(
            currentSongId   = 42L,
            currentPosition = 30_000L,
            currentIndex    = 3,
            shuffleMode     = ShuffleMode.ON,
            repeatMode      = RepeatMode.ALL,
            queueSongIds    = listOf(1L, 2L, 3L, 42L, 5L),
        )
        assertThat(state.currentSongId).isEqualTo(42L)
        assertThat(state.currentPosition).isEqualTo(30_000L)
        assertThat(state.currentIndex).isEqualTo(3)
        assertThat(state.shuffleMode).isEqualTo(ShuffleMode.ON)
        assertThat(state.repeatMode).isEqualTo(RepeatMode.ALL)
        assertThat(state.queueSongIds).containsExactly(1L, 2L, 3L, 42L, 5L).inOrder()
    }
}