/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * FSX Storage Manager — Manages the Music/FSX dedicated storage area.
 *
 * Storage location: Android/media/{packageName}/Music/FSX/
 * This is a MediaStore-accessible, scoped-storage-compatible location
 * that persists across app reinstalls and is accessible by other apps.
 *
 * Files written here are immediately discoverable by MediaStore scanners.
 */
package dev.renomerx.fsx.core.scanner.storage

import android.content.Context
import android.os.Environment
import dagger.hilt.android.qualifiers.ApplicationContext
import timber.log.Timber
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FsxStorageManager @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    companion object {
        const val FSX_FOLDER_NAME = "FSX"
        const val MUSIC_FOLDER    = "Music"
        const val TEMP_SUFFIX     = ".fsxtmp"
    }

    /**
     * Returns the FSX music directory: Android/media/{package}/Music/FSX/
     * Creates it if it doesn't exist.
     * This location is MediaStore-accessible and scoped-storage-safe.
     */
    val fsxMusicDir: File by lazy {
        val externalMedia = context.getExternalFilesDir(null)
            ?: context.filesDir

        val dir = File(externalMedia, "$MUSIC_FOLDER/$FSX_FOLDER_NAME")
        if (!dir.exists()) {
            dir.mkdirs()
            Timber.d("Created FSX music dir: ${dir.absolutePath}")
        }
        dir
    }

    /**
     * Alternative: Use public Music directory if available.
     * Music/FSX/ — visible in file managers, accessible via MediaStore.
     */
    val publicFsxMusicDir: File?
        get() {
            return try {
                val publicMusic = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
                val dir = File(publicMusic, FSX_FOLDER_NAME)
                if (!dir.exists()) dir.mkdirs()
                dir
            } catch (e: Exception) {
                Timber.w("Public music dir unavailable: ${e.message}")
                null
            }
        }

    /**
     * Best available FSX music directory.
     * Prefers public Music/FSX, falls back to app-scoped media storage.
     */
    val bestFsxDir: File get() = publicFsxMusicDir ?: fsxMusicDir

    /**
     * Generate a safe filename for a track.
     * Sanitizes illegal chars, avoids duplicates by appending number.
     */
    fun resolveOutputFile(title: String, artist: String, extension: String = "mp3"): File {
        val safe = sanitizeFilename("${artist}_${title}.$extension")
        var file = File(bestFsxDir, safe)
        var counter = 1
        while (file.exists()) {
            val name = sanitizeFilename("${artist}_${title}_$counter.$extension")
            file = File(bestFsxDir, name)
            counter++
        }
        return file
    }

    /**
     * Create a temp file for download — use atomic rename on completion.
     * Prevents partial files from appearing as valid songs.
     */
    fun createTempFile(title: String, artist: String): File {
        val safe = sanitizeFilename("${artist}_${title}$TEMP_SUFFIX")
        return File(bestFsxDir, safe)
    }

    /**
     * Atomically rename temp file to final path.
     * Only called after download + metadata write completes successfully.
     */
    fun commitTempFile(tempFile: File, finalFile: File): Boolean {
        return try {
            if (finalFile.exists()) finalFile.delete()
            tempFile.renameTo(finalFile).also { success ->
                if (success) Timber.d("Committed: ${finalFile.name}")
                else Timber.e("Failed to commit: ${tempFile.name}")
            }
        } catch (e: Exception) {
            Timber.e(e, "Commit failed")
            false
        }
    }

    /** Clean up all temp files (call on app start to clean up crashed downloads) */
    fun cleanupTempFiles() {
        try {
            bestFsxDir.listFiles()
                ?.filter { it.name.endsWith(TEMP_SUFFIX) }
                ?.forEach { it.delete(); Timber.d("Cleaned temp: ${it.name}") }
        } catch (e: Exception) {
            Timber.w("Temp cleanup failed: ${e.message}")
        }
    }

    fun getStorageInfo(): StorageInfo {
        val dir = bestFsxDir
        val files = dir.listFiles()?.filter { it.extension in listOf("mp3", "flac", "m4a", "ogg", "opus") } ?: emptyList()
        val totalBytes = files.sumOf { it.length() }
        return StorageInfo(
            path       = dir.absolutePath,
            fileCount  = files.size,
            totalBytes = totalBytes,
        )
    }

    private fun sanitizeFilename(name: String): String =
        name.replace(Regex("[/\\\\:*?\"<>|]"), "_")
            .replace(Regex("\\s+"), "_")
            .take(200)

    data class StorageInfo(
        val path      : String,
        val fileCount : Int,
        val totalBytes: Long,
    )
}