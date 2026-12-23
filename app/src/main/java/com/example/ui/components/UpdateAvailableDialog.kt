package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.BuildConfig
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.VigilThemeTokens
import com.example.util.GitHubReleaseInfo
import com.example.util.GitHubUpdateChecker
import com.example.util.UpdateProgress
import com.example.util.UpdateStage
import kotlinx.coroutines.launch

@Composable
fun UpdateAvailableDialog(
    release: GitHubReleaseInfo,
    autoStartDownload: Boolean,
    onRemindLater: () -> Unit,
    onNeverShowAgain: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val semantic = VigilThemeTokens.colors

    var progress by remember {
        mutableStateOf(UpdateProgress(stage = UpdateStage.IDLE, message = ""))
    }
    var autoStarted by remember { mutableStateOf(false) }

    val startUpdate: (Boolean) -> Unit = { forceRedownload ->
        val apkUrl = release.apkDownloadUrl
        if (apkUrl.isNullOrBlank()) {
            uriHandler.openUri(GitHubUpdateChecker.RELEASES_PAGE_URL)
            onDismiss()
        } else {
            scope.launch {
                GitHubUpdateChecker.downloadAndInstall(
                    context = context,
                    release = release,
                    forceRedownload = forceRedownload,
                ) { next ->
                    progress = next
                }
            }
        }
    }

    LaunchedEffect(autoStartDownload) {
        if (autoStartDownload && !autoStarted) {
            autoStarted = true
            startUpdate(false)
        }
    }

    Dialog(
        onDismissRequest = { if (!progress.isBusy) onRemindLater() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val badgeColor = if (release.isPrerelease) semantic.medium else semantic.success
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = badgeColor.copy(alpha = 0.14f),
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdate,
                            contentDescription = "Update available",
                            tint = badgeColor,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (release.isPrerelease) "UNSTABLE · TEST RELEASE" else "STABLE RELEASE",
                            style = MonoTimeStyle,
                            color = badgeColor,
                        )
                        Text(
                            text = release.displayLabel,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                Text(
                    text = "Installed: v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (release.isPrerelease) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = semantic.medium.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, semantic.medium.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "This is an unstable test build. It may be incomplete or might not work properly.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 200.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "What's New",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = release.releaseNotes.trim()
                                .ifBlank { "Bug fixes, stability improvements, and updates." },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                UpdateProgressPanel(
                    progress = progress,
                    fallbackApkUrl = release.apkDownloadUrl,
                    onRetryInstaller = { startUpdate(false) },
                    onRetryDownload = { startUpdate(true) },
                )

                if (progress.stage == UpdateStage.IDLE || progress.isBusy) {
                    Button(
                        onClick = { startUpdate(false) },
                        enabled = !progress.isBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("update_dialog_install_button"),
                    ) {
                        if (progress.isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                when (progress.stage) {
                                    UpdateStage.CONNECTING -> "Connecting..."
                                    UpdateStage.VERIFYING -> "Verifying..."
                                    UpdateStage.SAVING -> "Saving..."
                                    else -> "Downloading..."
                                }
                            )
                        } else {
                            Text(if (release.apkDownloadUrl.isNullOrBlank()) "Open Releases Page" else "Update Now")
                        }
                    }
                }

                Spacer(modifier = Modifier.height(0.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = onNeverShowAgain,
                        enabled = !progress.isBusy,
                        modifier = Modifier.testTag("update_dialog_never_button"),
                    ) {
                        Text(
                            text = "Never show again",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(
                        onClick = onRemindLater,
                        enabled = !progress.isBusy,
                        modifier = Modifier.testTag("update_dialog_later_button"),
                    ) {
                        Text(
                            text = "Remind later",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
