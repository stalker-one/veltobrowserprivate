package com.example.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.ProxyInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.model.VpnConnectionStatus
import java.net.Socket

class VeltoVpnService : VpnService() {

    private var vpnInterface: ParcelFileDescriptor? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        activeInstance = this

        if (intent?.action == ACTION_DISCONNECT) {
            tearDownVpn()
            stopSelf()
            return START_NOT_STICKY
        }

        val countryCode = intent?.getStringExtra(EXTRA_COUNTRY_CODE).orEmpty().ifBlank { "US" }
        val countryName = intent?.getStringExtra(EXTRA_COUNTRY_NAME).orEmpty().ifBlank { "United States" }
        val city = intent?.getStringExtra(EXTRA_CITY).orEmpty().ifBlank { "New York" }
        val dnsPrimary = intent?.getStringExtra(EXTRA_DNS_PRIMARY).orEmpty().ifBlank { "1.1.1.1" }
        val dnsSecondary = intent?.getStringExtra(EXTRA_DNS_SECONDARY).orEmpty().ifBlank { "8.8.8.8" }
        val proxyHost = intent?.getStringExtra(EXTRA_PROXY_HOST).orEmpty().trim()
        val proxyPort = intent?.getIntExtra(EXTRA_PROXY_PORT, 0) ?: 0
        val relayCount = intent?.getIntExtra(EXTRA_RELAY_COUNT, 0) ?: 0
        val exitHostLabel = intent?.getStringExtra(EXTRA_EXIT_HOST_LABEL).orEmpty().trim()

        ensureNotificationChannel()
        val notification = buildNotification(countryName, city, relayCount, exitHostLabel)
        try {
            startForeground(NOTIFICATION_ID, notification)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start foreground VPN notification", e)
        }

        establishTunnel(
            countryCode = countryCode,
            countryName = countryName,
            city = city,
            dnsPrimary = dnsPrimary,
            dnsSecondary = dnsSecondary,
            proxyHost = proxyHost,
            proxyPort = proxyPort,
            relayCount = relayCount,
            exitHostLabel = exitHostLabel
        )
        return START_NOT_STICKY
    }

    private fun establishTunnel(
        countryCode: String,
        countryName: String,
        city: String,
        dnsPrimary: String,
        dnsSecondary: String,
        proxyHost: String,
        proxyPort: Int,
        relayCount: Int,
        exitHostLabel: String
    ) {
        runCatching { vpnInterface?.close() }
        vpnInterface = null

        try {
            val builder = Builder()
                .setSession("Velto VPN · $countryName")
                .setMtu(1500)
                .addAddress("10.8.0.2", 32)
                .addRoute("10.8.0.0", 24)
                .addDnsServer(dnsPrimary)
                .addDnsServer(dnsSecondary)
                .allowBypass()

            var hasValidProxy = false
            if (proxyHost.isNotBlank() && proxyPort in 1..65535 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                runCatching {
                    builder.setHttpProxy(ProxyInfo.buildDirectProxy(proxyHost, proxyPort))
                    hasValidProxy = true
                }.onFailure {
                    Log.w(TAG, "Unable to attach HTTP proxy to VPN builder", it)
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                builder.setMetered(false)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) {
                builder.setUnderlyingNetworks(null)
            }

            val descriptor = builder.establish()
            if (descriptor != null) {
                vpnInterface = descriptor
                val note = if (hasValidProxy || relayCount > 0) {
                    val label = exitHostLabel.ifBlank { "$proxyHost:$proxyPort" }
                    "Exit IP active via $countryName ($city) · $label"
                } else {
                    "DNS Shield active ($countryName · $dnsPrimary). No public $countryCode exit node responded — tap Scan Relays or Fast Global Relay to change IP."
                }
                VpnManager.onServiceConnected(countryCode, note)
            } else {
                VpnManager.onServiceError("VPN permission required. Please allow Android VPN connection.")
                stopForegroundCompat()
                stopSelf()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error establishing VPN tunnel", e)
            VpnManager.onServiceError(e.localizedMessage ?: "Failed to establish VPN interface.")
            stopForegroundCompat()
            stopSelf()
        }
    }

    override fun onRevoke() {
        tearDownVpn()
        super.onRevoke()
    }

    override fun onDestroy() {
        tearDownVpn()
        super.onDestroy()
    }

    private fun tearDownVpn() {
        if (activeInstance === this) {
            activeInstance = null
        }
        runCatching { vpnInterface?.close() }
        vpnInterface = null
        stopForegroundCompat()
        VpnManager.onServiceDisconnected()
    }

    private fun stopForegroundCompat() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            val existing = manager.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Velto Shield VPN",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Shows active country VPN tunnel status for Velto-Browser"
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(
        countryName: String,
        city: String,
        relayCount: Int,
        exitHostLabel: String
    ): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val disconnectIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, VeltoVpnService::class.java).apply { action = ACTION_DISCONNECT },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val detail = if (relayCount > 0 && exitHostLabel.isNotBlank()) {
            "$countryName ($city) · Exit $exitHostLabel ($relayCount active)"
        } else {
            "$countryName ($city) · DNS Shield Active"
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Velto VPN · ${VpnConnectionStatus.CONNECTED.label}")
            .setContentText(detail)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .addAction(0, "Disconnect", disconnectIntent)
            .build()
    }

    companion object {
        private const val TAG = "VeltoVpnService"
        private const val CHANNEL_ID = "velto_vpn_channel"
        private const val NOTIFICATION_ID = 4207

        @Volatile
        var activeInstance: VeltoVpnService? = null
            private set

        fun protectSocket(socket: Socket): Boolean {
            val svc = activeInstance ?: return false
            return runCatching { svc.protect(socket) }.getOrDefault(false)
        }

        const val ACTION_CONNECT = "com.example.vpn.ACTION_CONNECT"
        const val ACTION_DISCONNECT = "com.example.vpn.ACTION_DISCONNECT"

        const val EXTRA_COUNTRY_CODE = "extra_country_code"
        const val EXTRA_COUNTRY_NAME = "extra_country_name"
        const val EXTRA_CITY = "extra_city"
        const val EXTRA_DNS_PRIMARY = "extra_dns_primary"
        const val EXTRA_DNS_SECONDARY = "extra_dns_secondary"
        const val EXTRA_PROXY_HOST = "extra_proxy_host"
        const val EXTRA_PROXY_PORT = "extra_proxy_port"
        const val EXTRA_RELAY_COUNT = "extra_relay_count"
        const val EXTRA_EXIT_HOST_LABEL = "extra_exit_host_label"
    }
}
