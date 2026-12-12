/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * FSX Storage Manager — Manages staged download storage and atomic Scoped Storage
 * publication into Music/FSX/.
 */
package dev.renomerx.fsx.core.scanner.storage

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import dagger.hilt.android.qualifiers.ApplicationContext
import timber.log.Timber
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

data class PublicationResult(
    val mediaStoreUri: String?,
    val displayPath: String,
    val byteSize: Long,
)

@Singleton
class FsxStorageManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    companion object {
        const val FSX_FOLDER_NAME = "FSX"
        const val MUSIC_FOLDER    = "Music"
        const val TEMP_SUFFIX     = ".fsxtmp"
        const val SAFETY_FREE_MARGIN_BYTES = 25L * 1024L * 1024L
    }

    /**
     * App-private staging directory for incomplete or in-flight downloads.
     * Hidden from MediaStore until verified and atomically published.
     */
    val stagingDir: File by lazy {
        val dir = File(context.cacheDir, "fsx_download_staging")
        if (!dir.exists()) dir.mkdirs()
        dir
    }

    /**
     * App-scoped music fallback directory: Android/data/{package}/files/Music/FSX/.
     */
    val fsxMusicDir: File by lazy {
        val externalMedia = context.getExternalFilesDir(null) ?: context.filesDir
        val dir = File(externalMedia, "$MUSIC_FOLDER/$FSX_FOLDER_NAME")
        if (!dir.exists()) {
            dir.mkdirs()
            Timber.d("Created FSX music dir: ${dir.absolutePath}")
        }
        dir
    }

    /**
     * Legacy public Music/FSX directory used on Android 8-9 (API 26-28).
     * On API 29+ use [publishAudioFile] via MediaStore Scoped Storage instead.
     */
    @Suppress("DEPRECATION")
    val publicFsxMusicDir: File?
        get() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return null
            return try {
                val publicMusic = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
                val dir = File(publicMusic, FSX_FOLDER_NAME)
                if (!dir.exists()) dir.mkdirs()
                dir.takeIf { it.exists() && it.canWrite() }
            } catch (e: Exception) {
                Timber.w("Public music dir unavailable: ${e.message}")
                null
            }
        }

    val bestFsxDir: File get() = publicFsxMusicDir ?: fsxMusicDir

    fun getAvailableBytes(): Long = try {
        StatFs(stagingDir.absolutePath).availableBytes
    } catch (e: Exception) {
        Timber.w(e, "StatFs lookup failed")
        0L
    }

    fun hasSufficientSpace(
        requiredBytes: Long,
        safetyMarginBytes: Long = SAFETY_FREE_MARGIN_BYTES,
    ): Boolean {
        val available = getAvailableBytes()
        if (available <= 0L) return true // Unknown StatFs on virtualized FS
        val needed = requiredBytes.coerceAtLeast(0L) + safetyMarginBytes
        return available >= needed
    }

    fun resolveOutputFile(title: String, artist: String, extension: String = "mp3"): File {
        val cleanExt = extension.trim().lowercase().ifBlank { "mp3" }.filter { it.isLetterOrDigit() }
        val baseDir = bestFsxDir
        val safeBase = sanitizeFilename("${artist}_$title")
        var file = File(baseDir, "$safeBase.$cleanExt")
        var counter = 1
        while (file.exists()) {
            file = File(baseDir, "${safeBase}_$counter.$cleanExt")
            counter++
        }
        return file
    }

    fun createStagedTempFile(jobId: String): File {
        val safeId = sanitizeFilename(jobId).ifBlank { "job" }
        if (!stagingDir.exists()) stagingDir.mkdirs()
        return File(stagingDir, "$safeId$TEMP_SUFFIX")
    }

    fun createTempFile(title: String, artist: String): File {
        val safe = sanitizeFilename("${artist}_$title")
        return File(stagingDir, "$safe$TEMP_SUFFIX")
    }

    /**
     * Publishes a verified temporary audio file into Music/FSX atomically.
     * - API 29+ (Android 10+): inserts with IS_PENDING=1, streams file, flips IS_PENDING=0.
     * - API 26-28 (Android 8-9): moves/copies to legacy Music/FSX and notifies MediaScanner.
     */
    fun publishAudioFile(
        tempFile: File,
        title: String,
        artist: String,
        album: String?,
        extension: String,
        mimeType: String,
    ): PublicationResult {
        require(tempFile.exists() && tempFile.length() > 0L) {
            "Verified temp file missing or empty"
        }

        val safeBase = sanitizeFilename("${artist}_$title")
        val fileName = "$safeBase.$extension"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val relativePath = "${Environment.DIRECTORY_MUSIC}/$FSX_FOLDER_NAME"
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Audio.Media.MIME_TYPE, mimeType)
                put(MediaStore.Audio.Media.TITLE, title)
                put(MediaStore.Audio.Media.ARTIST, artist)
                if (!album.isNullOrBlank()) put(MediaStore.Audio.Media.ALBUM, album)
                put(MediaStore.Audio.Media.RELATIVE_PATH, relativePath)
                put(MediaStore.Audio.Media.IS_MUSIC, 1)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }

            val insertedUri: Uri = resolver.insert(collection, values)
                ?: throw IllegalStateException("MediaStore rejected insert for $fileName")

            try {
                resolver.openOutputStream(insertedUri, "w")?.use { out ->
                    FileInputStream(tempFile).use { input ->
                        input.copyTo(out, bufferSize = 16_384)
                    }
                } ?: throw IllegalStateException("Could not open MediaStore output stream")

                val finalizeValues = ContentValues().apply {
                    put(MediaStore.Audio.Media.IS_PENDING, 0)
                }
                resolver.update(insertedUri, finalizeValues, null, null)

                val byteSize = tempFile.length()
                tempFile.delete()
                return PublicationResult(
                    mediaStoreUri = insertedUri.toString(),
                    displayPath = "$relativePath/$fileName",
                    byteSize = byteSize,
                )
            } catch (e: Exception) {
                runCatching { resolver.delete(insertedUri, null, null) }
                throw e
            }
        }

        // Android 8-9 compatibility path
        val finalFile = resolveOutputFile(title, artist, extension)
        val byteSize = tempFile.length()
        if (!commitTempFile(tempFile, finalFile)) {
            FileInputStream(tempFile).use { input ->
                FileOutputStream(finalFile).use { output ->
                    input.copyTo(output, bufferSize = 16_384)
                }
            }
            tempFile.delete()
        }
        MediaScannerConnection.scanFile(
            context,
            arrayOf(finalFile.absolutePath),
            arrayOf(mimeType),
            null,
        )
        return PublicationResult(
            mediaStoreUri = Uri.fromFile(finalFile).toString(),
            displayPath = finalFile.absolutePath,
            byteSize = byteSize,
        )
    }

    fun commitTempFile(tempFile: File, finalFile: File): Boolean {
        return try {
            finalFile.parentFile?.let { if (!it.exists()) it.mkdirs() }
            if (finalFile.exists()) finalFile.delete()
            tempFile.renameTo(finalFile).also { success ->
                if (success) Timber.d("Committed: ${finalFile.name}")
                else Timber.w("Rename fallback needed for ${tempFile.name}")
            }
        } catch (e: Exception) {
            Timber.e(e, "Commit failed")
            false
        }
    }

    /** Clean up orphaned temp files while preserving explicitly active staged paths. */
    fun cleanupTempFiles(activeTempPaths: Set<String> = emptySet()) {
        listOf(stagingDir, bestFsxDir).distinctBy { it.absolutePath }.forEach { dir ->
            try {
                dir.listFiles()
                    ?.filter { it.name.endsWith(TEMP_SUFFIX) && it.absolutePath !in activeTempPaths }
                    ?.forEach {
                        if (it.delete()) Timber.d("Cleaned orphaned temp: ${it.name}")
                    }
            } catch (e: Exception) {
                Timber.w("Temp cleanup failed in ${dir.name}: ${e.message}")
            }
        }
    }

    fun getStorageInfo(): StorageInfo {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val queried = queryMediaStoreFsxStats()
            if (queried != null) return queried
        }
        val dir = bestFsxDir
        val files = dir.listFiles()
            ?.filter { it.extension.lowercase() in setOf("mp3", "flac", "m4a", "ogg", "opus", "wav", "aac") }
            ?: emptyList()
        return StorageInfo(
            path = "${Environment.DIRECTORY_MUSIC}/$FSX_FOLDER_NAME",
            fileCount = files.size,
            totalBytes = files.sumOf { it.length() },
            freeBytes = getAvailableBytes(),
        )
    }

    private fun queryMediaStoreFsxStats(): StorageInfo? {
        return try {
            val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val projection = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.SIZE)
            val selection = "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?"
            val args = arrayOf("%${Environment.DIRECTORY_MUSIC}/$FSX_FOLDER_NAME%")
            var count = 0
            var total = 0L
            context.contentResolver.query(collection, projection, selection, args, null)?.use { cursor ->
                val sizeCol = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
                while (cursor.moveToNext()) {
                    count++
                    if (sizeCol >= 0) total += cursor.getLong(sizeCol).coerceAtLeast(0L)
                }
            }
            StorageInfo(
                path = "${Environment.DIRECTORY_MUSIC}/$FSX_FOLDER_NAME",
                fileCount = count,
                totalBytes = total,
                freeBytes = getAvailableBytes(),
            )
        } catch (e: Exception) {
            Timber.w(e, "MediaStore FSX stats query failed")
            null
        }
    }

    fun sanitizeFilename(name: String): String {
        val cleaned = name
            .replace("..", "_")
            .replace(Regex("[/\\\\:*?\"<>|\\x00-\\x1F]"), "_")
            .replace(Regex("\\s+"), "_")
            .trim('.', '_', ' ')
            .take(160)
        return cleaned.ifBlank { "fsx_track" }
    }

    data class StorageInfo(
        val path       : String,
        val fileCount  : Int,
        val totalBytes : Long,
        val freeBytes  : Long = 0L,
    )
}
