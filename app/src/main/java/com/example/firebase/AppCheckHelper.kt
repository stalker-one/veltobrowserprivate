package com.example.firebase

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import kotlinx.coroutines.tasks.await

private const val TAG = "AppCheckInit"
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"
private const val PENDING_RECAPTCHA_PLACEHOLDER = "recaptcha-site-key-pending-publish"

private const val META_PREFS_NAME = "velto_appcheck_meta"
private const val META_HAS_INTENT_DEBUG_TOKEN = "has_intent_debug_token"
private const val META_LAST_INTENT_DEBUG_TOKEN = "last_intent_debug_token"

@Volatile
private var appCheckConfigured = false
@Volatile
private var configuredProviderMode: String? = null
private val appCheckInitLock = Any()

fun extractAppCheckDebugToken(intent: Intent?): String? =
    intent?.getStringExtra(DEBUG_TOKEN_EXTRA)?.trim()?.takeIf { it.isNotEmpty() }

private fun resolveRecaptchaSiteKey(context: Context): String? {
    return runCatching {
        val resId = context.resources.getIdentifier(
            RECAPTCHA_SITE_KEY_RES,
            "string",
            context.packageName
        )
        if (resId != 0) {
            context.getString(resId).trim().takeIf {
                it.isNotEmpty() && !it.equals(PENDING_RECAPTCHA_PLACEHOLDER, ignoreCase = true)
            }
        } else {
            null
        }
    }.getOrNull()
}

