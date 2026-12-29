package com.example.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.widget.RemoteViews
import com.example.MainActivity
import com.example.R
import com.example.browser.VeltoDownloadNotifications
import com.example.model.VpnConnectionStatus
import com.example.network.NetworkSpeedTestEngine
import com.example.vpn.VpnManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

// 1. Chrome-style Search Pill Bar Widget
class VeltoSearchWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { appWidgetId ->
            val views = RemoteViews(context.packageName, R.layout.widget_search_bar)
            views.setOnClickPendingIntent(
                R.id.widget_search_root,
                VeltoWidgetHelper.launchPendingIntent(context, 101, "velto://start", VeltoWidgetHelper.ACTION_FOCUS_SEARCH)
            )
            views.setOnClickPendingIntent(
                R.id.widget_search_voice,
                VeltoWidgetHelper.launchPendingIntent(context, 102, "velto://start", VeltoWidgetHelper.ACTION_OPEN_VOICE)
            )
            views.setOnClickPendingIntent(
                R.id.widget_search_qr,
                VeltoWidgetHelper.launchPendingIntent(context, 103, "velto://start", VeltoWidgetHelper.ACTION_OPEN_QR)
            )
            views.setOnClickPendingIntent(
                R.id.widget_search_ai,
                VeltoWidgetHelper.launchPendingIntent(context, 104, null, VeltoWidgetHelper.ACTION_OPEN_AI)
            )
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}

// 2. Quick Actions Dock (4x1)
class VeltoQuickActionsWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { appWidgetId ->
            val views = RemoteViews(context.packageName, R.layout.widget_quick_actions)
            views.setOnClickPendingIntent(
                R.id.widget_qa_newtab,
                VeltoWidgetHelper.launchPendingIntent(context, 201, "velto://start", VeltoWidgetHelper.ACTION_NEW_TAB)
            )
            views.setOnClickPendingIntent(
                R.id.widget_qa_incognito,
                VeltoWidgetHelper.launchPendingIntent(context, 202, "velto://incognito", VeltoWidgetHelper.ACTION_NEW_INCOGNITO)
            )
            views.setOnClickPendingIntent(
                R.id.widget_qa_bookmarks,
                VeltoWidgetHelper.launchPendingIntent(context, 203, "velto://bookmarks")
            )
            views.setOnClickPendingIntent(
                R.id.widget_qa_history,
                VeltoWidgetHelper.launchPendingIntent(context, 204, "velto://history")
            )
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}

// 3. Privacy Shield Counter (2x1) — refreshes live stats directly on home screen
class VeltoShieldWidgetProvider : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == VeltoWidgetHelper.ACTION_WIDGET_REFRESH_SHIELD) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, VeltoShieldWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                onUpdate(context, manager, ids)
            }
            VeltoWidgetHelper.refreshAllWidgets(context)
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val snap = VeltoWidgetHelper.readSnapshot(context)
        appWidgetIds.forEach { appWidgetId ->
            val views = RemoteViews(context.packageName, R.layout.widget_shield)
            views.setTextViewText(R.id.widget_shield_count, "${snap.blockedCount} blocked")
            views.setTextViewText(R.id.widget_shield_saved, VeltoWidgetHelper.formatDataSaved(snap.dataSavedMb))
            views.setOnClickPendingIntent(
                R.id.widget_shield_root,
                VeltoWidgetHelper.broadcastPendingIntent(
                    context,
                    301,
                    VeltoShieldWidgetProvider::class.java,
                    VeltoWidgetHelper.ACTION_WIDGET_REFRESH_SHIELD
                )
            )
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}

