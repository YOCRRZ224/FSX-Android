/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.scanner

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import dev.renomerx.fsx.core.common.extensions.normalizeForSearch
import dev.renomerx.fsx.core.common.extensions.toSortTitle
import dev.renomerx.fsx.core.database.dao.AlbumDao
import dev.renomerx.fsx.core.database.dao.ArtistDao
import dev.renomerx.fsx.core.database.dao.SongDao
import dev.renomerx.fsx.core.database.entity.AlbumEntity
import dev.renomerx.fsx.core.database.entity.ArtistEntity
import dev.renomerx.fsx.core.database.entity.SongEntity
import timber.log.Timber
import java.io.File

class MediaStoreScanner(
    private val context  : Context,
    private val songDao  : SongDao,
    private val albumDao : AlbumDao,
    private val artistDao: ArtistDao,
) {
    data class ScanResult(
        val songsFound  : Int,
        val albumsFound : Int,
        val artistsFound: Int,
        val durationMs  : Long,
    )

    /**
     * Synchronous scan — call from a background thread (WorkManager IO thread).
     * Does NOT use coroutines/withContext internally.
     */
    fun scanSync(excludedFolders: Set<String> = emptySet()): ScanResult {
        val start = System.currentTimeMillis()
        Timber.d("MediaStore scanSync started")

        val songs = querySongs(excludedFolders)
        Timber.d("Found ${songs.size} songs")

        if (songs.isNotEmpty()) {
            songDao.deleteAllSync()
            songDao.insertAllSync(songs)
        }

        val albums = buildAlbums(songs)
        albumDao.deleteAllSync()
        albumDao.insertAllSync(albums)

        val artists = buildArtists(songs)
        artistDao.deleteAllSync()
        artistDao.insertAllSync(artists)

        val duration = System.currentTimeMillis() - start
        Timber.d("Scan complete: ${songs.size} songs in ${duration}ms")

        return ScanResult(
            songsFound   = songs.size,
            albumsFound  = albums.size,
            artistsFound = artists.size,
            durationMs   = duration,
        )
    }

    /** For compatibility — calls scanSync */
    suspend fun scanAndGetCount(): Int = scanSync().songsFound

    private fun querySongs(excludedFolders: Set<String>): List<SongEntity> {
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM_ARTIST,
            MediaStore.Audio.Media.COMPOSER,
            MediaStore.Audio.Media.GENRE,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DATE_MODIFIED,
            MediaStore.Audio.Media.MIME_TYPE,
        )

        val selection = "${MediaStore.Audio.Media.IS_MUSIC} = 1 " +
                "AND ${MediaStore.Audio.Media.DURATION} > 10000"

        val songs = mutableListOf<SongEntity>()

        context.contentResolver.query(
            collection, projection, selection, null,
            "${MediaStore.Audio.Media.TITLE} ASC",
        )?.use { cursor ->
            val idCol          = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol       = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val albumCol       = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdCol     = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val artistCol      = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumArtistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ARTIST)
            val composerCol    = cursor.getColumnIndex(MediaStore.Audio.Media.COMPOSER)
            val genreCol       = cursor.getColumnIndex(MediaStore.Audio.Media.GENRE)
            val yearCol        = cursor.getColumnIndex(MediaStore.Audio.Media.YEAR)
            val trackCol       = cursor.getColumnIndex(MediaStore.Audio.Media.TRACK)
            val durationCol    = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val sizeCol        = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
            val dataCol        = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
            val nameCol        = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val dateAddedCol   = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val dateModCol     = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_MODIFIED)
            val mimeCol        = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)

            while (cursor.moveToNext()) {
                val id       = cursor.getLong(idCol)
                val filePath = cursor.getString(dataCol) ?: continue
                val folder   = File(filePath).parent ?: ""

                if (excludedFolders.any { filePath.startsWith(it) }) continue

                val title       = cursor.getString(titleCol) ?: File(filePath).nameWithoutExtension
                val album       = cursor.getString(albumCol) ?: "<Unknown Album>"
                val albumId     = cursor.getLong(albumIdCol)
                val artist      = cursor.getString(artistCol) ?: "<Unknown Artist>"
                val albumArtist = if (albumArtistCol >= 0) cursor.getString(albumArtistCol) else null
                val composer    = if (composerCol >= 0) cursor.getString(composerCol) else null
                val genre       = if (genreCol >= 0) cursor.getString(genreCol) else null
                val year        = if (yearCol >= 0) cursor.getInt(yearCol).takeIf { it > 0 } else null
                val track       = if (trackCol >= 0) cursor.getInt(trackCol).takeIf { it > 0 } else null
                val duration    = cursor.getLong(durationCol)
                val size        = cursor.getLong(sizeCol)
                val fileName    = cursor.getString(nameCol) ?: File(filePath).name
                val dateAdded   = cursor.getLong(dateAddedCol)
                val dateMod     = cursor.getLong(dateModCol)
                val mime        = cursor.getString(mimeCol) ?: ""

                val contentUri = ContentUris.withAppendedId(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id
                ).toString()

                val artworkUri = ContentUris.withAppendedId(
                    Uri.parse("content://media/external/audio/albumart"), albumId
                ).toString()

                val codec = when {
                    mime.contains("flac", true) -> "flac"
                    mime.contains("ogg",  true) -> "ogg"
                    mime.contains("opus", true) -> "opus"
                    mime.contains("aac",  true) -> "aac"
                    mime.contains("mp4",  true) -> "m4a"
                    else                        -> "mp3"
                }

                songs.add(SongEntity(
                    id                = id,
                    title             = title,
                    sortTitle         = title.toSortTitle(),
                    albumId           = albumId,
                    album             = album,
                    albumArtist       = albumArtist,
                    artistName        = artist,
                    artists           = null,
                    composer          = composer,
                    genre             = genre,
                    genres            = null,
                    year              = year,
                    releaseDate       = null,
                    trackNumber       = track,
                    discNumber        = null,
                    duration          = duration,
                    bitrate           = null,
                    sampleRate        = null,
                    channelCount      = null,
                    codec             = codec,
                    fileSize          = size,
                    filePath          = filePath,
                    folderPath        = folder,
                    fileName          = fileName,
                    contentUri        = contentUri,
                    artworkUri        = artworkUri,
                    hasEmbeddedArt    = false,
                    hasExternalArt    = false,
                    lyricsStatus      = 0,
                    hasEmbeddedLyrics = false,
                    replayGainTrack   = null,
                    replayGainAlbum   = null,
                    replayGainPeak    = null,
                    bpm               = null,
                    comment           = null,
                    grouping          = null,
                    dateAdded         = dateAdded,
                    dateModified      = dateMod,
                    searchNormalized  = "$title $artist $album".normalizeForSearch(),
                ))
            }
        }
        return songs
    }

    private fun buildAlbums(songs: List<SongEntity>): List<AlbumEntity> =
        songs.groupBy { it.albumId }.map { (albumId, albumSongs) ->
            val first = albumSongs.first()
            AlbumEntity(
                id            = albumId,
                name          = first.album,
                sortName      = first.album.toSortTitle(),
                artist        = first.albumArtist ?: first.artistName,
                year          = first.year,
                songCount     = albumSongs.size,
                totalDuration = albumSongs.sumOf { it.duration },
                artworkUri    = first.artworkUri,
                dateAdded     = albumSongs.minOf { it.dateAdded },
            )
        }

    private fun buildArtists(songs: List<SongEntity>): List<ArtistEntity> =
        songs.groupBy { it.artistName }.entries.mapIndexed { i, (name, artistSongs) ->
            ArtistEntity(
                id         = i.toLong() + 1,
                name       = name,
                sortName   = name.toSortTitle(),
                songCount  = artistSongs.size,
                albumCount = artistSongs.map { it.albumId }.distinct().size,
                artworkUri = null,
            )
        }
}