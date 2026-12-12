/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.scanner

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dev.renomerx.fsx.core.database.FsxDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber

class MediaScanWorker(
    context: Context,
    params : WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        return try {
            Timber.d("MediaScanWorker: starting")

            withContext(Dispatchers.IO) {
                val db = FsxDatabase.getDatabase(applicationContext)
                val scanner = MediaStoreScanner(
                    context   = applicationContext,
                    songDao   = db.songDao(),
                    albumDao  = db.albumDao(),
                    artistDao = db.artistDao(),
                )
                // Call the non-suspending version directly
                scanner.scanSync()
            }

            Timber.d("MediaScanWorker: done")
            Result.success()
        } catch (e: Exception) {
            Timber.e(e, "MediaScanWorker: scan failed")
            Result.failure()
        }
    }

    companion object {
        const val WORK_NAME = "fsx_media_scan"
    }
}