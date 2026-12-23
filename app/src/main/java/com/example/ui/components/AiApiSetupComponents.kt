package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.ai.AiProvider
import com.example.ai.CompatiblePreset
import com.example.ai.GEMINI_AI_STUDIO_KEY_URL
import com.example.ai.GeminiApiKeyStore
import com.example.ai.VigilAssistantEngine
import com.example.ai.formatAssistantError
import com.example.ui.theme.MonoTimeStyle
import com.example.ui.theme.VigilThemeTokens
import kotlinx.coroutines.launch

/**
 * Reusable step-by-step tutorial explaining how to obtain a free Gemini API key
 * or connect an OpenAI-compatible provider (OpenRouter, Groq, OpenAI, or self-hosted).
 */
@Composable
fun AiApiTutorialSection(
    provider: AiProvider,
    initiallyExpanded: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current
    var expanded by remember(provider) { mutableStateOf(initiallyExpanded) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.MenuBook,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = if (provider == AiProvider.GEMINI) {
                        "How to get a free Gemini API key"
                    } else {
                        "How to connect a compatible API"
                    },
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse tutorial" else "Expand tutorial",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (provider == AiProvider.GEMINI) {
                        TutorialStepRow(
                            number = "1",
                            text = "Tap the button below to open Google AI Studio (you may need a VPN if Google is blocked in your region).",
                        )
                        TutorialStepRow(
                            number = "2",
                            text = "Sign in with any Google account and tap \"Create API key\".",
                        )
                        TutorialStepRow(
                            number = "3",
                            text = "Copy the key (starts with \"AIza...\"). Google offers a generous free tier with no credit card required.",
                        )
                        TutorialStepRow(
                            number = "4",
                            text = "Paste it into the box below and tap Save & Activate. Supports text, screenshots & voice notes.",
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        OutlinedButton(
                            onClick = { uriHandler.openUri(GEMINI_AI_STUDIO_KEY_URL) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("ai_tutorial_open_aistudio_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open Google AI Studio")
                        }
                    } else {
                        TutorialStepRow(
                            number = "1",
                            text = "Pick a preset below (OpenRouter, Groq, or OpenAI) or choose Custom for DeepSeek, Ollama, LM Studio, or any OpenAI-compatible server.",
                        )
                        TutorialStepRow(
                            number = "2",
                            text = "Create an API key on that provider's dashboard (OpenRouter and Groq both offer free tiers).",
                        )
                        TutorialStepRow(
                            number = "3",
                            text = "Confirm the Base URL (ending in /v1) and Model ID, then paste your key and tap Save & Activate.",
                        )
                        TutorialStepRow(
                            number = "4",
                            text = "Tip: Text & screenshots work on vision-capable models. In-app voice notes require Gemini — you can always use your keyboard's mic button too.",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TutorialStepRow(number: String, text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(22.dp),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = number,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * Shared provider + API key setup form used inside both Settings → Vigil AI & API Key
 * and the first-run Vigil AI sheet.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiApiKeySetupForm(
    showTutorial: Boolean = true,
    tutorialInitiallyExpanded: Boolean = true,
    tagPrefix: String = "ai_setup",
    onConfigSaved: () -> Unit = {},
    onConfigCleared: () -> Unit = {},
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val semantic = VigilThemeTokens.colors

    var provider by remember { mutableStateOf(GeminiApiKeyStore.getProvider(context)) }
    var customBaseUrl by remember { mutableStateOf(GeminiApiKeyStore.getCustomBaseUrl(context)) }
    var customModel by remember { mutableStateOf(GeminiApiKeyStore.getCustomModel(context)) }
    var savedPreview by remember { mutableStateOf(GeminiApiKeyStore.maskedPreview(context)) }
    var keyDraft by remember { mutableStateOf("") }
    var showKeyText by remember { mutableStateOf(false) }
    var selectedPreset by remember {
        mutableStateOf(
            CompatiblePreset.entries.firstOrNull {
                it.baseUrl.isNotEmpty() && it.baseUrl.equals(customBaseUrl, ignoreCase = true)
            } ?: if (customBaseUrl.isBlank()) CompatiblePreset.OPENROUTER else CompatiblePreset.CUSTOM
        )
    }

    var isTesting by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var statusIsError by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Saved status badge
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (savedPreview != null) {
                semantic.success.copy(alpha = 0.14f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHighest
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = if (savedPreview != null) Icons.Rounded.CheckCircle else Icons.Rounded.Key,
                    contentDescription = null,
                    tint = if (savedPreview != null) semantic.success else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = if (savedPreview != null) {
                        "${GeminiApiKeyStore.getProvider(context).shortLabel} · Key saved ($savedPreview)"
                    } else {
                        "No API key configured yet"
                    },
                    style = MonoTimeStyle,
                    color = if (savedPreview != null) semantic.success else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Provider selector
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            AiProvider.entries.forEach { entry ->
                FilterChip(
                    selected = provider == entry,
                    onClick = {
                        provider = entry
                        statusMessage = null
                        if (entry == AiProvider.OPENAI_COMPATIBLE && customBaseUrl.isBlank()) {
                            selectedPreset = CompatiblePreset.OPENROUTER
                            customBaseUrl = CompatiblePreset.OPENROUTER.baseUrl
                            customModel = CompatiblePreset.OPENROUTER.defaultModel
                        }
                    },
                    label = { Text(entry.shortLabel) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("${tagPrefix}_provider_${entry.name.lowercase()}"),
                )
            }
        }

        if (showTutorial) {
            AiApiTutorialSection(
                provider = provider,
                initiallyExpanded = tutorialInitiallyExpanded,
            )
        }

        // OpenAI-compatible presets & endpoint fields
        if (provider == AiProvider.OPENAI_COMPATIBLE) {
            Text(
                text = "Quick presets",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                CompatiblePreset.entries.forEach { preset ->
                    FilterChip(
                        selected = selectedPreset == preset,
                        onClick = {
                            selectedPreset = preset
                            if (preset != CompatiblePreset.CUSTOM) {
                                customBaseUrl = preset.baseUrl
                                customModel = preset.defaultModel
                            }
                            statusMessage = null
                        },
                        label = { Text(preset.label) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("${tagPrefix}_preset_${preset.name.lowercase()}"),
                    )
                }
            }

            if (selectedPreset.keyUrl.isNotBlank()) {
                OutlinedButton(
                    onClick = { uriHandler.openUri(selectedPreset.keyUrl) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("${tagPrefix}_open_preset_keys"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Get ${selectedPreset.label} API Key")
                }
            }

            OutlinedTextField(
                value = customBaseUrl,
                onValueChange = {
                    customBaseUrl = it
                    statusMessage = null
                },
                label = { Text("API Base URL") },
                placeholder = { Text("https://openrouter.ai/api/v1") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("${tagPrefix}_base_url_input"),
            )

            OutlinedTextField(
                value = customModel,
                onValueChange = {
                    customModel = it
                    statusMessage = null
                },
                label = { Text("Model ID") },
                placeholder = { Text("gpt-4o-mini or llama-3.3-70b-versatile") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("${tagPrefix}_model_input"),
            )
        }

        // Masked API key field
        OutlinedTextField(
            value = keyDraft,
            onValueChange = {
                keyDraft = it
                statusMessage = null
            },
            label = {
                Text(
                    if (provider == AiProvider.GEMINI) "Gemini API Key" else "API Key",
                )
            },
            placeholder = {
                Text(
                    if (savedPreview != null) "Paste new key to replace ($savedPreview)"
                    else if (provider == AiProvider.GEMINI) "AIza..."
                    else "sk-...",
                )
            },
            singleLine = true,
            visualTransformation = if (showKeyText) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { showKeyText = !showKeyText }) {
                    Icon(
                        imageVector = if (showKeyText) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (showKeyText) "Hide API key" else "Show API key",
                    )
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("${tagPrefix}_key_input"),
        )

        statusMessage?.let { msg ->
            Text(
                text = msg,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (statusIsError) MaterialTheme.colorScheme.error else semantic.success,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = {
                    val keyToSave = keyDraft.ifBlank { GeminiApiKeyStore.getKey(context).orEmpty() }
                    GeminiApiKeyStore.saveConfig(
                        context = context,
                        provider = provider,
                        rawKey = keyToSave,
                        customBaseUrl = customBaseUrl,
                        customModel = customModel,
                    ).onSuccess { preview ->
                        savedPreview = preview
                        keyDraft = ""
                        showKeyText = false
                        statusIsError = false
                        statusMessage = "Saved! Vigil AI is ready using ${provider.shortLabel}."
                        onConfigSaved()
                    }.onFailure { err ->
                        statusIsError = true
                        statusMessage = err.message ?: "Couldn't save API key."
                    }
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("${tagPrefix}_save_button"),
            ) {
                Text("Save & Activate", maxLines = 1)
            }

            OutlinedButton(
                onClick = {
                    val keyToTest = keyDraft.ifBlank { GeminiApiKeyStore.getKey(context).orEmpty() }
                    if (keyToTest.isBlank()) {
                        statusIsError = true
                        statusMessage = "Paste an API key first to test."
                        return@OutlinedButton
                    }
                    isTesting = true
                    statusMessage = null
                    scope.launch {
                        val engine = VigilAssistantEngine(context)
                        val result = engine.testConnection(
                            provider = provider,
                            rawKey = keyToTest,
                            customBaseUrl = customBaseUrl,
                            customModel = customModel,
                        )
                        isTesting = false
                        result.onSuccess { okMsg ->
                            statusIsError = false
                            statusMessage = okMsg
                        }.onFailure { err ->
                            statusIsError = true
                            statusMessage = if (err is Exception) {
                                formatAssistantError(err, err.message ?: "Connection test failed.")
                            } else {
                                err.message ?: "Connection test failed."
                            }
                        }
                    }
                },
                enabled = !isTesting,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("${tagPrefix}_test_button"),
            ) {
                if (isTesting) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Testing…", maxLines = 1)
                } else {
                    Text("Test Key", maxLines = 1)
                }
            }
        }

        if (savedPreview != null) {
            TextButton(
                onClick = {
                    GeminiApiKeyStore.clearKey(context)
                    savedPreview = null
                    keyDraft = ""
                    statusIsError = false
                    statusMessage = "API key removed from this device."
                    onConfigCleared()
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("${tagPrefix}_remove_button"),
            ) {
                Text(
                    text = "Remove Saved Key",
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

        Text(
            text = "Encrypted on this device using Android Keystore. Never backed up, shared, or included in Diagnostic Logs.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
