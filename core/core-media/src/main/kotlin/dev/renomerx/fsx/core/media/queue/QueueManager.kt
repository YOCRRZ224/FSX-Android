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
    val originalQueue: List<Song> = emptyList(),
    val activeQueue: List<Song> = emptyList(),
    val currentIndex: Int = -1,
    val shuffleMode: ShuffleMode = ShuffleMode.OFF,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val shuffleSeed: Long = 0L,
) {
    val currentSong: Song? get() = activeQueue.getOrNull(currentIndex)
    val hasNext: Boolean
        get() = when (repeatMode) {
            RepeatMode.ALL -> activeQueue.isNotEmpty()
            RepeatMode.ONE -> activeQueue.isNotEmpty()
            RepeatMode.OFF -> currentIndex in 0 until (activeQueue.size - 1)
        }
    val hasPrevious: Boolean
        get() = activeQueue.isNotEmpty() && (currentIndex > 0 || repeatMode == RepeatMode.ALL)
    val isEmpty: Boolean get() = activeQueue.isEmpty()
}

@Singleton
class QueueManager @Inject constructor() {

    private val _state = MutableStateFlow(QueueState())
    val state: StateFlow<QueueState> = _state.asStateFlow()

    fun setQueue(songs: List<Song>, startIndex: Int = 0) {
        if (songs.isEmpty()) {
            _state.update { current ->
                current.copy(
                    originalQueue = emptyList(),
                    activeQueue = emptyList(),
                    currentIndex = -1,
                )
            }
            return
        }

        _state.update { current ->
            val clampedStart = startIndex.coerceIn(0, songs.lastIndex)
            val startSong = songs[clampedStart]
            val (queue, resolvedIndex) = if (current.shuffleMode == ShuffleMode.OFF) {
                songs to clampedStart
            } else {
                val others = songs.filterIndexed { index, _ -> index != clampedStart }.shuffled()
                val shuffled = listOf(startSong) + others
                shuffled to 0
            }
            current.copy(
                originalQueue = songs,
                activeQueue = queue,
                currentIndex = resolvedIndex,
            )
        }
    }

    fun setCurrentIndex(index: Int) {
        _state.update { current ->
            if (current.activeQueue.isEmpty()) {
                current.copy(currentIndex = -1)
            } else {
                current.copy(currentIndex = index.coerceIn(0, current.activeQueue.lastIndex))
            }
        }
    }

    fun nextIndex(): Int {
        val s = _state.value
        if (s.activeQueue.isEmpty()) return -1
        return when (s.repeatMode) {
            RepeatMode.ONE -> s.currentIndex.coerceIn(0, s.activeQueue.lastIndex)
            RepeatMode.ALL -> (s.currentIndex + 1) % s.activeQueue.size
            RepeatMode.OFF -> (s.currentIndex + 1).coerceAtMost(s.activeQueue.lastIndex)
        }
    }

    fun previousIndex(): Int {
        val s = _state.value
        if (s.activeQueue.isEmpty()) return -1
        return when {
            s.repeatMode == RepeatMode.ALL && s.currentIndex <= 0 -> s.activeQueue.lastIndex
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
        setShuffleMode(
            if (_state.value.shuffleMode == ShuffleMode.OFF) ShuffleMode.ON else ShuffleMode.OFF
        )
    }

    fun setShuffleMode(mode: ShuffleMode) {
        _state.update { current ->
            if (current.shuffleMode == mode) return@update current
            val currentSong = current.currentSong
            if (current.originalQueue.isEmpty()) {
                return@update current.copy(shuffleMode = mode, currentIndex = -1)
            }

            val newQueue = if (mode != ShuffleMode.OFF) {
                if (currentSong != null) {
                    val remaining = current.originalQueue.filterNot { it.id == currentSong.id }.shuffled()
                    listOf(currentSong) + remaining
                } else {
                    current.originalQueue.shuffled()
                }
            } else {
                current.originalQueue
            }

            val newIndex = if (currentSong != null) {
                newQueue.indexOfFirst { it.id == currentSong.id }.let { idx ->
                    if (idx >= 0) idx else 0
                }
            } else 0

            current.copy(
                shuffleMode = mode,
                activeQueue = newQueue,
                currentIndex = newIndex,
            )
        }
    }

    fun cycleRepeatMode() {
        val next = when (_state.value.repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        setRepeatMode(next)
    }

    fun setRepeatMode(mode: RepeatMode) {
        _state.update { it.copy(repeatMode = mode) }
    }

    fun addToQueue(song: Song) {
        _state.update { current ->
            val wasEmpty = current.activeQueue.isEmpty()
            current.copy(
                originalQueue = current.originalQueue + song,
                activeQueue = current.activeQueue + song,
                currentIndex = if (wasEmpty) 0 else current.currentIndex,
            )
        }
    }

    fun addNext(song: Song) {
        _state.update { current ->
            if (current.activeQueue.isEmpty()) {
                return@update current.copy(
                    originalQueue = listOf(song),
                    activeQueue = listOf(song),
                    currentIndex = 0,
                )
            }
            val insertAt = (current.currentIndex + 1).coerceIn(0, current.activeQueue.size)
            val currentSong = current.currentSong
            val origInsertAt = if (currentSong != null) {
                val origIdx = current.originalQueue.indexOfFirst { it.id == currentSong.id }
                if (origIdx >= 0) origIdx + 1 else current.originalQueue.size
            } else {
                current.originalQueue.size
            }
            current.copy(
                originalQueue = current.originalQueue.toMutableList().also { it.add(origInsertAt, song) },
                activeQueue = current.activeQueue.toMutableList().also { it.add(insertAt, song) },
            )
        }
    }

    fun removeAt(index: Int) {
        _state.update { current ->
            if (index !in current.activeQueue.indices) return@update current
            val removed = current.activeQueue[index]
            val newActive = current.activeQueue.toMutableList().also { it.removeAt(index) }
            val newOriginal = current.originalQueue.toMutableList().also { list ->
                val origIdx = list.indexOfFirst { it.id == removed.id }
                if (origIdx >= 0) list.removeAt(origIdx)
            }
            val newIndex = when {
                newActive.isEmpty() -> -1
                index < current.currentIndex -> current.currentIndex - 1
                index == current.currentIndex -> current.currentIndex.coerceAtMost(newActive.lastIndex)
                else -> current.currentIndex
            }
            current.copy(
                originalQueue = newOriginal,
                activeQueue = newActive,
                currentIndex = newIndex,
            )
        }
    }

    fun moveItem(from: Int, to: Int) {
        _state.update { current ->
            if (from !in current.activeQueue.indices || to !in current.activeQueue.indices || from == to) {
                return@update current
            }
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
            current.copy(
                originalQueue = if (current.shuffleMode == ShuffleMode.OFF) newQueue else current.originalQueue,
                activeQueue = newQueue,
                currentIndex = newIndex,
            )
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
        originalSongs: List<Song> = songs,
    ) {
        _state.update {
            if (songs.isEmpty()) {
                QueueState(
                    shuffleMode = shuffleMode,
                    repeatMode = repeatMode,
                )
            } else {
                QueueState(
                    originalQueue = originalSongs,
                    activeQueue = songs,
                    currentIndex = currentIndex.coerceIn(0, songs.lastIndex),
                    shuffleMode = shuffleMode,
                    repeatMode = repeatMode,
                )
            }
        }
    }
}
