package com.example.firebase

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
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
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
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
    data object Cancelled : AuthResult
    data class Error(val message: String) : AuthResult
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
    return runCatching {
        val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        if (resId != 0) context.getString(resId).takeIf { it.isNotBlank() } else null
    }.getOrNull()
}

fun isGoogleSignInConfigured(context: Context): Boolean =
    resolveWebClientId(context) != null && ensureFirebaseReady(context)

suspend fun attemptAutoSignIn(context: Context): AuthResult {
    val webClientId = resolveWebClientId(context) ?: return AuthResult.Cancelled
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
    if (primaryResult is AuthResult.Error &&
        primaryResult.message.contains("No Google account", ignoreCase = true)
    ) {
        val fallbackOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)
            .setServerClientId(webClientId)
            .build()
        val fallbackRequest = GetCredentialRequest.Builder()
            .addCredentialOption(fallbackOption)
            .build()
        val fallbackResult = executeCredentialSignIn(context, fallbackRequest, isSilent = false)
        if (fallbackResult is AuthResult.Success || fallbackResult is AuthResult.Cancelled) {
            return fallbackResult
        }
    }
    return primaryResult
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
        return if (isSilent) AuthResult.Cancelled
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
        Log.w(TAG, "Google sign-in cancelled by user or Credential Manager", e)
        AuthResult.Cancelled
    } catch (_: NoCredentialException) {
        if (isSilent) AuthResult.Cancelled
        else AuthResult.Error("No Google account available on this device. Add a Google account in device Settings and try again.")
    } catch (e: GetCredentialException) {
        if (!isSilent) {
            Log.w(TAG, "CredentialManager sign-in failed", e)
        }
        AuthResult.Error(e.localizedMessage ?: "Google sign-in failed.")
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
