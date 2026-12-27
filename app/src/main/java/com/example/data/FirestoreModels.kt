package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class FirestoreUserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val darkMode: Boolean = false,
    val showBookmarksBar: Boolean = true,
    val zoomPercent: Int = 100,
    val bottomAddressBar: Boolean = false,
    val desktopSite: Boolean = false,
    val adBlockerEnabled: Boolean = true,
    val trackerShieldEnabled: Boolean = true,
    val httpsOnlyEnabled: Boolean = true,
    val searchEngine: String = "GOOGLE",
    val wallpaperIndex: Int = 0,
    val themeStyle: String = "VELTO_OCEAN",
    val fontStyle: String = "INTER_MODERN",
    val cornerStyle: String = "ROUNDED",
    val totalTrackersBlocked: Int = 0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreBookmark(
    @DocumentId val id: String = "",
    val title: String = "",
    val url: String = "",
    val folder: String = "Bookmarks Bar",
    val createdAtLabel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreSpeedDial(
    @DocumentId val id: String = "",
    val title: String = "",
    val url: String = "",
    val badge: String = "",
    val colorIndex: Int = 0,
    val sortOrder: Int = 0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreHistory(
    @DocumentId val id: String = "",
    val title: String = "",
    val url: String = "",
    val timeLabel: String = "",
    val groupName: String = "TODAY",
    val visitedAtMs: Long = 0L,
    val domain: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreExtension(
    @DocumentId val id: String = "",
    val name: String = "",
    val version: String = "1.0.0",
    val description: String = "",
    val capabilitySummary: String = "",
    val category: String = "General",
    val accentIndex: Int = 0,
    val enabled: Boolean = true,
    val builtIn: Boolean = false,
    val scriptKey: String = "",
    val urlPattern: String = "*",
    val customJs: String = "",
    val customCss: String = "",
    val sourceLabel: String = "Velto Built-in",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreShieldStats(
    @DocumentId val id: String = "",
    val adsBlocked: Int = 0,
    val youtubeAdsBlocked: Int = 0,
    val trackersBlocked: Int = 0,
    val totalBlocked: Int = 0,
    val savedBytes: Long = 0L,
    val topDomainsJson: String = "[]",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestorePassword(
    @DocumentId val id: String = "",
    val siteName: String = "",
    val siteUrl: String = "",
    val username: String = "",
    val encryptedPassword: String = "",
    val notes: String = "",
    val updatedAtLabel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreDesktopConfig(
    @DocumentId val id: String = "",
    val themeId: String = "AuroraViolet",
    val uiLayoutId: String = "VeltoModern",
    val accentPreset: String = "NeonViolet",
    val customWallpaperFile: String = "",
    val wallpaperBlurPx: Int = 10,
    val wallpaperDimPercent: Int = 28,
    val sidebarExpanded: Boolean = true,
    val youTubeAdBlockEnabled: Boolean = true,
    val customProxyAddress: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreDownload(
    @DocumentId val id: String = "",
    val fileName: String = "",
    val url: String = "",
    val totalBytes: Long = 0L,
    val downloadedBytes: Long = 0L,
    val status: String = "Completed",
    val speedLabel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FirestoreSpeedTestHistory(
    @DocumentId val id: String = "",
    val networkLabel: String = "",
    val pingMs: Int = 0,
    val jitterMs: Int = 0,
    val packetLossPercent: Int = 0,
    val downloadMbps: Double = 0.0,
    val uploadMbps: Double = 0.0,
    val timestampLabel: String = "",
    val dateKey: String = "",
    val dateLabel: String = "",
    val testedAtMs: Long = 0L,
    val ispName: String = "",
    val publicIp: String = "",
    val locationLabel: String = "",
    val serverLabel: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)


