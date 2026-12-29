package com.example.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.MainActivity
import com.example.browser.VeltoDownloadNotifications
import com.example.model.BookmarkItem
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class VeltoWidgetSnapshot(
    val blockedCount: Int = 0,
    val dataSavedMb: Double = 0.0,
    val vpnConnected: Boolean = false,
    val vpnConnecting: Boolean = false,
    val vpnCountryCode: String = "US",
    val vpnCountryName: String = "United States",
    val lastDownloadMbps: Double = 0.0,
    val lastUploadMbps: Double = 0.0,
    val lastPingMs: Int = 0,
    val hasSpeedResult: Boolean = false,
    val bookmarks: List<Pair<String, String>> = emptyList()
)

data class VeltoWidgetCatalogItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val sizeLabel: String,
    val providerClass: Class<out AppWidgetProvider>
)

object VeltoWidgetHelper {
    const val EXTRA_WIDGET_ACTION = "extra_velto_widget_action"
    const val ACTION_FOCUS_SEARCH = "focus_search"
    const val ACTION_NEW_TAB = "new_tab"
    const val ACTION_NEW_INCOGNITO = "new_incognito"
    const val ACTION_OPEN_QR = "open_qr"
    const val ACTION_OPEN_AI = "open_ai"
    const val ACTION_OPEN_VOICE = "open_voice"

    // Direct on-screen widget broadcast actions (do not open the app)
    const val ACTION_WIDGET_TOGGLE_VPN = "com.example.widgets.ACTION_TOGGLE_VPN"
    const val ACTION_WIDGET_RUN_SPEEDTEST = "com.example.widgets.ACTION_RUN_SPEEDTEST"
    const val ACTION_WIDGET_REFRESH_SHIELD = "com.example.widgets.ACTION_REFRESH_SHIELD"

    private const val PREFS_NAME = "velto_widget_cache"
    private const val KEY_BLOCKED = "blocked_count"
    private const val KEY_SAVED_MB = "saved_mb"
    private const val KEY_VPN_CONNECTED = "vpn_connected"
    private const val KEY_VPN_CONNECTING = "vpn_connecting"
    private const val KEY_VPN_CODE = "vpn_code"
    private const val KEY_VPN_NAME = "vpn_name"
    private const val KEY_DL_MBPS = "dl_mbps"
    private const val KEY_UL_MBPS = "ul_mbps"
    private const val KEY_PING_MS = "ping_ms"
    private const val KEY_HAS_SPEED = "has_speed"
    private const val KEY_BOOKMARKS = "bookmarks_json"

    val catalog: List<VeltoWidgetCatalogItem> = listOf(
        VeltoWidgetCatalogItem(
            id = "search_bar",
            title = "Search Pill Bar",
            subtitle = "Chrome-style omnibox with Voice, QR & AI",
            sizeLabel = "4 × 1",
            providerClass = VeltoSearchWidgetProvider::class.java
        ),
        VeltoWidgetCatalogItem(
            id = "quick_actions",
            title = "Quick Actions Dock",
            subtitle = "New Tab, Private, Saved & History shortcuts",
            sizeLabel = "4 × 1",
            providerClass = VeltoQuickActionsWidgetProvider::class.java
        ),
        VeltoWidgetCatalogItem(
            id = "shield",
            title = "Privacy Shield",
            subtitle = "Live blocked trackers & bandwidth saved",
            sizeLabel = "2 × 1",
            providerClass = VeltoShieldWidgetProvider::class.java
        ),
        VeltoWidgetCatalogItem(
            id = "vpn",
            title = "VPN Quick Status",
            subtitle = "Tunnel status & active country node",
            sizeLabel = "2 × 1",
            providerClass = VeltoVpnWidgetProvider::class.java
        ),
        VeltoWidgetCatalogItem(
            id = "speedtest",
            title = "Network Speed Test",
            subtitle = "Last DL/UL/Ping readout with 1-tap GO",
            sizeLabel = "3 × 1",
            providerClass = VeltoSpeedTestWidgetProvider::class.java
        ),
        VeltoWidgetCatalogItem(
            id = "bookmarks",
            title = "Quick Bookmarks Grid",
            subtitle = "2 × 2 launcher for your favorite sites",
            sizeLabel = "4 × 2",
            providerClass = VeltoBookmarksWidgetProvider::class.java
        ),
        VeltoWidgetCatalogItem(
            id = "ai",
            title = "Velto AI Ask Bar",
            subtitle = "Instant free AI research from home screen",
            sizeLabel = "4 × 1",
            providerClass = VeltoAiWidgetProvider::class.java
        ),
        VeltoWidgetCatalogItem(
            id = "hub",
            title = "Velto Command Hub",
            subtitle = "Hero search bar, Shield badge & quick tools",
            sizeLabel = "4 × 2",
            providerClass = VeltoHubWidgetProvider::class.java
        )
    )

