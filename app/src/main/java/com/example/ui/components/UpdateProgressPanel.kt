package com.example.ui.components

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.VigilThemeTokens
import com.example.util.GitHubUpdateChecker
import com.example.util.UpdateProgress
import com.example.util.UpdateStage

@Composable
fun UpdateProgressPanel(
    progress: UpdateProgress,
    fallbackApkUrl: String?,
    onRetryInstaller: () -> Unit,
    onRetryDownload: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (progress.stage == UpdateStage.IDLE) return

    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val semantic = VigilThemeTokens.colors

    // Auto-launch Android's update popup as soon as the user enables "Install unknown apps" and returns.
    DisposableEffect(lifecycleOwner, progress.stage) {
        if (progress.stage != UpdateStage.NEEDS_INSTALL_PERMISSION) {
            return@DisposableEffect onDispose {}
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
                    context.packageManager.canRequestPackageInstalls()
                if (allowed) {
                    onRetryInstaller()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val accent = when {
        progress.isError -> semantic.critical
        progress.stage == UpdateStage.NEEDS_INSTALL_PERMISSION ||
            progress.stage == UpdateStage.MANUAL_INSTALL_REQUIRED -> semantic.medium
        progress.stage == UpdateStage.OPENED_INSTALLER -> semantic.success
        else -> MaterialTheme.colorScheme.primary
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = progress.message,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = accent,
                    modifier = Modifier.weight(1f),
                )
                val pct = progress.progress
                if (pct != null && progress.stage == UpdateStage.DOWNLOADING) {
                    Text(
                        text = "${(pct * 100).toInt()}%",
                        style = MonoTimeStyle,
                        color = accent,
                    )
                }
            }

            if (progress.isBusy || progress.progress != null) {
                val pct = progress.progress
                if (pct != null) {
                    LinearProgressIndicator(
                        progress = { pct },
                        color = accent,
                        trackColor = accent.copy(alpha = 0.18f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                    )
                } else {
                    LinearProgressIndicator(
                        color = accent,
                        trackColor = accent.copy(alpha = 0.18f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                    )
                }
            }

            if (!progress.detail.isNullOrBlank()) {
                Text(
                    text = progress.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            when (progress.stage) {
                UpdateStage.NEEDS_INSTALL_PERMISSION -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { GitHubUpdateChecker.openUnknownSourcesSettings(context) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("Allow Permission", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onRetryInstaller,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("Re-open", maxLines = 1)
                        }
                    }
                }
                UpdateStage.MANUAL_INSTALL_REQUIRED -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                if (!GitHubUpdateChecker.openDownloadsApp(context)) {
                                    uriHandler.openUri(fallbackApkUrl ?: GitHubUpdateChecker.RELEASES_PAGE_URL)
                                }
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("Open Downloads", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                uriHandler.openUri(fallbackApkUrl ?: GitHubUpdateChecker.RELEASES_PAGE_URL)
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("Browser", maxLines = 1)
                        }
                    }
                }
                UpdateStage.OPENED_INSTALLER -> {
                    OutlinedButton(
                        onClick = onRetryInstaller,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text("Re-open Installer")
                    }
                }
                UpdateStage.FAILED -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = if (progress.canRetryInstallWithoutRedownload) onRetryInstaller else onRetryDownload,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text(if (progress.canRetryInstallWithoutRedownload) "Try Installer" else "Retry", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                uriHandler.openUri(fallbackApkUrl ?: GitHubUpdateChecker.RELEASES_PAGE_URL)
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("Browser", maxLines = 1)
                        }
                    }
                }
                else -> Unit
            }
        }
    }
}
