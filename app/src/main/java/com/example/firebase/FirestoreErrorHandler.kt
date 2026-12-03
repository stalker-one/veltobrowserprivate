package com.example.firebase

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType {
    CREATE,
    UPDATE,
    DELETE,
    LIST,
    GET,
    WRITE
}

fun handleFirestoreError(
    error: Exception,
    operationType: OperationType,
    path: String?
) {
    val user = runCatching { Firebase.auth.currentUser }.getOrNull()
    val payload = JSONObject().apply {
        put("error", error.localizedMessage ?: error.javaClass.simpleName)
        put("operationType", operationType.name.lowercase())
        put("path", path ?: "")
        put(
            "authInfo",
            JSONObject().apply {
                put("userId", user?.uid ?: JSONObject.NULL)
                put("email", user?.email ?: JSONObject.NULL)
                put("emailVerified", user?.isEmailVerified ?: false)
                put("isAnonymous", user?.isAnonymous ?: false)
                put(
                    "providerInfo",
                    JSONArray().apply {
                        user?.providerData?.forEach { info ->
                            put(
                                JSONObject().apply {
                                    put("providerId", info.providerId)
                                    put("displayName", info.displayName ?: JSONObject.NULL)
                                    put("email", info.email ?: JSONObject.NULL)
                                    put("photoUrl", info.photoUrl?.toString() ?: JSONObject.NULL)
                                }
                            )
                        }
                    }
                )
            }
        )
    }
    Log.e("FirestoreError", payload.toString(), error)
}
