package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.browser.VeltoDownloadNotifications
import com.example.firebase.configureAppCheck
import com.example.firebase.extractAppCheckDebugToken
import com.example.ui.VeltoBrowserApp
import com.example.widgets.VeltoWidgetHelper

data class NotificationNavigationRequest(
    val navigatePage: String? = null,
    val widgetAction: String? = null,
    val openDownloadId: String? = null,
    val shareDownloadId: String? = null,
    val openExternalUrl: String? = null,
    val requestNonce: Long = System.nanoTime()
)

class MainActivity : ComponentActivity() {

    private var notificationNavigationRequest by mutableStateOf<NotificationNavigationRequest?>(null)
    private var appCheckDebugToken by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Configure Firebase App Check synchronously before any UI, ViewModel, or Firebase access.
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        appCheckDebugToken = extractAppCheckDebugToken(intent)
        extractNotificationNavigation(intent)?.let { notificationNavigationRequest = it }
        setContent {
            VeltoBrowserApp(
                appCheckDebugToken = appCheckDebugToken,
                notificationNavigationRequest = notificationNavigationRequest,
                onConsumeNotificationNavigation = { notificationNavigationRequest = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        configureAppCheck(this, intent)
        val token = extractAppCheckDebugToken(intent)
        if (!token.isNullOrEmpty()) {
            appCheckDebugToken = token
        }
        extractNotificationNavigation(intent)?.let { notificationNavigationRequest = it }
    }

    private fun extractNotificationNavigation(intent: Intent?): NotificationNavigationRequest? {
        if (intent == null) return null
        val page = intent.getStringExtra(VeltoDownloadNotifications.EXTRA_NAVIGATE_PAGE)
        val widgetAction = intent.getStringExtra(VeltoWidgetHelper.EXTRA_WIDGET_ACTION)
        val openId = intent.getStringExtra(VeltoDownloadNotifications.EXTRA_OPEN_DOWNLOAD_ID)
        val shareId = intent.getStringExtra(VeltoDownloadNotifications.EXTRA_SHARE_DOWNLOAD_ID)
        val externalUrl = when (intent.action) {
            Intent.ACTION_VIEW -> intent.dataString?.trim()?.takeIf {
                it.startsWith("http://", ignoreCase = true) ||
                    it.startsWith("https://", ignoreCase = true)
            }
            Intent.ACTION_SEND -> {
                val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
                Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)
                    .find(sharedText)
                    ?.value
                    ?.trimEnd('.', ',', ';', ')', ']')
            }
            else -> null
        }
        if (page.isNullOrBlank() &&
            widgetAction.isNullOrBlank() &&
            openId.isNullOrBlank() &&
            shareId.isNullOrBlank() &&
            externalUrl.isNullOrBlank()
        ) {
            return null
        }
        return NotificationNavigationRequest(
            navigatePage = page,
            widgetAction = widgetAction,
            openDownloadId = openId,
            shareDownloadId = shareId,
            openExternalUrl = externalUrl,
            requestNonce = System.nanoTime()
        )
    }
}
