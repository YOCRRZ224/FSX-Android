/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.scanner

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import dev.renomerx.fsx.core.common.extensions.normalizeForSearch
import dev.renomerx.fsx.core.common.extensions.toSortTitle
import dev.renomerx.fsx.core.database.FsxDatabase
import dev.renomerx.fsx.core.database.dao.AlbumDao
import dev.renomerx.fsx.core.database.dao.ArtistDao
import dev.renomerx.fsx.core.database.dao.PlaylistDao
import dev.renomerx.fsx.core.database.dao.SongDao
import dev.renomerx.fsx.core.database.entity.SongEntity
import timber.log.Timber
import java.io.File

class MediaStoreScanner(
    private val context: Context,
    private val songDao: SongDao,
    private val albumDao: AlbumDao,
    private val artistDao: ArtistDao,
    private val database: FsxDatabase? = null,
    private val playlistDao: PlaylistDao? = null,
) {
    data class ScanResult(
        val songsFound: Int,
        val albumsFound: Int,
        val artistsFound: Int,
        val durationMs: Long,
        val markedUnavailable: Int = 0,
        val skippedReason: String? = null,
    )

    /**
     * Synchronous transactional scan and reconciliation — call from a background thread.
     * Never deletes existing catalog entries on permission loss, inaccessible storage, or
     * interrupted scans.
     */
    fun scanSync(excludedFolders: Set<String> = emptySet()): ScanResult {
        val start = System.currentTimeMillis()
        Timber.d("MediaStore scanSync started")

        if (!hasAudioPermission()) {
            Timber.w("MediaStore scan aborted: audio permission missing")
            return ScanResult(
                songsFound = 0,
                albumsFound = 0,
                artistsFound = 0,
                durationMs = System.currentTimeMillis() - start,
                skippedReason = "PERMISSION_DENIED",
            )
        }

        val scannedSongs = try {
            querySongs(excludedFolders)
        } catch (se: SecurityException) {
            Timber.w(se, "MediaStore scan aborted: SecurityException")
            return ScanResult(0, 0, 0, System.currentTimeMillis() - start, skippedReason = "PERMISSION_DENIED")
        } catch (e: Exception) {
            Timber.e(e, "MediaStore query failed; preserving existing database state")
            return ScanResult(0, 0, 0, System.currentTimeMillis() - start, skippedReason = "QUERY_FAILED")
        }

        if (scannedSongs == null) {
            Timber.w("MediaStore cursor was null; preserving existing database state")
            return ScanResult(0, 0, 0, System.currentTimeMillis() - start, skippedReason = "CURSOR_NULL")
        }

        val now = System.currentTimeMillis()
        var resultPlan: LibraryReconciler.ReconciliationPlan? = null

        val applyChanges = {
            val existingSongs = songDao.getAllSongsIncludingUnavailableSync()
            val existingAlbums = albumDao.getAllAlbumsSync()
            val existingArtists = artistDao.getAllArtistsSync()

            val plan = LibraryReconciler.reconcile(
                existingSongs = existingSongs,
                scannedSongs = scannedSongs,
                existingAlbums = existingAlbums,
                existingArtists = existingArtists,
                nowMillis = now,
            )
            resultPlan = plan

            if (plan.idRemappings.isNotEmpty()) {
                for ((oldId, newId) in plan.idRemappings) {
                    songDao.remapSongIdInPlaylistsSync(oldId, newId)
                    songDao.remapSongIdInHistorySync(oldId, newId)
                    songDao.remapSongIdInLyricsSync(oldId, newId)
                    songDao.remapSongIdInQueueSync(oldId, newId)
                    songDao.remapSongIdInQueueStateSync(oldId, newId)
                }
                songDao.deleteByIdsSync(plan.idRemappings.keys.toList())
            }

            if (plan.songsToUpsert.isNotEmpty()) {
                songDao.upsertAllSync(plan.songsToUpsert)
            }

            if (plan.unavailableSongIds.isNotEmpty()) {
                songDao.markUnavailableSync(plan.unavailableSongIds)
            }

            if (plan.staleAlbumIds.isNotEmpty()) {
                albumDao.deleteByIdsSync(plan.staleAlbumIds)
            }
            if (plan.albumsToUpsert.isNotEmpty()) {
                albumDao.insertAllSync(plan.albumsToUpsert)
            }

            if (plan.staleArtistIds.isNotEmpty()) {
                artistDao.deleteByIdsSync(plan.staleArtistIds)
            }
            if (plan.artistsToUpsert.isNotEmpty()) {
                artistDao.insertAllSync(plan.artistsToUpsert)
            }

            // Refresh playlist counts and durations against current available songs
            playlistDao?.let { pDao ->
                for (playlistId in pDao.getAllPlaylistIdsSync()) {
                    val count = pDao.getAvailableSongCountRawSync(playlistId)
                    val totalDur = pDao.getAvailableTotalDurationRawSync(playlistId)
                    pDao.updatePlaylistStatsSync(playlistId, count, totalDur, now)
                }
            }
        }

        if (database != null) {
            database.runInTransaction(applyChanges)
        } else {
            applyChanges()
        }

        val finalPlan = resultPlan
        val duration = System.currentTimeMillis() - start
        Timber.d(
            "Scan complete: ${scannedSongs.size} scanned, ${finalPlan?.unavailableSongIds?.size ?: 0} marked unavailable in ${duration}ms"
        )

        return ScanResult(
            songsFound = scannedSongs.size,
            albumsFound = finalPlan?.albumsToUpsert?.size ?: 0,
            artistsFound = finalPlan?.artistsToUpsert?.size ?: 0,
            durationMs = duration,
            markedUnavailable = finalPlan?.unavailableSongIds?.size ?: 0,
        )
    }

    /** For compatibility — calls scanSync */
    suspend fun scanAndGetCount(): Int = scanSync().songsFound

    private fun hasAudioPermission(): Boolean {
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
    }

    private fun querySongs(excludedFolders: Set<String>): List<SongEntity>? {
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ALBUM)
            add(MediaStore.Audio.Media.ALBUM_ID)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.ALBUM_ARTIST)
            add(MediaStore.Audio.Media.COMPOSER)
            add(MediaStore.Audio.Media.GENRE)
            add(MediaStore.Audio.Media.YEAR)
            add(MediaStore.Audio.Media.TRACK)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.DATA)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            add(MediaStore.Audio.Media.DATE_ADDED)
            add(MediaStore.Audio.Media.DATE_MODIFIED)
            add(MediaStore.Audio.Media.MIME_TYPE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Audio.Media.VOLUME_NAME)
                add(MediaStore.Audio.Media.RELATIVE_PATH)
            }
        }.toTypedArray()

        val selection = "${MediaStore.Audio.Media.IS_MUSIC} = 1 " +
            "AND ${MediaStore.Audio.Media.DURATION} > 10000"

        val cursor = context.contentResolver.query(
            collection,
            projection,
            selection,
            null,
            "${MediaStore.Audio.Media.TITLE} ASC",
        ) ?: return null

        val songs = mutableListOf<SongEntity>()

        cursor.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = c.getColumnIndex(MediaStore.Audio.Media.TITLE)
            val albumCol = c.getColumnIndex(MediaStore.Audio.Media.ALBUM)
            val albumIdCol = c.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
            val artistCol = c.getColumnIndex(MediaStore.Audio.Media.ARTIST)
            val albumArtistCol = c.getColumnIndex(MediaStore.Audio.Media.ALBUM_ARTIST)
            val composerCol = c.getColumnIndex(MediaStore.Audio.Media.COMPOSER)
            val genreCol = c.getColumnIndex(MediaStore.Audio.Media.GENRE)
            val yearCol = c.getColumnIndex(MediaStore.Audio.Media.YEAR)
            val trackCol = c.getColumnIndex(MediaStore.Audio.Media.TRACK)
            val durationCol = c.getColumnIndex(MediaStore.Audio.Media.DURATION)
            val sizeCol = c.getColumnIndex(MediaStore.Audio.Media.SIZE)
            val dataCol = c.getColumnIndex(MediaStore.Audio.Media.DATA)
            val nameCol = c.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
            val dateAddedCol = c.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
            val dateModCol = c.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED)
            val mimeCol = c.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE)
            val volumeCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                c.getColumnIndex(MediaStore.Audio.Media.VOLUME_NAME)
            } else -1
            val relPathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                c.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
            } else -1

            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val volumeName = if (volumeCol >= 0) c.getString(volumeCol) else null
                val relativePath = if (relPathCol >= 0) c.getString(relPathCol) else null
                val rawDataPath = if (dataCol >= 0) c.getString(dataCol) else null
                val displayName = if (nameCol >= 0) c.getString(nameCol) else null

                val filePath = rawDataPath
                    ?: listOfNotNull(relativePath?.trimEnd('/'), displayName)
                        .filter { it.isNotBlank() }
                        .joinToString("/")

                val folder = when {
                    !rawDataPath.isNullOrBlank() -> File(rawDataPath).parent ?: ""
                    !relativePath.isNullOrBlank() -> relativePath.trimEnd('/')
                    else -> ""
                }

                if (excludedFolders.any { ex ->
                        filePath.startsWith(ex) || folder.startsWith(ex)
                    }
                ) continue

                val fileName = displayName ?: File(filePath).name.ifBlank { "track_$id" }
                val title = (if (titleCol >= 0) c.getString(titleCol) else null)
                    ?.takeIf { it.isNotBlank() }
                    ?: File(fileName).nameWithoutExtension
                val album = (if (albumCol >= 0) c.getString(albumCol) else null)
                    ?.takeIf { it.isNotBlank() }
                    ?: "<Unknown Album>"
                val albumId = if (albumIdCol >= 0) c.getLong(albumIdCol) else 0L
                val artist = (if (artistCol >= 0) c.getString(artistCol) else null)
                    ?.takeIf { it.isNotBlank() }
                    ?: "<Unknown Artist>"
                val albumArtist = if (albumArtistCol >= 0) c.getString(albumArtistCol) else null
                val composer = if (composerCol >= 0) c.getString(composerCol) else null
                val genre = if (genreCol >= 0) c.getString(genreCol) else null
                val year = if (yearCol >= 0) c.getInt(yearCol).takeIf { it > 0 } else null
                val track = if (trackCol >= 0) c.getInt(trackCol).takeIf { it > 0 } else null
                val duration = if (durationCol >= 0) c.getLong(durationCol) else 0L
                val size = if (sizeCol >= 0) c.getLong(sizeCol) else 0L
                val dateAdded = if (dateAddedCol >= 0) c.getLong(dateAddedCol) else 0L
                val dateMod = if (dateModCol >= 0) c.getLong(dateModCol) else 0L
                val mime = if (mimeCol >= 0) c.getString(mimeCol) ?: "" else ""

                val contentUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !volumeName.isNullOrBlank()) {
                    ContentUris.withAppendedId(MediaStore.Audio.Media.getContentUri(volumeName), id).toString()
                } else {
                    ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id).toString()
                }

                val artworkUri = if (albumId > 0L) {
                    ContentUris.withAppendedId(
                        Uri.parse("content://media/external/audio/albumart"),
                        albumId,
                    ).toString()
                } else null

                val codec = when {
                    mime.contains("flac", true) -> "flac"
                    mime.contains("ogg", true) -> "ogg"
                    mime.contains("opus", true) -> "opus"
                    mime.contains("aac", true) -> "aac"
                    mime.contains("mp4", true) || mime.contains("m4a", true) -> "m4a"
                    mime.contains("wav", true) -> "wav"
                    else -> "mp3"
                }

                songs.add(
                    SongEntity(
                        id = id,
                        title = title,
                        sortTitle = title.toSortTitle(),
                        albumId = albumId,
                        album = album,
                        albumArtist = albumArtist,
                        artistName = artist,
                        artists = null,
                        composer = composer,
                        genre = genre,
                        genres = null,
                        year = year,
                        releaseDate = null,
                        trackNumber = track,
                        discNumber = null,
                        duration = duration,
                        bitrate = null,
                        sampleRate = null,
                        channelCount = null,
                        codec = codec,
                        fileSize = size,
                        filePath = filePath,
                        folderPath = folder,
                        fileName = fileName,
                        contentUri = contentUri,
                        artworkUri = artworkUri,
                        hasEmbeddedArt = false,
                        hasExternalArt = false,
                        lyricsStatus = 0,
                        hasEmbeddedLyrics = false,
                        replayGainTrack = null,
                        replayGainAlbum = null,
                        replayGainPeak = null,
                        bpm = null,
                        comment = null,
                        grouping = null,
                        dateAdded = dateAdded,
                        dateModified = dateMod,
                        searchNormalized = "$title $artist $album".normalizeForSearch(),
                        volumeName = volumeName,
                        relativePath = relativePath,
                        isAvailable = true,
                    )
                )
            }
        }
        return songs
    }
}
