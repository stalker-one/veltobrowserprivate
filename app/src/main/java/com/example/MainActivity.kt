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

data class NotificationNavigationRequest(
    val navigatePage: String? = null,
    val openDownloadId: String? = null,
    val shareDownloadId: String? = null,
    val requestNonce: Long = System.nanoTime()
)

class MainActivity : ComponentActivity() {

    private var notificationNavigationRequest by mutableStateOf<NotificationNavigationRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureAppCheck(this, intent)
        extractNotificationNavigation(intent)?.let { notificationNavigationRequest = it }
        enableEdgeToEdge()
        val appCheckDebugToken = extractAppCheckDebugToken(intent)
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
        extractNotificationNavigation(intent)?.let { notificationNavigationRequest = it }
    }

    private fun extractNotificationNavigation(intent: Intent?): NotificationNavigationRequest? {
        if (intent == null) return null
        val page = intent.getStringExtra(VeltoDownloadNotifications.EXTRA_NAVIGATE_PAGE)
        val openId = intent.getStringExtra(VeltoDownloadNotifications.EXTRA_OPEN_DOWNLOAD_ID)
        val shareId = intent.getStringExtra(VeltoDownloadNotifications.EXTRA_SHARE_DOWNLOAD_ID)
        if (page.isNullOrBlank() && openId.isNullOrBlank() && shareId.isNullOrBlank()) {
            return null
        }
        return NotificationNavigationRequest(
            navigatePage = page,
            openDownloadId = openId,
            shareDownloadId = shareId,
            requestNonce = System.nanoTime()
        )
    }
}
