package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.example.browser.VeltoDownloadNotifications
import com.example.firebase.ensureFirebaseAndAppCheckInitialized
import com.example.firebase.extractAppCheckDebugToken
import com.example.ui.VeltoBrowserApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

data class NotificationNavigationRequest(
    val navigatePage: String? = null,
    val openDownloadId: String? = null,
    val shareDownloadId: String? = null,
    val requestNonce: Long = System.nanoTime()
)

class MainActivity : ComponentActivity() {

    private var notificationNavigationRequest by mutableStateOf<NotificationNavigationRequest?>(null)
    private var appCheckDebugToken by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
        val token = extractAppCheckDebugToken(intent)
        if (!token.isNullOrEmpty()) {
            appCheckDebugToken = token
            lifecycleScope.launch(Dispatchers.IO) {
                ensureFirebaseAndAppCheckInitialized(applicationContext, token)
            }
        }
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
