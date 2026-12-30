package com.example.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

const val GEMINI_AI_STUDIO_KEY_URL = "https://aistudio.google.com/apikey"
const val TAVILY_KEY_URL = "https://app.tavily.com/home"

enum class AiProvider(val label: String, val shortLabel: String) {
    GEMINI("Google Gemini (Recommended)", "Gemini"),
    OPENAI_COMPATIBLE("OpenAI-Compatible API", "Compatible API");

    companion object {
        fun fromName(raw: String?): AiProvider =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: GEMINI
    }
}

enum class CompatiblePreset(
    val label: String,
    val baseUrl: String,
    val defaultModel: String,
    val keyUrl: String,
) {
    OPENROUTER(
        label = "OpenRouter",
        baseUrl = "https://openrouter.ai/api/v1",
        defaultModel = "google/gemini-2.5-flash",
        keyUrl = "https://openrouter.ai/keys",
    ),
    GROQ(
        label = "Groq",
        baseUrl = "https://api.groq.com/openai/v1",
        defaultModel = "llama-3.3-70b-versatile",
        keyUrl = "https://console.groq.com/keys",
    ),
    OPENAI(
        label = "OpenAI",
        baseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4o-mini",
        keyUrl = "https://platform.openai.com/api-keys",
    ),
    CUSTOM(
        label = "Custom",
        baseUrl = "",
        defaultModel = "",
        keyUrl = "",
    ),
}

/**
 * Local-only encrypted storage for the user's personal AI API key (BYOK),
 * active provider settings (Gemini or OpenAI-compatible), and AI button dismissal preference.
 *
 * - API key is encrypted with an AES-256-GCM key held inside the Android Keystore.
 * - Stored in MODE_PRIVATE SharedPreferences excluded from Auto Backup & device transfer.
 * - Never logged, transmitted to any third party, or included in Diagnostic Logs.
 */
object GeminiApiKeyStore {
    private const val PREFS_NAME = "vigil_gemini_key_store"
    private const val KEY_CIPHERTEXT = "enc_api_key"
    private const val KEY_IV = "enc_api_key_iv"
    private const val KEY_PREFERRED_MODEL = "preferred_gemini_model"
    private const val KEY_PROVIDER = "ai_provider"
    private const val KEY_CUSTOM_BASE_URL = "custom_base_url"
    private const val KEY_CUSTOM_MODEL = "custom_model"
    private const val KEY_AI_BUTTON_DISMISSED = "ai_button_dismissed"
    private const val KEY_TAVILY_CIPHERTEXT = "enc_tavily_key"
    private const val KEY_TAVILY_IV = "enc_tavily_key_iv"
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "vigil_gemini_byok_aes"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128

    private val _hasKeyFlow = MutableStateFlow(false)
    val hasKeyFlow: StateFlow<Boolean> = _hasKeyFlow.asStateFlow()

    private val _hasTavilyKeyFlow = MutableStateFlow(false)
    val hasTavilyKeyFlow: StateFlow<Boolean> = _hasTavilyKeyFlow.asStateFlow()

    private val _providerFlow = MutableStateFlow(AiProvider.GEMINI)
    val providerFlow: StateFlow<AiProvider> = _providerFlow.asStateFlow()

    private val _aiButtonDismissedFlow = MutableStateFlow(false)
    val aiButtonDismissedFlow: StateFlow<Boolean> = _aiButtonDismissedFlow.asStateFlow()

    @Volatile
    private var stateInitialized = false

    private fun ensureStateLoaded(context: Context) {
        if (!stateInitialized) {
            val appCtx = context.applicationContext
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            _providerFlow.value = AiProvider.fromName(prefs.getString(KEY_PROVIDER, null))
            _aiButtonDismissedFlow.value = prefs.getBoolean(KEY_AI_BUTTON_DISMISSED, false)
            _hasKeyFlow.value = readDecryptedKey(appCtx) != null
            _hasTavilyKeyFlow.value = readEncryptedPref(appCtx, KEY_TAVILY_CIPHERTEXT, KEY_TAVILY_IV) != null
            stateInitialized = true
        }
    }

    fun observeHasKey(context: Context): StateFlow<Boolean> {
        ensureStateLoaded(context)
        return hasKeyFlow
    }

    fun observeProvider(context: Context): StateFlow<AiProvider> {
        ensureStateLoaded(context)
        return providerFlow
    }

    fun observeAiButtonDismissed(context: Context): StateFlow<Boolean> {
        ensureStateLoaded(context)
        return aiButtonDismissedFlow
    }

    fun observeHasTavilyKey(context: Context): StateFlow<Boolean> {
        ensureStateLoaded(context)
        return hasTavilyKeyFlow
    }

    fun isAiButtonDismissed(context: Context): Boolean {
        ensureStateLoaded(context)
        return _aiButtonDismissedFlow.value
    }

