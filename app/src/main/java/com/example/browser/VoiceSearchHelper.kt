package com.example.browser

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import java.util.Locale

class VoiceSearchController(
    val isListening: Boolean,
    val statusText: String?,
    val startVoiceSearch: () -> Unit,
    val stopVoiceSearch: () -> Unit
)

@Composable
fun rememberVoiceSearchController(
    onPartialResult: (String) -> Unit,
    onFinalResult: (String) -> Unit,
    onError: (String) -> Unit
): VoiceSearchController {
    val context = LocalContext.current
    var isListening by remember { mutableStateOf(false) }
    var statusText by remember { mutableStateOf<String?>(null) }

    var speechRecognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }

    val intentFallbackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        isListening = false
        statusText = null
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spoken = matches?.firstOrNull()?.trim().orEmpty()
            if (spoken.isNotEmpty()) {
                onFinalResult(spoken)
            }
        }
    }

    val listener = remember {
        object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                isListening = true
                statusText = "Listening..."
            }

            override fun onBeginningOfSpeech() {
                statusText = "Speak now..."
            }

            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                statusText = "Processing..."
            }

            override fun onError(error: Int) {
                isListening = false
                statusText = null
                val msg = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that. Try again."
                    SpeechRecognizer.ERROR_AUDIO -> "Microphone audio error."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required."
                    SpeechRecognizer.ERROR_NETWORK -> "Network unavailable for speech recognition."
                    else -> "Voice search cancelled."
                }
                onError(msg)
            }

            override fun onResults(results: Bundle?) {
                isListening = false
                statusText = null
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val spoken = matches?.firstOrNull()?.trim().orEmpty()
                if (spoken.isNotEmpty()) {
                    onFinalResult(spoken)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (partial.isNotEmpty()) {
                    onPartialResult(partial)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { speechRecognizer?.destroy() }
        }
    }

    val ensureSpeechRecognizer: () -> SpeechRecognizer? = {
        speechRecognizer ?: run {
            val created = try {
                if (SpeechRecognizer.isRecognitionAvailable(context)) {
                    SpeechRecognizer.createSpeechRecognizer(context)?.apply {
                        setRecognitionListener(listener)
                    }
                } else {
                    null
                }
            } catch (_: Exception) {
                null
            }
            speechRecognizer = created
            created
        }
    }

    val beginRecognition = {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to search Velto-Browser")
        }

        val recognizer = ensureSpeechRecognizer()
        if (recognizer != null) {
            isListening = true
            statusText = "Listening..."
            runCatching {
                recognizer.startListening(intent)
            }.onFailure {
                isListening = false
                statusText = null
                onError("Unable to start microphone voice recognition.")
            }
        } else {
            try {
                isListening = true
                intentFallbackLauncher.launch(intent)
            } catch (_: Exception) {
                isListening = false
                onError("Voice recognition service not available on this device.")
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            beginRecognition()
        } else {
            isListening = false
            statusText = null
            onError("Microphone permission denied.")
        }
    }

    return VoiceSearchController(
        isListening = isListening,
        statusText = statusText,
        startVoiceSearch = {
            if (isListening) {
                runCatching { speechRecognizer?.stopListening() }
                isListening = false
                statusText = null
            } else {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (granted) {
                    beginRecognition()
                } else {
                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        },
        stopVoiceSearch = {
            runCatching { speechRecognizer?.cancel() }
            isListening = false
            statusText = null
        }
    )
}
