package com.example.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.widget.RemoteViews
import com.example.R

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

// 3. Privacy Shield Counter (2x1)
class VeltoShieldWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val snap = VeltoWidgetHelper.readSnapshot(context)
        appWidgetIds.forEach { appWidgetId ->
            val views = RemoteViews(context.packageName, R.layout.widget_shield)
            views.setTextViewText(R.id.widget_shield_count, "${snap.blockedCount} blocked")
            views.setTextViewText(R.id.widget_shield_saved, VeltoWidgetHelper.formatDataSaved(snap.dataSavedMb))
            views.setOnClickPendingIntent(
                R.id.widget_shield_root,
                VeltoWidgetHelper.launchPendingIntent(context, 301, "velto://shield")
            )
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}

// 4. VPN Quick Status (2x1)
class VeltoVpnWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val snap = VeltoWidgetHelper.readSnapshot(context)
        val statusText = when {
            snap.vpnConnected -> "Connected"
            snap.vpnConnecting -> "Connecting..."
            else -> "Disconnected"
        }
        val countryText = when {
            snap.vpnConnected -> "${snap.vpnCountryCode} · ${snap.vpnCountryName}"
            snap.vpnConnecting -> "Routing ${snap.vpnCountryCode}..."
            else -> "Tap to connect"
        }
        appWidgetIds.forEach { appWidgetId ->
            val views = RemoteViews(context.packageName, R.layout.widget_vpn)
            views.setTextViewText(R.id.widget_vpn_status, statusText)
            views.setTextViewText(R.id.widget_vpn_country, countryText)
            views.setOnClickPendingIntent(
                R.id.widget_vpn_root,
                VeltoWidgetHelper.launchPendingIntent(context, 401, "velto://vpn")
            )
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}

// 5. Network Speed Test (3x1)
class VeltoSpeedTestWidgetProvider : AppWidgetProvider() {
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
            val pi = VeltoWidgetHelper.launchPendingIntent(context, 501, "velto://speedtest")
            views.setOnClickPendingIntent(R.id.widget_speed_root, pi)
            views.setOnClickPendingIntent(R.id.widget_speed_go, pi)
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
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val snap = VeltoWidgetHelper.readSnapshot(context)
        appWidgetIds.forEach { appWidgetId ->
            val views = RemoteViews(context.packageName, R.layout.widget_hub)
            views.setTextViewText(R.id.widget_hub_shield, "${snap.blockedCount} blk")
            views.setTextViewText(
                R.id.widget_hub_vpn,
                if (snap.vpnConnected) "VPN · ${snap.vpnCountryCode}" else "VPN"
            )
            views.setOnClickPendingIntent(
                R.id.widget_hub_shield,
                VeltoWidgetHelper.launchPendingIntent(context, 801, "velto://shield")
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
                VeltoWidgetHelper.launchPendingIntent(context, 806, "velto://vpn")
            )
            views.setOnClickPendingIntent(
                R.id.widget_hub_speed,
                VeltoWidgetHelper.launchPendingIntent(context, 807, "velto://speedtest")
            )
            views.setOnClickPendingIntent(
                R.id.widget_hub_ai,
                VeltoWidgetHelper.launchPendingIntent(context, 808, null, VeltoWidgetHelper.ACTION_OPEN_AI)
            )
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
