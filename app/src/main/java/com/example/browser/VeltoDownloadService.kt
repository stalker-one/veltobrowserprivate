package com.example.browser

import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.example.model.DownloadStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Foreground dataSync service keeping active downloads alive and updating notification controls
 * even when the browser window is minimized or closed from Recents.
 */
class VeltoDownloadService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observerJob: Job? = null
    private var isForegroundStarted = false
    private var lastNotificationUpdateMs = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        VeltoDownloadManager.ensureInitialized(applicationContext)
        VeltoDownloadNotifications.ensureChannels(applicationContext)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        VeltoDownloadManager.ensureInitialized(applicationContext)
        promoteToForegroundIfNeeded()

        when (intent?.action) {
            ACTION_PAUSE -> {
                val id = intent.getStringExtra(EXTRA_DOWNLOAD_ID).orEmpty()
                if (id.isNotBlank()) {
                    VeltoDownloadManager.pause(applicationContext, id)
                }
            }
            ACTION_PAUSE_ALL -> {
                VeltoDownloadManager.pauseAll(applicationContext)
            }
            ACTION_RESUME -> {
                val id = intent.getStringExtra(EXTRA_DOWNLOAD_ID).orEmpty()
                if (id.isNotBlank()) {
                    VeltoDownloadManager.resume(applicationContext, id)
                }
            }
        }

        ensureObservingDownloads()
        syncNotificationOrStop()
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Keep service running cleanly if there are still active background downloads
        if (!VeltoDownloadManager.hasActiveDownloads()) {
            stopForegroundAndSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        observerJob?.cancel()
        serviceScope.cancel()
        isForegroundStarted = false
        super.onDestroy()
    }

    private fun promoteToForegroundIfNeeded() {
        val active = VeltoDownloadManager.downloadsFlow.value.filter {
            it.status == DownloadStatus.DOWNLOADING
        }
        val notification = VeltoDownloadNotifications.buildActiveForegroundNotification(
            context = applicationContext,
            activeDownloads = active
        )
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        runCatching {
            ServiceCompat.startForeground(
                this,
                VeltoDownloadNotifications.FOREGROUND_SUMMARY_ID,
                notification,
                serviceType
            )
            isForegroundStarted = true
            lastNotificationUpdateMs = System.currentTimeMillis()
        }
    }

    private fun ensureObservingDownloads() {
        if (observerJob?.isActive == true) return
        observerJob = serviceScope.launch {
            VeltoDownloadManager.downloadsFlow.collect { items ->
                val active = items.filter { it.status == DownloadStatus.DOWNLOADING }
                if (active.isEmpty()) {
                    stopForegroundAndSelf()
                    return@collect
                }
                val now = System.currentTimeMillis()
                if (now - lastNotificationUpdateMs >= 450L) {
                    lastNotificationUpdateMs = now
                    val notification = VeltoDownloadNotifications.buildActiveForegroundNotification(
                        context = applicationContext,
                        activeDownloads = active
                    )
                    val manager = getSystemService(NotificationManager::class.java)
                    manager?.notify(VeltoDownloadNotifications.FOREGROUND_SUMMARY_ID, notification)
                }
            }
        }
    }

    private fun syncNotificationOrStop() {
        val active = VeltoDownloadManager.downloadsFlow.value.filter {
            it.status == DownloadStatus.DOWNLOADING
        }
        if (active.isEmpty()) {
            serviceScope.launch {
                // Brief grace period for resume startup before shutting down foreground service
                delay(250L)
                if (!VeltoDownloadManager.hasActiveDownloads()) {
                    stopForegroundAndSelf()
                }
            }
        } else {
            val notification = VeltoDownloadNotifications.buildActiveForegroundNotification(
                context = applicationContext,
                activeDownloads = active
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager?.notify(VeltoDownloadNotifications.FOREGROUND_SUMMARY_ID, notification)
        }
    }

    private fun stopForegroundAndSelf() {
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
        VeltoDownloadNotifications.cancelActiveSummary(applicationContext)
        isForegroundStarted = false
        stopSelf()
    }

    companion object {
        const val ACTION_SYNC = "com.example.browser.ACTION_DOWNLOAD_SYNC"
        const val ACTION_PAUSE = "com.example.browser.ACTION_DOWNLOAD_PAUSE"
        const val ACTION_PAUSE_ALL = "com.example.browser.ACTION_DOWNLOAD_PAUSE_ALL"
        const val ACTION_RESUME = "com.example.browser.ACTION_DOWNLOAD_RESUME"
        const val EXTRA_DOWNLOAD_ID = "extra_download_id"
    }
}
