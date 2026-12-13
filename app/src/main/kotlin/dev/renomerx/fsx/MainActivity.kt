/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package dev.renomerx.fsx

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import dagger.hilt.android.AndroidEntryPoint
import dev.renomerx.fsx.core.datastore.FsxPreferences
import dev.renomerx.fsx.core.model.FsxThemeMode
import dev.renomerx.fsx.core.ui.theme.FsxTheme
import dev.renomerx.fsx.navigation.FsxApp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import timber.log.Timber
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var preferences: FsxPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        enableEdgeToEdge()
        validateIncomingIntent(intent)

        setContent {
            val themeMode = preferences.themeMode.collectAsStateWithLifecycle(initialValue = FsxThemeMode.DARK).value
            val reducedMotion = preferences.reducedMotion.collectAsStateWithLifecycle(initialValue = false).value
            val lowPowerRendering = preferences.lowPowerRendering.collectAsStateWithLifecycle(initialValue = false).value

            FsxTheme(
                themeMode = themeMode,
                reducedMotion = reducedMotion,
                lowPowerRendering = lowPowerRendering,
            ) {
                FsxApp(modifier = Modifier.fillMaxSize())
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        validateIncomingIntent(intent)
    }

    private fun validateIncomingIntent(incoming: Intent?) {
        if (incoming?.action != Intent.ACTION_VIEW) return
        val uri: Uri = incoming.data ?: return
        val scheme = uri.scheme?.lowercase()
        if (scheme != "content" && scheme != "file") {
            Timber.w("Ignored unsupported external URI scheme: ${scheme ?: "none"}")
        }
    }
}
