/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.scanner

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ScannerTriggerImpl @Inject constructor(
    @ApplicationContext private val context: Context,
) : ScannerTrigger {

    override fun triggerScan() {
        val request = OneTimeWorkRequestBuilder<MediaScanWorker>().build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            MediaScanWorker.WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }
}