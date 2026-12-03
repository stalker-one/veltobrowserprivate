package com.example.ui.screens

import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.TextView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.browser.WebExtensionFlags
import com.example.browser.WebViewPool

@Composable
fun WebPageScreen(
    tabId: String,
    url: String,
    isIncognito: Boolean,
    isDesktopSite: Boolean,
    zoomPercent: Int,
    savedBundle: Bundle?,
    progressProvider: () -> Int,
    extensionFlags: WebExtensionFlags,
    onSaveWebBundle: (Bundle) -> Unit,
    onMetadataUpdate: (title: String?, isLoading: Boolean, currentUrl: String?, progress: Int) -> Unit,
    onTrackerBlocked: () -> Unit,
    onStartDownload: (url: String, fileName: String, mimeType: String) -> Unit,
    onSummarizePage: () -> Unit
) {
    val latestFlags by rememberUpdatedState(extensionFlags)
    val latestMetadataCallback by rememberUpdatedState(onMetadataUpdate)
    val latestTrackerCallback by rememberUpdatedState(onTrackerBlocked)
    val latestDownloadCallback by rememberUpdatedState(onStartDownload)
    val latestSaveBundle by rememberUpdatedState(onSaveWebBundle)

    DisposableEffect(tabId) {
        onDispose {
            WebViewPool.saveTabState(tabId)?.let { bundle ->
                latestSaveBundle(bundle)
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            WebLoadProgressBar(progressProvider = progressProvider)

            key(tabId) {
                AndroidView(
                    factory = { context ->
                        try {
                            val webView = WebViewPool.getOrCreate(
                                context = context,
                                tabId = tabId,
                                initialUrl = url,
                                savedBundle = savedBundle,
                                isIncognito = isIncognito,
                                isDesktopSite = isDesktopSite,
                                zoomPercent = zoomPercent,
                                extensionFlagsProvider = { latestFlags },
                                onMetadataUpdate = { title, loading, currentUrl, progress ->
                                    latestMetadataCallback(title, loading, currentUrl, progress)
                                },
                                onTrackerBlocked = { latestTrackerCallback() },
                                onStartDownload = { dlUrl, fileName, mimeType ->
                                    latestDownloadCallback(dlUrl, fileName, mimeType)
                                }
                            )
                            (webView.parent as? ViewGroup)?.removeView(webView)
                            webView.layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            webView
                        } catch (_: Throwable) {
                            TextView(context).apply {
                                text = "Android System WebView is unavailable or currently updating. Please retry in a moment."
                                gravity = Gravity.CENTER
                                setPadding(48, 48, 48, 48)
                            }
                        }
                    },
                    update = { view ->
                        if (view is android.webkit.WebView) {
                            WebViewPool.applySettingsIfChanged(
                                webView = view,
                                isDesktopSite = isDesktopSite,
                                zoomPercent = zoomPercent,
                                extensions = latestFlags
                            )
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        ExtendedFloatingActionButton(
            onClick = onSummarizePage,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = Color.White,
            icon = { Icon(Icons.Filled.AutoAwesome, contentDescription = "Velto AI Summarize") },
            text = { Text("AI Summarize") },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("web_ai_summarize_fab")
        )
    }
}

@Composable
private fun WebLoadProgressBar(
    progressProvider: () -> Int
) {
    val loadProgress = progressProvider()
    if (loadProgress in 1..99) {
        LinearProgressIndicator(
            progress = { loadProgress / 100f },
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
        )
    }
}
