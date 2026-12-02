package com.example.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ui.theme.VeltoBlue

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebPageScreen(
    tabId: String,
    url: String,
    isDesktopSite: Boolean,
    zoomPercent: Int,
    onProgressMetadata: (title: String?, isLoading: Boolean, currentUrl: String?) -> Unit,
    onSummarizePage: () -> Unit
) {
    var loadProgress by remember(tabId) { mutableIntStateOf(0) }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (loadProgress in 1..99) {
                LinearProgressIndicator(
                    progress = { loadProgress / 100f },
                    color = VeltoBlue,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                )
            }

            AndroidView(
                factory = { context ->
                    WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.loadWithOverviewMode = true
                        settings.useWideViewPort = true
                        settings.builtInZoomControls = true
                        settings.displayZoomControls = false
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE

                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                onProgressMetadata(view?.title, true, url)
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                onProgressMetadata(view?.title, false, url)
                            }
                        }

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                loadProgress = newProgress
                            }
                        }
                        loadUrl(url)
                    }
                },
                update = { webView ->
                    webView.settings.textZoom = zoomPercent
                    webView.settings.userAgentString = if (isDesktopSite) {
                        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
                    } else {
                        null
                    }
                    if (webView.url != url && url.startsWith("http")) {
                        webView.loadUrl(url)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        ExtendedFloatingActionButton(
            onClick = onSummarizePage,
            containerColor = VeltoBlue,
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
