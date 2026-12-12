/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package dev.renomerx.fsx.core.model

import kotlinx.serialization.Serializable

/**
 * Domain model for lyrics data.
 *
 * Mapped from: FSX's LRCLIB integration which fetches synced/plain lyrics
 * and prefers synced lyrics when available.
 */
@Serializable
data class Lyrics(
    val songId: Long,
    val plainText: String?,
    val syncedLines: List<SyncedLine>?,
    val syncType: LyricSyncType,
    val source: LyricsSource,
    val hasTranslation: Boolean,
    val translationText: String?,
    val offset: Long,
    val isEdited: Boolean,
) {
    val hasSyncedLyrics: Boolean get() = syncedLines != null && syncedLines.isNotEmpty()
    val hasAnyLyrics: Boolean get() = plainText != null || hasSyncedLyrics
}

@Serializable
data class SyncedLine(
    val timestamp: Long,        // millis from start
    val endTimestamp: Long?,     // For word-level karaoke
    val text: String,
    val words: List<SyncedWord>?, // Word-level timing
    val translation: String?,
)

@Serializable
data class SyncedWord(
    val timestamp: Long,
    val endTimestamp: Long,
    val text: String,
)

@Serializable
enum class LyricSyncType {
    NONE,
    PLAIN,
    LINE_SYNCED,
    WORD_SYNCED,
}

@Serializable
enum class LyricsSource {
    EMBEDDED,
    LOCAL_LRC,
    LRCLIB,
    MANUAL,
    UNKNOWN,
}