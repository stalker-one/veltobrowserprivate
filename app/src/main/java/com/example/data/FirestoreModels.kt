package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.ServerTimestamp

@Keep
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
data class FirestoreHistory(
    @DocumentId val id: String = "",
    val title: String = "",
    val url: String = "",
    val timeLabel: String = "",
    val groupName: String = "TODAY",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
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
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
