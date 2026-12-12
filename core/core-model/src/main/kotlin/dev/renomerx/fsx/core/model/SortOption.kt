/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package dev.renomerx.fsx.core.model

enum class SortOption {
    TITLE,
    ARTIST,
    ALBUM,
    YEAR,
    DURATION,
    DATE_ADDED,
    DATE_MODIFIED,
    PLAY_COUNT,
    LAST_PLAYED,
    TRACK_NUMBER,
    FILE_NAME,
    FILE_SIZE,
}

enum class SortDirection {
    ASCENDING,
    DESCENDING,
}