package com.example.firebase

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private const val TAG = "Auth"

sealed interface AuthResult {
    data class Success(val user: FirebaseUser, val infoMessage: String? = null) : AuthResult
    data class Cancelled(val reason: String? = null) : AuthResult
    data class Error(val message: String, val sha1ToCopy: String? = null) : AuthResult
}

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

private fun ensureFirebaseReady(context: Context): Boolean {
    return runCatching {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        FirebaseApp.getApps(context).isNotEmpty()
    }.getOrDefault(false)
}

@Suppress("DiscouragedApi")
private fun resolveWebClientId(context: Context): String? {
    val candidateKeys = listOf("default_web_client_id", "firebase_web_client_id")
    for (key in candidateKeys) {
        val value = runCatching {
            val resId = context.resources.getIdentifier(key, "string", context.packageName)
            if (resId != 0) context.getString(resId).trim().takeIf { it.isNotEmpty() } else null
        }.getOrNull()
        if (value != null) return value
    }
    return null
}

fun isGoogleSignInConfigured(context: Context): Boolean =
    resolveWebClientId(context) != null && ensureFirebaseReady(context)

suspend fun attemptAutoSignIn(context: Context): AuthResult {
    val webClientId = resolveWebClientId(context) ?: return AuthResult.Cancelled()
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(webClientId)
        .setAutoSelectEnabled(true)
        .build()

    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()

    return executeCredentialSignIn(context, request, isSilent = true)
}

