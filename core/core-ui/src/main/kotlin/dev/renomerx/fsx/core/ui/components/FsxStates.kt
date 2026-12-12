/*
 * Copyright (C) 2024 Renomerx
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package dev.renomerx.fsx.core.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.renomerx.fsx.core.ui.theme.FsxColors
import dev.renomerx.fsx.core.ui.theme.FsxShapes
import dev.renomerx.fsx.core.ui.theme.FsxSpacing

@Composable
fun FsxLoadingState(
    message: String = "Loading…",
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = FsxColors.EmeraldAccent)
            Spacer(Modifier.height(FsxSpacing.Sm))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = FsxColors.TextSecondary,
            )
        }
    }
}

@Composable
fun FsxEmptyState(
    title: String,
    subtitle: String,
    icon: ImageVector = Icons.Filled.MusicNote,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    Box(
        modifier = modifier.fillMaxSize().padding(FsxSpacing.Xl),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = FsxColors.ControlDimmed,
                modifier = Modifier.size(64.dp),
            )
            Spacer(Modifier.height(FsxSpacing.Md))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = FsxColors.TextPrimary,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(FsxSpacing.Xs))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = FsxColors.TextTertiary,
                textAlign = TextAlign.Center,
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(FsxSpacing.Md))
                Button(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onAction()
                    },
                    modifier = Modifier.defaultMinSize(minHeight = FsxSpacing.MinTouchTarget),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FsxColors.EmeraldAccent,
                        contentColor = FsxColors.Black,
                    ),
                    shape = FsxShapes.Pill,
                ) {
                    Text(actionLabel, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
fun FsxOfflineBanner(
    message: String = "Offline mode — local library and playlists remain fully playable.",
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = FsxColors.ElevatedSurface),
        shape = FsxShapes.Medium,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = FsxSpacing.Md, vertical = FsxSpacing.Sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.CloudOff,
                contentDescription = "Offline",
                tint = FsxColors.EmeraldAccent,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = FsxColors.TextSecondary,
                modifier = Modifier.padding(start = FsxSpacing.Sm),
            )
        }
    }
}

@Composable
fun FsxErrorCard(
    message: String,
    onRetry: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF34181C)),
        shape = FsxShapes.Medium,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = FsxSpacing.Md, vertical = FsxSpacing.Sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.ErrorOutline,
                contentDescription = "Error",
                tint = FsxColors.Error,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = FsxColors.TextPrimary,
                modifier = Modifier.weight(1f).padding(start = FsxSpacing.Sm),
            )
            if (onRetry != null) {
                TextButton(
                    onClick = onRetry,
                    modifier = Modifier.defaultMinSize(minHeight = FsxSpacing.MinTouchTarget),
                ) {
                    Text("Retry", color = FsxColors.EmeraldAccent)
                }
            }
            if (onDismiss != null) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minHeight = FsxSpacing.MinTouchTarget),
                ) {
                    Text("Dismiss", color = FsxColors.TextSecondary)
                }
            }
        }
    }
}

@Composable
fun FsxPermissionState(
    title: String,
    rationale: String,
    grantLabel: String = "Grant permission",
    onGrantClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FsxEmptyState(
        title = title,
        subtitle = rationale,
        icon = Icons.Filled.Lock,
        actionLabel = grantLabel,
        onAction = onGrantClick,
        modifier = modifier,
    )
}