// 4. VPN Quick Status (2x1) — toggles VPN directly on the home screen
class VeltoVpnWidgetProvider : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == VeltoWidgetHelper.ACTION_WIDGET_TOGGLE_VPN) {
            val pendingResult = goAsync()
            val appContext = context.applicationContext
            widgetScope.launch {
                try {
                    handleWidgetVpnToggle(appContext)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val liveVpn = VpnManager.state.value
        val snap = VeltoWidgetHelper.readSnapshot(context)
        val isConnected = liveVpn.status == VpnConnectionStatus.CONNECTED || snap.vpnConnected
        val isConnecting = liveVpn.status == VpnConnectionStatus.CONNECTING || snap.vpnConnecting
        val countryCode = liveVpn.selectedCountry.code.ifBlank { snap.vpnCountryCode }
        val countryName = liveVpn.selectedCountry.countryName.ifBlank { snap.vpnCountryName }

        val statusText = when {
            isConnected -> "Connected"
            isConnecting -> "Connecting..."
            else -> "Disconnected"
        }
        val countryText = when {
            isConnected -> liveVpn.liveIpInfo?.ipAddress?.takeIf { it.isNotBlank() && it != "Checking..." && it != "Offline" } ?: "$countryCode · $countryName"
            isConnecting -> "Routing $countryCode..."
            else -> "Tap to toggle"
        }
        appWidgetIds.forEach { appWidgetId ->
            val views = RemoteViews(context.packageName, R.layout.widget_vpn)
            views.setTextViewText(R.id.widget_vpn_status, statusText)
            views.setTextViewText(R.id.widget_vpn_country, countryText)
            views.setOnClickPendingIntent(
                R.id.widget_vpn_root,
                VeltoWidgetHelper.broadcastPendingIntent(
                    context,
                    401,
                    VeltoVpnWidgetProvider::class.java,
                    VeltoWidgetHelper.ACTION_WIDGET_TOGGLE_VPN
                )
            )
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}

// 5. Network Speed Test (3x1) — runs real speed test in background & updates widget live
class VeltoSpeedTestWidgetProvider : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == VeltoWidgetHelper.ACTION_WIDGET_RUN_SPEEDTEST) {
            val pendingResult = goAsync()
            val appContext = context.applicationContext
            updateSpeedWidgetText(appContext, "Testing...", "Measuring ping & speed...")
            widgetScope.launch {
                try {
                    NetworkSpeedTestEngine.startTest(appContext)
                    var elapsedMs = 0L
                    while (elapsedMs < 18_000L) {
                        delay(700L)
                        elapsedMs += 700L
                        val st = NetworkSpeedTestEngine.state.value
                        if (!st.isRunning && elapsedMs > 1_200L) {
                            val dl = st.downloadMbps ?: 0.0
                            val ul = st.uploadMbps ?: 0.0
                            val ping = st.pingMs ?: 0
                            if (dl > 0.0) {
                                VeltoWidgetHelper.saveSnapshotAndRefresh(
                                    context = appContext,
                                    blockedCount = VeltoWidgetHelper.readSnapshot(appContext).blockedCount,
                                    dataSavedMb = VeltoWidgetHelper.readSnapshot(appContext).dataSavedMb,
                                    vpnConnected = VpnManager.state.value.status == VpnConnectionStatus.CONNECTED,
                                    vpnConnecting = VpnManager.state.value.status == VpnConnectionStatus.CONNECTING,
                                    vpnCountryCode = VpnManager.state.value.selectedCountry.code,
                                    vpnCountryName = VpnManager.state.value.selectedCountry.countryName,
                                    downloadMbps = dl,
                                    uploadMbps = ul,
                                    pingMs = ping,
                                    bookmarks = emptyList()
                                )
                                updateSpeedWidgetText(
                                    appContext,
                                    "${VeltoWidgetHelper.formatCompactSpeed(dl)} Mbps",
                                    "UL ${VeltoWidgetHelper.formatCompactSpeed(ul)} · $ping ms"
                                )
                            } else {
                                updateSpeedWidgetText(
                                    appContext,
                                    "Retry",
                                    st.errorMessage?.take(30) ?: "Check connection"
                                )
                            }
                            break
                        } else if (st.liveSpeedMbps > 0.0) {
                            updateSpeedWidgetText(
                                appContext,
                                "${VeltoWidgetHelper.formatCompactSpeed(st.liveSpeedMbps)} Mbps",
                                "${st.phase.name.lowercase().replaceFirstChar { it.uppercase() }}..."
                            )
                        }
                    }
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val snap = VeltoWidgetHelper.readSnapshot(context)
        val dlText = if (snap.hasSpeedResult) {
            "${VeltoWidgetHelper.formatCompactSpeed(snap.lastDownloadMbps)} Mbps"
        } else {
            "Ready"
        }
        val metaText = if (snap.hasSpeedResult) {
            "UL ${VeltoWidgetHelper.formatCompactSpeed(snap.lastUploadMbps)} · ${snap.lastPingMs} ms"
        } else {
            "Tap GO to test speed"
        }
        appWidgetIds.forEach { appWidgetId ->
            val views = RemoteViews(context.packageName, R.layout.widget_speedtest)
            views.setTextViewText(R.id.widget_speed_dl, dlText)
            views.setTextViewText(R.id.widget_speed_meta, metaText)
            val runPi = VeltoWidgetHelper.broadcastPendingIntent(
                context,
                501,
                VeltoSpeedTestWidgetProvider::class.java,
                VeltoWidgetHelper.ACTION_WIDGET_RUN_SPEEDTEST
            )
            views.setOnClickPendingIntent(R.id.widget_speed_go, runPi)
            views.setOnClickPendingIntent(R.id.widget_speed_root, runPi)
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}

// 6. Bookmarks 2x2 Quick Launch Grid (4x2)
class VeltoBookmarksWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val snap = VeltoWidgetHelper.readSnapshot(context)
        val fallback = listOf(
            "Start Page" to "velto://start",
            "Speed Test" to "velto://speedtest",
            "Velto VPN" to "velto://vpn",
            "Downloads" to "velto://downloads"
        )
        val slots = (snap.bookmarks + fallback).take(4)
        val slotIds = listOf(
            Triple(R.id.widget_bm_slot_1, R.id.widget_bm_title_1, R.id.widget_bm_host_1),
            Triple(R.id.widget_bm_slot_2, R.id.widget_bm_title_2, R.id.widget_bm_host_2),
            Triple(R.id.widget_bm_slot_3, R.id.widget_bm_title_3, R.id.widget_bm_host_3),
            Triple(R.id.widget_bm_slot_4, R.id.widget_bm_title_4, R.id.widget_bm_host_4)
        )
        appWidgetIds.forEach { appWidgetId ->
            val views = RemoteViews(context.packageName, R.layout.widget_bookmarks)
            views.setOnClickPendingIntent(
                R.id.widget_bm_all,
                VeltoWidgetHelper.launchPendingIntent(context, 600, "velto://bookmarks")
            )
            slotIds.forEachIndexed { idx, (containerId, titleId, hostId) ->
                val (title, url) = slots[idx]
                views.setTextViewText(titleId, title)
                views.setTextViewText(hostId, url.removePrefix("https://").removePrefix("http://").removePrefix("www."))
                views.setOnClickPendingIntent(
                    containerId,
                    VeltoWidgetHelper.launchPendingIntent(context, 601 + idx, url)
                )
            }
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}

// 7. Velto AI Ask Bar (4x1)
class VeltoAiWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { appWidgetId ->
            val views = RemoteViews(context.packageName, R.layout.widget_ai)
            val pi = VeltoWidgetHelper.launchPendingIntent(context, 701, null, VeltoWidgetHelper.ACTION_OPEN_AI)
            views.setOnClickPendingIntent(R.id.widget_ai_root, pi)
            views.setOnClickPendingIntent(R.id.widget_ai_cta, pi)
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}

// 8. Velto Command Hub (4x2 Hero Widget)
class VeltoHubWidgetProvider : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            VeltoWidgetHelper.ACTION_WIDGET_TOGGLE_VPN -> {
                val pendingResult = goAsync()
                val appContext = context.applicationContext
                widgetScope.launch {
                    try {
                        handleWidgetVpnToggle(appContext)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
            VeltoWidgetHelper.ACTION_WIDGET_REFRESH_SHIELD -> {
                VeltoWidgetHelper.refreshAllWidgets(context)
            }
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val snap = VeltoWidgetHelper.readSnapshot(context)
        val liveVpn = VpnManager.state.value
        val vpnOn = liveVpn.status == VpnConnectionStatus.CONNECTED || snap.vpnConnected
        val vpnBusy = liveVpn.status == VpnConnectionStatus.CONNECTING || snap.vpnConnecting
        val vpnCode = liveVpn.selectedCountry.code.ifBlank { snap.vpnCountryCode }
        appWidgetIds.forEach { appWidgetId ->
            val views = RemoteViews(context.packageName, R.layout.widget_hub)
            views.setTextViewText(R.id.widget_hub_shield, "${snap.blockedCount} blk")
            views.setTextViewText(
                R.id.widget_hub_vpn,
                when {
                    vpnOn -> "VPN · $vpnCode"
                    vpnBusy -> "VPN..."
                    else -> "VPN"
                }
            )
            views.setOnClickPendingIntent(
                R.id.widget_hub_shield,
                VeltoWidgetHelper.broadcastPendingIntent(
                    context,
                    801,
                    VeltoHubWidgetProvider::class.java,
                    VeltoWidgetHelper.ACTION_WIDGET_REFRESH_SHIELD
                )
            )
            views.setOnClickPendingIntent(
                R.id.widget_hub_search,
                VeltoWidgetHelper.launchPendingIntent(context, 802, "velto://start", VeltoWidgetHelper.ACTION_FOCUS_SEARCH)
            )
            views.setOnClickPendingIntent(
                R.id.widget_hub_voice,
                VeltoWidgetHelper.launchPendingIntent(context, 803, "velto://start", VeltoWidgetHelper.ACTION_OPEN_VOICE)
            )
            views.setOnClickPendingIntent(
                R.id.widget_hub_qr,
                VeltoWidgetHelper.launchPendingIntent(context, 804, "velto://start", VeltoWidgetHelper.ACTION_OPEN_QR)
            )
            views.setOnClickPendingIntent(
                R.id.widget_hub_incognito,
                VeltoWidgetHelper.launchPendingIntent(context, 805, "velto://incognito", VeltoWidgetHelper.ACTION_NEW_INCOGNITO)
            )
            views.setOnClickPendingIntent(
                R.id.widget_hub_vpn,
                VeltoWidgetHelper.broadcastPendingIntent(
                    context,
                    806,
                    VeltoHubWidgetProvider::class.java,
                    VeltoWidgetHelper.ACTION_WIDGET_TOGGLE_VPN
                )
            )
            views.setOnClickPendingIntent(
                R.id.widget_hub_speed,
                VeltoWidgetHelper.broadcastPendingIntent(
                    context,
                    807,
                    VeltoSpeedTestWidgetProvider::class.java,
                    VeltoWidgetHelper.ACTION_WIDGET_RUN_SPEEDTEST
                )
            )
            views.setOnClickPendingIntent(
                R.id.widget_hub_ai,
                VeltoWidgetHelper.launchPendingIntent(context, 808, null, VeltoWidgetHelper.ACTION_OPEN_AI)
            )
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}

private fun handleWidgetVpnToggle(appContext: Context) {
    val currentStatus = VpnManager.state.value.status
    if (currentStatus == VpnConnectionStatus.CONNECTED || currentStatus == VpnConnectionStatus.CONNECTING) {
        updateVpnWidgetText(appContext, "Disconnecting...", "Closing tunnel")
        VpnManager.stopVpn(appContext)
        updateVpnWidgetText(appContext, "Disconnected", "Tap to toggle")
        VeltoWidgetHelper.refreshAllWidgets(appContext)
        return
    }
    val prepareIntent = VpnService.prepare(appContext)
    if (prepareIntent != null) {
        // Android requires a one-time foreground VPN permission consent dialog
        val openVpn = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(VeltoDownloadNotifications.EXTRA_NAVIGATE_PAGE, "velto://vpn")
        }
        runCatching { appContext.startActivity(openVpn) }
        return
    }
    val country = VpnManager.state.value.selectedCountry
    updateVpnWidgetText(appContext, "Connecting...", "Finding ${country.code} exit node...")
    VpnManager.startVpn(appContext, country)
    // Wait briefly so the widget displays the live outcome right on the home screen
    var waited = 0L
    while (waited < 12_000L) {
        Thread.sleep(600L)
        waited += 600L
        val st = VpnManager.state.value
        if (st.status == VpnConnectionStatus.CONNECTED) {
            updateVpnWidgetText(
                appContext,
                "Connected",
                st.liveIpInfo?.ipAddress?.takeIf { it.isNotBlank() && it != "Checking..." }
                    ?: "${st.selectedCountry.code} · ${st.selectedCountry.countryName}"
            )
            VeltoWidgetHelper.refreshAllWidgets(appContext)
            return
        }
        if (st.status == VpnConnectionStatus.DISCONNECTED) {
            updateVpnWidgetText(appContext, "Retry VPN", st.statusNote.take(28).ifBlank { "No relay found" })
            VeltoWidgetHelper.refreshAllWidgets(appContext)
            return
        }
    }
    VeltoWidgetHelper.refreshAllWidgets(appContext)
}

private fun updateVpnWidgetText(context: Context, status: String, subtitle: String) {
    val manager = AppWidgetManager.getInstance(context)
    val ids = manager.getAppWidgetIds(ComponentName(context, VeltoVpnWidgetProvider::class.java))
    ids.forEach { id ->
        val views = RemoteViews(context.packageName, R.layout.widget_vpn)
        views.setTextViewText(R.id.widget_vpn_status, status)
        views.setTextViewText(R.id.widget_vpn_country, subtitle)
        views.setOnClickPendingIntent(
            R.id.widget_vpn_root,
            VeltoWidgetHelper.broadcastPendingIntent(
                context,
                401,
                VeltoVpnWidgetProvider::class.java,
                VeltoWidgetHelper.ACTION_WIDGET_TOGGLE_VPN
            )
        )
        manager.updateAppWidget(id, views)
    }
}

private fun updateSpeedWidgetText(context: Context, dlText: String, metaText: String) {
    val manager = AppWidgetManager.getInstance(context)
    val ids = manager.getAppWidgetIds(ComponentName(context, VeltoSpeedTestWidgetProvider::class.java))
    ids.forEach { id ->
        val views = RemoteViews(context.packageName, R.layout.widget_speedtest)
        views.setTextViewText(R.id.widget_speed_dl, dlText)
        views.setTextViewText(R.id.widget_speed_meta, metaText)
        val runPi = VeltoWidgetHelper.broadcastPendingIntent(
            context,
            501,
            VeltoSpeedTestWidgetProvider::class.java,
            VeltoWidgetHelper.ACTION_WIDGET_RUN_SPEEDTEST
        )
        views.setOnClickPendingIntent(R.id.widget_speed_go, runPi)
        views.setOnClickPendingIntent(R.id.widget_speed_root, runPi)
        manager.updateAppWidget(id, views)
    }
}
