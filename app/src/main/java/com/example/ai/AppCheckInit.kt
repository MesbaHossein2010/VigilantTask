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
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

/**
 * Configures Firebase App Check before any Firebase AI Logic request.
 * Must be called in MainActivity.onCreate() right after super.onCreate(savedInstanceState).
 */
fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        val firebaseApp = if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        } else {
            FirebaseApp.getInstance()
        }

        if (firebaseApp == null) {
            Log.e(
                TAG,
                "FirebaseApp could not initialize. Ensure app/google-services.json is present when building this APK.",
            )
            return
        }

        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            if (!debugToken.isNullOrEmpty()) {
                val persistenceKey = firebaseApp.persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE,
                )
                // Synchronous commit() is required so DebugAppCheckProviderFactory sees the secret immediately.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                Log.d(TAG, "App Check debug secret configured successfully.")
            } else {
                Log.w(TAG, "No debug token found in Intent extra.")
            }

            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance(),
            )
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
        } else {
            val resId = context.resources.getIdentifier(
                RECAPTCHA_SITE_KEY_RES,
                "string",
                context.packageName,
            )
            if (resId != 0) {
                val siteKey = context.getString(resId)
                if (siteKey.isNotBlank()) {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey),
                    )
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                } else {
                    Log.e(TAG, "recaptcha_site_key resource string is blank.")
                }
            } else {
                Log.e(TAG, "recaptcha_site_key string resource not found in package.")
            }
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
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