    fun saveSnapshotAndRefresh(
        context: Context,
        blockedCount: Int,
        dataSavedMb: Double,
        vpnConnected: Boolean,
        vpnConnecting: Boolean,
        vpnCountryCode: String,
        vpnCountryName: String,
        downloadMbps: Double?,
        uploadMbps: Double?,
        pingMs: Int?,
        bookmarks: List<BookmarkItem>
    ) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val bmArray = JSONArray()
        bookmarks.take(4).forEach { bm ->
            bmArray.put(
                JSONObject().apply {
                    put("t", bm.title.take(24))
                    put("u", bm.url)
                }
            )
        }
        prefs.edit().apply {
            putInt(KEY_BLOCKED, blockedCount.coerceAtLeast(0))
            putFloat(KEY_SAVED_MB, dataSavedMb.toFloat().coerceAtLeast(0f))
            putBoolean(KEY_VPN_CONNECTED, vpnConnected)
            putBoolean(KEY_VPN_CONNECTING, vpnConnecting)
            putString(KEY_VPN_CODE, vpnCountryCode.ifBlank { "US" })
            putString(KEY_VPN_NAME, vpnCountryName.ifBlank { "United States" })
            if (downloadMbps != null && downloadMbps > 0.0) {
                putBoolean(KEY_HAS_SPEED, true)
                putFloat(KEY_DL_MBPS, downloadMbps.toFloat())
                putFloat(KEY_UL_MBPS, (uploadMbps ?: 0.0).toFloat())
                putInt(KEY_PING_MS, pingMs ?: 0)
            }
            putString(KEY_BOOKMARKS, bmArray.toString())
            apply()
        }
        refreshAllWidgets(context)
    }

    fun readSnapshot(context: Context): VeltoWidgetSnapshot {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val parsedBookmarks = mutableListOf<Pair<String, String>>()
        val rawJson = prefs.getString(KEY_BOOKMARKS, null)
        if (!rawJson.isNullOrBlank()) {
            runCatching {
                val arr = JSONArray(rawJson)
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val title = obj.optString("t").trim()
                    val url = obj.optString("u").trim()
                    if (title.isNotEmpty() && url.isNotEmpty()) {
                        parsedBookmarks.add(title to url)
                    }
                }
            }
        }
        return VeltoWidgetSnapshot(
            blockedCount = prefs.getInt(KEY_BLOCKED, 0),
            dataSavedMb = prefs.getFloat(KEY_SAVED_MB, 0f).toDouble(),
            vpnConnected = prefs.getBoolean(KEY_VPN_CONNECTED, false),
            vpnConnecting = prefs.getBoolean(KEY_VPN_CONNECTING, false),
            vpnCountryCode = prefs.getString(KEY_VPN_CODE, "US") ?: "US",
            vpnCountryName = prefs.getString(KEY_VPN_NAME, "United States") ?: "United States",
            lastDownloadMbps = prefs.getFloat(KEY_DL_MBPS, 0f).toDouble(),
            lastUploadMbps = prefs.getFloat(KEY_UL_MBPS, 0f).toDouble(),
            lastPingMs = prefs.getInt(KEY_PING_MS, 0),
            hasSpeedResult = prefs.getBoolean(KEY_HAS_SPEED, false),
            bookmarks = parsedBookmarks
        )
    }

    fun refreshAllWidgets(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        catalog.forEach { item ->
            val component = ComponentName(context, item.providerClass)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isNotEmpty()) {
                val intent = Intent(context, item.providerClass).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
                }
                context.sendBroadcast(intent)
            }
        }
    }

    fun requestPinWidget(
        context: Context,
        providerClass: Class<out AppWidgetProvider>
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        val manager = AppWidgetManager.getInstance(context)
        if (!manager.isRequestPinAppWidgetSupported) return false
        val component = ComponentName(context, providerClass)
        return runCatching {
            manager.requestPinAppWidget(component, null, null)
        }.getOrDefault(false)
    }

    fun launchPendingIntent(
        context: Context,
        requestCode: Int,
        navigatePage: String? = null,
        widgetAction: String? = null
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (!navigatePage.isNullOrBlank()) {
                putExtra(VeltoDownloadNotifications.EXTRA_NAVIGATE_PAGE, navigatePage)
            }
            if (!widgetAction.isNullOrBlank()) {
                putExtra(EXTRA_WIDGET_ACTION, widgetAction)
            }
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun broadcastPendingIntent(
        context: Context,
        requestCode: Int,
        receiverClass: Class<out AppWidgetProvider>,
        action: String
    ): PendingIntent {
        val intent = Intent(context, receiverClass).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun formatCompactSpeed(mbps: Double): String {
        return if (mbps >= 100.0) String.format(Locale.US, "%.0f", mbps)
        else String.format(Locale.US, "%.1f", mbps)
    }

    fun formatDataSaved(mb: Double): String {
        return String.format(Locale.US, "%.2f MB saved", mb)
    }
}
