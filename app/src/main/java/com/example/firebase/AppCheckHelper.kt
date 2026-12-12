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

@Volatile
private var appCheckConfigured = false
private val appCheckInitLock = Any()

fun extractAppCheckDebugToken(intent: Intent?): String? =
    intent?.getStringExtra(DEBUG_TOKEN_EXTRA)?.takeIf { it.isNotEmpty() }

private fun resolveRecaptchaSiteKey(context: Context): String? {
    return runCatching {
        val resId = context.resources.getIdentifier(
            RECAPTCHA_SITE_KEY_RES,
            "string",
            context.packageName
        )
        if (resId != 0) context.getString(resId).trim().takeIf { it.isNotEmpty() } else null
    }.getOrNull()
}

fun ensureFirebaseAndAppCheckInitialized(context: Context, debugToken: String? = null): Boolean {
    val appContext = context.applicationContext ?: context
    if (appCheckConfigured && debugToken.isNullOrEmpty() && FirebaseApp.getApps(appContext).isNotEmpty()) {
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

            if (appCheckConfigured && debugToken.isNullOrEmpty()) {
                return true
            }

            if (BuildConfig.DEBUG) {
                if (!debugToken.isNullOrEmpty()) {
                    val persistenceKey = FirebaseApp.getInstance().persistenceKey
                    val prefs = appContext.getSharedPreferences(
                        "$DEBUG_STORE_PREFIX$persistenceKey",
                        Context.MODE_PRIVATE
                    )
                    // CRITICAL: MUST use commit() instead of apply() so the secret is written
                    // synchronously before DebugAppCheckProviderFactory reads it.
                    prefs.edit()
                        .putString(DEBUG_SECRET_KEY, debugToken)
                        .commit()
                    Log.d(TAG, "App Check debug secret configured successfully.")
                } else {
                    Log.d(TAG, "No debug token in Intent extra; using existing debug secret store.")
                }

                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                appCheckConfigured = true
                Log.d(TAG, "DebugAppCheckProviderFactory installed.")
                return true
            } else {
                val siteKey = resolveRecaptchaSiteKey(appContext)
                if (!siteKey.isNullOrBlank()) {
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    appCheckConfigured = true
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                    return true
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
        if (!ensureFirebaseAndAppCheckInitialized(context, null)) return null
        val tokenResult = FirebaseAppCheck.getInstance().getAppCheckToken(forceRefresh).await()
        tokenResult.token.takeIf { it.isNotBlank() }
    } catch (e: Exception) {
        Log.w(TAG, "App Check token refresh failed: ${e.message}")
        null
    }
}

fun isAppCheckErrorMessage(message: String?): Boolean {
    val m = message.orEmpty().lowercase()
    return "app check" in m || "appcheck" in m || "attestation" in m || "403" in m
}