private fun installDebugProvider(appContext: Context, debugToken: String?) {
    val persistenceKey = FirebaseApp.getInstance().persistenceKey
    val debugPrefs = appContext.getSharedPreferences(
        "$DEBUG_STORE_PREFIX$persistenceKey",
        Context.MODE_PRIVATE
    )
    if (!debugToken.isNullOrEmpty()) {
        // CRITICAL: MUST use commit() instead of apply() so the secret is written
        // synchronously before DebugAppCheckProviderFactory reads it.
        debugPrefs.edit()
            .putString(DEBUG_SECRET_KEY, debugToken)
            .commit()
        appContext.getSharedPreferences(META_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(META_HAS_INTENT_DEBUG_TOKEN, true)
            .putString(META_LAST_INTENT_DEBUG_TOKEN, debugToken)
            .commit()
        Log.d(TAG, "App Check debug secret from launch Intent saved synchronously.")
    }
    FirebaseAppCheck.getInstance().apply {
        installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
        setTokenAutoRefreshEnabled(true)
    }
    configuredProviderMode = "debug"
    appCheckConfigured = true
    Log.d(TAG, "DebugAppCheckProviderFactory installed.")
}

private fun clearUnregisteredDebugSecret(appContext: Context) {
    runCatching {
        val persistenceKey = FirebaseApp.getInstance().persistenceKey
        val debugPrefs = appContext.getSharedPreferences(
            "$DEBUG_STORE_PREFIX$persistenceKey",
            Context.MODE_PRIVATE
        )
        if (debugPrefs.contains(DEBUG_SECRET_KEY)) {
            debugPrefs.edit().remove(DEBUG_SECRET_KEY).commit()
            Log.d(TAG, "Cleared stale unregistered debug App Check secret.")
        }
    }
}

private fun installRecaptchaProvider(appContext: Context, siteKey: String): Boolean {
    return runCatching {
        FirebaseAppCheck.getInstance().apply {
            installAppCheckProviderFactory(RecaptchaAppCheckProviderFactory.getInstance(siteKey))
            setTokenAutoRefreshEnabled(true)
        }
        configuredProviderMode = "recaptcha"
        appCheckConfigured = true
        Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
        true
    }.onFailure { e ->
        Log.e(TAG, "Failed to install RecaptchaAppCheckProviderFactory", e)
    }.getOrDefault(false)
}

fun getAppCheckModeLabel(): String = when (configuredProviderMode) {
    "recaptcha" -> "reCAPTCHA Enterprise"
    "debug" -> "Debug Token"
    else -> "Not Initialized"
}

fun ensureFirebaseAndAppCheckInitialized(context: Context, debugToken: String? = null): Boolean {
    val appContext = context.applicationContext ?: context
    val cleanToken = debugToken?.trim()?.takeIf { it.isNotEmpty() }
    if (appCheckConfigured && cleanToken == null && FirebaseApp.getApps(appContext).isNotEmpty()) {
        return true
    }
    synchronized(appCheckInitLock) {
        try {
            if (FirebaseApp.getApps(appContext).isEmpty()) {
                FirebaseApp.initializeApp(appContext)
            }
            if (FirebaseApp.getApps(appContext).isEmpty()) {
                Log.w(TAG, "FirebaseApp unavailable (missing google-services.json); skipping App Check init.")
                return false
            }

            if (appCheckConfigured && cleanToken == null) {
                return true
            }

            val metaPrefs = appContext.getSharedPreferences(META_PREFS_NAME, Context.MODE_PRIVATE)
            val hasStoredIntentToken = metaPrefs.getBoolean(META_HAS_INTENT_DEBUG_TOKEN, false)
            val storedIntentToken = metaPrefs.getString(META_LAST_INTENT_DEBUG_TOKEN, null)
            val recaptchaSiteKey = resolveRecaptchaSiteKey(appContext)

            if (BuildConfig.DEBUG) {
                when {
                    // Case 1: Launch Intent explicitly supplied a registered debug token (emulator / CI).
                    cleanToken != null -> {
                        installDebugProvider(appContext, cleanToken)
                        return true
                    }
                    // Case 2: Prior launch on this device received an Intent debug token.
                    hasStoredIntentToken && !storedIntentToken.isNullOrBlank() -> {
                        installDebugProvider(appContext, storedIntentToken)
                        return true
                    }
                    // Case 3: Real Android device running a debug APK directly without an Intent token.
                    // Never invent an unregistered random debug UUID when a real reCAPTCHA Enterprise key exists.
                    !recaptchaSiteKey.isNullOrBlank() -> {
                        clearUnregisteredDebugSecret(appContext)
                        if (installRecaptchaProvider(appContext, recaptchaSiteKey)) {
                            return true
                        }
                        installDebugProvider(appContext, null)
                        return true
                    }
                    // Case 4: No reCAPTCHA site key configured yet — fall back to debug provider.
                    else -> {
                        Log.w(TAG, "No debug token or reCAPTCHA site key available; using DebugAppCheckProviderFactory.")
                        installDebugProvider(appContext, null)
                        return true
                    }
                }
            } else {
                if (!recaptchaSiteKey.isNullOrBlank()) {
                    return installRecaptchaProvider(appContext, recaptchaSiteKey)
                } else {
                    Log.e(TAG, "recaptcha_site_key string resource not found or blank in release build.")
                    return false
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize Firebase App Check", e)
            return false
        }
    }
}

fun configureAppCheck(context: Context, intent: Intent?) {
    ensureFirebaseAndAppCheckInitialized(context, extractAppCheckDebugToken(intent))
}

suspend fun refreshAppCheckToken(context: Context, forceRefresh: Boolean = true): String? {
    return try {
        val appContext = context.applicationContext ?: context
        if (!ensureFirebaseAndAppCheckInitialized(appContext, null)) return null
        val tokenResult = FirebaseAppCheck.getInstance().getAppCheckToken(forceRefresh).await()
        val token = tokenResult.token.takeIf { it.isNotBlank() }
        if (token != null) {
            Log.d(TAG, "App Check token refreshed via mode=$configuredProviderMode")
        }
        token
    } catch (e: Exception) {
        Log.w(TAG, "App Check token refresh failed (mode=$configuredProviderMode): ${e.message}")
        null
    }
}

/**
 * Attempts to heal an invalid App Check token by forcing a refresh first, and if a debug
 * token was rejected while a real reCAPTCHA Enterprise key exists, switching to reCAPTCHA
 * and fetching a fresh token.
 */
suspend fun switchAppCheckProviderAndRefresh(context: Context): String? {
    val appContext = context.applicationContext ?: context
    refreshAppCheckToken(appContext, forceRefresh = true)?.let { return it }

    val recaptchaSiteKey = resolveRecaptchaSiteKey(appContext)
    if (configuredProviderMode == "debug" && !recaptchaSiteKey.isNullOrBlank()) {
        synchronized(appCheckInitLock) {
            clearUnregisteredDebugSecret(appContext)
            appContext.getSharedPreferences(META_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(META_HAS_INTENT_DEBUG_TOKEN, false)
                .remove(META_LAST_INTENT_DEBUG_TOKEN)
                .commit()
            installRecaptchaProvider(appContext, recaptchaSiteKey)
        }
        return refreshAppCheckToken(appContext, forceRefresh = true)
    }
    return null
}

fun isAppCheckErrorMessage(message: String?): Boolean {
    val m = message.orEmpty().lowercase()
    return "app check" in m ||
        "appcheck" in m ||
        "attestation" in m ||
        "token is invalid" in m ||
        "403" in m
}
