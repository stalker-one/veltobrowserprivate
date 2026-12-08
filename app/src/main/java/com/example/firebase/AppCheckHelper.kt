package com.example.firebase

import android.content.Context
import android.content.Intent
import android.os.Build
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

@Volatile
private var appCheckConfigured = false
private val appCheckInitLock = Any()

fun extractAppCheckDebugToken(intent: Intent?): String? =
    intent?.getStringExtra(DEBUG_TOKEN_EXTRA)?.takeIf { it.isNotEmpty() }

private fun isLikelyEmulator(): Boolean {
    val fingerprint = Build.FINGERPRINT.lowercase()
    val model = Build.MODEL.lowercase()
    val manufacturer = Build.MANUFACTURER.lowercase()
    val brand = Build.BRAND.lowercase()
    val device = Build.DEVICE.lowercase()
    val product = Build.PRODUCT.lowercase()
    val hardware = Build.HARDWARE.lowercase()
    return fingerprint.startsWith("generic") ||
        fingerprint.startsWith("unknown") ||
        fingerprint.contains("emulator") ||
        fingerprint.contains("sdk_gphone") ||
        model.contains("google_sdk") ||
        model.contains("emulator") ||
        model.contains("android sdk built for") ||
        manufacturer.contains("genymotion") ||
        hardware.contains("goldfish") ||
        hardware.contains("ranchu") ||
        (brand.startsWith("generic") && device.startsWith("generic")) ||
        product.contains("sdk") ||
        product.contains("vbox86p") ||
        product.contains("emulator") ||
        product.contains("simulator")
}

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
    val appContext = context.applicationContext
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

            if (!debugToken.isNullOrEmpty()) {
                val persistenceKey = FirebaseApp.getInstance().persistenceKey
                val prefs = appContext.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                // CRITICAL: synchronous commit() so DebugAppCheckProviderFactory reads it immediately.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                appCheckConfigured = true
                Log.d(TAG, "App Check debug secret configured.")
                return true
            }

            val recaptchaSiteKey = resolveRecaptchaSiteKey(appContext)
            val useRecaptchaOnRealDevice = !BuildConfig.DEBUG || (!isLikelyEmulator() && !recaptchaSiteKey.isNullOrBlank())

            if (useRecaptchaOnRealDevice && !recaptchaSiteKey.isNullOrBlank()) {
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    RecaptchaAppCheckProviderFactory.getInstance(recaptchaSiteKey)
                )
                appCheckConfigured = true
                Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                return true
            } else if (BuildConfig.DEBUG) {
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                appCheckConfigured = true
                Log.d(TAG, "DebugAppCheckProviderFactory installed.")
                return true
            } else {
                Log.e(TAG, "recaptcha_site_key string resource not found or blank in release build.")
                return false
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