suspend fun onGoogleSignInClicked(context: Context): AuthResult {
    val webClientId = resolveWebClientId(context)
        ?: return AuthResult.Error("Google Sign-In is not configured for this APK build. Include app/google-services.json or set the GOOGLE_SERVICES_JSON GitHub Secret and rebuild.")

    val signInOption = GetSignInWithGoogleOption.Builder(webClientId)
        .build()
    val primaryRequest = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    val primaryResult = executeCredentialSignIn(context, primaryRequest, isSilent = false)
    if (primaryResult is AuthResult.Success || primaryResult is AuthResult.Cancelled) {
        return primaryResult
    }

    // Fallback to GetGoogleIdOption (single-option request) when Play Services bottom-sheet
    // button provider fails on certain OEM builds or account states.
    val fallbackOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(false)
        .setServerClientId(webClientId)
        .build()
    val fallbackRequest = GetCredentialRequest.Builder()
        .addCredentialOption(fallbackOption)
        .build()

    val fallbackResult = executeCredentialSignIn(context, fallbackRequest, isSilent = false)
    return when (fallbackResult) {
        is AuthResult.Success, is AuthResult.Cancelled -> fallbackResult
        is AuthResult.Error -> primaryResult
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private suspend fun executeCredentialSignIn(
    context: Context,
    request: GetCredentialRequest,
    isSilent: Boolean
): AuthResult {
    if (!ensureFirebaseReady(context)) {
        return if (isSilent) AuthResult.Cancelled()
        else AuthResult.Error("Firebase config (app/google-services.json) is missing from this APK build.")
    }
    val credentialContext = context.findActivity() ?: context
    return try {
        val credentialManager = CredentialManager.create(credentialContext)
        val result = credentialManager.getCredential(credentialContext, request)
        val credential = result.credential
        if (credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
            val firebaseCredential = GoogleAuthProvider.getCredential(googleIdTokenCredential.idToken, null)
            val authResult = Firebase.auth.signInWithCredential(firebaseCredential).await()
            val user = authResult.user
            if (user != null) {
                AuthResult.Success(user, "Signed in with Google (${user.email ?: "synced"}).")
            } else {
                AuthResult.Error("Google sign-in completed without a Firebase user.")
            }
        } else {
            AuthResult.Error("Unsupported credential type returned.")
        }
    } catch (e: GetCredentialCancellationException) {
        Log.w(TAG, "Google sign-in cancelled by user or Credential Manager: ${e.message}", e)
        val msg = e.message.orEmpty()
        if (!isSilent && (msg.contains("reauth", ignoreCase = true) ||
                msg.contains("developer", ignoreCase = true) ||
                msg.contains("16"))
        ) {
            val sha1 = getAppSigningSha1(credentialContext)
            AuthResult.Error(
                message = "Google Sign-In was rejected by Play Services (${msg.ifBlank { "error 16" }}). Register SHA-1 $sha1 in Firebase Console (${context.packageName}) or sign the APK with your registered keystore.",
                sha1ToCopy = sha1.takeIf { it != "unknown" }
            )
        } else {
            AuthResult.Cancelled("Google sign-in was cancelled. Tap Continue with Google to try again.")
        }
    } catch (_: NoCredentialException) {
        if (isSilent) AuthResult.Cancelled()
        else {
            val sha1 = getAppSigningSha1(credentialContext)
            AuthResult.Error(
                message = "No matching Google account or OAuth credential found. Ensure a Google account is added on this device and this APK's SHA-1 ($sha1) is registered in Firebase Console.",
                sha1ToCopy = sha1.takeIf { it != "unknown" }
            )
        }
    } catch (e: GetCredentialException) {
        if (!isSilent) {
            Log.w(TAG, "CredentialManager sign-in failed", e)
        }
        val raw = e.localizedMessage ?: e.message ?: "Google sign-in failed."
        val needsShaHint = raw.contains("16") || raw.contains("28444") ||
            raw.contains("developer", ignoreCase = true) ||
            raw.contains("configuration", ignoreCase = true) ||
            raw.contains("matching", ignoreCase = true)
        if (needsShaHint) {
            val sha1 = getAppSigningSha1(credentialContext)
            AuthResult.Error(
                message = "$raw (APK SHA-1: $sha1)",
                sha1ToCopy = sha1.takeIf { it != "unknown" }
            )
        } else {
            AuthResult.Error(raw)
        }
    } catch (e: FirebaseAuthException) {
        Log.e(TAG, "Firebase Auth error (${e.errorCode}): ${e.message}", e)
        val friendly = when (e.errorCode) {
            "ERROR_OPERATION_NOT_ALLOWED" ->
                "Google Sign-In is disabled in your Firebase project. Enable Google in Firebase Console → Authentication → Sign-in method."
            "ERROR_INVALID_CREDENTIAL" ->
                "Google ID token was rejected by Firebase. Check OAuth Web Client ID in app/google-services.json."
            else -> e.localizedMessage ?: "Firebase authentication failed (${e.errorCode})."
        }
        AuthResult.Error(friendly)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "Unexpected Google sign-in error", e)
        AuthResult.Error(e.localizedMessage ?: "Unable to sign in with Google.")
    } catch (e: LinkageError) {
        Log.e(TAG, "Play Services linkage error", e)
        AuthResult.Error("Google Play Services Credential Manager is unavailable on this device.")
    }
}

@Suppress("DEPRECATION")
private fun getAppSigningSha1(context: Context): String {
    return runCatching {
        val pm = context.packageManager
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            val signingInfo = info.signingInfo
            if (signingInfo?.hasMultipleSigners() == true) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo?.signingCertificateHistory
            }
        } else {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures
        }
        val certBytes = signatures?.firstOrNull()?.toByteArray() ?: return "unknown"
        val digest = MessageDigest.getInstance("SHA-1").digest(certBytes)
        digest.joinToString(":") { "%02X".format(it) }
    }.getOrDefault("unknown")
}

suspend fun signOutGoogle(context: Context) {
    withContext(NonCancellable) {
        try {
            if (FirebaseApp.getApps(context).isNotEmpty()) {
                Firebase.auth.signOut()
            }
            CredentialManager.create(context.findActivity() ?: context)
                .clearCredentialState(ClearCredentialStateRequest())
        } catch (e: Exception) {
            Log.e(TAG, "Error during sign out", e)
        }
    }
}
