/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.media.queue

import dev.renomerx.fsx.core.model.RepeatMode
import dev.renomerx.fsx.core.model.ShuffleMode
import dev.renomerx.fsx.core.model.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

data class QueueState(
    val originalQueue : List<Song>  = emptyList(),
    val activeQueue   : List<Song>  = emptyList(),
    val currentIndex  : Int         = -1,
    val shuffleMode   : ShuffleMode = ShuffleMode.OFF,
    val repeatMode    : RepeatMode  = RepeatMode.OFF,
    val shuffleSeed   : Long        = 0L,
) {
    val currentSong: Song? get() = activeQueue.getOrNull(currentIndex)
    val hasNext: Boolean get() = when (repeatMode) {
        RepeatMode.ALL -> activeQueue.isNotEmpty()
        RepeatMode.ONE -> true
        RepeatMode.OFF -> currentIndex < activeQueue.size - 1
    }
    val hasPrevious: Boolean get() = currentIndex > 0 || repeatMode == RepeatMode.ALL
    val isEmpty: Boolean get() = activeQueue.isEmpty()
}

@Singleton
class QueueManager @Inject constructor() {

    private val _state = MutableStateFlow(QueueState())
    val state: StateFlow<QueueState> = _state.asStateFlow()

    fun setQueue(songs: List<Song>, startIndex: Int = 0) {
        _state.update { current ->
            val queue = if (current.shuffleMode == ShuffleMode.OFF) songs
            else songs.shuffled()
            current.copy(
                originalQueue = songs,
                activeQueue   = queue,
                currentIndex  = startIndex.coerceIn(0, (queue.size - 1).coerceAtLeast(0)),
            )
        }
    }

    fun setCurrentIndex(index: Int) {
        _state.update { it.copy(currentIndex = index.coerceIn(0, it.activeQueue.size - 1)) }
    }

    fun nextIndex(): Int {
        val s = _state.value
        return when (s.repeatMode) {
            RepeatMode.ONE -> s.currentIndex
            RepeatMode.ALL -> (s.currentIndex + 1) % s.activeQueue.size.coerceAtLeast(1)
            RepeatMode.OFF -> (s.currentIndex + 1).coerceAtMost(s.activeQueue.size - 1)
        }
    }

    fun previousIndex(): Int {
        val s = _state.value
        return when {
            s.repeatMode == RepeatMode.ALL && s.currentIndex == 0 -> s.activeQueue.size - 1
            else -> (s.currentIndex - 1).coerceAtLeast(0)
        }
    }

    fun skipToNext(): Song? {
        val next = nextIndex()
        _state.update { it.copy(currentIndex = next) }
        return _state.value.currentSong
    }

    fun skipToPrevious(): Song? {
        val prev = previousIndex()
        _state.update { it.copy(currentIndex = prev) }
        return _state.value.currentSong
    }

    fun toggleShuffle() {
        _state.update { current ->
            val newMode = if (current.shuffleMode == ShuffleMode.OFF)
                ShuffleMode.ON else ShuffleMode.OFF
            val currentSong = current.currentSong
            val newQueue = if (newMode == ShuffleMode.ON)
                current.originalQueue.shuffled()
            else
                current.originalQueue
            val newIndex = if (currentSong != null)
                newQueue.indexOfFirst { it.id == currentSong.id }.coerceAtLeast(0)
            else 0
            current.copy(
                shuffleMode  = newMode,
                activeQueue  = newQueue,
                currentIndex = newIndex,
            )
        }
    }

    fun cycleRepeatMode() {
        _state.update { current ->
            val newMode = when (current.repeatMode) {
                RepeatMode.OFF -> RepeatMode.ALL
                RepeatMode.ALL -> RepeatMode.ONE
                RepeatMode.ONE -> RepeatMode.OFF
            }
            current.copy(repeatMode = newMode)
        }
    }

    fun addToQueue(song: Song) {
        _state.update { current ->
            current.copy(
                originalQueue = current.originalQueue + song,
                activeQueue   = current.activeQueue + song,
            )
        }
    }

    fun addNext(song: Song) {
        _state.update { current ->
            val insertAt = (current.currentIndex + 1).coerceAtMost(current.activeQueue.size)
            current.copy(
                activeQueue = current.activeQueue.toMutableList().also {
                    it.add(insertAt, song)
                },
            )
        }
    }

    fun removeAt(index: Int) {
        _state.update { current ->
            val newQueue = current.activeQueue.toMutableList().also { it.removeAt(index) }
            val newIndex = when {
                index < current.currentIndex -> current.currentIndex - 1
                index == current.currentIndex -> current.currentIndex.coerceAtMost(newQueue.size - 1)
                else -> current.currentIndex
            }
            current.copy(activeQueue = newQueue, currentIndex = newIndex)
        }
    }

    fun moveItem(from: Int, to: Int) {
        _state.update { current ->
            val newQueue = current.activeQueue.toMutableList().also { list ->
                val item = list.removeAt(from)
                list.add(to, item)
            }
            val newIndex = when (current.currentIndex) {
                from -> to
                in (minOf(from, to) + 1)..maxOf(from, to) -> {
                    if (from < to) current.currentIndex - 1
                    else current.currentIndex + 1
                }
                else -> current.currentIndex
            }
            current.copy(activeQueue = newQueue, currentIndex = newIndex)
        }
    }

    fun clear() {
        _state.update { QueueState() }
    }

    fun restoreState(
        songs: List<Song>,
        currentIndex: Int,
        shuffleMode: ShuffleMode,
        repeatMode: RepeatMode,
    ) {
        _state.update {
            QueueState(
                originalQueue = songs,
                activeQueue   = songs,
                currentIndex  = currentIndex.coerceIn(0, (songs.size - 1).coerceAtLeast(0)),
                shuffleMode   = shuffleMode,
                repeatMode    = repeatMode,
            )
        }
    }
}