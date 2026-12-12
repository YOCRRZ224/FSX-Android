/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.scanner

import dev.renomerx.fsx.core.common.extensions.toSortTitle
import dev.renomerx.fsx.core.database.entity.AlbumEntity
import dev.renomerx.fsx.core.database.entity.ArtistEntity
import dev.renomerx.fsx.core.database.entity.SongEntity
import java.security.MessageDigest

/**
 * Pure Kotlin reconciliation engine that diffs scanned MediaStore entries against
 * existing Room entities without wiping user-owned metadata (favorites, play counts,
 * lyrics, playlists, history) or failing on MediaStore ID re-indexing.
 */
object LibraryReconciler {

    data class ReconciliationPlan(
        val songsToUpsert: List<SongEntity>,
        val unavailableSongIds: List<Long>,
        val idRemappings: Map<Long, Long>,
        val albumsToUpsert: List<AlbumEntity>,
        val staleAlbumIds: List<Long>,
        val artistsToUpsert: List<ArtistEntity>,
        val staleArtistIds: List<Long>,
        val activeSongsCount: Int,
    )

    fun reconcile(
        existingSongs: List<SongEntity>,
        scannedSongs: List<SongEntity>,
        existingAlbums: List<AlbumEntity>,
        existingArtists: List<ArtistEntity>,
        nowMillis: Long,
    ): ReconciliationPlan {
        val existingById = existingSongs.associateBy { it.id }
        val existingByContentUri = existingSongs
            .filter { it.contentUri.isNotBlank() }
            .groupBy { it.contentUri }
        val existingByFilePath = existingSongs
            .filter { it.filePath.isNotBlank() }
            .groupBy { it.filePath }
        val existingBySignature = existingSongs
            .filter { !it.relativePath.isNullOrBlank() && it.fileSize > 0L }
            .groupBy { signatureKey(it) }

        val consumedExistingIds = HashSet<Long>(scannedSongs.size)
        val idRemappings = LinkedHashMap<Long, Long>()
        val mergedSongs = ArrayList<SongEntity>(scannedSongs.size)

        for (scanned in scannedSongs) {
            val matched = findMatch(
                scanned = scanned,
                existingById = existingById,
                existingByContentUri = existingByContentUri,
                existingByFilePath = existingByFilePath,
                existingBySignature = existingBySignature,
                consumedExistingIds = consumedExistingIds,
            )

            val merged = if (matched != null) {
                consumedExistingIds.add(matched.id)
                if (matched.id != scanned.id) {
                    idRemappings[matched.id] = scanned.id
                }
                scanned.copy(
                    playCount = matched.playCount,
                    lastPlayed = matched.lastPlayed,
                    isFavorite = matched.isFavorite,
                    favoriteDate = matched.favoriteDate,
                    isHidden = matched.isHidden,
                    lyricsStatus = if (scanned.lyricsStatus != 0) scanned.lyricsStatus else matched.lyricsStatus,
                    hasEmbeddedLyrics = scanned.hasEmbeddedLyrics || matched.hasEmbeddedLyrics,
                    sourceProvider = scanned.sourceProvider ?: matched.sourceProvider,
                    sourceTrackId = scanned.sourceTrackId ?: matched.sourceTrackId,
                    isAvailable = true,
                    lastSeenAt = nowMillis,
                )
            } else {
                scanned.copy(
                    isAvailable = true,
                    lastSeenAt = nowMillis,
                )
            }
            mergedSongs.add(merged)
        }

        // Unseen songs are marked unavailable instead of deleted so playlists/favorites/history survive
        val unavailableSongIds = existingSongs
            .filter { it.id !in consumedExistingIds && it.isAvailable }
            .map { it.id }

        val visibleSongs = mergedSongs.filter { !it.isHidden && it.isAvailable }
        val existingAlbumsById = existingAlbums.associateBy { it.id }
        val albumsToUpsert = visibleSongs.groupBy { it.albumId }.map { (albumId, albumSongs) ->
            val first = albumSongs.first()
            val prev = existingAlbumsById[albumId]
            AlbumEntity(
                id = albumId,
                name = first.album,
                sortName = first.album.toSortTitle(),
                artist = first.albumArtist ?: first.artistName,
                year = first.year,
                songCount = albumSongs.size,
                totalDuration = albumSongs.sumOf { it.duration },
                artworkUri = first.artworkUri,
                dateAdded = albumSongs.minOf { it.dateAdded },
                isFavorite = prev?.isFavorite ?: false,
            )
        }
        val activeAlbumIds = albumsToUpsert.map { it.id }.toSet()
        val staleAlbumIds = existingAlbums.filter { it.id !in activeAlbumIds }.map { it.id }

        val existingArtistsByName = existingArtists.associateBy { it.name }
        val artistsToUpsert = visibleSongs.groupBy { it.artistName }.map { (name, artistSongs) ->
            val prev = existingArtistsByName[name]
            ArtistEntity(
                id = prev?.id ?: stableArtistId(name),
                name = name,
                sortName = name.toSortTitle(),
                songCount = artistSongs.size,
                albumCount = artistSongs.map { it.albumId }.distinct().size,
                artworkUri = prev?.artworkUri,
                isFavorite = prev?.isFavorite ?: false,
            )
        }
        val activeArtistIds = artistsToUpsert.map { it.id }.toSet()
        val staleArtistIds = existingArtists.filter { it.id !in activeArtistIds }.map { it.id }

        return ReconciliationPlan(
            songsToUpsert = mergedSongs,
            unavailableSongIds = unavailableSongIds,
            idRemappings = idRemappings,
            albumsToUpsert = albumsToUpsert,
            staleAlbumIds = staleAlbumIds,
            artistsToUpsert = artistsToUpsert,
            staleArtistIds = staleArtistIds,
            activeSongsCount = visibleSongs.size,
        )
    }

    private fun findMatch(
        scanned: SongEntity,
        existingById: Map<Long, SongEntity>,
        existingByContentUri: Map<String, List<SongEntity>>,
        existingByFilePath: Map<String, List<SongEntity>>,
        existingBySignature: Map<String, List<SongEntity>>,
        consumedExistingIds: Set<Long>,
    ): SongEntity? {
        existingById[scanned.id]?.takeIf { it.id !in consumedExistingIds }?.let { return it }

        if (scanned.contentUri.isNotBlank()) {
            existingByContentUri[scanned.contentUri]
                ?.firstOrNull { it.id !in consumedExistingIds }
                ?.let { return it }
        }

        if (scanned.filePath.isNotBlank()) {
            existingByFilePath[scanned.filePath]
                ?.firstOrNull { it.id !in consumedExistingIds }
                ?.let { return it }
        }

        if (!scanned.relativePath.isNullOrBlank() && scanned.fileSize > 0L) {
            existingBySignature[signatureKey(scanned)]
                ?.firstOrNull { it.id !in consumedExistingIds }
                ?.let { return it }
        }

        return null
    }

    private fun signatureKey(song: SongEntity): String =
        "${song.relativePath.orEmpty()}|${song.fileName}|${song.fileSize}|${song.duration}"

    fun stableArtistId(name: String): Long {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(name.trim().lowercase().toByteArray(Charsets.UTF_8))
        var value = 0L
        for (i in 0 until 8) {
            value = (value shl 8) or (digest[i].toLong() and 0xffL)
        }
        val positive = value and Long.MAX_VALUE
        return if (positive == 0L) 1L else positive
    }
}
