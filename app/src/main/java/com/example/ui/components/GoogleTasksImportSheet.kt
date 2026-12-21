package com.example.ui.components

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.importdata.GoogleTasksImporter
import com.example.data.importdata.ImportedGoogleTaskDraft
import com.example.data.local.DeliveryMode
import com.example.data.local.TaskPriority
import com.example.data.local.TaskWithDetails
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.VigilThemeTokens
import com.example.util.TimeFormatters
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Serverless Google Tasks importer & priority triage sheet.
 *
 * Step 1: Connect directly on-device via Google Play Services AuthorizationClient (OAuth 2.0)
 * OR import a zero-setup Google Takeout `Tasks.json` file.
 * Step 2: Review every discovered task, assign Vigil Priority (`Critical` / `High` / `Medium` / `Low`)
 * and Alert Delivery (`Alarm` / `Pinned` / `Gentle`) per task or in bulk, then import straight into
 * Vigil's database with alarms scheduled and widgets refreshed.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GoogleTasksImportSheet(
    existingTasks: List<TaskWithDetails>,
    onConfirmImport: (List<ImportedGoogleTaskDraft>) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val scope = rememberCoroutineScope()
    val semantic = VigilThemeTokens.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var drafts by remember { mutableStateOf<List<ImportedGoogleTaskDraft>>(emptyList()) }
    var sourceLabel by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var showCloudSetupHelp by remember { mutableStateOf(false) }
    var copiedLabel by remember { mutableStateOf<String?>(null) }

    fun fetchWithToken(token: String) {
        isLoading = true
        errorMessage = null
        scope.launch {
            val result = GoogleTasksImporter.fetchViaAccessToken(token, existingTasks)
            isLoading = false
            result.onSuccess { fetched ->
                if (fetched.isEmpty()) {
                    errorMessage = "Connected! No active (incomplete) Google Tasks were found."
                } else {
                    drafts = fetched
                    sourceLabel = "Google Tasks OAuth"
                }
            }.onFailure { err ->
                errorMessage = err.localizedMessage ?: "Failed to fetch tasks from Google Tasks API."
            }
        }
    }

    val authIntentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK && res.data != null) {
            try {
                val authResult = Identity.getAuthorizationClient(context)
                    .getAuthorizationResultFromIntent(res.data)
                val token = authResult.accessToken
                if (!token.isNullOrBlank()) {
                    fetchWithToken(token)
                } else {
                    isLoading = false
                    errorMessage = "Google did not return an access token. Please try again."
                }
            } catch (e: ApiException) {
                isLoading = false
                errorMessage = formatOAuthError(e)
                showCloudSetupHelp = true
            } catch (e: Exception) {
                isLoading = false
                errorMessage = e.localizedMessage ?: "Authorization failed."
            }
        } else {
            isLoading = false
            errorMessage = "Google sign-in canceled."
        }
    }

    val takeoutLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        isLoading = true
        errorMessage = null
        scope.launch {
            val raw = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
            }
            if (raw.isNullOrBlank()) {
                isLoading = false
                errorMessage = "Could not read the selected file."
                return@launch
            }
            val parsed = withContext(Dispatchers.Default) {
                GoogleTasksImporter.parseTakeoutJson(raw, existingTasks)
            }
            isLoading = false
            parsed.onSuccess { items ->
                if (items.isEmpty()) {
                    errorMessage = "No active (incomplete) tasks found in that Takeout file."
                } else {
                    drafts = items
                    sourceLabel = "Google Takeout JSON"
                }
            }.onFailure { err ->
                errorMessage = err.localizedMessage ?: "Invalid Google Tasks JSON format."
            }
        }
    }

    fun startOAuthFlow() {
        val hostActivity = activity
        if (hostActivity == null) {
            errorMessage = "Unable to open Google authorization prompt from this screen."
            return
        }
        isLoading = true
        errorMessage = null
        val authRequest = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(GoogleTasksImporter.TASKS_READONLY_SCOPE)))
            .build()

        Identity.getAuthorizationClient(hostActivity)
            .authorize(authRequest)
            .addOnSuccessListener { result ->
                if (result.hasResolution()) {
                    val pi = result.pendingIntent
                    if (pi != null) {
                        runCatching {
                            authIntentLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                        }.onFailure { err ->
                            isLoading = false
                            errorMessage = err.localizedMessage ?: "Could not launch Google sign-in."
                            showCloudSetupHelp = true
                        }
                    } else {
                        isLoading = false
                        errorMessage = "Missing authorization prompt."
                    }
                } else {
                    val token = result.accessToken
                    if (!token.isNullOrBlank()) {
                        fetchWithToken(token)
                    } else {
                        isLoading = false
                        errorMessage = "No access token returned."
                    }
                }
            }
            .addOnFailureListener { err ->
                isLoading = false
                errorMessage = if (err is ApiException) formatOAuthError(err) else {
                    err.localizedMessage ?: "Google Tasks authorization failed."
                }
                showCloudSetupHelp = true
            }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.CloudDownload,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column {
                        Text(
                            text = if (drafts.isEmpty()) "Import Google Tasks" else "Assign Priorities",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            text = sourceLabel ?: "100% on-device · no backend server",
                            style = MonoTimeStyle,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
                IconButton(onClick = onDismiss, modifier = Modifier.testTag("google_import_close")) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close importer")
                }
            }

            if (drafts.isEmpty()) {
                // Phase 1: Connect / Choose source
                Text(
                    text = "Pull your Google Tasks directly onto your phone, then assign Vigil priorities (Critical/High/Medium/Low), full-screen alarms, and pre-reminders before saving.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Button(
                    onClick = { startOAuthFlow() },
                    enabled = !isLoading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("google_tasks_oauth_button"),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Connecting to Google...")
                    } else {
                        Icon(Icons.Rounded.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Connect Google Tasks (OAuth)")
                    }
                }

                OutlinedButton(
                    onClick = { takeoutLauncher.launch(arrayOf("application/json", "*/*")) },
                    enabled = !isLoading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("google_tasks_takeout_button"),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Import Takeout Tasks.json (No Setup)")
                }

                AnimatedVisibility(visible = errorMessage != null) {
                    Surface(
                        color = semantic.critical.copy(alpha = 0.1f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, semantic.critical.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(
                                Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = semantic.critical,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }

                // Expandable one-time Google Cloud Console instructions for personal OAuth
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Surface(
                            onClick = { showCloudSetupHelp = !showCloudSetupHelp },
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("google_cloud_setup_toggle"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.Info,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        "One-Time OAuth Setup (Free, No Server)",
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                }
                                Icon(
                                    if (showCloudSetupHelp) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = if (showCloudSetupHelp) "Collapse setup instructions" else "Expand setup instructions",
                                )
                            }
                        }

                        AnimatedVisibility(visible = showCloudSetupHelp) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "1. Open Google Cloud Console → create/select a project → enable \"Google Tasks API\".\n" +
                                        "2. Configure OAuth Consent Screen (External, Testing) and add your Gmail as a test user.\n" +
                                        "3. Create an Android OAuth 2.0 Client ID using these exact values:",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )

                                CopyValueRow(
                                    label = "Package name",
                                    value = GoogleTasksImporter.PACKAGE_NAME,
                                    onCopy = {
                                        copyToClipboard(context, "Package name", GoogleTasksImporter.PACKAGE_NAME)
                                        copiedLabel = "Copied package name"
                                    },
                                )
                                CopyValueRow(
                                    label = "SHA-1 fingerprint",
                                    value = GoogleTasksImporter.DEBUG_SHA1,
                                    onCopy = {
                                        copyToClipboard(context, "SHA-1", GoogleTasksImporter.DEBUG_SHA1)
                                        copiedLabel = "Copied SHA-1"
                                    },
                                )
                                if (copiedLabel != null) {
                                    Text(
                                        text = copiedLabel.orEmpty(),
                                        style = MonoTimeStyle,
                                        color = semantic.success,
                                    )
                                }
                                Text(
                                    text = "No time right now? Export Google Tasks from takeout.google.com and tap \"Import Takeout Tasks.json\" above — works immediately.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            } else {
                // Phase 2: Review & Prioritize Queue
                val listCount = remember(drafts) { drafts.map { it.listName }.distinct().size }
                val selectedCount = remember(drafts) { drafts.count { it.selected } }
                val allSelected = selectedCount == drafts.size

                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "${drafts.size} tasks · $listCount list${if (listCount == 1) "" else "s"}",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(
                                    onClick = {
                                        drafts = drafts.map { GoogleTasksImporter.autoAssignPriority(it) }
                                    },
                                ) {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Auto")
                                }
                                TextButton(
                                    onClick = {
                                        val next = !allSelected
                                        drafts = drafts.map { it.copy(selected = next) }
                                    },
                                ) {
                                    Text(if (allSelected) "None" else "All")
                                }
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "Bulk set selected:",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.align(Alignment.CenterVertically),
                            )
                            listOf(TaskPriority.CRITICAL, TaskPriority.HIGH, TaskPriority.MEDIUM, TaskPriority.LOW).forEach { prio ->
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        drafts = drafts.map { d ->
                                            if (d.selected) GoogleTasksImporter.applyPriorityPreset(d, prio) else d
                                        }
                                    },
                                    label = { Text(prio.label) },
                                )
                            }
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 2.dp),
                ) {
                    itemsIndexed(
                        items = drafts,
                        key = { idx, d -> "${d.googleId}_$idx" },
                    ) { index, draft ->
                        ImportTaskDraftCard(
                            draft = draft,
                            onUpdate = { updated ->
                                drafts = drafts.toMutableList().also { it[index] = updated }
                            },
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            drafts = emptyList()
                            sourceLabel = null
                            errorMessage = null
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.heightIn(min = 50.dp),
                    ) {
                        Text("Back")
                    }
                    Button(
                        onClick = {
                            onConfirmImport(drafts)
                            onDismiss()
                        },
                        enabled = selectedCount > 0,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 50.dp)
                            .testTag("google_tasks_confirm_import"),
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Import $selectedCount Task${if (selectedCount == 1) "" else "s"}")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ImportTaskDraftCard(
    draft: ImportedGoogleTaskDraft,
    onUpdate: (ImportedGoogleTaskDraft) -> Unit,
) {
    val semantic = VigilThemeTokens.colors
    val accent = when (draft.priority) {
        TaskPriority.CRITICAL -> semantic.critical
        TaskPriority.HIGH -> semantic.high
        TaskPriority.MEDIUM -> semantic.medium
        TaskPriority.LOW -> semantic.low
    }

    Surface(
        color = if (draft.selected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            width = if (draft.selected) 1.2.dp else 1.dp,
            color = if (draft.selected) accent.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Checkbox(
                    checked = draft.selected,
                    onCheckedChange = { checked -> onUpdate(draft.copy(selected = checked)) },
                )
                Column(modifier = Modifier.weight(1f).padding(top = 6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = draft.listName.uppercase(),
                            style = MonoTimeStyle,
                            color = MaterialTheme.colorScheme.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (draft.isDuplicate) {
                            Surface(
                                color = semantic.medium.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(6.dp),
                            ) {
                                Text(
                                    text = "Exists",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = semantic.medium,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    Text(
                        text = draft.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (draft.selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (draft.dueTimeMillis != null || draft.subtasks.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (draft.dueTimeMillis != null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.Schedule,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Text(
                                        text = TimeFormatters.formatDueSummary(draft.dueTimeMillis, draft.hasExactTime),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            if (draft.subtasks.isNotEmpty()) {
                                Text(
                                    text = "${draft.subtasks.size} subtask${if (draft.subtasks.size == 1) "" else "s"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            if (draft.selected) {
                // Priority selector row
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TaskPriority.entries.forEach { prio ->
                        val pColor = when (prio) {
                            TaskPriority.CRITICAL -> semantic.critical
                            TaskPriority.HIGH -> semantic.high
                            TaskPriority.MEDIUM -> semantic.medium
                            TaskPriority.LOW -> semantic.low
                        }
                        val selected = draft.priority == prio
                        FilterChip(
                            selected = selected,
                            onClick = { onUpdate(GoogleTasksImporter.applyPriorityPreset(draft, prio)) },
                            label = { Text(prio.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = pColor.copy(alpha = 0.16f),
                                selectedLabelColor = pColor,
                            ),
                        )
                    }
                }

                // Alert delivery selector row
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    DeliveryMode.entries.forEach { mode ->
                        val shortLabel = when (mode) {
                            DeliveryMode.FULL_SCREEN_ALARM -> "Alarm"
                            DeliveryMode.PERSISTENT -> "Pinned"
                            DeliveryMode.STANDARD -> "Gentle"
                        }
                        FilterChip(
                            selected = draft.deliveryMode == mode,
                            onClick = { onUpdate(draft.copy(deliveryMode = mode)) },
                            label = { Text(shortLabel) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CopyValueRow(
    label: String,
    value: String,
    onCopy: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    value,
                    style = MonoTimeStyle,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onCopy) {
                Icon(
                    Icons.Rounded.ContentCopy,
                    contentDescription = "Copy $label",
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

private fun formatOAuthError(e: ApiException): String = when (e.statusCode) {
    10 -> "OAuth client isn't registered for this app signature yet (error 10). Follow the 3-step setup below or import Takeout Tasks.json right away."
    12500, 12501 -> "Google sign-in was declined or couldn't complete (code ${e.statusCode})."
    else -> e.localizedMessage ?: "Google Play Services error (code ${e.statusCode})."
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