    fun setAiButtonDismissed(context: Context, dismissed: Boolean) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(KEY_AI_BUTTON_DISMISSED, dismissed).commit()
        _aiButtonDismissedFlow.value = dismissed
        stateInitialized = true
    }

    fun getProvider(context: Context): AiProvider {
        ensureStateLoaded(context)
        return _providerFlow.value
    }

    fun getCustomBaseUrl(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_CUSTOM_BASE_URL, "")?.trim().orEmpty()
    }

    fun getCustomModel(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_CUSTOM_MODEL, "")?.trim().orEmpty()
    }

    fun hasKey(context: Context): Boolean {
        ensureStateLoaded(context)
        return getKey(context) != null
    }

    fun getKey(context: Context): String? {
        val key = readDecryptedKey(context.applicationContext)
        _hasKeyFlow.value = key != null
        stateInitialized = true
        return key
    }

    /** Returns a safe masked preview like `••••-Ab12` for UI display only. */
    fun maskedPreview(context: Context): String? {
        val key = getKey(context) ?: return null
        return if (key.length > 6) "••••-${key.takeLast(4)}" else "••••"
    }

    /**
     * Validates and encrypts the user's API key + provider settings on-device.
     * Automatically restores the AI floating button if it was previously dismissed.
     */
    fun saveConfig(
        context: Context,
        provider: AiProvider,
        rawKey: String,
        customBaseUrl: String = "",
        customModel: String = "",
    ): Result<String> {
        val cleanedKey = rawKey.trim()
        val cleanedUrl = customBaseUrl.trim().trimEnd('/')
        val cleanedModel = customModel.trim()

        if (provider == AiProvider.OPENAI_COMPATIBLE) {
            if (cleanedUrl.isEmpty()) {
                return Result.failure(IllegalArgumentException("Please enter the API Base URL (e.g., https://openrouter.ai/api/v1)."))
            }
            if (!isAllowedEndpointUrl(cleanedUrl)) {
                return Result.failure(IllegalArgumentException("Base URL must start with https:// (or http:// for local Wi-Fi/localhost servers)."))
            }
            if (cleanedModel.isEmpty()) {
                return Result.failure(IllegalArgumentException("Please enter a model name (e.g., gpt-4o-mini or llama-3.3-70b-versatile)."))
            }
        }

        if (cleanedKey.isEmpty()) {
            return Result.failure(IllegalArgumentException("Please paste your API key."))
        }
        if (cleanedKey.any { it.isWhitespace() }) {
            return Result.failure(IllegalArgumentException("API key cannot contain spaces or line breaks."))
        }
        if (provider == AiProvider.GEMINI && cleanedKey.length < 20) {
            return Result.failure(IllegalArgumentException("That looks too short to be a Gemini API key."))
        }

        return runCatching {
            val secretKey = getOrCreateSecretKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(cleanedKey.toByteArray(StandardCharsets.UTF_8))

            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit()
                .putString(KEY_PROVIDER, provider.name)
                .putString(KEY_CUSTOM_BASE_URL, cleanedUrl)
                .putString(KEY_CUSTOM_MODEL, cleanedModel)
                .putString(KEY_CIPHERTEXT, Base64.encodeToString(ciphertext, Base64.NO_WRAP))
                .putString(KEY_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
                .remove(KEY_PREFERRED_MODEL)
                // Saving an API key in Settings always brings the AI button back if dismissed
                .putBoolean(KEY_AI_BUTTON_DISMISSED, false)
                .commit()

            clearUnavailableGeminiModelCache()
            _providerFlow.value = provider
            _hasKeyFlow.value = true
            _aiButtonDismissedFlow.value = false
            stateInitialized = true
            if (cleanedKey.length > 6) "••••-${cleanedKey.takeLast(4)}" else "••••"
        }
    }

    /** Convenience wrapper for saving a Gemini key directly. */
    fun saveKey(context: Context, rawKey: String): Result<String> =
        saveConfig(context, AiProvider.GEMINI, rawKey)

    fun clearKey(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .remove(KEY_CIPHERTEXT)
            .remove(KEY_IV)
            .remove(KEY_PREFERRED_MODEL)
            .commit()
        clearUnavailableGeminiModelCache()
        _hasKeyFlow.value = false
        stateInitialized = true
    }

    fun getPreferredModel(context: Context): String? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_PREFERRED_MODEL, null)?.takeIf { it.isNotBlank() }
    }

    fun savePreferredModel(context: Context, modelId: String?) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        if (modelId.isNullOrBlank()) {
            editor.remove(KEY_PREFERRED_MODEL)
        } else {
            editor.putString(KEY_PREFERRED_MODEL, modelId.trim())
        }
        editor.apply()
    }

    fun isAllowedEndpointUrl(url: String): Boolean {
        val lower = url.lowercase()
        if (lower.startsWith("https://")) return true
        if (lower.startsWith("http://")) {
            val host = lower.removePrefix("http://").substringBefore("/").substringBefore(":")
            return host == "localhost" ||
                host == "127.0.0.1" ||
                host.startsWith("10.") ||
                host.startsWith("192.168.") ||
                host.startsWith("172.")
        }
        return false
    }

    fun getTavilyKey(context: Context): String? {
        val key = readEncryptedPref(context.applicationContext, KEY_TAVILY_CIPHERTEXT, KEY_TAVILY_IV)
        _hasTavilyKeyFlow.value = key != null
        return key
    }

    fun maskedTavilyPreview(context: Context): String? {
        val key = getTavilyKey(context) ?: return null
        return if (key.length > 6) "••••-${key.takeLast(4)}" else "••••"
    }

    fun saveTavilyKey(context: Context, rawKey: String): Result<String> {
        val cleaned = rawKey.trim()
        if (cleaned.isEmpty()) {
            return Result.failure(IllegalArgumentException("Paste your Tavily API key first."))
        }
        if (cleaned.any { it.isWhitespace() }) {
            return Result.failure(IllegalArgumentException("API key cannot contain spaces or line breaks."))
        }
        if (cleaned.length < 12) {
            return Result.failure(IllegalArgumentException("That looks too short to be a Tavily API key."))
        }
        return runCatching {
            val secretKey = getOrCreateSecretKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(cleaned.toByteArray(StandardCharsets.UTF_8))
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit()
                .putString(KEY_TAVILY_CIPHERTEXT, Base64.encodeToString(ciphertext, Base64.NO_WRAP))
                .putString(KEY_TAVILY_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
                .commit()
            _hasTavilyKeyFlow.value = true
            if (cleaned.length > 6) "••••-${cleaned.takeLast(4)}" else "••••"
        }
    }

    fun clearTavilyKey(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .remove(KEY_TAVILY_CIPHERTEXT)
            .remove(KEY_TAVILY_IV)
            .commit()
        _hasTavilyKeyFlow.value = false
    }

    private fun readDecryptedKey(appContext: Context): String? =
        readEncryptedPref(appContext, KEY_CIPHERTEXT, KEY_IV)

    private fun readEncryptedPref(appContext: Context, cipherKey: String, ivKey: String): String? {
        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val cipherB64 = prefs.getString(cipherKey, null) ?: return null
        val ivB64 = prefs.getString(ivKey, null) ?: return null
        return runCatching {
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            val secretKey = keyStore.getKey(KEY_ALIAS, null) as? SecretKey ?: return null
            val iv = Base64.decode(ivB64, Base64.NO_WRAP)
            val ciphertext = Base64.decode(cipherB64, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
                .trim()
                .takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }
}

/** Exception carrying an HTTP status code from the AI REST API. */
class GeminiApiException(
    val statusCode: Int,
    override val message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/**
 * Formats AI REST errors into concise, plain-language messages without ever exposing API keys.
 */
fun formatAssistantError(error: Exception, fallback: String): String {
    val msg = error.message.orEmpty()
    val lower = msg.lowercase()

    if (error is GeminiApiException) {
        return when (error.statusCode) {
            400 -> if ("api key" in lower || "api_key_invalid" in lower || ("invalid" in lower && "key" in lower)) {
                "Your API key looks invalid. Double-check it in Settings → Vigil AI & API Key."
            } else {
                msg.ifBlank { fallback }
            }
            401, 403 -> if ("region" in lower || "location" in lower || "country" in lower) {
                "This AI provider isn't available from your current network location. Try switching your VPN server or using another compatible provider."
            } else {
                "The AI provider rejected this API key (${error.statusCode}). Check that it's active and re-paste it in Settings → Vigil AI & API Key."
            }
            404 -> when {
                "no longer available" in lower || "deprecated" in lower ->
                    "The selected AI model is no longer available for this API key (404). Tap Test Connection in Settings → Vigil AI & API Key to refresh."
                msg.isNotBlank() && "http 404" != lower ->
                    "Model or endpoint not found (404): ${msg.take(180)}"
                else ->
                    "The model or endpoint wasn't found (404). Tap Test Connection in Settings → Vigil AI & API Key to verify your model & URL."
            }
            429 -> "Rate limit reached for your API key. Wait a moment and try again."
            500, 502, 503, 504 -> "The AI service is temporarily busy (${error.statusCode}). Please try again in a few seconds."
            else -> msg.ifBlank { fallback }
        }
    }

    if (error is java.net.UnknownHostException ||
        error is java.net.ConnectException ||
        error is java.net.SocketTimeoutException ||
        error is javax.net.ssl.SSLException
    ) {
        return "Couldn't reach the AI API. Check your internet or VPN connection and try again."
    }

    return msg.takeIf { it.isNotBlank() } ?: fallback
}
