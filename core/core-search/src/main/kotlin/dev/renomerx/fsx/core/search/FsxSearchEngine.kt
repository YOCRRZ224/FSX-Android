/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Native fuzzy search engine — replaces Fuse.js from the original FSX web app.
 * Supports accent-insensitive matching, ranked results, field weighting.
 */
package dev.renomerx.fsx.core.search

import dev.renomerx.fsx.core.common.extensions.normalizeForSearch
import dev.renomerx.fsx.core.model.Album
import dev.renomerx.fsx.core.model.Artist
import dev.renomerx.fsx.core.model.Song
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min

data class SearchResults(
    val songs   : List<ScoredSong>   = emptyList(),
    val albums  : List<ScoredAlbum>  = emptyList(),
    val artists : List<ScoredArtist> = emptyList(),
) {
    val isEmpty: Boolean get() = songs.isEmpty() && albums.isEmpty() && artists.isEmpty()
    val totalCount: Int  get() = songs.size + albums.size + artists.size
}

data class ScoredSong(val song: Song, val score: Float)
data class ScoredAlbum(val album: Album, val score: Float)
data class ScoredArtist(val artist: Artist, val score: Float)

@Singleton
class FsxSearchEngine @Inject constructor() {

    /**
     * Search songs with multi-field fuzzy matching.
     * Fields (in priority order): title, artist, album, genre, filename
     */
    fun searchSongs(
        query : String,
        songs : List<Song>,
        limit : Int = 100,
    ): List<ScoredSong> {
        val q = query.normalizeForSearch()
        if (q.isBlank()) return emptyList()

        return songs
            .mapNotNull { song ->
                val score = scoreSong(q, song)
                if (score > 0f) ScoredSong(song, score) else null
            }
            .sortedByDescending { it.score }
            .take(limit)
    }

    fun searchAlbums(query: String, albums: List<Album>, limit: Int = 50): List<ScoredAlbum> {
        val q = query.normalizeForSearch()
        if (q.isBlank()) return emptyList()
        return albums
            .mapNotNull { album ->
                val score = scoreString(q, album.name.normalizeForSearch(), weight = 1.0f) +
                            scoreString(q, album.artist?.normalizeForSearch() ?: "", weight = 0.6f)
                if (score > 0f) ScoredAlbum(album, score) else null
            }
            .sortedByDescending { it.score }
            .take(limit)
    }

    fun searchArtists(query: String, artists: List<Artist>, limit: Int = 50): List<ScoredArtist> {
        val q = query.normalizeForSearch()
        if (q.isBlank()) return emptyList()
        return artists
            .mapNotNull { artist ->
                val score = scoreString(q, artist.name.normalizeForSearch(), weight = 1.0f)
                if (score > 0f) ScoredArtist(artist, score) else null
            }
            .sortedByDescending { it.score }
            .take(limit)
    }

    fun searchAll(query: String, songs: List<Song>, albums: List<Album>, artists: List<Artist>): SearchResults {
        if (query.isBlank()) return SearchResults()
        return SearchResults(
            songs   = searchSongs(query, songs, 50),
            albums  = searchAlbums(query, albums, 20),
            artists = searchArtists(query, artists, 15),
        )
    }

    // ── Scoring ────────────────────────────────────────────────────

    private fun scoreSong(query: String, song: Song): Float {
        var score = 0f
        score += scoreString(query, song.title.normalizeForSearch(),            weight = 1.0f)
        score += scoreString(query, song.artist.normalizeForSearch(),           weight = 0.8f)
        score += scoreString(query, song.album.normalizeForSearch(),            weight = 0.6f)
        score += scoreString(query, song.genre?.normalizeForSearch() ?: "",    weight = 0.3f)
        score += scoreString(query, song.fileName.normalizeForSearch(),         weight = 0.2f)
        return score
    }

    /**
     * Score a single field against the query.
     * Scoring:
     *   Exact match         → 1.0  (highest)
     *   Starts with query   → 0.8
     *   Contains query      → 0.6
     *   All words present   → 0.4
     *   Fuzzy partial match → 0.2
     */
    private fun scoreString(query: String, field: String, weight: Float): Float {
        if (field.isBlank()) return 0f

        return when {
            field == query                        -> 1.0f * weight
            field.startsWith(query)              -> 0.85f * weight
            field.contains(query)                -> 0.65f * weight
            allWordsPresent(query, field)         -> 0.45f * weight
            fuzzyContains(query, field)           -> 0.20f * weight
            else                                  -> 0f
        }
    }

    private fun allWordsPresent(query: String, field: String): Boolean {
        val words = query.split(" ").filter { it.length > 1 }
        return words.isNotEmpty() && words.all { field.contains(it) }
    }

    /**
     * Simple fuzzy: checks if all characters of query appear in order in field.
     * Matches "bhrp" in "bohemian rhapsody".
     */
    private fun fuzzyContains(query: String, field: String): Boolean {
        if (query.length < 2) return false
        var qi = 0
        for (ch in field) {
            if (qi < query.length && ch == query[qi]) qi++
        }
        val matchRatio = qi.toFloat() / query.length.toFloat()
        return matchRatio >= 0.75f  // 75% of query chars must match in order
    }
}