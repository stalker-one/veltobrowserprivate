package com.example.firebase

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import android.util.Patterns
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
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

private const val TAG = "GoogleAuthHelper"

sealed interface AuthResult {
    data class Success(val user: FirebaseUser, val infoMessage: String? = null) : AuthResult
    data object Cancelled : AuthResult
    data class MailSent(val message: String) : AuthResult
    data class Error(val message: String) : AuthResult
}

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

private fun resolveWebClientId(context: Context): String? {
    val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
    if (resId == 0) return null
    return context.getString(resId).takeIf { it.isNotBlank() }
}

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
        ?: return AuthResult.Error("Google Sign-In is not configured for this build (missing google-services.json).")
    val signInOption = GetSignInWithGoogleOption.Builder(webClientId)
        .build()

    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()

    return executeCredentialSignIn(context, request, isSilent = false)
}

suspend fun signInWithEmailPassword(
    context: Context,
    email: String,
    password: String
): AuthResult {
    val cleanEmail = email.trim()
    if (!Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
        return AuthResult.Error("Please enter a valid email address.")
    }
    if (password.length < 6) {
        return AuthResult.Error("Password must be at least 6 characters.")
    }
    if (FirebaseApp.getApps(context).isEmpty()) {
        return AuthResult.Error("Firebase is not initialized for this build.")
    }
    return try {
        val result = Firebase.auth.signInWithEmailAndPassword(cleanEmail, password).await()
        val user = result.user
            ?: return AuthResult.Error("Sign-in succeeded without a user session.")
        val message = if (!user.isEmailVerified) {
            "Signed in! Check $cleanEmail to verify your email."
        } else null
        AuthResult.Success(user, message)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "Email sign-in error", e)
        AuthResult.Error(mapFirebaseAuthError(e, "Unable to sign in with email."))
    }
}

suspend fun registerWithEmailPassword(
    context: Context,
    displayName: String,
    email: String,
    password: String
): AuthResult {
    val cleanName = displayName.trim()
    val cleanEmail = email.trim()
    if (!Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
        return AuthResult.Error("Please enter a valid email address.")
    }
    if (password.length < 6) {
        return AuthResult.Error("Choose a password with at least 6 characters.")
    }
    if (FirebaseApp.getApps(context).isEmpty()) {
        return AuthResult.Error("Firebase is not initialized for this build.")
    }
    return try {
        val result = Firebase.auth.createUserWithEmailAndPassword(cleanEmail, password).await()
        val user = result.user
            ?: return AuthResult.Error("Account creation completed without a user session.")
        if (cleanName.isNotEmpty()) {
            runCatching {
                val profileUpdate = UserProfileChangeRequest.Builder()
                    .setDisplayName(cleanName.take(80))
                    .build()
                user.updateProfile(profileUpdate).await()
            }
        }
        val mailSent = runCatching {
            user.sendEmailVerification().await()
            true
        }.getOrDefault(false)
        val info = if (mailSent) {
            "Account created! Verification email sent to $cleanEmail."
        } else {
            "Account created! You can resend verification mail from Settings."
        }
        AuthResult.Success(user, info)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "Email registration error", e)
        AuthResult.Error(mapFirebaseAuthError(e, "Unable to create account."))
    }
}

suspend fun sendResetPasswordMail(context: Context, email: String): AuthResult {
    val cleanEmail = email.trim()
    if (!Patterns.EMAIL_ADDRESS.matcher(cleanEmail).matches()) {
        return AuthResult.Error("Enter your email address above to receive a password reset email.")
    }
    if (FirebaseApp.getApps(context).isEmpty()) {
        return AuthResult.Error("Firebase is not initialized for this build.")
    }
    return try {
        Firebase.auth.sendPasswordResetEmail(cleanEmail).await()
        AuthResult.MailSent("Password reset email sent to $cleanEmail. Check your inbox or spam folder.")
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "Password reset mail error", e)
        AuthResult.Error(mapFirebaseAuthError(e, "Failed to send password reset email."))
    }
}

suspend fun resendEmailVerification(context: Context): AuthResult {
    if (FirebaseApp.getApps(context).isEmpty()) {
        return AuthResult.Error("Firebase is not initialized for this build.")
    }
    val user = runCatching { Firebase.auth.currentUser }.getOrNull()
        ?: return AuthResult.Error("Please sign in first.")
    return try {
        user.sendEmailVerification().await()
        AuthResult.MailSent("Verification email sent to ${user.email ?: "your inbox"}.")
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AuthResult.Error(mapFirebaseAuthError(e, "Could not send verification email right now."))
    }
}

suspend fun reloadSignedInUser(context: Context): Boolean {
    if (FirebaseApp.getApps(context).isEmpty()) return false
    val user = runCatching { Firebase.auth.currentUser }.getOrNull() ?: return false
    return try {
        user.reload().await()
        user.isEmailVerified
    } catch (_: Exception) {
        user.isEmailVerified
    }
}

private fun mapFirebaseAuthError(e: Exception, fallback: String): String {
    val code = (e as? FirebaseAuthException)?.errorCode.orEmpty()
    return when (code) {
        "ERROR_OPERATION_NOT_ALLOWED" ->
            "Email/Password sign-in is disabled in Firebase Console. Enable it under Authentication → Sign-in method, or use Google Sign-In."
        "ERROR_EMAIL_ALREADY_IN_USE" ->
            "An account with this email already exists. Switch to Sign In or use Forgot Password."
        "ERROR_INVALID_CREDENTIAL", "ERROR_WRONG_PASSWORD", "ERROR_USER_NOT_FOUND" ->
            "Incorrect email or password. Try again or tap Forgot Password to reset via email."
        "ERROR_WEAK_PASSWORD" ->
            "Password is too weak. Use at least 6 characters with letters and numbers."
        "ERROR_TOO_MANY_REQUESTS" ->
            "Too many attempts right now. Wait a minute and try again."
        "ERROR_NETWORK_REQUEST_FAILED" ->
            "Network error. Check your connection and try again."
        else -> e.localizedMessage ?: fallback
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
    if (FirebaseApp.getApps(context).isEmpty()) {
        return AuthResult.Error("Firebase is not initialized for this build.")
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
                AuthResult.Success(user)
            } else {
                AuthResult.Error("Google sign-in completed without a Firebase user.")
            }
        } else {
            AuthResult.Error("Unsupported credential type returned.")
        }
    } catch (_: GetCredentialCancellationException) {
        AuthResult.Cancelled
    } catch (_: NoCredentialException) {
        if (isSilent) AuthResult.Cancelled
        else AuthResult.Error("No Google account available on this device. Add a Google account in device Settings or sign in with Email & Password.")
    } catch (e: GetCredentialException) {
        if (!isSilent) {
            Log.e(TAG, "CredentialManager error", e)
        }
        AuthResult.Error(e.localizedMessage ?: "Google sign-in failed.")
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "Unexpected sign-in error", e)
        AuthResult.Error(e.localizedMessage ?: "Unable to sign in with Google.")
    } catch (e: LinkageError) {
        Log.e(TAG, "Play Services linkage error", e)
        AuthResult.Error("Google Play Services Credential Manager is unavailable on this device. Use Email & Password instead.")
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
