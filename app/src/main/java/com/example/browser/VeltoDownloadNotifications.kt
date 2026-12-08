package com.example.browser

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.model.DownloadItem
import com.example.model.DownloadStatus
import java.util.Locale
import kotlin.math.roundToInt

object VeltoDownloadNotifications {

    const val CHANNEL_PROGRESS = "velto_downloads_progress"
    const val CHANNEL_COMPLETE = "velto_downloads_complete"
    const val FOREGROUND_SUMMARY_ID = 5100

    const val EXTRA_NAVIGATE_PAGE = "extra_velto_navigate_page"
    const val EXTRA_OPEN_DOWNLOAD_ID = "extra_velto_open_download_id"
    const val EXTRA_SHARE_DOWNLOAD_ID = "extra_velto_share_download_id"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_PROGRESS) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_PROGRESS,
                    "Active Downloads",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Shows background download progress and pause/resume controls"
                    setShowBadge(false)
                }
            )
        }
        if (manager.getNotificationChannel(CHANNEL_COMPLETE) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_COMPLETE,
                    "Completed & Paused Downloads",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Alerts when a download finishes so you can open or install it"
                }
            )
        }
    }

    fun itemNotificationId(downloadId: String): Int =
        6000 + (downloadId.hashCode() and 0x0FFF)

    fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun buildActiveForegroundNotification(
        context: Context,
        activeDownloads: List<DownloadItem>
    ): Notification {
        ensureChannels(context)
        val openDownloadsIntent = activityIntent(
            context = context,
            requestCode = 5101,
            openDownloadId = null,
            shareDownloadId = null
        )

        if (activeDownloads.isEmpty()) {
            return NotificationCompat.Builder(context, CHANNEL_PROGRESS)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("Velto Downloads")
                .setContentText("Preparing download...")
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setContentIntent(openDownloadsIntent)
                .build()
        }

        val primary = activeDownloads.first()
        val pausePrimaryIntent = serviceActionIntent(
            context = context,
            action = VeltoDownloadService.ACTION_PAUSE,
            downloadId = primary.id,
            requestCode = 7000 + (primary.id.hashCode() and 0x03FF)
        )

        if (activeDownloads.size == 1) {
            val indeterminate = primary.totalMb <= 0f
            val progressPct = if (indeterminate) 0 else (primary.progress * 100f).roundToInt().coerceIn(0, 100)
            val progressLine = buildString {
                append(formatProgressText(primary))
                if (primary.speedLabel.isNotBlank()) {
                    append(" · ")
                    append(primary.speedLabel)
                }
            }
            return NotificationCompat.Builder(context, CHANNEL_PROGRESS)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(primary.fileName)
                .setContentText(progressLine)
                .setSubText(if (indeterminate) "Downloading" else "$progressPct%")
                .setProgress(100, progressPct, indeterminate)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setContentIntent(openDownloadsIntent)
                .addAction(
                    android.R.drawable.ic_media_pause,
                    "Pause",
                    pausePrimaryIntent
                )
                .build()
        }

        val knownTotals = activeDownloads.filter { it.totalMb > 0f }
        val indeterminate = knownTotals.isEmpty()
        val aggregatePct = if (indeterminate) {
            0
        } else {
            val totalSum = knownTotals.sumOf { it.totalMb.toDouble() }.coerceAtLeast(0.01)
            val doneSum = knownTotals.sumOf { it.downloadedMb.toDouble() }
            ((doneSum / totalSum) * 100.0).roundToInt().coerceIn(0, 100)
        }
        val pauseAllIntent = serviceActionIntent(
            context = context,
            action = VeltoDownloadService.ACTION_PAUSE_ALL,
            downloadId = "",
            requestCode = 5109
        )
        return NotificationCompat.Builder(context, CHANNEL_PROGRESS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Downloading ${activeDownloads.size} files")
            .setContentText("${primary.fileName} (${primary.speedLabel.ifBlank { "Active" }}) + ${activeDownloads.size - 1} more")
            .setSubText(if (indeterminate) "Background" else "$aggregatePct%")
            .setProgress(100, aggregatePct, indeterminate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openDownloadsIntent)
            .addAction(android.R.drawable.ic_media_pause, "Pause All", pauseAllIntent)
            .build()
    }

    fun showPausedNotification(context: Context, item: DownloadItem) {
        if (!canPostNotifications(context)) return
        ensureChannels(context)
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val resumeIntent = serviceActionIntent(
            context = context,
            action = VeltoDownloadService.ACTION_RESUME,
            downloadId = item.id,
            requestCode = 8000 + (item.id.hashCode() and 0x03FF)
        )
        val openDownloadsIntent = activityIntent(
            context = context,
            requestCode = 8400 + (item.id.hashCode() and 0x03FF),
            openDownloadId = null,
            shareDownloadId = null
        )

        val statusTitle = if (item.status == DownloadStatus.FAILED) {
            "Download interrupted"
        } else {
            "Download paused"
        }
        val actionLabel = if (item.status == DownloadStatus.FAILED) "Retry" else "Resume"
        val body = "${item.fileName} · ${formatProgressText(item)}"

        val notification = NotificationCompat.Builder(context, CHANNEL_COMPLETE)
            .setSmallIcon(android.R.drawable.ic_media_pause)
            .setContentTitle(statusTitle)
            .setContentText(body)
            .setOngoing(false)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setContentIntent(openDownloadsIntent)
            .addAction(android.R.drawable.ic_media_play, actionLabel, resumeIntent)
            .build()

        manager.notify(itemNotificationId(item.id), notification)
    }

    fun showCompletedNotification(context: Context, item: DownloadItem) {
        if (!canPostNotifications(context)) return
        ensureChannels(context)
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val isApk = item.fileName.endsWith(".apk", ignoreCase = true)

        val openPendingIntent = activityIntent(
            context = context,
            requestCode = 9000 + (item.id.hashCode() and 0x03FF),
            openDownloadId = item.id,
            shareDownloadId = null
        )
        val sizeMb = item.totalMb.takeIf { it > 0f } ?: item.downloadedMb
        val sizeText = if (sizeMb > 0f) String.format(Locale.US, "%.1f MB", sizeMb) else "Ready"

        val builder = NotificationCompat.Builder(context, CHANNEL_COMPLETE)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Download complete")
            .setContentText("${item.fileName} ($sizeText) · Tap to ${if (isApk) "install" else "open"}")
            .setOngoing(false)
            .setAutoCancel(true)
            .setContentIntent(openPendingIntent)
            .addAction(
                if (isApk) android.R.drawable.stat_sys_download_done else android.R.drawable.ic_menu_view,
                if (isApk) "Install" else "Open",
                openPendingIntent
            )

        if (!isApk) {
            val shareIntent = activityIntent(
                context = context,
                requestCode = 9500 + (item.id.hashCode() and 0x03FF),
                openDownloadId = null,
                shareDownloadId = item.id
            )
            builder.addAction(android.R.drawable.ic_menu_share, "Open With", shareIntent)
        }

        manager.notify(itemNotificationId(item.id), builder.build())
    }

    fun cancelItemNotification(context: Context, downloadId: String) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.cancel(itemNotificationId(downloadId))
    }

    fun cancelActiveSummary(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.cancel(FOREGROUND_SUMMARY_ID)
    }

    private fun activityIntent(
        context: Context,
        requestCode: Int,
        openDownloadId: String?,
        shareDownloadId: String?
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_NAVIGATE_PAGE, "velto://downloads")
            if (!openDownloadId.isNullOrBlank()) {
                putExtra(EXTRA_OPEN_DOWNLOAD_ID, openDownloadId)
            }
            if (!shareDownloadId.isNullOrBlank()) {
                putExtra(EXTRA_SHARE_DOWNLOAD_ID, shareDownloadId)
            }
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun serviceActionIntent(
        context: Context,
        action: String,
        downloadId: String,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(context, VeltoDownloadService::class.java).apply {
            this.action = action
            if (downloadId.isNotBlank()) {
                putExtra(VeltoDownloadService.EXTRA_DOWNLOAD_ID, downloadId)
            }
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PendingIntent.getForegroundService(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        } else {
            PendingIntent.getService(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        }
    }

    private fun formatProgressText(item: DownloadItem): String {
        return if (item.totalMb > 0f) {
            String.format(Locale.US, "%.1f / %.1f MB", item.downloadedMb, item.totalMb)
        } else {
            String.format(Locale.US, "%.1f MB", item.downloadedMb)
        }
    }
}
