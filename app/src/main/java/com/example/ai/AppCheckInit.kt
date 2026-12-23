package com.example.ai

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val INTENT_DEBUG_MARKER_PREFS = "vigil_appcheck_meta"
private const val INTENT_DEBUG_MARKER_PREFIX = "intent_token_present_"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

@Volatile
var activeAppCheckMode: String = "uninitialized"
    private set

private fun resolveRecaptchaSiteKey(context: Context): String? {
    val resId = context.resources.getIdentifier(
        RECAPTCHA_SITE_KEY_RES,
        "string",
        context.packageName,
    )
    if (resId == 0) return null
    return context.getString(resId).trim().takeIf { it.isNotEmpty() }
}

/**
 * Configures Firebase App Check before any Firebase AI Logic request.
 * Must be called in MainActivity.onCreate() right after super.onCreate(savedInstanceState).
 *
 * Strategy:
 * - If an explicit FIREBASE_APPCHECK_DEBUG_TOKEN is delivered via launch Intent (AI Studio emulator)
 *   or was previously saved from such an Intent, use DebugAppCheckProviderFactory.
 * - Otherwise (real devices running either GitHub Actions debug builds or release builds),
 *   use RecaptchaAppCheckProviderFactory whenever recaptcha_site_key is bundled so the device
 *   never sends an unregistered random debug UUID to Firebase.
 */
fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        val firebaseApp = if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        } else {
            FirebaseApp.getInstance()
        }

        if (firebaseApp == null) {
            activeAppCheckMode = "no-firebase"
            Log.e(
                TAG,
                "FirebaseApp could not initialize. Ensure app/google-services.json is present when building this APK.",
            )
            return
        }

        val persistenceKey = firebaseApp.persistenceKey
        val markerPrefs = context.getSharedPreferences(INTENT_DEBUG_MARKER_PREFS, Context.MODE_PRIVATE)
        val markerKey = "$INTENT_DEBUG_MARKER_PREFIX$persistenceKey"
        val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
        val hasSavedIntentToken = markerPrefs.getBoolean(markerKey, false)
        val recaptchaSiteKey = resolveRecaptchaSiteKey(context)

        if (BuildConfig.DEBUG && !debugToken.isNullOrEmpty()) {
            val prefs = context.getSharedPreferences(
                "$DEBUG_STORE_PREFIX$persistenceKey",
                Context.MODE_PRIVATE,
            )
            // Synchronous commit() is required so DebugAppCheckProviderFactory sees the secret immediately.
            prefs.edit()
                .putString(DEBUG_SECRET_KEY, debugToken)
                .commit()
            markerPrefs.edit()
                .putBoolean(markerKey, true)
                .commit()
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance(),
            )
            activeAppCheckMode = "debug-intent"
            com.example.util.VigilDiagnostics.log(TAG, "App Check mode=debug-intent")
            Log.d(TAG, "DebugAppCheckProviderFactory installed with Intent debug token.")
        } else if (BuildConfig.DEBUG && hasSavedIntentToken) {
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance(),
            )
            activeAppCheckMode = "debug-saved"
            com.example.util.VigilDiagnostics.log(TAG, "App Check mode=debug-saved")
            Log.d(TAG, "DebugAppCheckProviderFactory installed with previously saved Intent debug token.")
        } else if (!recaptchaSiteKey.isNullOrBlank()) {
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                RecaptchaAppCheckProviderFactory.getInstance(recaptchaSiteKey),
            )
            activeAppCheckMode = "recaptcha"
            com.example.util.VigilDiagnostics.log(TAG, "App Check mode=recaptcha")
            Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
        } else if (BuildConfig.DEBUG) {
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance(),
            )
            activeAppCheckMode = "debug-unregistered"
            com.example.util.VigilDiagnostics.warn(TAG, "App Check mode=debug-unregistered (missing recaptcha_site_key)")
            Log.w(TAG, "No Intent debug token and no recaptcha_site_key found; falling back to DebugAppCheckProviderFactory.")
        } else {
            activeAppCheckMode = "missing-recaptcha-key"
            com.example.util.VigilDiagnostics.error(TAG, "recaptcha_site_key missing in release build")
            Log.e(TAG, "recaptcha_site_key string resource not found in package.")
        }
    } catch (e: Exception) {
        activeAppCheckMode = "error"
        com.example.util.VigilDiagnostics.error(TAG, "Failed to initialize App Check", e)
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}

/** Formats assistant errors with actionable App Check mode diagnostics when attestation fails. */
fun formatAssistantError(error: Exception, fallback: String): String {
    val raw = error.localizedMessage?.takeIf { it.isNotBlank() } ?: fallback
    val lower = raw.lowercase()
    return if ("app check" in lower || "appcheck" in lower) {
        when (activeAppCheckMode) {
            "debug-unregistered" ->
                "$raw (This build is missing recaptcha_site_key and has no registered debug token.)"
            "recaptcha" ->
                "$raw (Provider: reCAPTCHA Enterprise. Check internet/date & time or try again.)"
            else ->
                "$raw (Provider: $activeAppCheckMode.)"
        }
    } else {
        raw
    }
}

/**
 * Returns null if FirebaseApp is initialized (or initializes cleanly from bundled google-services resources),
 * or a clear user-facing diagnostic message explaining why initialization failed.
 */
fun firebaseInitError(context: Context): String? {
    return try {
        if (FirebaseApp.getApps(context).isNotEmpty()) {
            return null
        }
        val appIdRes = context.resources.getIdentifier("google_app_id", "string", context.packageName)
        val apiKeyRes = context.resources.getIdentifier("google_api_key", "string", context.packageName)
        val projectIdRes = context.resources.getIdentifier("project_id", "string", context.packageName)
        val missing = buildList {
            if (appIdRes == 0 || context.getString(appIdRes).isBlank()) add("google_app_id")
            if (apiKeyRes == 0 || context.getString(apiKeyRes).isBlank()) add("google_api_key")
            if (projectIdRes == 0 || context.getString(projectIdRes).isBlank()) add("project_id")
        }
        if (missing.isNotEmpty()) {
            Log.e(TAG, "Missing bundled Firebase resources: ${missing.joinToString()}")
            return "Firebase config isn't bundled in this APK (missing ${missing.joinToString()}). " +
                "In GitHub, add app/google-services.json or set the GOOGLE_SERVICES_JSON_BASE64 secret, " +
                "then rebuild and update."
        }
        if (FirebaseApp.initializeApp(context) != null) {
            null
        } else {
            "Firebase failed to initialize even though config resources are present. Try restarting the app or reinstalling."
        }
    } catch (e: Exception) {
        Log.e(TAG, "Firebase initialization check failed", e)
        "Firebase initialization failed: ${e.message ?: e::class.java.simpleName}"
    }
}

/** Returns true if FirebaseApp is initialized (or initializes cleanly from bundled google-services resources). */
fun isFirebaseInitialized(context: Context): Boolean = firebaseInitError(context) == null
