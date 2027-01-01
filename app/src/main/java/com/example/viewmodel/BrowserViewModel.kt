package com.example.viewmodel

import android.app.Application
import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.util.Log
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.browser.ApkInstallResult
import com.example.browser.ApkPreflightResult
import com.example.browser.ChromeExtensionImporter
import com.example.browser.FastDownloadEngine
import com.example.browser.FileChecksumResult
import com.example.browser.LocalApkUpdater
import com.example.browser.VeltoDownloadManager
import com.example.browser.WebViewPool
import com.example.data.BookmarkHtmlCodec
import com.example.data.BrowserRepository
import com.example.data.FirestorePassword
import com.example.data.OnlineExtensionCatalog
import com.example.data.PasswordVaultStore
import com.example.data.VeltoBackupManager
import com.example.firebase.ensureFirebaseAndAppCheckInitialized
import com.example.firebase.getAppCheckModeLabel
import com.example.firebase.signOutGoogle
import com.example.network.LiveWebAssistantClient
import com.example.model.AiUiState
import com.example.model.AppUpdateState
import com.example.model.AppearanceMode
import com.example.model.BookmarkItem
import com.example.model.BrowserSettings
import com.example.model.DetectedMediaItem
import com.example.model.DownloadItem
import com.example.model.DownloadSettings
import com.example.model.DownloadStatus
import com.example.model.ExtensionItem
import com.example.model.FontStyle
import com.example.model.HistoryGroup
import com.example.model.HistoryItem
import com.example.model.LocalApkInspection
import com.example.model.OnlineExtensionCatalogItem
import com.example.model.PendingPasswordSavePrompt
import com.example.model.SavedPasswordItem
import com.example.model.SearchEngine
import com.example.model.ShieldBlockCategory
import com.example.model.ShieldDomainStat
import com.example.model.ShieldStatistics
import com.example.model.SidebarPosition
import com.example.model.SpeedDialItem
import com.example.model.SpeedTestHistoryEntry
import com.example.model.StartupBehavior
import com.example.model.TabStripDensity
import com.example.model.ThemeStyle
import com.example.model.UiCornerStyle
import com.example.model.UpdateDownloadUiState
import com.example.model.VeltoPage
import com.example.network.NetworkSpeedTestEngine
import com.google.firebase.firestore.FirebaseFirestore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

private const val TAG = "BrowserViewModel"

@Immutable
data class BrowserUiState(
    val userId: String = "",
    val userDisplayName: String = "",
    val userEmail: String = "",
    val isSignedIn: Boolean = false,
    val isCloudSynced: Boolean = false,
    val settings: BrowserSettings = BrowserSettings(),
    val speedDial: List<SpeedDialItem> = emptyList(),
    val bookmarks: List<BookmarkItem> = emptyList(),
    val history: List<HistoryItem> = emptyList(),
    val downloads: List<DownloadItem> = emptyList(),
    val extensions: List<ExtensionItem> = emptyList(),
    val savedPasswords: List<SavedPasswordItem> = emptyList(),
    val vaultEntryCount: Int = 0,
    val isVaultPinEnabled: Boolean = false,
    val isSystemLockEnabled: Boolean = false,
    val isVaultUnlocked: Boolean = true,
    val isLoginFieldFocused: Boolean = false,
    val pendingPasswordSavePrompt: PendingPasswordSavePrompt? = null,
    val onlineCatalog: List<OnlineExtensionCatalogItem> = OnlineExtensionCatalog.defaultCatalog,
    val aiSuggestedExtensions: List<OnlineExtensionCatalogItem> = emptyList(),
    val isSearchingOnlineExtensions: Boolean = false,
    val onlineExtensionError: String? = null,
    val totalTrackersBlocked: Int = 0,
    val shieldStats: ShieldStatistics = ShieldStatistics(),
    val showShieldDashboard: Boolean = false,
    val localApkInspection: LocalApkInspection? = null,
    val appUpdateState: AppUpdateState = AppUpdateState.Idle,
    val showUpdateModal: Boolean = false,
    val updateDownloadUiState: UpdateDownloadUiState = UpdateDownloadUiState.Idle,
    val showAiSheet: Boolean = false,
    val aiPromptLabel: String = "",
    val aiUiState: AiUiState = AiUiState.Idle,
    val pendingViewDownloadId: String? = null,
    val downloadSettings: DownloadSettings = DownloadSettings(),
    val readerModeActive: Boolean = false,
    val detectedMediaItems: List<DetectedMediaItem> = emptyList(),
    val isScanningMedia: Boolean = false,
    val speedTestHistory: List<SpeedTestHistoryEntry> = emptyList(),
    val installedWebApps: List<com.example.model.InstalledWebApp> = emptyList(),
    val cacheSizeBytes: Long = 0L,
    val toastMessage: String? = null
) {
    val activeDownloadCount: Int
        get() = downloads.count { it.status == DownloadStatus.DOWNLOADING }

    val enabledExtensionCount: Int
        get() = extensions.count { it.isEnabled }

    val darkReaderEnabled: Boolean
        get() = extensions.any { it.scriptKey == "dark_reader" && it.isEnabled }

    val youtubeAdBlockEnabled: Boolean
        get() = extensions.any { it.scriptKey == "youtube_total_adblock" && it.isEnabled } ||
            (settings.adBlockerEnabled && settings.trackerShieldEnabled)

    val sponsorBlockEnabled: Boolean
        get() = extensions.any {
            (it.scriptKey == "sponsorblock_skip" || it.scriptKey == "youtube_total_adblock") && it.isEnabled
        }

    val cookieHiderEnabled: Boolean
        get() = extensions.any { it.scriptKey == "cookie_hider" && it.isEnabled }

    val amoledWebEnabled: Boolean
        get() = extensions.any { it.scriptKey == "amoled_web" && it.isEnabled }

    val readerFocusEnabled: Boolean
        get() = extensions.any { it.scriptKey == "reader_focus" && it.isEnabled }

    val videoBoostEnabled: Boolean
        get() = extensions.any { it.scriptKey == "video_boost" && it.isEnabled }

    val utmStripperEnabled: Boolean
        get() = extensions.any { it.scriptKey == "utm_stripper" && it.isEnabled }

    val fakeFillEnabled: Boolean
        get() = extensions.any { it.scriptKey == "fake_fill" && it.isEnabled }

    val customExtensions: List<ExtensionItem>
        get() = extensions.filter {
            !it.isBuiltIn && (it.customJs.isNotBlank() || it.customCss.isNotBlank() || it.sourceLabel != "Velto Built-in")
        }

    val isVaultProtected: Boolean
        get() = isVaultPinEnabled || isSystemLockEnabled

    fun matchingPasswordsFor(url: String): List<SavedPasswordItem> =
        if (isVaultProtected && !isVaultUnlocked) emptyList()
        else PasswordVaultStore.findMatchingCredentials(savedPasswords, url)

    fun isBookmarked(url: String): Boolean =
        bookmarks.any { it.url.equals(url, ignoreCase = true) }

    fun isExtensionInstalled(id: String): Boolean =
        extensions.any { it.id == id }
}

class BrowserViewModel(
    application: Application,
    firestore: FirebaseFirestore? = null,
    userId: String = "local_device",
    userDisplayName: String = "Velto User",
    userEmail: String = "Local Mode (Sign in to sync)",
    isSignedIn: Boolean = firestore != null
) : AndroidViewModel(application) {

    private val authMetaPrefs by lazy {
        application.getSharedPreferences("velto_auth_meta", Context.MODE_PRIVATE)
    }

    private fun scopeCacheName(uid: String): String {
        val safe = uid.trim().ifBlank { "local_device" }.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return "velto_ui_cache_$safe"
    }

    private fun prefsForScope(uid: String) =
        getApplication<Application>().getSharedPreferences(scopeCacheName(uid), Context.MODE_PRIVATE)

    private data class CachedBootstrap(
        val userId: String,
        val displayName: String,
        val email: String,
        val isSignedIn: Boolean,
        val settings: BrowserSettings,
        val speedDial: List<SpeedDialItem>,
        val shieldStats: ShieldStatistics,
        val totalTrackersBlocked: Int
    )

    private val initialBootstrap: CachedBootstrap = run {
        val cachedSignedIn = userId == "local_device" &&
            runCatching { authMetaPrefs.getBoolean("cached_is_signed_in", false) }.getOrDefault(false)
        val cachedUid = if (cachedSignedIn) {
            runCatching { authMetaPrefs.getString("cached_user_id", null)?.takeIf { it.isNotBlank() } }.getOrNull()
        } else null
        val resolvedUid = cachedUid ?: userId
        val resolvedName = if (cachedUid != null) {
            runCatching { authMetaPrefs.getString("cached_display_name", null)?.takeIf { it.isNotBlank() } }.getOrNull()
                ?: "Velto User"
        } else userDisplayName.ifBlank { "Velto User" }
        val resolvedEmail = if (cachedUid != null) {
            runCatching { authMetaPrefs.getString("cached_email", null).orEmpty() }.getOrDefault("")
        } else userEmail
        val scopePrefs = runCatching { prefsForScope(resolvedUid) }.getOrNull()
        val cachedSettings = loadCachedSettings(resolvedUid) ?: BrowserSettings()
        val cachedSpeedDial = loadCachedSpeedDial(resolvedUid) ?: BrowserRepository.defaultSpeedDial()
        val cachedShield = loadCachedShieldStats(resolvedUid) ?: ShieldStatistics()
        val cachedTrackers = scopePrefs?.getInt("cached_trackers_blocked", 0)?.coerceAtLeast(0) ?: 0
        CachedBootstrap(
            userId = resolvedUid,
            displayName = resolvedName,
            email = resolvedEmail,
            isSignedIn = if (cachedUid != null) true else isSignedIn,
            settings = cachedSettings,
            speedDial = cachedSpeedDial,
            shieldStats = cachedShield,
            totalTrackersBlocked = maxOf(cachedTrackers, cachedShield.totalBlocked)
        )
    }

    @Volatile
    private var repository = BrowserRepository(
        context = application,
        firestore = firestore,
        userId = initialBootstrap.userId,
        userDisplayName = initialBootstrap.displayName,
        userEmail = initialBootstrap.email
    )

    private var cloudObserverJob: Job? = null
    private var currentSessionSignature = Triple(initialBootstrap.userId, initialBootstrap.isSignedIn, firestore != null)
    private var downloadPollJob: Job? = null
    private var toastJob: Job? = null
    private var aiJob: Job? = null
    private var lastAiQuery: String = ""
    private var lastAiLabel: String = ""
    private var lastAiPrompt: String = ""
    private var onlineSearchJob: Job? = null
    private var updateCheckJob: Job? = null
    private var modalUpdateJob: Job? = null
    private var shieldSyncDebounceJob: Job? = null
    @Volatile
    private var pendingCloudPasswords: List<FirestorePassword> = emptyList()
    @Volatile
    private var pushedLocalPasswordsForSession = false

    private val _uiState = MutableStateFlow(
        BrowserUiState(
            userId = initialBootstrap.userId,
            userDisplayName = initialBootstrap.displayName,
            userEmail = initialBootstrap.email,
            isSignedIn = initialBootstrap.isSignedIn,
            settings = initialBootstrap.settings,
            speedDial = initialBootstrap.speedDial,
            extensions = BrowserRepository.defaultBuiltInExtensions(),
            shieldStats = initialBootstrap.shieldStats,
            totalTrackersBlocked = initialBootstrap.totalTrackersBlocked
        )
    )
    val uiState: StateFlow<BrowserUiState> = _uiState.asStateFlow()

    private var localCachesLoaded = false

    init {
        NetworkSpeedTestEngine.attachHistoryScope(getApplication(), initialBootstrap.userId)
        NetworkSpeedTestEngine.setTestCompletedListener { entry ->
            onNetworkSpeedTestCompleted(entry)
        }
        viewModelScope.launch {
            VeltoDownloadManager.downloadsFlow.collect { liveDownloads ->
                _uiState.update { it.copy(downloads = liveDownloads) }
            }
        }
        viewModelScope.launch {
            VeltoDownloadManager.downloadSettingsFlow.collect { settings ->
                _uiState.update { it.copy(downloadSettings = settings) }
            }
        }
        if (firestore != null) {
            startSessionObservers(hasFirestore = true)
        }
    }

    fun loadLocalCachesAsync() {
        if (localCachesLoaded) return
        localCachesLoaded = true
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            val currentUserId = _uiState.value.userId
            val cachedSignedIn = currentUserId == "local_device" && authMetaPrefs.getBoolean("cached_is_signed_in", false)
            val cachedUid = if (cachedSignedIn) {
                authMetaPrefs.getString("cached_user_id", null)?.takeIf { it.isNotBlank() }
            } else null
            val resolvedUserId = cachedUid ?: currentUserId
            val resolvedName = if (cachedUid != null) {
                authMetaPrefs.getString("cached_display_name", null)?.takeIf { it.isNotBlank() } ?: "Velto User"
            } else {
                _uiState.value.userDisplayName.ifBlank { "Velto User" }
            }
            val resolvedEmail = if (cachedUid != null) {
                authMetaPrefs.getString("cached_email", null).orEmpty()
            } else {
                _uiState.value.userEmail
            }
            val scopePrefs = prefsForScope(resolvedUserId)
            val cachedSettings = loadCachedSettings(resolvedUserId)
            val cachedSpeedDial = loadCachedSpeedDial(resolvedUserId)
            val cachedTrackers = scopePrefs.getInt("cached_trackers_blocked", 0).coerceAtLeast(0)
            val cachedShieldStats = loadCachedShieldStats(resolvedUserId)

            VeltoDownloadManager.ensureInitialized(app, resolvedUserId)
            val savedDownloads = VeltoDownloadManager.downloadsFlow.value
            val cachedHistory = loadCachedHistory(resolvedUserId)
            NetworkSpeedTestEngine.attachHistoryScope(app, resolvedUserId)
            val cachedSpeedHistory = NetworkSpeedTestEngine.state.value.history
            val activeRepo = if (resolvedUserId != currentUserId) {
                BrowserRepository(
                    context = app,
                    firestore = null,
                    userId = resolvedUserId,
                    userDisplayName = resolvedName,
                    userEmail = resolvedEmail
                ).also { repository = it }
            } else repository
            val localCustom = activeRepo.loadCustomExtensions()
            val hasPin = PasswordVaultStore.hasVaultPin(app, resolvedUserId)
            val sysLock = PasswordVaultStore.isSystemLockEnabled(app, resolvedUserId)
            val isProtected = hasPin || sysLock
            val savedVault = if (isProtected) emptyList() else PasswordVaultStore.loadPasswords(app, resolvedUserId)
            val entryCount = if (isProtected) PasswordVaultStore.savedEntryCount(app, resolvedUserId) else savedVault.size

            _uiState.update { cur ->
                val resolvedShield = cachedShieldStats ?: ShieldStatistics()
                val resolvedBlockedTotal = maxOf(cachedTrackers, resolvedShield.totalBlocked)
                val mergedHist = (cur.history + cachedHistory)
                    .distinctBy { it.id }
                    .sortedByDescending { it.visitedAtMs }
                    .take(500)
                cur.copy(
                    userId = resolvedUserId,
                    userDisplayName = resolvedName,
                    userEmail = resolvedEmail,
                    isSignedIn = if (cachedUid != null) true else cur.isSignedIn,
                    settings = cachedSettings ?: BrowserSettings(),
                    speedDial = cachedSpeedDial ?: BrowserRepository.defaultSpeedDial(),
                    history = mergedHist,
                    speedTestHistory = cachedSpeedHistory,
                    downloads = savedDownloads,
                    extensions = mergeExtensionsWithLocalCustom(BrowserRepository.defaultBuiltInExtensions(), localCustom),
                    savedPasswords = savedVault,
                    vaultEntryCount = entryCount,
                    isVaultPinEnabled = hasPin,
                    isSystemLockEnabled = sysLock,
                    isVaultUnlocked = !isProtected,
                    shieldStats = resolvedShield,
                    totalTrackersBlocked = resolvedBlockedTotal
                )
            }

            if (savedDownloads.any { it.status == DownloadStatus.DOWNLOADING && it.systemDownloadId > 0L }) {
                withContext(Dispatchers.Main.immediate) {
                    startDownloadProgressPolling()
                }
            }
        }
    }

    fun attachCloudSession(
        firestore: FirebaseFirestore?,
        userId: String,
        displayName: String,
        email: String,
        isSignedIn: Boolean
    ) {
        val nextSignature = Triple(userId, isSignedIn, firestore != null)
        if (currentSessionSignature == nextSignature) return
        val accountChanged = currentSessionSignature.first != userId
        currentSessionSignature = nextSignature

        cloudObserverJob?.cancel()
        shieldSyncDebounceJob?.cancel()
        aiJob?.cancel()
        onlineSearchJob?.cancel()
        pendingCloudPasswords = emptyList()
        pushedLocalPasswordsForSession = false

        val app = getApplication<Application>()
        val currentRepo = BrowserRepository(
            context = app,
            firestore = firestore,
            userId = userId,
            userDisplayName = displayName,
            userEmail = email
        )
        repository = currentRepo

        if (isSignedIn && userId != "local_device") {
            saveCachedAuthSession(userId, displayName, email)
        } else if (!isSignedIn) {
            clearCachedAuthSession()
        }

        val scopePrefs = prefsForScope(userId)
        val scopedSettings = loadCachedSettings(userId) ?: BrowserSettings()
        val scopedSpeedDial = loadCachedSpeedDial(userId) ?: BrowserRepository.defaultSpeedDial()
        val scopedShield = loadCachedShieldStats(userId) ?: ShieldStatistics()
        val scopedBlockedTotal = maxOf(scopePrefs.getInt("cached_trackers_blocked", 0).coerceAtLeast(0), scopedShield.totalBlocked)
        val hasPin = PasswordVaultStore.hasVaultPin(app, userId)
        val sysLock = PasswordVaultStore.isSystemLockEnabled(app, userId)
        val isProtected = hasPin || sysLock
        val scopedVault = if (isProtected) emptyList() else PasswordVaultStore.loadPasswords(app, userId)
        val scopedEntryCount = if (isProtected) PasswordVaultStore.savedEntryCount(app, userId) else scopedVault.size

        _uiState.update { state ->
            state.copy(
                userId = userId,
                userDisplayName = displayName.ifBlank { "Velto User" },
                userEmail = email,
                isSignedIn = isSignedIn,
                isCloudSynced = false,
                settings = if (accountChanged) scopedSettings else state.settings,
                speedDial = if (accountChanged) scopedSpeedDial else state.speedDial,
                shieldStats = if (accountChanged) scopedShield else state.shieldStats,
                totalTrackersBlocked = if (accountChanged) scopedBlockedTotal else state.totalTrackersBlocked,
                bookmarks = if (accountChanged || !isSignedIn) emptyList() else state.bookmarks,
                history = if (accountChanged || !isSignedIn) emptyList() else state.history,
                extensions = if (accountChanged) BrowserRepository.defaultBuiltInExtensions() else state.extensions,
                savedPasswords = scopedVault,
                vaultEntryCount = scopedEntryCount,
                isVaultPinEnabled = hasPin,
                isSystemLockEnabled = sysLock,
                isVaultUnlocked = !isProtected,
                isLoginFieldFocused = false,
                pendingPasswordSavePrompt = null
            )
        }

        viewModelScope.launch {
            VeltoDownloadManager.ensureInitialized(app, userId)
        }
        startSessionObservers(hasFirestore = firestore != null)
    }

    private fun startSessionObservers(hasFirestore: Boolean) {
        cloudObserverJob?.cancel()
        val activeRepo = repository
        val scopeUserId = _uiState.value.userId
        val app = getApplication<Application>()
        cloudObserverJob = viewModelScope.launch {
            launch {
                withContext(Dispatchers.IO) {
                    VeltoDownloadManager.ensureInitialized(app, scopeUserId)
                }
                val liveDownloads = VeltoDownloadManager.downloadsFlow.value
                if (liveDownloads.any { it.status == DownloadStatus.DOWNLOADING && it.systemDownloadId > 0L }) {
                    startDownloadProgressPolling()
                }
                val (hasPin, sysLock) = withContext(Dispatchers.IO) {
                    PasswordVaultStore.hasVaultPin(app, scopeUserId) to
                        PasswordVaultStore.isSystemLockEnabled(app, scopeUserId)
                }
                val isProtected = hasPin || sysLock
                if (isProtected) {
                    val count = withContext(Dispatchers.IO) {
                        PasswordVaultStore.savedEntryCount(app, scopeUserId)
                    }
                    _uiState.update {
                        if (it.userId != scopeUserId) it
                        else it.copy(
                            isVaultPinEnabled = hasPin,
                            isSystemLockEnabled = sysLock,
                            isVaultUnlocked = false,
                            savedPasswords = emptyList(),
                            vaultEntryCount = count
                        )
                    }
                } else {
                    val vault = withContext(Dispatchers.IO) {
                        PasswordVaultStore.loadPasswords(app, scopeUserId)
                    }
                    _uiState.update {
                        if (it.userId != scopeUserId) it
                        else it.copy(
                            isVaultPinEnabled = false,
                            isSystemLockEnabled = false,
                            isVaultUnlocked = true,
                            savedPasswords = vault,
                            vaultEntryCount = vault.size
                        )
                    }
                }
                val localCustom = withContext(Dispatchers.IO) { activeRepo.loadCustomExtensions() }
                _uiState.update { state ->
                    if (state.userId != scopeUserId) state
                    else state.copy(
                        extensions = mergeExtensionsWithLocalCustom(
                            BrowserRepository.defaultBuiltInExtensions(),
                            localCustom
                        )
                    )
                }
            }
            if (!hasFirestore) return@launch

            launch(Dispatchers.IO) {
                activeRepo.ensureUserSeeded().onFailure { e ->
                    Log.w(TAG, "Cloud seeding issue", e)
                }
            }
            launch {
                activeRepo.observeProfile().collect { profile ->
                    var mergedSettings = profile.settings
                    _uiState.update { state ->
                        if (state.userId != scopeUserId) return@update state
                        val nextBlocked = maxOf(profile.totalTrackersBlocked, state.shieldStats.totalBlocked)
                        // Preserve local-only Chrome preferences so Firestore schema stays untouched
                        mergedSettings = profile.settings.copy(
                            appearanceMode = state.settings.appearanceMode,
                            searchSuggestionsEnabled = state.settings.searchSuggestionsEnabled,
                            doNotTrackEnabled = state.settings.doNotTrackEnabled,
                            blockThirdPartyCookies = state.settings.blockThirdPartyCookies,
                            safeBrowsingEnabled = state.settings.safeBrowsingEnabled,
                            blockPopupsEnabled = state.settings.blockPopupsEnabled,
                            forceDarkWebPages = state.settings.forceDarkWebPages,
                            javaScriptEnabled = state.settings.javaScriptEnabled,
                            homepageUrl = state.settings.homepageUrl,
                            startupBehavior = state.settings.startupBehavior
                        )
                        state.copy(
                            isCloudSynced = true,
                            settings = mergedSettings,
                            totalTrackersBlocked = nextBlocked
                        )
                    }
                    viewModelScope.launch(Dispatchers.IO) {
                        saveCachedSettings(scopeUserId, mergedSettings)
                        prefsForScope(scopeUserId).edit()
                            .putInt("cached_trackers_blocked", maxOf(profile.totalTrackersBlocked, _uiState.value.shieldStats.totalBlocked))
                            .apply()
                    }
                }
            }
            launch {
                var hydratedCloudShield = false
                activeRepo.observeShieldStats().collect { remoteStats ->
                    if (_uiState.value.userId != scopeUserId) return@collect
                    if (remoteStats == null) {
                        hydratedCloudShield = true
                        val localStats = _uiState.value.shieldStats
                        if (localStats.totalBlocked > 0 || localStats.savedBytes > 0L) {
                            launch(Dispatchers.IO) {
                                activeRepo.upsertShieldStats(localStats)
                            }
                        }
                        return@collect
                    }
                    val currentLocal = _uiState.value.shieldStats
                    val merged = if (hydratedCloudShield && remoteStats.totalBlocked == 0 && remoteStats.savedBytes == 0L) {
                        remoteStats
                    } else {
                        mergeShieldStats(currentLocal, remoteStats)
                    }
                    hydratedCloudShield = true
                    _uiState.update { state ->
                        if (state.userId != scopeUserId) state
                        else state.copy(
                            shieldStats = merged,
                            totalTrackersBlocked = merged.totalBlocked
                        )
                    }
                    launch(Dispatchers.IO) {
                        saveCachedShieldStats(scopeUserId, merged)
                        prefsForScope(scopeUserId).edit().putInt("cached_trackers_blocked", merged.totalBlocked).apply()
                        if (merged.totalBlocked > remoteStats.totalBlocked ||
                            merged.savedBytes > remoteStats.savedBytes
                        ) {
                            activeRepo.upsertShieldStats(merged)
                        }
                    }
                }
            }
            launch {
                activeRepo.observeCloudPasswords().collect { cloudList ->
                    if (_uiState.value.userId != scopeUserId) return@collect
                    pendingCloudPasswords = cloudList
                    val state = _uiState.value
                    if (!state.isVaultProtected || state.isVaultUnlocked) {
                        withContext(Dispatchers.IO) {
                            reconcileCloudPasswords(scopeUserId, activeRepo, cloudList)
                        }
                    } else if (cloudList.size > state.vaultEntryCount) {
                        _uiState.update { it.copy(vaultEntryCount = cloudList.size) }
                    }
                }
            }
            launch {
                activeRepo.observeSpeedDial().collect { items ->
                    if (_uiState.value.userId != scopeUserId) return@collect
                    if (items.isNotEmpty()) {
                        _uiState.update { it.copy(speedDial = items) }
                        viewModelScope.launch(Dispatchers.IO) {
                            saveCachedSpeedDial(scopeUserId, items)
                        }
                    }
                }
            }
            launch {
                activeRepo.observeBookmarks().collect { items ->
                    if (_uiState.value.userId == scopeUserId) {
                        _uiState.update { it.copy(bookmarks = items) }
                    }
                }
            }
            launch {
                val cachedHist = withContext(Dispatchers.IO) { loadCachedHistory(scopeUserId) }
                if (cachedHist.isNotEmpty()) {
                    _uiState.update { state ->
                        if (state.userId != scopeUserId) state
                        else state.copy(
                            history = (state.history + cachedHist)
                                .distinctBy { it.id }
                                .sortedByDescending { it.visitedAtMs }
                                .take(500)
                        )
                    }
                }
                activeRepo.observeHistory().collect { remoteItems ->
                    if (_uiState.value.userId != scopeUserId) return@collect
                    val remoteIds = remoteItems.map { it.id }.toSet()
                    val localOnly = _uiState.value.history.filterNot { it.id in remoteIds }
                    val merged = (remoteItems + localOnly)
                        .distinctBy { it.id }
                        .sortedByDescending { it.visitedAtMs }
                        .take(500)
                    _uiState.update { it.copy(history = merged) }
                    launch(Dispatchers.IO) {
                        saveCachedHistory(scopeUserId, merged)
                        // Automatically backfill today's & previous days' local browser history to cloud
                        localOnly.take(40).forEach { entry ->
                            activeRepo.addHistory(entry)
                        }
                    }
                }
            }
            launch {
                withContext(Dispatchers.IO) {
                    NetworkSpeedTestEngine.attachHistoryScope(app, scopeUserId)
                }
                val initialLocal = NetworkSpeedTestEngine.state.value.history
                _uiState.update { if (it.userId == scopeUserId) it.copy(speedTestHistory = initialLocal) else it }
                activeRepo.observeSpeedTestHistory().collect { remoteItems ->
                    if (_uiState.value.userId != scopeUserId) return@collect
                    val remoteIds = remoteItems.map { it.id }.toSet()
                    val unsyncedLocal = NetworkSpeedTestEngine.state.value.history
                        .filterNot { it.id in remoteIds }
                    val merged = (remoteItems + unsyncedLocal)
                        .distinctBy { it.id }
                        .sortedByDescending { it.testedAtMs }
                        .take(200)
                    NetworkSpeedTestEngine.replaceHistory(merged)
                    _uiState.update { it.copy(speedTestHistory = merged) }
                    launch(Dispatchers.IO) {
                        NetworkSpeedTestEngine.persistHistoryLocally(app, scopeUserId, merged)
                        // Push unsynced local network test history entries to Firestore
                        unsyncedLocal.forEach { entry ->
                            if (activeRepo.addSpeedTestHistory(entry).isSuccess) {
                                val updated = NetworkSpeedTestEngine.state.value.history.map { cur ->
                                    if (cur.id == entry.id) cur.copy(syncedToCloud = true) else cur
                                }
                                NetworkSpeedTestEngine.replaceHistory(updated)
                                NetworkSpeedTestEngine.persistHistoryLocally(app, scopeUserId, updated)
                                _uiState.update { st ->
                                    if (st.userId == scopeUserId) st.copy(speedTestHistory = updated) else st
                                }
                            }
                        }
                    }
                }
            }
            launch {
                activeRepo.observeExtensions().collect { items ->
                    if (_uiState.value.userId != scopeUserId) return@collect
                    if (items.isNotEmpty()) {
                        val localCustom = withContext(Dispatchers.IO) { activeRepo.loadCustomExtensions() }
                        _uiState.update { state ->
                            if (state.userId != scopeUserId) state
                            else state.copy(extensions = mergeExtensionsWithLocalCustom(items, localCustom))
                        }
                    }
                }
            }
        }
    }

    private fun mergeExtensionsWithLocalCustom(
        baseItems: List<ExtensionItem>,
        localCustom: List<ExtensionItem>
    ): List<ExtensionItem> {
        val defaults = BrowserRepository.defaultBuiltInExtensions()
        val baseIds = baseItems.mapTo(hashSetOf()) { it.id }
        val withBuiltIns = baseItems + defaults.filterNot { it.id in baseIds }
        if (localCustom.isEmpty()) return withBuiltIns
        val customById = localCustom.associateBy { it.id }
        val mergedBase = withBuiltIns.map { item ->
            val local = customById[item.id]
            if (local != null) {
                item.copy(
                    urlPattern = local.urlPattern,
                    customJs = local.customJs,
                    customCss = local.customCss,
                    sourceLabel = local.sourceLabel
                )
            } else item
        }
        val existingIds = mergedBase.mapTo(hashSetOf()) { it.id }
        return mergedBase + localCustom.filterNot { it.id in existingIds }
    }

    private fun loadCachedSettings(uid: String): BrowserSettings? {
        return runCatching {
            val prefs = prefsForScope(uid)
            if (!prefs.contains("initialized")) return@runCatching null
            val isDark = prefs.getBoolean("dark_mode", false)
            BrowserSettings(
                isDarkMode = isDark,
                appearanceMode = AppearanceMode.entries.firstOrNull {
                    it.name == prefs.getString("appearance_mode", if (isDark) AppearanceMode.DARK.name else AppearanceMode.LIGHT.name)
                } ?: if (isDark) AppearanceMode.DARK else AppearanceMode.LIGHT,
                showBookmarksBar = prefs.getBoolean("bookmarks_bar", true),
                zoomPercent = prefs.getInt("zoom_percent", 100).coerceIn(75, 150),
                isBottomAddressBar = prefs.getBoolean("bottom_bar", false),
                isDesktopSite = prefs.getBoolean("desktop_site", false),
                adBlockerEnabled = prefs.getBoolean("ad_blocker", true),
                trackerShieldEnabled = prefs.getBoolean("tracker_shield", true),
                httpsOnlyEnabled = prefs.getBoolean("https_only", true),
                searchEngine = SearchEngine.entries.firstOrNull {
                    it.name == prefs.getString("search_engine", SearchEngine.GOOGLE.name)
                } ?: SearchEngine.GOOGLE,
                wallpaperIndex = prefs.getInt("wallpaper_index", 0).coerceIn(0, 2),
                themeStyle = ThemeStyle.entries.firstOrNull {
                    it.name == prefs.getString("theme_style", ThemeStyle.VELTO_OCEAN.name)
                } ?: ThemeStyle.VELTO_OCEAN,
                fontStyle = FontStyle.entries.firstOrNull {
                    it.name == prefs.getString("font_style", FontStyle.INTER_MODERN.name)
                } ?: FontStyle.INTER_MODERN,
                cornerStyle = UiCornerStyle.entries.firstOrNull {
                    it.name == prefs.getString("corner_style", UiCornerStyle.ROUNDED.name)
                } ?: UiCornerStyle.ROUNDED,
                searchSuggestionsEnabled = prefs.getBoolean("search_suggestions", true),
                doNotTrackEnabled = prefs.getBoolean("do_not_track", true),
                blockThirdPartyCookies = prefs.getBoolean("block_third_party_cookies", true),
                safeBrowsingEnabled = prefs.getBoolean("safe_browsing", true),
                blockPopupsEnabled = prefs.getBoolean("block_popups", true),
                forceDarkWebPages = prefs.getBoolean("force_dark_web_pages", false),
                javaScriptEnabled = prefs.getBoolean("javascript_enabled", true),
                homepageUrl = prefs.getString("homepage_url", "velto://start").orEmpty().ifBlank { "velto://start" },
                startupBehavior = StartupBehavior.entries.firstOrNull {
                    it.name == prefs.getString("startup_behavior", StartupBehavior.CONTINUE_LAST.name)
                } ?: StartupBehavior.CONTINUE_LAST,
                tabStripDensity = TabStripDensity.entries.firstOrNull {
                    it.name == prefs.getString("tab_strip_density", TabStripDensity.EXPANDED.name)
                } ?: TabStripDensity.EXPANDED,
                sidebarPosition = SidebarPosition.entries.firstOrNull {
                    it.name == prefs.getString("sidebar_position", SidebarPosition.RIGHT.name)
                } ?: SidebarPosition.RIGHT,
                sidebarWidthDp = prefs.getInt("sidebar_width_dp", 360).coerceIn(280, 520),
                autoUnloadMinutes = prefs.getInt("auto_unload_minutes", 0).coerceIn(0, 120),
                mouseGesturesEnabled = prefs.getBoolean("mouse_gestures_enabled", true),
                commandPaletteShortcut = prefs.getString("command_palette_shortcut", "Ctrl+K")
                    .orEmpty().ifBlank { "Ctrl+K" }
            )
        }.getOrNull()
    }

    private fun saveCachedSettings(uid: String, settings: BrowserSettings) {
        runCatching {
            prefsForScope(uid).edit()
                .putBoolean("initialized", true)
                .putBoolean("dark_mode", settings.isDarkMode)
                .putString("appearance_mode", settings.appearanceMode.name)
                .putBoolean("bookmarks_bar", settings.showBookmarksBar)
                .putInt("zoom_percent", settings.zoomPercent)
                .putBoolean("bottom_bar", settings.isBottomAddressBar)
                .putBoolean("desktop_site", settings.isDesktopSite)
                .putBoolean("ad_blocker", settings.adBlockerEnabled)
                .putBoolean("tracker_shield", settings.trackerShieldEnabled)
                .putBoolean("https_only", settings.httpsOnlyEnabled)
                .putString("search_engine", settings.searchEngine.name)
                .putInt("wallpaper_index", settings.wallpaperIndex)
                .putString("theme_style", settings.themeStyle.name)
                .putString("font_style", settings.fontStyle.name)
                .putString("corner_style", settings.cornerStyle.name)
                .putBoolean("search_suggestions", settings.searchSuggestionsEnabled)
                .putBoolean("do_not_track", settings.doNotTrackEnabled)
                .putBoolean("block_third_party_cookies", settings.blockThirdPartyCookies)
                .putBoolean("safe_browsing", settings.safeBrowsingEnabled)
                .putBoolean("block_popups", settings.blockPopupsEnabled)
                .putBoolean("force_dark_web_pages", settings.forceDarkWebPages)
                .putBoolean("javascript_enabled", settings.javaScriptEnabled)
                .putString("homepage_url", settings.homepageUrl)
                .putString("startup_behavior", settings.startupBehavior.name)
                .putString("tab_strip_density", settings.tabStripDensity.name)
                .putString("sidebar_position", settings.sidebarPosition.name)
                .putInt("sidebar_width_dp", settings.sidebarWidthDp.coerceIn(280, 520))
                .putInt("auto_unload_minutes", settings.autoUnloadMinutes.coerceIn(0, 120))
                .putBoolean("mouse_gestures_enabled", settings.mouseGesturesEnabled)
                .putString("command_palette_shortcut", settings.commandPaletteShortcut)
                .apply()
            getApplication<Application>().getSharedPreferences("velto_browser_session", Context.MODE_PRIVATE)
                .edit()
                .putString("startup_behavior_mirror", settings.startupBehavior.name)
                .apply()
        }
    }

    private fun saveCachedAuthSession(uid: String, displayName: String, email: String) {
        runCatching {
            authMetaPrefs.edit()
                .putBoolean("cached_is_signed_in", true)
                .putString("cached_user_id", uid)
                .putString("cached_display_name", displayName.ifBlank { "Velto User" })
                .putString("cached_email", email)
                .apply()
        }
    }

    private fun clearCachedAuthSession() {
        runCatching {
            authMetaPrefs.edit()
                .putBoolean("cached_is_signed_in", false)
                .remove("cached_user_id")
                .remove("cached_display_name")
                .remove("cached_email")
                .apply()
        }
    }

    private fun loadCachedSpeedDial(uid: String): List<SpeedDialItem>? {
        val raw = prefsForScope(uid).getString("speed_dial_json", null) ?: return null
        return runCatching {
            val arr = JSONArray(raw)
            if (arr.length() == 0) return@runCatching null
            (0 until arr.length()).map { idx ->
                val o = arr.getJSONObject(idx)
                SpeedDialItem(
                    id = o.getString("id"),
                    title = o.getString("title"),
                    url = o.getString("url"),
                    badge = o.optString("badge", "WB"),
                    colorIndex = o.optInt("colorIndex", idx % 8),
                    sortOrder = o.optInt("sortOrder", idx)
                )
            }
        }.getOrNull()
    }

    private fun saveCachedSpeedDial(uid: String, items: List<SpeedDialItem>) {
        runCatching {
            val arr = JSONArray()
            items.forEach { item ->
                arr.put(JSONObject().apply {
                    put("id", item.id)
                    put("title", item.title)
                    put("url", item.url)
                    put("badge", item.badge)
                    put("colorIndex", item.colorIndex)
                    put("sortOrder", item.sortOrder)
                })
            }
            prefsForScope(uid).edit().putString("speed_dial_json", arr.toString()).apply()
        }
    }

    fun showToast(message: String) {
        toastJob?.cancel()
        _uiState.update { it.copy(toastMessage = message) }
        toastJob = viewModelScope.launch {
            delay(2400L)
            _uiState.update { it.copy(toastMessage = null) }
        }
    }

    fun dismissToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun refreshInternalPage(page: VeltoPage) {
        viewModelScope.launch {
            repository.ensureUserSeeded()
        }
        showToast("Refreshed ${page.title}")
    }

    fun openShieldDashboard() {
        _uiState.update { it.copy(showShieldDashboard = true) }
    }

    fun dismissShieldDashboard() {
        _uiState.update { it.copy(showShieldDashboard = false) }
    }

    fun recordBlockedRequest(category: ShieldBlockCategory, host: String, bytesSaved: Long) {
        val safeBytes = bytesSaved.coerceAtLeast(0L)
        val cleanHost = host.trim().lowercase(Locale.US)
        val nowMs = System.currentTimeMillis()
        var latestStats = ShieldStatistics()
        _uiState.update { state ->
            val prev = state.shieldStats
            val updatedDomains = if (cleanHost.isNotEmpty() && category != ShieldBlockCategory.HTTPS_UPGRADE) {
                val mutable = prev.topDomains.toMutableList()
                val existingIdx = mutable.indexOfFirst { it.domain.equals(cleanHost, ignoreCase = true) }
                if (existingIdx >= 0) {
                    val cur = mutable[existingIdx]
                    mutable[existingIdx] = cur.copy(
                        category = category,
                        count = cur.count + 1,
                        savedBytes = cur.savedBytes + safeBytes
                    )
                } else {
                    mutable.add(
                        ShieldDomainStat(
                            domain = cleanHost,
                            category = category,
                            count = 1,
                            savedBytes = safeBytes
                        )
                    )
                }
                mutable.sortedByDescending { it.count }.take(15)
            } else {
                prev.topDomains
            }

            val updatedEvents = if (cleanHost.isNotEmpty()) {
                val newEvent = com.example.model.ShieldEvent(
                    id = "sh_${nowMs}_${prev.totalProtectedActions}",
                    host = cleanHost,
                    category = category,
                    bytesSaved = safeBytes,
                    timestampMs = nowMs
                )
                (listOf(newEvent) + prev.recentEvents).take(25)
            } else {
                prev.recentEvents
            }

            latestStats = prev.copy(
                adsBlocked = prev.adsBlocked + if (category == ShieldBlockCategory.AD) 1 else 0,
                youtubeAdsBlocked = prev.youtubeAdsBlocked + if (category == ShieldBlockCategory.YOUTUBE_AD) 1 else 0,
                trackersBlocked = prev.trackersBlocked + if (category == ShieldBlockCategory.TRACKER) 1 else 0,
                malwareBlocked = prev.malwareBlocked + if (category == ShieldBlockCategory.MALWARE) 1 else 0,
                httpsUpgrades = prev.httpsUpgrades + if (category == ShieldBlockCategory.HTTPS_UPGRADE) 1 else 0,
                savedBytes = prev.savedBytes + safeBytes,
                topDomains = updatedDomains,
                recentEvents = updatedEvents
            )
            state.copy(
                shieldStats = latestStats,
                totalTrackersBlocked = latestStats.totalBlocked
            )
        }

        val activeScope = _uiState.value.userId
        val activeRepo = repository
        viewModelScope.launch(Dispatchers.IO) {
            saveCachedShieldStats(activeScope, latestStats)
            prefsForScope(activeScope).edit().putInt("cached_trackers_blocked", latestStats.totalBlocked).apply()
        }

        shieldSyncDebounceJob?.cancel()
        shieldSyncDebounceJob = viewModelScope.launch(Dispatchers.IO) {
            delay(2500L)
            activeRepo.upsertShieldStats(latestStats)
        }
    }

    fun resetShieldStats() {
        shieldSyncDebounceJob?.cancel()
        val activeScope = _uiState.value.userId
        val activeRepo = repository
        val empty = ShieldStatistics()
        _uiState.update {
            it.copy(
                shieldStats = empty,
                totalTrackersBlocked = 0
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            saveCachedShieldStats(activeScope, empty)
            prefsForScope(activeScope).edit().putInt("cached_trackers_blocked", 0).apply()
            activeRepo.upsertShieldStats(empty)
        }
        showToast("Velto Shield statistics reset")
    }

    private fun mergeShieldStats(local: ShieldStatistics, remote: ShieldStatistics): ShieldStatistics {
        val domainMap = linkedMapOf<String, ShieldDomainStat>()
        (local.topDomains + remote.topDomains).forEach { entry ->
            val key = entry.domain.trim().lowercase(Locale.US)
            if (key.isEmpty()) return@forEach
            val cur = domainMap[key]
            if (cur == null) {
                domainMap[key] = entry.copy(domain = key)
            } else {
                domainMap[key] = cur.copy(
                    count = maxOf(cur.count, entry.count),
                    savedBytes = maxOf(cur.savedBytes, entry.savedBytes),
                    category = if (entry.count >= cur.count) entry.category else cur.category
                )
            }
        }
        return ShieldStatistics(
            adsBlocked = maxOf(local.adsBlocked, remote.adsBlocked),
            youtubeAdsBlocked = maxOf(local.youtubeAdsBlocked, remote.youtubeAdsBlocked),
            trackersBlocked = maxOf(local.trackersBlocked, remote.trackersBlocked),
            malwareBlocked = maxOf(local.malwareBlocked, remote.malwareBlocked),
            httpsUpgrades = maxOf(local.httpsUpgrades, remote.httpsUpgrades),
            savedBytes = maxOf(local.savedBytes, remote.savedBytes),
            topDomains = domainMap.values.sortedByDescending { it.count }.take(15),
            recentEvents = local.recentEvents.ifEmpty { remote.recentEvents }
        )
    }

    private fun loadCachedShieldStats(uid: String): ShieldStatistics? {
        val raw = prefsForScope(uid).getString("cached_shield_stats_json", null) ?: return null
        return runCatching {
            val obj = JSONObject(raw)
            val eventsJson = obj.optString("recentEventsJson", "[]")
            val events = runCatching {
                val arr = org.json.JSONArray(eventsJson)
                (0 until arr.length()).mapNotNull { idx ->
                    val o = arr.optJSONObject(idx) ?: return@mapNotNull null
                    val host = o.optString("host").trim()
                    if (host.isBlank()) return@mapNotNull null
                    com.example.model.ShieldEvent(
                        id = o.optString("id", "ev_$idx"),
                        host = host,
                        category = ShieldBlockCategory.fromWire(o.optString("category")),
                        bytesSaved = o.optLong("bytesSaved", 0L).coerceAtLeast(0L),
                        timestampMs = o.optLong("timestampMs", 0L)
                    )
                }.take(25)
            }.getOrDefault(emptyList())

            ShieldStatistics(
                adsBlocked = obj.optInt("adsBlocked", 0).coerceAtLeast(0),
                youtubeAdsBlocked = obj.optInt("youtubeAdsBlocked", 0).coerceAtLeast(0),
                trackersBlocked = obj.optInt("trackersBlocked", 0).coerceAtLeast(0),
                malwareBlocked = obj.optInt("malwareBlocked", 0).coerceAtLeast(0),
                httpsUpgrades = obj.optInt("httpsUpgrades", 0).coerceAtLeast(0),
                savedBytes = obj.optLong("savedBytes", 0L).coerceAtLeast(0L),
                topDomains = BrowserRepository.parseTopDomainsJson(obj.optString("topDomainsJson", "[]")),
                recentEvents = events
            )
        }.getOrNull()
    }

    private fun saveCachedShieldStats(uid: String, stats: ShieldStatistics) {
        runCatching {
            val eventsArr = org.json.JSONArray()
            stats.recentEvents.take(25).forEach { ev ->
                eventsArr.put(
                    JSONObject().apply {
                        put("id", ev.id)
                        put("host", ev.host)
                        put("category", ev.category.wireValue)
                        put("bytesSaved", ev.bytesSaved)
                        put("timestampMs", ev.timestampMs)
                    }
                )
            }
            val obj = JSONObject().apply {
                put("adsBlocked", stats.adsBlocked)
                put("youtubeAdsBlocked", stats.youtubeAdsBlocked)
                put("trackersBlocked", stats.trackersBlocked)
                put("malwareBlocked", stats.malwareBlocked)
                put("httpsUpgrades", stats.httpsUpgrades)
                put("savedBytes", stats.savedBytes)
                put("topDomainsJson", BrowserRepository.serializeTopDomainsJson(stats.topDomains))
                put("recentEventsJson", eventsArr.toString())
            }
            prefsForScope(uid).edit().putString("cached_shield_stats_json", obj.toString()).apply()
        }
    }

    private suspend fun reconcileCloudPasswords(
        uid: String,
        repo: BrowserRepository,
        cloudDocs: List<FirestorePassword>
    ) {
        if (uid.isBlank() || uid == "local_device") return
        val app = getApplication<Application>()
        val decryptedCloud = cloudDocs.mapNotNull { doc ->
            val plain = PasswordVaultStore.decryptFromCloudSync(uid, doc.encryptedPassword) ?: return@mapNotNull null
            SavedPasswordItem(
                id = doc.id,
                siteName = doc.siteName.ifBlank { "Saved Login" },
                siteUrl = doc.siteUrl,
                username = doc.username,
                password = plain,
                notes = doc.notes,
                updatedAtLabel = doc.updatedAtLabel
            )
        }

        val currentLocal = _uiState.value.savedPasswords.ifEmpty {
            PasswordVaultStore.loadPasswords(app, uid)
        }

        val merged = mutableListOf<SavedPasswordItem>()
        val seenIds = hashSetOf<String>()
        val seenKeys = hashSetOf<String>()

        fun keyOf(item: SavedPasswordItem): String =
            "${PasswordVaultStore.normalizeDomain(item.siteUrl.ifBlank { item.siteName })}|${item.username.trim().lowercase(Locale.US)}"

        decryptedCloud.forEach { item ->
            if (seenIds.add(item.id)) {
                seenKeys.add(keyOf(item))
                merged.add(item)
            }
        }

        val toPush = mutableListOf<SavedPasswordItem>()
        currentLocal.forEach { localItem ->
            val k = keyOf(localItem)
            if (localItem.id !in seenIds && k !in seenKeys) {
                seenIds.add(localItem.id)
                seenKeys.add(k)
                merged.add(localItem)
                toPush.add(localItem)
            }
        }

        if (merged != currentLocal) {
            PasswordVaultStore.savePasswords(app, uid, merged)
            _uiState.update { state ->
                if (state.userId == uid && (!state.isVaultPinEnabled || state.isVaultUnlocked)) {
                    state.copy(savedPasswords = merged, vaultEntryCount = merged.size)
                } else state
            }
        }

        if (!pushedLocalPasswordsForSession) {
            pushedLocalPasswordsForSession = true
            toPush.forEach { missing ->
                repo.upsertCloudPassword(uid, missing)
            }
        }
    }

    // --- Speed Dial ---

    fun addSpeedDialShortcut(title: String, rawUrl: String) {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return
        val url = when {
            trimmed.startsWith("velto://", ignoreCase = true) -> trimmed.lowercase()
            trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            else -> "https://$trimmed"
        }
        val cleanTitle = title.trim().ifBlank { formatTitleFromUrl(url) }
        val badge = cleanTitle.take(2).uppercase()
        val item = SpeedDialItem(
            id = "sd_${UUID.randomUUID().toString().take(8)}",
            title = cleanTitle,
            url = url,
            badge = badge,
            colorIndex = _uiState.value.speedDial.size % 8,
            sortOrder = (_uiState.value.speedDial.maxOfOrNull { it.sortOrder } ?: 0) + 1
        )
        val activeScope = _uiState.value.userId
        val activeRepo = repository
        _uiState.update {
            val updated = it.speedDial + item
            saveCachedSpeedDial(activeScope, updated)
            it.copy(speedDial = updated)
        }
        viewModelScope.launch {
            activeRepo.addSpeedDial(item).onFailure {
                showToast("Failed to sync Speed Dial item")
            }
        }
        showToast("Added \"$cleanTitle\" to Speed Dial")
    }

    fun removeSpeedDialShortcut(id: String) {
        val activeScope = _uiState.value.userId
        val activeRepo = repository
        _uiState.update { state ->
            val updated = state.speedDial.filterNot { it.id == id }
            saveCachedSpeedDial(activeScope, updated)
            state.copy(speedDial = updated)
        }
        viewModelScope.launch {
            activeRepo.removeSpeedDial(id)
        }
    }

    // --- Bookmarks ---

    fun toggleBookmark(title: String, url: String) {
        val existing = _uiState.value.bookmarks.firstOrNull {
            it.url.equals(url, ignoreCase = true)
        }
        if (existing != null) {
            deleteBookmark(existing.id)
        } else {
            addBookmark(title, url, "Bookmarks Bar")
        }
    }

    fun addBookmark(title: String, url: String, folder: String) {
        val cleanTitle = title.trim().ifEmpty { formatTitleFromUrl(url) }
        val cleanUrl = url.trim().ifEmpty { return }
        val newBookmark = BookmarkItem(
            id = "bm_${UUID.randomUUID().toString().take(8)}",
            title = cleanTitle,
            url = cleanUrl,
            folder = folder,
            createdAt = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date())
        )
        _uiState.update { state ->
            state.copy(
                bookmarks = listOf(newBookmark) + state.bookmarks.filterNot {
                    it.url.equals(cleanUrl, ignoreCase = true)
                }
            )
        }
        viewModelScope.launch {
            repository.addBookmark(newBookmark)
        }
        showToast("Bookmarked \"$cleanTitle\"")
    }

    fun deleteBookmark(id: String) {
        _uiState.update { state ->
            state.copy(bookmarks = state.bookmarks.filterNot { it.id == id })
        }
        viewModelScope.launch {
            repository.deleteBookmark(id)
        }
        showToast("Bookmark removed")
    }

    fun editBookmark(id: String, title: String, url: String, folder: String) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) return
        val cleanTitle = title.trim().ifEmpty { formatTitleFromUrl(cleanUrl) }
        val existing = _uiState.value.bookmarks.firstOrNull { it.id == id } ?: return
        val updated = existing.copy(title = cleanTitle, url = cleanUrl, folder = folder)
        _uiState.update { state ->
            state.copy(bookmarks = state.bookmarks.map { if (it.id == id) updated else it })
        }
        viewModelScope.launch {
            repository.deleteBookmark(id)
            repository.addBookmark(updated)
        }
        showToast("Updated \"$cleanTitle\"")
    }

    fun toggleBookmarkInSpeedDial(bookmark: BookmarkItem) {
        val normalized = bookmark.url.trim().lowercase(Locale.US)
        val existing = _uiState.value.speedDial.firstOrNull { it.url.trim().lowercase(Locale.US) == normalized }
        if (existing != null) {
            removeSpeedDialShortcut(existing.id)
        } else {
            addSpeedDialShortcut(bookmark.title, bookmark.url)
        }
    }

    fun importBookmarksHtml(uri: Uri) {
        viewModelScope.launch {
            val imported = withContext(Dispatchers.IO) {
                runCatching {
                    val html = getApplication<Application>().contentResolver
                        .openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        .orEmpty()
                    BookmarkHtmlCodec.importFromNetscapeHtml(html)
                }.getOrDefault(emptyList())
            }
            if (imported.isEmpty()) {
                showToast("No bookmarks found in that HTML file")
                return@launch
            }
            val existingUrls = _uiState.value.bookmarks.map { it.url.trim().lowercase(Locale.US) }.toHashSet()
            val fresh = imported.filter { existingUrls.add(it.url.trim().lowercase(Locale.US)) }
            if (fresh.isEmpty()) {
                showToast("All bookmarks from file already exist")
                return@launch
            }
            _uiState.update { state -> state.copy(bookmarks = fresh + state.bookmarks) }
            withContext(Dispatchers.IO) {
                fresh.forEach { repository.addBookmark(it) }
            }
            showToast("Imported ${fresh.size} bookmark${if (fresh.size == 1) "" else "s"}")
        }
    }

    fun exportBookmarksHtml(uri: Uri) {
        val items = _uiState.value.bookmarks
        if (items.isEmpty()) {
            showToast("No bookmarks to export")
            return
        }
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val html = BookmarkHtmlCodec.exportToNetscapeHtml(items)
                    getApplication<Application>().contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(html.toByteArray(Charsets.UTF_8))
                    } ?: return@runCatching false
                    true
                }.getOrDefault(false)
            }
            showToast(if (ok) "Exported ${items.size} bookmarks to HTML" else "Failed to export bookmarks")
        }
    }

    // --- History ---

    fun recordHistory(title: String, url: String) {
        val nowMs = System.currentTimeMillis()
        val formatter = SimpleDateFormat("h:mm a", Locale.getDefault())
        val item = HistoryItem(
            id = "h_${nowMs}_${UUID.randomUUID().toString().take(6)}",
            title = title,
            url = url,
            timeLabel = formatter.format(Date(nowMs)),
            group = com.example.model.resolveHistoryGroup(nowMs, nowMs),
            visitedAtMs = nowMs,
            domain = com.example.model.extractHistoryDomain(url)
        )
        val uid = _uiState.value.userId
        var snapshotList: List<HistoryItem> = emptyList()
        _uiState.update { state ->
            snapshotList = (listOf(item) + state.history).take(500)
            state.copy(
                history = snapshotList,
                isLoginFieldFocused = false
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            saveCachedHistory(uid, snapshotList)
            repository.addHistory(item)
        }
    }

    fun removeHistoryItem(id: String) {
        val uid = _uiState.value.userId
        var remaining: List<HistoryItem> = emptyList()
        _uiState.update { state ->
            remaining = state.history.filterNot { it.id == id }
            state.copy(history = remaining)
        }
        viewModelScope.launch(Dispatchers.IO) {
            saveCachedHistory(uid, remaining)
            repository.deleteHistoryItem(id)
        }
    }

    fun removeHistoryByDomain(domain: String): List<HistoryItem> {
        val normalized = domain.trim().lowercase(Locale.US)
        if (normalized.isEmpty()) return emptyList()
        val uid = _uiState.value.userId
        val removed = mutableListOf<HistoryItem>()
        var remaining: List<HistoryItem> = emptyList()
        _uiState.update { state ->
            val partitioned = state.history.partition { item ->
                item.domain.ifBlank { com.example.model.extractHistoryDomain(item.url) }
                    .equals(normalized, ignoreCase = true)
            }
            removed.addAll(partitioned.first)
            remaining = partitioned.second
            state.copy(history = remaining)
        }
        if (removed.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                saveCachedHistory(uid, remaining)
                removed.forEach { repository.deleteHistoryItem(it.id) }
            }
            showToast("Removed ${removed.size} visit${if (removed.size == 1) "" else "s"} from $domain")
        }
        return removed
    }

    fun removeHistoryGroup(group: HistoryGroup): List<HistoryItem> {
        val uid = _uiState.value.userId
        val removed = mutableListOf<HistoryItem>()
        var remaining: List<HistoryItem> = emptyList()
        _uiState.update { state ->
            val partitioned = state.history.partition { it.group == group }
            removed.addAll(partitioned.first)
            remaining = partitioned.second
            state.copy(history = remaining)
        }
        if (removed.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                saveCachedHistory(uid, remaining)
                removed.forEach { repository.deleteHistoryItem(it.id) }
            }
            showToast("Removed ${removed.size} ${group.label.lowercase(Locale.US)} visit${if (removed.size == 1) "" else "s"}")
        }
        return removed
    }

    fun restoreHistoryItems(items: List<HistoryItem>) {
        if (items.isEmpty()) return
        val uid = _uiState.value.userId
        var merged: List<HistoryItem> = emptyList()
        _uiState.update { state ->
            merged = (items + state.history)
                .distinctBy { it.id }
                .sortedByDescending { it.visitedAtMs }
                .take(500)
            state.copy(history = merged)
        }
        viewModelScope.launch(Dispatchers.IO) {
            saveCachedHistory(uid, merged)
            items.forEach { repository.addHistory(it) }
        }
        showToast("Restored ${items.size} visit${if (items.size == 1) "" else "s"}")
    }

    fun refreshCacheSizeEstimate() {
        val app = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val totalBytes = calculateBrowserCacheBytes(app)
            _uiState.update { it.copy(cacheSizeBytes = totalBytes) }
        }
    }

    private fun calculateBrowserCacheBytes(app: Application): Long {
        val candidates = listOf(
            app.cacheDir,
            File(app.dataDir, "app_webview/Cache"),
            File(app.dataDir, "app_webview/Default/Cache"),
            File(app.dataDir, "app_webview/Default/Code Cache"),
            File(app.dataDir, "app_webview/Default/GPUCache"),
            File(app.dataDir, "app_webview/GPUCache")
        )
        return candidates.distinctBy { it.absolutePath }.sumOf { dirSizeBytes(it) }
    }

    private fun dirSizeBytes(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        return runCatching {
            file.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }.getOrDefault(0L)
    }

    private fun clearCacheDirectories(app: Application) {
        val dirs = listOf(
            app.cacheDir,
            File(app.dataDir, "app_webview/Cache"),
            File(app.dataDir, "app_webview/Default/Cache"),
            File(app.dataDir, "app_webview/Default/Code Cache"),
            File(app.dataDir, "app_webview/Default/GPUCache"),
            File(app.dataDir, "app_webview/GPUCache")
        )
        dirs.distinctBy { it.absolutePath }.forEach { dir ->
            runCatching {
                if (dir.isDirectory) {
                    dir.listFiles()?.forEach { child ->
                        child.deleteRecursively()
                    }
                }
            }
        }
    }

    private fun onNetworkSpeedTestCompleted(entry: SpeedTestHistoryEntry) {
        val uid = _uiState.value.userId
        val activeRepo = repository
        val merged = (listOf(entry) + _uiState.value.speedTestHistory)
            .distinctBy { it.id }
            .sortedByDescending { it.testedAtMs }
            .take(200)
        _uiState.update { it.copy(speedTestHistory = merged) }
        viewModelScope.launch(Dispatchers.IO) {
            NetworkSpeedTestEngine.persistHistoryLocally(getApplication(), uid, merged)
            if (activeRepo.addSpeedTestHistory(entry).isSuccess && _uiState.value.isCloudSynced) {
                val synced = NetworkSpeedTestEngine.state.value.history.map { cur ->
                    if (cur.id == entry.id) cur.copy(syncedToCloud = true) else cur
                }
                NetworkSpeedTestEngine.replaceHistory(synced)
                NetworkSpeedTestEngine.persistHistoryLocally(getApplication(), uid, synced)
                _uiState.update { st ->
                    if (st.userId == uid) st.copy(speedTestHistory = synced) else st
                }
            }
        }
    }

    fun deleteSpeedTestHistoryItem(id: String) {
        val uid = _uiState.value.userId
        NetworkSpeedTestEngine.removeHistoryEntry(getApplication(), uid, id)
        _uiState.update { it.copy(speedTestHistory = it.speedTestHistory.filterNot { e -> e.id == id }) }
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteSpeedTestHistoryItem(id)
        }
    }

    fun clearAllSpeedTestHistory() {
        val uid = _uiState.value.userId
        NetworkSpeedTestEngine.clearAllHistoryLocally(getApplication(), uid)
        _uiState.update { it.copy(speedTestHistory = emptyList()) }
        viewModelScope.launch(Dispatchers.IO) {
            repository.clearAllSpeedTestHistory()
        }
        showToast("Network speed test history cleared")
    }

    private fun loadCachedHistory(uid: String): List<HistoryItem> {
        return runCatching {
            val raw = prefsForScope(uid).getString("cached_browser_history_json", null) ?: return emptyList()
            val arr = JSONArray(raw)
            val nowMs = System.currentTimeMillis()
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val url = o.optString("url").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val ts = o.optLong("visitedAtMs", nowMs)
                HistoryItem(
                    id = id,
                    title = o.optString("title", url),
                    url = url,
                    timeLabel = o.optString("timeLabel", ""),
                    group = com.example.model.resolveHistoryGroup(ts, nowMs),
                    visitedAtMs = ts,
                    domain = o.optString("domain", com.example.model.extractHistoryDomain(url))
                )
            }.sortedByDescending { it.visitedAtMs }.take(500)
        }.getOrDefault(emptyList())
    }

    private fun saveCachedHistory(uid: String, items: List<HistoryItem>) {
        runCatching {
            val arr = JSONArray()
            items.take(500).forEach { h ->
                arr.put(JSONObject().apply {
                    put("id", h.id)
                    put("title", h.title.take(240))
                    put("url", h.url.take(2048))
                    put("timeLabel", h.timeLabel.take(64))
                    put("visitedAtMs", h.visitedAtMs)
                    put("domain", h.domain.take(180))
                })
            }
            prefsForScope(uid).edit().putString("cached_browser_history_json", arr.toString()).apply()
        }
    }

    fun clearBrowsingData(
        clearHistory: Boolean,
        clearCookies: Boolean,
        clearCache: Boolean,
        clearDownloads: Boolean,
        cutoffMs: Long? = null
    ) {
        if (!clearHistory && !clearCookies && !clearCache && !clearDownloads) {
            showToast("Select at least one data type to clear")
            return
        }

        val app = getApplication<Application>()
        val clearedParts = mutableListOf<String>()

        if (clearCookies) {
            WebViewPool.clearAllCookies()
            runCatching {
                android.webkit.WebStorage.getInstance().deleteAllData()
            }
            clearedParts.add("cookies & site data")
        }
        if (clearCache) {
            WebViewPool.clearAllCachesAndFormData()
            runCatching {
                @Suppress("DEPRECATION")
                android.webkit.WebViewDatabase.getInstance(app).clearFormData()
            }
            if (!clearCookies) {
                runCatching {
                    android.webkit.WebStorage.getInstance().deleteAllData()
                }
            }
            clearedParts.add("cache")
            viewModelScope.launch(Dispatchers.IO) {
                clearCacheDirectories(app)
                val remainingBytes = calculateBrowserCacheBytes(app)
                _uiState.update { it.copy(cacheSizeBytes = remainingBytes) }
            }
        }

        var toDelete = emptyList<DownloadItem>()
        if (clearDownloads) {
            toDelete = VeltoDownloadManager.clearInactiveDownloads(app)
            clearedParts.add("downloads")
        }

        if (clearHistory) {
            val uid = _uiState.value.userId
            var remaining: List<HistoryItem> = emptyList()
            _uiState.update { state ->
                remaining = if (cutoffMs == null) {
                    emptyList()
                } else {
                    state.history.filter { it.visitedAtMs in 1 until cutoffMs }
                }
                state.copy(history = remaining)
            }
            viewModelScope.launch(Dispatchers.IO) {
                saveCachedHistory(uid, remaining)
                repository.clearHistorySince(cutoffMs)
            }
            clearedParts.add("history")
        }

        if (toDelete.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                toDelete.forEach { VeltoDownloadManager.deleteFilesOnDisk(app, it) }
            }
        }

        val summary = when (clearedParts.size) {
            1 -> clearedParts.first()
            2 -> "${clearedParts[0]} and ${clearedParts[1]}"
            else -> clearedParts.dropLast(1).joinToString(", ") + ", and " + clearedParts.last()
        }
        showToast("Cleared $summary")
    }

    // --- High-Speed Pausable / Resumable Downloads ---

    fun startDirectUrlDownload(rawUrl: String) {
        val cleanUrl = rawUrl.trim()
        if (!cleanUrl.startsWith("http://", ignoreCase = true) &&
            !cleanUrl.startsWith("https://", ignoreCase = true)
        ) {
            showToast("Enter a valid http:// or https:// download URL")
            return
        }
        val guessedName = URLUtil.guessFileName(cleanUrl, null, null)
            .ifBlank { "velto_download.bin" }
        val ext = guessedName.substringAfterLast('.', "")
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.lowercase())
            ?: "application/octet-stream"
        enqueueRealDownload(cleanUrl, guessedName, mime)
    }

    fun enqueueRealDownload(url: String, fileName: String, mimeType: String) {
        if (!url.startsWith("http://", ignoreCase = true) &&
            !url.startsWith("https://", ignoreCase = true)
        ) {
            showToast("Only http/https downloads are supported")
            return
        }
        val safeName = fileName.ifBlank { "velto_download.bin" }
        VeltoDownloadManager.enqueue(
            context = getApplication(),
            userId = _uiState.value.userId,
            url = url,
            fileName = safeName,
            mimeType = mimeType.ifBlank { mimeTypeForFileName(safeName) }
        )
        showToast("Downloading $safeName in background")
    }

    fun togglePauseResumeDownload(id: String) {
        val target = _uiState.value.downloads.firstOrNull { it.id == id } ?: return
        when (target.status) {
            DownloadStatus.DOWNLOADING -> {
                VeltoDownloadManager.pause(getApplication(), id)
                showToast("Paused ${target.fileName}")
            }
            DownloadStatus.QUEUED, DownloadStatus.PAUSED, DownloadStatus.FAILED -> {
                VeltoDownloadManager.resume(getApplication(), id)
                showToast("Starting ${target.fileName}")
            }
            DownloadStatus.COMPLETED -> openDownloadedFile(id)
        }
    }

    fun updateDownloadSettings(settings: DownloadSettings) {
        VeltoDownloadManager.updateSettings(getApplication(), settings)
    }

    fun enqueueBatchDownloads(urls: List<String>) {
        val count = VeltoDownloadManager.enqueueBatch(getApplication(), _uiState.value.userId, urls)
        showToast(if (count > 0) "Queued $count download${if (count == 1) "" else "s"}" else "No valid links found")
    }

    fun startAllDownloads() {
        VeltoDownloadManager.startAll(getApplication())
        showToast("Started queued and paused downloads")
    }

    fun pauseAllDownloads() {
        VeltoDownloadManager.pauseAll(getApplication())
        showToast("Paused all active downloads")
    }

    fun retryFailedDownloads() {
        VeltoDownloadManager.retryFailed(getApplication())
        showToast("Retrying failed downloads")
    }

    fun clearCompletedDownloads() {
        val removed = VeltoDownloadManager.clearCompleted(getApplication())
        showToast(if (removed > 0) "Cleared $removed completed download${if (removed == 1) "" else "s"}" else "No completed downloads to clear")
    }

    fun exportDownloadLinksText(): String = VeltoDownloadManager.exportLinksText()

    fun verifyDownloadChecksum(id: String): FileChecksumResult? =
        VeltoDownloadManager.verifyChecksum(getApplication(), id)

    fun shareDownloadFile(item: DownloadItem) {
        val launched = VeltoDownloadManager.shareFile(
            context = getApplication(),
            localFilePath = item.localFilePath,
            fileName = item.fileName,
            mimeType = mimeTypeForFileName(item.fileName)
        )
        if (!launched) {
            showToast("Unable to share ${item.fileName}")
        }
    }

    fun openDownloadsFolder() {
        if (!VeltoDownloadManager.openDownloadsFolder(getApplication())) {
            showToast("Open your Files app to view Downloads")
        }
    }

    fun openDownloadedFile(id: String) {
        val target = _uiState.value.downloads.firstOrNull { it.id == id } ?: return
        if (target.fileName.endsWith(".apk", ignoreCase = true)) {
            installDownloadedApk(target)
        } else {
            _uiState.update { it.copy(pendingViewDownloadId = id) }
        }
    }

    fun consumePendingViewDownload() {
        _uiState.update { it.copy(pendingViewDownloadId = null) }
    }

    fun shareDownloadedFileExternallyById(id: String) {
        val target = _uiState.value.downloads.firstOrNull { it.id == id } ?: return
        shareDownloadedFileExternally(target)
    }

    fun installDownloadedApk(item: DownloadItem) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                VeltoDownloadManager.installApk(getApplication(), item.localFilePath, item.fileName)
            }
            when (result) {
                com.example.browser.ApkInstallResult.Launched -> Unit
                com.example.browser.ApkInstallResult.NeedsUnknownSourcesPermission -> {
                    showToast("Enable \"Allow from this source\" for Velto-Browser, then tap the APK again.")
                }
                com.example.browser.ApkInstallResult.FileMissing -> {
                    showToast("${item.fileName} is no longer on device storage.")
                }
                is com.example.browser.ApkInstallResult.Error -> {
                    showToast(result.message)
                }
            }
        }
    }

    fun shareDownloadedFileExternally(item: DownloadItem) {
        val launched = VeltoDownloadManager.shareOrOpenExternally(
            context = getApplication(),
            localFilePath = item.localFilePath,
            fileName = item.fileName,
            mimeType = mimeTypeForFileName(item.fileName)
        )
        if (!launched) {
            showToast("No compatible external app found for ${item.fileName}")
        }
    }

    fun deleteDownload(id: String) {
        val target = _uiState.value.downloads.firstOrNull { it.id == id }
        viewModelScope.launch(Dispatchers.IO) {
            VeltoDownloadManager.deleteDownload(getApplication(), id)
        }
        if (target != null) {
            showToast("Deleted ${target.fileName} from device")
        }
    }

    fun mimeTypeForFileName(fileName: String): String =
        VeltoDownloadManager.mimeTypeForFileName(fileName)

    private fun startDownloadProgressPolling() {
        if (downloadPollJob?.isActive == true) return
        downloadPollJob = viewModelScope.launch {
            val dm = getApplication<Application>().getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            while (true) {
                val activeDownloads = _uiState.value.downloads.filter {
                    it.status == DownloadStatus.DOWNLOADING && it.systemDownloadId > 0L
                }
                if (activeDownloads.isEmpty()) break

                val updatedMap = mutableMapOf<String, DownloadItem>()
                activeDownloads.forEach { item ->
                    val query = DownloadManager.Query().setFilterById(item.systemDownloadId)
                    dm.query(query)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val bytesDownloaded = cursor.getLong(
                                cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                            )
                            val bytesTotal = cursor.getLong(
                                cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                            )
                            val statusInt = cursor.getInt(
                                cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
                            )
                            val nextStatus = when (statusInt) {
                                DownloadManager.STATUS_SUCCESSFUL -> DownloadStatus.COMPLETED
                                DownloadManager.STATUS_FAILED -> DownloadStatus.FAILED
                                DownloadManager.STATUS_PAUSED -> DownloadStatus.PAUSED
                                else -> DownloadStatus.DOWNLOADING
                            }
                            updatedMap[item.id] = item.copy(
                                downloadedMb = bytesDownloaded / (1024f * 1024f),
                                totalMb = if (bytesTotal > 0) bytesTotal / (1024f * 1024f) else item.totalMb,
                                status = nextStatus
                            )
                        }
                    }
                }

                if (updatedMap.isNotEmpty()) {
                    VeltoDownloadManager.updateLegacySystemDownloads(getApplication(), updatedMap)
                }
                delay(1000L)
            }
        }
    }

    // --- Extensions & Online Extensions Store ---

    fun toggleExtensionEnabled(id: String, activeTitle: String = "", activeUrl: String = "") {
        val currentExt = _uiState.value.extensions.firstOrNull { it.id == id } ?: return
        val nextEnabled = !currentExt.isEnabled

        when (id) {
            "ext_ai_summarizer" -> {
                summarizePage(activeTitle, activeUrl)
                return
            }
            "ext_adblock" -> {
                updateSettings { it.copy(adBlockerEnabled = nextEnabled, trackerShieldEnabled = nextEnabled) }
            }
            "ext_desktop_view" -> {
                updateSettings { it.copy(isDesktopSite = nextEnabled) }
            }
            "ext_https_guard" -> {
                updateSettings { it.copy(httpsOnlyEnabled = nextEnabled) }
            }
        }

        _uiState.update { state ->
            val updated = state.extensions.map { ext ->
                if (ext.id == id) ext.copy(isEnabled = nextEnabled) else ext
            }
            repository.saveCustomExtensions(updated)
            state.copy(extensions = updated)
        }
        viewModelScope.launch {
            repository.setExtensionEnabled(id, nextEnabled)
        }
        showToast("${currentExt.name} ${if (nextEnabled) "enabled" else "paused"}")
    }

    fun installOnlineExtension(item: OnlineExtensionCatalogItem) {
        val newExt = ExtensionItem(
            id = item.id,
            name = item.name,
            version = item.version,
            description = item.description,
            capabilitySummary = item.capabilitySummary,
            category = item.category,
            isEnabled = true,
            accentIndex = item.accentIndex,
            isBuiltIn = false,
            scriptKey = item.scriptKey,
            sourceLabel = "Velto Web Store"
        )
        _uiState.update { state ->
            val withoutOld = state.extensions.filterNot { it.id == newExt.id }
            state.copy(extensions = withoutOld + newExt)
        }
        viewModelScope.launch {
            repository.installExtension(item).onFailure {
                showToast("Installed locally; cloud sync pending")
            }
        }
        showToast("Installed & enabled \"${item.name}\"")
    }

    fun addChromeExtensionByUrl(rawInput: String) {
        viewModelScope.launch {
            showToast("Fetching Chrome extension...")
            ChromeExtensionImporter.importFromUrlOrChromeId(rawInput).fold(
                onSuccess = { ext ->
                    _uiState.update { state ->
                        val updated = state.extensions.filterNot { it.id == ext.id } + ext
                        repository.saveCustomExtensions(updated)
                        state.copy(extensions = updated)
                    }
                    repository.installCustomExtension(ext)
                    showToast("Added \"${ext.name}\" (${ext.sourceLabel})")
                },
                onFailure = { err ->
                    showToast(err.localizedMessage ?: "Failed to import Chrome extension")
                }
            )
        }
    }

    fun importChromeExtensionPackage(uri: Uri) {
        viewModelScope.launch {
            ChromeExtensionImporter.importFromLocalUri(getApplication(), uri).fold(
                onSuccess = { ext ->
                    _uiState.update { state ->
                        val updated = state.extensions.filterNot { it.id == ext.id } + ext
                        repository.saveCustomExtensions(updated)
                        state.copy(extensions = updated)
                    }
                    repository.installCustomExtension(ext)
                    showToast("Imported \"${ext.name}\" (${ext.sourceLabel})")
                },
                onFailure = { err ->
                    showToast(err.localizedMessage ?: "Could not parse extension package")
                }
            )
        }
    }

    fun saveCustomExtension(
        id: String?,
        name: String,
        version: String,
        description: String,
        urlPattern: String,
        customJs: String,
        customCss: String
    ) {
        val cleanName = name.trim().ifBlank { "Custom Script" }
        val targetId = id ?: "ext_custom_${UUID.randomUUID().toString().take(8)}"
        val existing = _uiState.value.extensions.firstOrNull { it.id == targetId }
        val ext = ExtensionItem(
            id = targetId,
            name = cleanName,
            version = version.trim().ifBlank { "1.0.0" },
            description = description.trim().ifBlank { "Custom user-authored JS/CSS extension." },
            capabilitySummary = buildString {
                if (customJs.isNotBlank()) append("JS ")
                if (customCss.isNotBlank()) append("CSS ")
                append("· ${urlPattern.trim().ifBlank { "*" }}")
            }.trim(),
            category = existing?.category ?: "Custom Script",
            isEnabled = existing?.isEnabled ?: true,
            accentIndex = existing?.accentIndex ?: (_uiState.value.extensions.size % 8),
            isBuiltIn = false,
            scriptKey = existing?.scriptKey ?: "custom_inline",
            urlPattern = urlPattern.trim().ifBlank { "*" },
            customJs = customJs,
            customCss = customCss,
            sourceLabel = existing?.sourceLabel ?: "Custom Extension"
        )
        _uiState.update { state ->
            val updated = state.extensions.filterNot { it.id == ext.id } + ext
            repository.saveCustomExtensions(updated)
            state.copy(extensions = updated)
        }
        viewModelScope.launch {
            repository.installCustomExtension(ext)
        }
        showToast("Saved custom extension \"$cleanName\"")
    }

    fun uninstallExtension(id: String) {
        val target = _uiState.value.extensions.firstOrNull { it.id == id } ?: return
        if (target.isBuiltIn) {
            showToast("Core extensions can be paused using the toggle")
            return
        }
        _uiState.update { state ->
            val updated = state.extensions.filterNot { it.id == id }
            repository.saveCustomExtensions(updated)
            state.copy(extensions = updated)
        }
        viewModelScope.launch {
            repository.uninstallExtension(id)
        }
        showToast("Removed \"${target.name}\"")
    }

    fun suggestOnlineExtensionsWithAi(query: String) {
        onlineSearchJob?.cancel()
        _uiState.update {
            it.copy(isSearchingOnlineExtensions = true, onlineExtensionError = null)
        }
        onlineSearchJob = viewModelScope.launch {
            repository.suggestOnlineExtensions(query).fold(
                onSuccess = { suggestions ->
                    _uiState.update {
                        it.copy(
                            isSearchingOnlineExtensions = false,
                            aiSuggestedExtensions = suggestions,
                            onlineExtensionError = null
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isSearchingOnlineExtensions = false,
                            onlineExtensionError = err.localizedMessage ?: "Unable to fetch online suggestions."
                        )
                    }
                }
            )
        }
    }

    // --- Saved Passwords Vault & Autofill ---

    fun addOrUpdatePassword(
        id: String?,
        siteName: String,
        siteUrl: String,
        username: String,
        password: String,
        notes: String
    ) {
        val cleanUrl = siteUrl.trim().let {
            if (it.startsWith("http://", true) || it.startsWith("https://", true)) it
            else "https://${it.ifBlank { siteName.trim() }}"
        }
        val domain = PasswordVaultStore.normalizeDomain(cleanUrl).ifBlank { siteName.trim() }
        val cleanSite = siteName.trim().ifBlank { domain }
        val nowLabel = SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date())
        val targetId = id ?: "pw_${UUID.randomUUID().toString().take(8)}"
        val entry = SavedPasswordItem(
            id = targetId,
            siteName = cleanSite,
            siteUrl = cleanUrl,
            username = username.trim(),
            password = password,
            notes = notes.trim(),
            updatedAtLabel = nowLabel
        )
        _uiState.update { state ->
            val updated = listOf(entry) + state.savedPasswords.filterNot { it.id == targetId }
            PasswordVaultStore.savePasswords(getApplication(), state.userId, updated)
            state.copy(savedPasswords = updated, vaultEntryCount = updated.size)
        }
        val currentState = _uiState.value
        if (currentState.isSignedIn && currentState.userId != "local_device") {
            val syncUid = currentState.userId
            viewModelScope.launch(Dispatchers.IO) {
                repository.upsertCloudPassword(syncUid, entry)
            }
        }
        showToast(if (id == null) "Saved password for $cleanSite" else "Updated password for $cleanSite")
    }

    fun deletePassword(id: String) {
        val target = _uiState.value.savedPasswords.firstOrNull { it.id == id } ?: return
        _uiState.update { state ->
            val updated = state.savedPasswords.filterNot { it.id == id }
            PasswordVaultStore.savePasswords(getApplication(), state.userId, updated)
            state.copy(savedPasswords = updated, vaultEntryCount = updated.size)
        }
        val currentState = _uiState.value
        if (currentState.isSignedIn && currentState.userId != "local_device") {
            viewModelScope.launch(Dispatchers.IO) {
                repository.deleteCloudPassword(id)
            }
        }
        showToast("Removed saved login for ${target.siteName}")
    }

    fun importPasswordsCsv(csvText: String) {
        if (_uiState.value.isVaultPinEnabled && !_uiState.value.isVaultUnlocked) {
            showToast("Unlock your Password Vault first")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val imported = PasswordVaultStore.parseChromePasswordsCsv(csvText)
            if (imported.isEmpty()) {
                withContext(Dispatchers.Main) {
                    showToast("No valid Chrome CSV entries found")
                }
                return@launch
            }
            var addedCount = 0
            var newlyImported = emptyList<SavedPasswordItem>()
            _uiState.update { state ->
                val existingKeys = state.savedPasswords.mapTo(hashSetOf()) {
                    "${PasswordVaultStore.normalizeDomain(it.siteUrl)}|${it.username.lowercase()}"
                }
                val newOnes = imported.filter { item ->
                    val key = "${PasswordVaultStore.normalizeDomain(item.siteUrl)}|${item.username.lowercase()}"
                    existingKeys.add(key)
                }
                addedCount = newOnes.size
                newlyImported = newOnes
                val merged = newOnes + state.savedPasswords
                PasswordVaultStore.savePasswords(getApplication(), state.userId, merged)
                state.copy(savedPasswords = merged, vaultEntryCount = merged.size)
            }
            val curState = _uiState.value
            if (curState.isSignedIn && curState.userId != "local_device" && newlyImported.isNotEmpty()) {
                val syncUid = curState.userId
                newlyImported.forEach { item ->
                    repository.upsertCloudPassword(syncUid, item)
                }
            }
            withContext(Dispatchers.Main) {
                showToast("Imported $addedCount passwords from CSV")
            }
        }
    }

    fun buildEncryptedBackupJson(
        passphrase: String,
        includeBookmarks: Boolean = true,
        includeHistory: Boolean = true,
        includePasswords: Boolean = true
    ): Result<String> = runCatching {
        val state = _uiState.value
        val vaultLocked = state.isVaultProtected && !state.isVaultUnlocked
        require(!(includePasswords && vaultLocked)) {
            "Unlock Password Vault first to include saved passwords in backup."
        }
        VeltoBackupManager.exportEncryptedBackupJson(
            passphrase = passphrase,
            accountEmail = if (state.isSignedIn) state.userEmail else "",
            bookmarks = state.bookmarks,
            history = state.history,
            passwords = state.savedPasswords,
            includeBookmarks = includeBookmarks,
            includeHistory = includeHistory,
            includePasswords = includePasswords
        )
    }

    fun exportEncryptedBackupToUri(
        uri: Uri,
        passphrase: String,
        includeBookmarks: Boolean = true,
        includeHistory: Boolean = true,
        includePasswords: Boolean = true
    ) {
        val state = _uiState.value
        val vaultLocked = state.isVaultProtected && !state.isVaultUnlocked
        if (includePasswords && vaultLocked) {
            showToast("Unlock Password Vault first to export passwords")
            return
        }
        val bmCount = if (includeBookmarks) state.bookmarks.size else 0
        val histCount = if (includeHistory) state.history.size else 0
        val pwCount = if (includePasswords) state.savedPasswords.size else 0
        val snapshotBookmarks = state.bookmarks
        val snapshotHistory = state.history
        val snapshotPasswords = state.savedPasswords
        val email = if (state.isSignedIn) state.userEmail else ""

        viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching {
                val json = VeltoBackupManager.exportEncryptedBackupJson(
                    passphrase = passphrase,
                    accountEmail = email,
                    bookmarks = snapshotBookmarks,
                    history = snapshotHistory,
                    passwords = snapshotPasswords,
                    includeBookmarks = includeBookmarks,
                    includeHistory = includeHistory,
                    includePasswords = includePasswords
                )
                getApplication<Application>().contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                    out.flush()
                } ?: error("Unable to write to the selected backup file.")
            }
            withContext(Dispatchers.Main) {
                result.onSuccess {
                    showToast("Exported encrypted JSON ($bmCount bookmarks, $histCount history, $pwCount passwords)")
                }.onFailure { err ->
                    showToast(err.message ?: "Backup export failed")
                }
            }
        }
    }

    fun importEncryptedBackupFromUri(uri: Uri, passphrase: String) {
        if (passphrase.isEmpty()) {
            showToast("Enter your backup decryption passphrase")
            return
        }
        val activeRepo = repository
        viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching {
                val rawJson = getApplication<Application>().contentResolver.openInputStream(uri)?.use { input ->
                    input.bufferedReader(Charsets.UTF_8).readText()
                } ?: error("Unable to open the selected backup file.")
                VeltoBackupManager.decryptEncryptedBackupJson(rawJson, passphrase)
            }
            result.onFailure { err ->
                withContext(Dispatchers.Main) {
                    showToast(err.message ?: "Failed to decrypt backup")
                }
                return@launch
            }
            val payload = result.getOrThrow()

            var addedBm = emptyList<BookmarkItem>()
            var addedHist = emptyList<HistoryItem>()
            var addedPw = emptyList<SavedPasswordItem>()
            var skippedLockedPw = false
            var activeUid = ""
            var activeSignedIn = false

            _uiState.update { state ->
                activeUid = state.userId
                activeSignedIn = state.isSignedIn

                val existingBmUrls = state.bookmarks.mapTo(hashSetOf()) { it.url.trim().lowercase() }
                val newBm = payload.bookmarks.filter { existingBmUrls.add(it.url.trim().lowercase()) }
                addedBm = newBm

                val existingHistKeys = state.history.mapTo(hashSetOf()) { "${it.url.trim().lowercase()}|${it.visitedAtMs}" }
                val newHist = payload.history.filter { existingHistKeys.add("${it.url.trim().lowercase()}|${it.visitedAtMs}") }
                addedHist = newHist

                var mergedPw = state.savedPasswords
                var nextVaultCount = state.vaultEntryCount
                if (payload.passwords.isNotEmpty()) {
                    if (state.isVaultProtected && !state.isVaultUnlocked) {
                        skippedLockedPw = true
                    } else {
                        val existingPwKeys = state.savedPasswords.mapTo(hashSetOf()) {
                            "${PasswordVaultStore.normalizeDomain(it.siteUrl)}|${it.username.lowercase()}"
                        }
                        val newPw = payload.passwords.filter {
                            existingPwKeys.add("${PasswordVaultStore.normalizeDomain(it.siteUrl)}|${it.username.lowercase()}")
                        }
                        addedPw = newPw
                        if (newPw.isNotEmpty()) {
                            mergedPw = newPw + state.savedPasswords
                            PasswordVaultStore.savePasswords(getApplication(), state.userId, mergedPw)
                            nextVaultCount = mergedPw.size
                        }
                    }
                }

                state.copy(
                    bookmarks = newBm + state.bookmarks,
                    history = (newHist + state.history).sortedByDescending { it.visitedAtMs }.take(300),
                    savedPasswords = mergedPw,
                    vaultEntryCount = nextVaultCount
                )
            }

            addedBm.forEach { activeRepo.addBookmark(it) }
            addedHist.forEach { activeRepo.addHistory(it) }
            if (activeSignedIn && activeUid != "local_device") {
                addedPw.forEach { activeRepo.upsertCloudPassword(activeUid, it) }
            }

            withContext(Dispatchers.Main) {
                val msg = if (skippedLockedPw) {
                    "Restored ${addedBm.size} bookmarks, ${addedHist.size} history (unlock Vault to import ${payload.passwords.size} passwords)"
                } else {
                    "Restored ${addedBm.size} bookmarks, ${addedHist.size} history, ${addedPw.size} passwords"
                }
                showToast(msg)
            }
        }
    }

    fun setVaultPin(pin: String): Boolean {
        val scope = _uiState.value.userId
        val ok = PasswordVaultStore.setVaultPin(getApplication(), scope, pin)
        if (ok) {
            _uiState.update { it.copy(isVaultPinEnabled = true, isVaultUnlocked = true) }
            showToast("Master Vault PIN enabled")
        } else {
            showToast("PIN must be at least 4 characters")
        }
        return ok
    }

    fun unlockVault(pin: String): Boolean {
        val scope = _uiState.value.userId
        val valid = PasswordVaultStore.verifyVaultPin(getApplication(), scope, pin)
        if (valid) {
            completeVaultUnlock(scope, "Password Vault unlocked")
        }
        return valid
    }

    fun unlockVaultWithSystemLock() {
        val scope = _uiState.value.userId
        completeVaultUnlock(scope, "Password Vault unlocked with Device Lock")
    }

    fun setVaultSystemLockEnabled(enabled: Boolean) {
        val scope = _uiState.value.userId
        PasswordVaultStore.setSystemLockEnabled(getApplication(), scope, enabled)
        _uiState.update { state ->
            val stillProtected = state.isVaultPinEnabled || enabled
            state.copy(
                isSystemLockEnabled = enabled,
                isVaultUnlocked = if (!stillProtected) true else state.isVaultUnlocked
            )
        }
        showToast(if (enabled) "Device Lock protection enabled" else "Device Lock protection disabled")
    }

    private fun completeVaultUnlock(scope: String, toast: String) {
        val decrypted = PasswordVaultStore.loadPasswords(getApplication(), scope)
        _uiState.update {
            if (it.userId != scope) it
            else it.copy(
                isVaultUnlocked = true,
                savedPasswords = decrypted,
                vaultEntryCount = decrypted.size
            )
        }
        val cloudCopy = pendingCloudPasswords
        if (_uiState.value.isSignedIn && scope != "local_device" && cloudCopy.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                reconcileCloudPasswords(scope, repository, cloudCopy)
            }
        }
        showToast(toast)
    }

    fun lockVault() {
        if (!_uiState.value.isVaultProtected) return
        _uiState.update { state ->
            state.copy(
                isVaultUnlocked = false,
                savedPasswords = emptyList(),
                vaultEntryCount = PasswordVaultStore.savedEntryCount(getApplication(), state.userId)
                    .coerceAtLeast(state.vaultEntryCount)
            )
        }
        showToast("Password Vault locked")
    }

    fun removeVaultPin(currentPin: String): Boolean {
        val scope = _uiState.value.userId
        val ok = PasswordVaultStore.removeVaultPin(getApplication(), scope, currentPin)
        if (ok) {
            val loaded = if (_uiState.value.isVaultUnlocked) {
                _uiState.value.savedPasswords
            } else {
                PasswordVaultStore.loadPasswords(getApplication(), scope)
            }
            _uiState.update { state ->
                val remainProtected = state.isSystemLockEnabled
                state.copy(
                    isVaultPinEnabled = false,
                    isVaultUnlocked = if (remainProtected) state.isVaultUnlocked else true,
                    savedPasswords = if (!remainProtected || state.isVaultUnlocked) loaded else emptyList(),
                    vaultEntryCount = loaded.size
                )
            }
            showToast("Master Vault PIN removed")
        }
        return ok
    }

    fun onLoginFieldFocused(url: String, isPasswordField: Boolean) {
        _uiState.update { it.copy(isLoginFieldFocused = true) }
    }

    fun clearLoginFieldFocus() {
        _uiState.update { it.copy(isLoginFieldFocused = false) }
    }

    fun onLoginCredentialsCaptured(url: String, username: String, password: String) {
        if (password.isBlank() || url.isBlank()) return
        val domain = PasswordVaultStore.normalizeDomain(url)
        if (domain.isBlank()) return
        val cleanUser = username.trim()
        val state = _uiState.value
        val existingMatch = if (!state.isVaultProtected || state.isVaultUnlocked) {
            state.savedPasswords.firstOrNull { item ->
                PasswordVaultStore.normalizeDomain(item.siteUrl) == domain &&
                    item.username.equals(cleanUser, ignoreCase = true)
            }
        } else null
        if (existingMatch != null && existingMatch.password == password) return
        _uiState.update {
            it.copy(
                pendingPasswordSavePrompt = PendingPasswordSavePrompt(
                    siteUrl = url,
                    domain = domain,
                    username = cleanUser,
                    password = password,
                    isUpdate = existingMatch != null
                )
            )
        }
    }

    fun confirmSavePendingPassword() {
        val state = _uiState.value
        if (state.isVaultProtected && !state.isVaultUnlocked) {
            showToast("Unlock your Password Vault first to save logins")
            return
        }
        val prompt = state.pendingPasswordSavePrompt ?: return
        val existing = state.savedPasswords.firstOrNull {
            PasswordVaultStore.normalizeDomain(it.siteUrl) == prompt.domain &&
                it.username.equals(prompt.username, ignoreCase = true)
        }
        addOrUpdatePassword(
            id = existing?.id,
            siteName = prompt.domain.replaceFirstChar { it.uppercase() },
            siteUrl = prompt.siteUrl,
            username = prompt.username,
            password = prompt.password,
            notes = existing?.notes.orEmpty()
        )
        _uiState.update { it.copy(pendingPasswordSavePrompt = null) }
    }

    fun dismissPendingPasswordPrompt() {
        _uiState.update { it.copy(pendingPasswordSavePrompt = null) }
    }

    fun autofillTabCredentials(tabId: String, item: SavedPasswordItem) {
        if (_uiState.value.isVaultProtected && !_uiState.value.isVaultUnlocked) {
            showToast("Unlock your Password Vault to autofill")
            return
        }
        if (WebViewPool.autofillCredentials(tabId, item.username, item.password, item.siteUrl)) {
            _uiState.update { it.copy(isLoginFieldFocused = false) }
            showToast("Autofilled ${item.username.ifBlank { item.siteName }}")
        } else {
            showToast("Autofill blocked: active site doesn't match ${item.siteName}")
        }
    }

    fun runFakeFillOnTab(tabId: String) {
        if (WebViewPool.runFakeFill(tabId)) {
            showToast("Fake Fill populated visible form fields")
        } else {
            showToast("Open a webpage with a form to run Fake Fill")
        }
    }

    // --- In-App GitHub Release Update Checker & Local APK Updater ---

    fun checkForAppUpdates(
        owner: String = LocalApkUpdater.DEFAULT_GITHUB_OWNER,
        repo: String = LocalApkUpdater.DEFAULT_GITHUB_REPO,
        autoShowModal: Boolean = true,
        silentIfUpToDate: Boolean = false
    ) {
        updateCheckJob?.cancel()
        _uiState.update { state ->
            state.copy(
                appUpdateState = AppUpdateState.Checking,
                showUpdateModal = if (!silentIfUpToDate && autoShowModal) true else state.showUpdateModal
            )
        }
        updateCheckJob = viewModelScope.launch {
            val result = LocalApkUpdater.checkGitHubReleaseUpdate(owner = owner, repo = repo)
            _uiState.update { state ->
                val shouldShow = when {
                    silentIfUpToDate -> result is AppUpdateState.Ready && result.info.isUpdateAvailable
                    autoShowModal -> true
                    else -> state.showUpdateModal
                }
                state.copy(
                    appUpdateState = result,
                    showUpdateModal = shouldShow
                )
            }
        }
    }

    fun openUpdateModal() {
        _uiState.update { it.copy(showUpdateModal = true) }
        val current = _uiState.value.appUpdateState
        if (current is AppUpdateState.Idle || current is AppUpdateState.Error) {
            checkForAppUpdates(autoShowModal = true, silentIfUpToDate = false)
        }
    }

    fun dismissUpdateModal() {
        _uiState.update { it.copy(showUpdateModal = false) }
    }

    fun cancelUpdateModalDownload() {
        modalUpdateJob?.cancel()
        modalUpdateJob = null
        _uiState.update { it.copy(updateDownloadUiState = UpdateDownloadUiState.Idle) }
    }

    fun startModalApkDownload(apkUrl: String, fileName: String) {
        modalUpdateJob?.cancel()
        val safeName = fileName.trim()
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .ifBlank { "Velto-Browser-Update.apk" }
            .let { if (it.endsWith(".apk", ignoreCase = true)) it else "$it.apk" }

        _uiState.update {
            it.copy(
                showUpdateModal = true,
                updateDownloadUiState = UpdateDownloadUiState.Downloading(
                    progress = 0f,
                    downloadedMb = 0f,
                    totalMb = 0f,
                    speedLabel = "Connecting..."
                )
            )
        }

        modalUpdateJob = viewModelScope.launch(Dispatchers.IO) {
            val stageDir = File(getApplication<Application>().cacheDir, "apk_update_stage").apply {
                mkdirs()
            }
            val partFile = File(stageDir, "$safeName.part")
            val finalFile = File(stageDir, safeName)
            try {
                FastDownloadEngine.downloadFileParallelFast(
                    url = apkUrl,
                    partFile = partFile,
                    finalFile = finalFile
                ) { downloadedBytes, totalBytes, speedBps ->
                    val dlMb = downloadedBytes / (1024f * 1024f)
                    val totalMb = if (totalBytes > 0L) totalBytes / (1024f * 1024f) else 0f
                    val prog = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
                    val speedStr = FastDownloadEngine.formatSpeed(speedBps).ifBlank { "10x Turbo..." }
                    _uiState.update { state ->
                        state.copy(
                            updateDownloadUiState = UpdateDownloadUiState.Downloading(
                                progress = prog,
                                downloadedMb = dlMb,
                                totalMb = totalMb,
                                speedLabel = speedStr
                            )
                        )
                    }
                }
                if (!finalFile.exists() || finalFile.length() <= 0L) {
                    throw IllegalStateException("Downloaded APK file is empty.")
                }

                when (val preflight = LocalApkUpdater.verifyApkForInPlaceUpdate(getApplication(), finalFile.absolutePath)) {
                    is ApkPreflightResult.Compatible -> {
                        _uiState.update { state ->
                            state.copy(
                                updateDownloadUiState = UpdateDownloadUiState.Ready(
                                    localPath = finalFile.absolutePath,
                                    fileName = safeName
                                )
                            )
                        }
                    }
                    is ApkPreflightResult.SignatureConflict -> {
                        _uiState.update { state ->
                            state.copy(
                                updateDownloadUiState = UpdateDownloadUiState.SignatureConflict(
                                    localPath = finalFile.absolutePath,
                                    fileName = safeName,
                                    message = "Installed app key (${preflight.installedShaPrefix}…) differs from ${preflight.apkVersionLabel} (${preflight.apkShaPrefix}…). Android cannot overwrite across different signing keys — save to Downloads & uninstall the old build once, then install from Downloads."
                                )
                            )
                        }
                    }
                    is ApkPreflightResult.VersionDowngrade -> {
                        _uiState.update { state ->
                            state.copy(
                                updateDownloadUiState = UpdateDownloadUiState.Error(
                                    "Release ${preflight.apkVersionName} (build ${preflight.apkCode}) is older than your installed build ${preflight.installedCode}. Push/trigger a newer GitHub Release build."
                                )
                            )
                        }
                    }
                    is ApkPreflightResult.PackageMismatch -> {
                        _uiState.update { state ->
                            state.copy(
                                updateDownloadUiState = UpdateDownloadUiState.Error(
                                    "APK package ID (${preflight.actualPackage}) does not match ${preflight.expectedPackage}."
                                )
                            )
                        }
                    }
                    is ApkPreflightResult.InvalidApk -> {
                        _uiState.update { state ->
                            state.copy(
                                updateDownloadUiState = UpdateDownloadUiState.Error(preflight.reason)
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                partFile.delete()
                throw e
            } catch (e: Exception) {
                partFile.delete()
                _uiState.update { state ->
                    state.copy(
                        updateDownloadUiState = UpdateDownloadUiState.Error(
                            e.localizedMessage ?: "Failed to download update inside Velto-Browser."
                        )
                    )
                }
            }
        }
    }

    fun saveConflictApkAndUninstall() {
        val conflict = _uiState.value.updateDownloadUiState as? UpdateDownloadUiState.SignatureConflict ?: return
        viewModelScope.launch {
            val savedLabel = LocalApkUpdater.exportApkToPublicDownloads(
                context = getApplication(),
                sourcePath = conflict.localPath,
                fileName = conflict.fileName
            )
            if (savedLabel == null) {
                showToast("Could not copy APK to public Downloads folder.")
                return@launch
            }
            _uiState.update { state ->
                state.copy(
                    updateDownloadUiState = conflict.copy(
                        savedPathLabel = savedLabel,
                        message = "Saved $savedLabel! After uninstalling this older build, tap the APK in your phone's Files / Downloads app to install."
                    )
                )
            }
            showToast("Saved $savedLabel — confirm Uninstall, then install from Downloads.")
            LocalApkUpdater.launchAppUninstall(getApplication())
        }
    }

    fun installModalApk() {
        val ready = _uiState.value.updateDownloadUiState as? UpdateDownloadUiState.Ready ?: return
        viewModelScope.launch {
            when (val preflight = LocalApkUpdater.verifyApkForInPlaceUpdate(getApplication(), ready.localPath)) {
                is ApkPreflightResult.SignatureConflict -> {
                    _uiState.update {
                        it.copy(
                            updateDownloadUiState = UpdateDownloadUiState.SignatureConflict(
                                localPath = ready.localPath,
                                fileName = ready.fileName,
                                message = "Installed app key (${preflight.installedShaPrefix}…) differs from ${preflight.apkVersionLabel} (${preflight.apkShaPrefix}…). Save to Downloads & uninstall the older build once to switch cleanly."
                            )
                        )
                    }
                    return@launch
                }
                is ApkPreflightResult.VersionDowngrade -> {
                    _uiState.update {
                        it.copy(
                            updateDownloadUiState = UpdateDownloadUiState.Error(
                                "Release build ${preflight.apkCode} is older than installed build ${preflight.installedCode}."
                            )
                        )
                    }
                    return@launch
                }
                is ApkPreflightResult.PackageMismatch -> {
                    _uiState.update {
                        it.copy(
                            updateDownloadUiState = UpdateDownloadUiState.Error(
                                "Package ID mismatch (${preflight.actualPackage})."
                            )
                        )
                    }
                    return@launch
                }
                is ApkPreflightResult.InvalidApk -> {
                    _uiState.update {
                        it.copy(updateDownloadUiState = UpdateDownloadUiState.Error(preflight.reason))
                    }
                    return@launch
                }
                is ApkPreflightResult.Compatible -> Unit
            }

            when (val result = VeltoDownloadManager.installApk(getApplication(), ready.localPath, ready.fileName)) {
                is ApkInstallResult.Launched -> {
                    showToast("Opening Android installer for ${ready.fileName}")
                }
                is ApkInstallResult.NeedsUnknownSourcesPermission -> {
                    showToast("Allow \"Install unknown apps\" for Velto-Browser, then tap Install Update again")
                }
                is ApkInstallResult.FileMissing -> {
                    _uiState.update {
                        it.copy(updateDownloadUiState = UpdateDownloadUiState.Error("Update package missing. Tap Download Update again."))
                    }
                }
                is ApkInstallResult.Error -> {
                    _uiState.update {
                        it.copy(updateDownloadUiState = UpdateDownloadUiState.Error(result.message))
                    }
                }
            }
        }
    }

    fun downloadUpdateApk(apkUrl: String, fileName: String) {
        enqueueRealDownload(
            url = apkUrl,
            fileName = fileName.ifBlank { "Velto-Browser-Update.apk" },
            mimeType = "application/vnd.android.package-archive"
        )
        showToast("Downloading $fileName to Downloads.")
    }

    fun inspectLocalApk(uri: Uri) {
        viewModelScope.launch {
            val result = LocalApkUpdater.inspectLocalApk(getApplication(), uri)
            _uiState.update { it.copy(localApkInspection = result) }
        }
    }

    fun openDeviceDownloadsToInstallApk() {
        val opened = LocalApkUpdater.openDeviceDownloads(getApplication())
        if (!opened) {
            showToast("Open your phone's Files / Downloads app to install the downloaded APK")
        }
    }

    // --- Settings, Themes, Fonts & Styles ---

    fun toggleDarkMode() {
        updateSettings {
            val nextDark = !it.isDarkMode
            it.copy(
                isDarkMode = nextDark,
                appearanceMode = if (nextDark) AppearanceMode.DARK else AppearanceMode.LIGHT
            )
        }
    }

    fun setAppearanceMode(mode: AppearanceMode) {
        updateSettings {
            val isDark = when (mode) {
                AppearanceMode.DARK -> true
                AppearanceMode.LIGHT -> false
                AppearanceMode.SYSTEM -> it.isDarkMode
            }
            it.copy(appearanceMode = mode, isDarkMode = isDark)
        }
        showToast("Appearance set to ${mode.label}")
    }

    fun toggleForceDarkWebPages() {
        val next = !_uiState.value.settings.forceDarkWebPages
        updateSettings { it.copy(forceDarkWebPages = next) }
        showToast(if (next) "Force Dark Web Pages enabled" else "Force Dark Web Pages disabled")
    }

    fun toggleSearchSuggestions() {
        val next = !_uiState.value.settings.searchSuggestionsEnabled
        updateSettings { it.copy(searchSuggestionsEnabled = next) }
    }

    fun toggleDoNotTrack() {
        val next = !_uiState.value.settings.doNotTrackEnabled
        updateSettings { it.copy(doNotTrackEnabled = next) }
        showToast(if (next) "Do Not Track header enabled" else "Do Not Track disabled")
    }

    fun toggleBlockThirdPartyCookies() {
        val next = !_uiState.value.settings.blockThirdPartyCookies
        updateSettings { it.copy(blockThirdPartyCookies = next) }
        showToast(if (next) "Blocking third-party cookies" else "Allowing third-party cookies")
    }

    fun toggleSafeBrowsing() {
        val next = !_uiState.value.settings.safeBrowsingEnabled
        updateSettings { it.copy(safeBrowsingEnabled = next) }
    }

    fun toggleBlockPopups() {
        val next = !_uiState.value.settings.blockPopupsEnabled
        updateSettings { it.copy(blockPopupsEnabled = next) }
        showToast(if (next) "Pop-up blocking enabled" else "Pop-up blocking disabled")
    }

    fun toggleJavaScript() {
        val next = !_uiState.value.settings.javaScriptEnabled
        updateSettings { it.copy(javaScriptEnabled = next) }
        showToast(if (next) "JavaScript enabled" else "JavaScript disabled")
    }

    fun setStartupBehavior(behavior: StartupBehavior) {
        updateSettings { it.copy(startupBehavior = behavior) }
        getApplication<Application>().getSharedPreferences("velto_browser_session", Context.MODE_PRIVATE)
            .edit()
            .putString("startup_behavior_mirror", behavior.name)
            .apply()
        showToast("Startup set to ${behavior.label}")
    }

    fun setHomepageUrl(url: String) {
        val clean = url.trim().ifBlank { "velto://start" }
        updateSettings { it.copy(homepageUrl = clean) }
        showToast("Homepage saved")
    }

    fun toggleReaderModeOnTab(tabId: String) {
        val next = !_uiState.value.readerModeActive
        _uiState.update { it.copy(readerModeActive = next) }
        WebViewPool.toggleReaderMode(tabId, next)
    }

    fun clearReaderModeState() {
        if (_uiState.value.readerModeActive) {
            _uiState.update { it.copy(readerModeActive = false) }
        }
    }

    fun scanMediaOnTab(tabId: String) {
        _uiState.update { it.copy(isScanningMedia = true, detectedMediaItems = emptyList()) }
        WebViewPool.detectMediaItems(tabId) { items ->
            _uiState.update { it.copy(isScanningMedia = false, detectedMediaItems = items) }
        }
    }

    fun setThemeStyle(style: ThemeStyle) {
        updateSettings { it.copy(themeStyle = style) }
        showToast("Theme set to ${style.label}")
    }

    fun setFontStyle(fontStyle: FontStyle) {
        updateSettings { it.copy(fontStyle = fontStyle) }
        showToast("Font set to ${fontStyle.label}")
    }

    fun setCornerStyle(cornerStyle: UiCornerStyle) {
        updateSettings { it.copy(cornerStyle = cornerStyle) }
        showToast("Design style set to ${cornerStyle.label}")
    }

    fun toggleBookmarksBar() {
        updateSettings { it.copy(showBookmarksBar = !it.showBookmarksBar) }
    }

    fun adjustZoom(delta: Int) {
        updateSettings {
            it.copy(zoomPercent = (it.zoomPercent + delta).coerceIn(75, 150))
        }
    }

    fun resetZoom() {
        updateSettings { it.copy(zoomPercent = 100) }
    }

    fun toggleBottomAddressBar() {
        val nextBottom = !_uiState.value.settings.isBottomAddressBar
        updateSettings { it.copy(isBottomAddressBar = nextBottom) }
        showToast(if (nextBottom) "Address bar moved to bottom" else "Address bar moved to top")
    }

    fun toggleDesktopSite() {
        val next = !_uiState.value.settings.isDesktopSite
        updateSettings { it.copy(isDesktopSite = next) }
        syncBuiltInExtension("ext_desktop_view", next)
        showToast(if (next) "Desktop site mode enabled" else "Mobile site mode enabled")
    }

    fun toggleAdBlocker() {
        val next = !_uiState.value.settings.adBlockerEnabled
        updateSettings { it.copy(adBlockerEnabled = next) }
        syncBuiltInExtension("ext_adblock", next && _uiState.value.settings.trackerShieldEnabled)
    }

    fun toggleTrackerShield() {
        val next = !_uiState.value.settings.trackerShieldEnabled
        updateSettings { it.copy(trackerShieldEnabled = next) }
        syncBuiltInExtension("ext_adblock", _uiState.value.settings.adBlockerEnabled && next)
    }

    fun toggleHttpsOnly() {
        val next = !_uiState.value.settings.httpsOnlyEnabled
        updateSettings { it.copy(httpsOnlyEnabled = next) }
        syncBuiltInExtension("ext_https_guard", next)
    }

    fun setSearchEngine(engine: SearchEngine) {
        updateSettings { it.copy(searchEngine = engine) }
        showToast("Search engine set to ${engine.label}")
    }

    fun cycleWallpaper() {
        updateSettings { it.copy(wallpaperIndex = (it.wallpaperIndex + 1) % 3) }
    }

    fun setTabStripDensity(density: TabStripDensity) {
        updateSettings { it.copy(tabStripDensity = density) }
    }

    fun setSidebarPosition(position: SidebarPosition) {
        updateSettings { it.copy(sidebarPosition = position) }
    }

    fun setSidebarWidthDp(widthDp: Int) {
        val clamped = widthDp.coerceIn(280, 520)
        updateSettings { it.copy(sidebarWidthDp = clamped) }
    }

    fun setAutoUnloadMinutes(minutes: Int) {
        val clamped = minutes.coerceIn(0, 120)
        updateSettings { it.copy(autoUnloadMinutes = clamped) }
    }

    fun toggleMouseGestures() {
        val next = !_uiState.value.settings.mouseGesturesEnabled
        updateSettings { it.copy(mouseGesturesEnabled = next) }
    }

    fun setCommandPaletteShortcut(combo: String) {
        val clean = combo.trim().ifBlank { "Ctrl+K" }
        updateSettings { it.copy(commandPaletteShortcut = clean) }
    }

    fun toggleStartPageClock() {
        updateSettings { it.copy(showStartPageClock = !it.showStartPageClock) }
    }

    fun toggleToolbarVpn() {
        updateSettings { it.copy(showToolbarVpn = !it.showToolbarVpn) }
    }

    fun toggleToolbarAi() {
        updateSettings { it.copy(showToolbarAi = !it.showToolbarAi) }
    }

    fun toggleToolbarQr() {
        updateSettings { it.copy(showToolbarQr = !it.showToolbarQr) }
    }

    fun toggleToolbarSplit() {
        updateSettings { it.copy(showToolbarSplit = !it.showToolbarSplit) }
    }

    fun toggleToolbarZen() {
        updateSettings { it.copy(showToolbarZen = !it.showToolbarZen) }
    }

    fun loadInstalledWebApps(context: Context) {
        val raw = context.applicationContext
            .getSharedPreferences("velto_web_apps", Context.MODE_PRIVATE)
            .getString("apps_json", null)
        if (raw.isNullOrBlank()) return
        val parsed = runCatching {
            val arr = org.json.JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val url = o.optString("url").trim()
                if (url.isBlank()) return@mapNotNull null
                com.example.model.InstalledWebApp(
                    id = o.optString("id", "pwa_$i"),
                    name = o.optString("name", url),
                    url = url,
                    manifestUrl = o.optString("manifestUrl", ""),
                    scope = o.optString("scope", ""),
                    displayMode = o.optString("displayMode", "browser"),
                    isManifestPwa = o.optBoolean("isManifestPwa", false),
                    installedAtMs = o.optLong("installedAtMs", 0L)
                )
            }
        }.getOrDefault(emptyList())
        _uiState.update { it.copy(installedWebApps = parsed) }
    }

    fun installWebApp(
        context: Context,
        info: com.example.model.WebAppManifestInfo,
        pageUrl: String,
        fallbackTitle: String
    ): com.example.model.InstalledWebApp {
        val targetUrl = info.startUrl.ifBlank { pageUrl }
        val appName = info.shortName.ifBlank { info.name }.ifBlank { fallbackTitle }.ifBlank { "Web App" }
        val entry = com.example.model.InstalledWebApp(
            id = "pwa_${java.util.UUID.randomUUID().toString().take(8)}",
            name = appName,
            url = targetUrl,
            manifestUrl = info.manifestUrl,
            scope = info.scope,
            displayMode = info.displayMode.ifBlank { "browser" },
            isManifestPwa = info.hasManifest && info.isValid,
            installedAtMs = System.currentTimeMillis()
        )
        val next = (_uiState.value.installedWebApps.filterNot { it.url.equals(targetUrl, ignoreCase = true) } + entry)
            .sortedByDescending { it.installedAtMs }
        _uiState.update { it.copy(installedWebApps = next) }
        persistInstalledWebApps(context, next)
        showToast(if (entry.isManifestPwa) "Installed Web App: ${entry.name}" else "Saved Web Shortcut: ${entry.name}")
        return entry
    }

    fun removeWebApp(context: Context, appId: String) {
        val next = _uiState.value.installedWebApps.filterNot { it.id == appId }
        _uiState.update { it.copy(installedWebApps = next) }
        persistInstalledWebApps(context, next)
        showToast("Removed Web App")
    }

    private fun persistInstalledWebApps(context: Context, items: List<com.example.model.InstalledWebApp>) {
        val arr = org.json.JSONArray()
        items.forEach { app ->
            arr.put(org.json.JSONObject().apply {
                put("id", app.id)
                put("name", app.name)
                put("url", app.url)
                put("manifestUrl", app.manifestUrl)
                put("scope", app.scope)
                put("displayMode", app.displayMode)
                put("isManifestPwa", app.isManifestPwa)
                put("installedAtMs", app.installedAtMs)
            })
        }
        context.applicationContext
            .getSharedPreferences("velto_web_apps", Context.MODE_PRIVATE)
            .edit()
            .putString("apps_json", arr.toString())
            .apply()
    }

    fun signOut(context: Context) {
        clearCachedAuthSession()
        viewModelScope.launch {
            signOutGoogle(context)
            showToast("Signed out. Switched to local mode.")
        }
    }

    private fun syncBuiltInExtension(id: String, enabled: Boolean) {
        _uiState.update { state ->
            state.copy(
                extensions = state.extensions.map {
                    if (it.id == id) it.copy(isEnabled = enabled) else it
                }
            )
        }
        viewModelScope.launch {
            repository.setExtensionEnabled(id, enabled)
        }
    }

    private fun updateSettings(transform: (BrowserSettings) -> BrowserSettings) {
        val state = _uiState.value
        val activeScope = state.userId
        val activeRepo = repository
        val updated = transform(state.settings)
        _uiState.update { it.copy(settings = updated) }
        viewModelScope.launch(Dispatchers.IO) {
            saveCachedSettings(activeScope, updated)
            activeRepo.saveSettings(updated)
        }
    }

    // --- Firebase AI Logic & On-Device Page Brief ---

    fun dismissAiSheet() {
        aiJob?.cancel()
        _uiState.update { it.copy(showAiSheet = false) }
    }

    fun analyzePageLocally(tabId: String, pageTitle: String, pageUrl: String) {
        aiJob?.cancel()
        val label = "On-Device Page Brief · ${pageTitle.ifBlank { pageUrl.ifBlank { "Current Page" } }}"
        _uiState.update {
            it.copy(
                showAiSheet = true,
                aiPromptLabel = label,
                aiUiState = AiUiState.Loading
            )
        }
        if (!pageUrl.startsWith("http://", ignoreCase = true) && !pageUrl.startsWith("https://", ignoreCase = true)) {
            val state = _uiState.value
            val localReport = buildString {
                appendLine("On-Device Page Inspector (No Cloud Required)")
                appendLine()
                appendLine("Page: ${pageTitle.ifBlank { VeltoPage.fromUrl(pageUrl).title }}")
                appendLine("Route: $pageUrl")
                appendLine("Account Mode: ${if (state.isSignedIn) state.userEmail else "Local Device Profile"}")
                appendLine("Velto Shield: ${state.shieldStats.totalBlocked} requests blocked · ${state.shieldStats.formattedSavedData()} saved")
                appendLine("HTTPS-Only Guard: ${if (state.settings.httpsOnlyEnabled) "Enabled" else "Paused"}")
            }.trim()
            _uiState.update { it.copy(aiUiState = AiUiState.Success(localReport)) }
            return
        }

        WebViewPool.extractPageSnapshot(tabId) { snap ->
            if (snap == null) {
                val cleanHost = PasswordVaultStore.normalizeDomain(pageUrl).ifBlank { pageUrl }
                val fallback = buildString {
                    appendLine("On-Device Page Brief (WebDOM Pending)")
                    appendLine()
                    appendLine("Title: ${pageTitle.ifBlank { cleanHost }}")
                    appendLine("Domain: $cleanHost")
                    appendLine("Transport: ${if (pageUrl.startsWith("https://", true)) "Encrypted HTTPS" else "Unencrypted HTTP"}")
                    appendLine()
                    appendLine("Wait for the webpage to finish loading, then tap \"On-Device Brief\" again to read its headings and summary offline.")
                }.trim()
                _uiState.update { it.copy(aiUiState = AiUiState.Success(fallback)) }
                return@extractPageSnapshot
            }

            val mins = maxOf(1, (snap.wordCount + 199) / 200)
            val isHttps = snap.url.startsWith("https://", ignoreCase = true)
            val brief = buildString {
                appendLine("On-Device Page Brief (Processed Locally)")
                appendLine()
                appendLine("Title: ${snap.title.ifBlank { pageTitle }}")
                if (snap.description.isNotBlank()) {
                    appendLine("Overview: ${snap.description}")
                }
                appendLine("Stats: ~${snap.wordCount} words (~$mins min read) · ${snap.linkCount} links · ${if (isHttps) "HTTPS Secured" else "HTTP"}")
                if (snap.headings.isNotEmpty()) {
                    appendLine()
                    appendLine("Key Sections:")
                    snap.headings.forEach { h -> appendLine("• $h") }
                }
                if (snap.excerpt.isNotBlank()) {
                    appendLine()
                    appendLine("Opening Excerpt:")
                    appendLine(snap.excerpt + if (snap.excerpt.length >= 475) "..." else "")
                }
            }.trim()
            _uiState.update { it.copy(aiUiState = AiUiState.Success(brief)) }
        }
    }

    fun activeAppCheckModeLabel(): String = "Velto Free AI · Zero Key"

    fun retryLastAiQuery() {
        val label = lastAiLabel
        val prompt = lastAiPrompt
        if (label.isBlank() || prompt.isBlank()) return
        launchAiInference(label = label, prompt = prompt)
    }

    fun lookupLastQueryOnWeb(fallbackTitle: String = "", fallbackUrl: String = "") {
        val candidate = lastAiQuery.ifBlank {
            fallbackTitle.ifBlank {
                PasswordVaultStore.normalizeDomain(fallbackUrl).ifBlank { fallbackUrl }
            }
        }
        if (candidate.isBlank()) {
            _uiState.update {
                it.copy(
                    showAiSheet = true,
                    aiUiState = AiUiState.Error("Enter a question or open a webpage to look up on the web.")
                )
            }
            return
        }
        answerWithLiveWeb(candidate)
    }

    fun answerWithLiveWeb(query: String) {
        val trimmed = query.trim().ifEmpty { return }
        lastAiQuery = trimmed
        aiJob?.cancel()
        _uiState.update {
            it.copy(
                showAiSheet = true,
                aiPromptLabel = "Live Web Detail · \"$trimmed\"",
                aiUiState = AiUiState.Loading
            )
        }
        aiJob = viewModelScope.launch {
            val answer = withContext(Dispatchers.IO) {
                LiveWebAssistantClient.lookup(trimmed)
            }
            if (answer != null) {
                val formatted = buildString {
                    appendLine(answer.heading)
                    appendLine()
                    appendLine(answer.summary)
                    if (answer.highlights.isNotEmpty()) {
                        appendLine()
                        appendLine("Highlights:")
                        answer.highlights.forEach { point -> appendLine("• $point") }
                    }
                    appendLine()
                    appendLine("Source: ${answer.sourceName}")
                    if (answer.sourceUrl.isNotBlank()) {
                        append(answer.sourceUrl)
                    }
                }.trim()
                _uiState.update { it.copy(aiUiState = AiUiState.Success(formatted)) }
            } else {
                _uiState.update {
                    it.copy(
                        aiUiState = AiUiState.Error(
                            "No instant answer found for \"$trimmed\". Try a shorter topic, tap \"On-Device Brief\" for the current page, or retry Free AI."
                        )
                    )
                }
            }
        }
    }

    fun askVeltoAi(query: String) {
        val trimmed = query.trim().ifEmpty { return }
        lastAiQuery = trimmed
        launchAiInference(
            label = "Velto Free AI · \"$trimmed\"",
            prompt = """
                Answer clearly with practical detail, key facts, helpful predictions/what to expect next, and 2-3 follow-up questions starting with "? ".
                Query: $trimmed
            """.trimIndent()
        )
    }

    fun summarizePage(pageTitle: String, pageUrl: String) {
        lastAiQuery = pageTitle.ifBlank { PasswordVaultStore.normalizeDomain(pageUrl) }
        val pageContext = "Page Title: ${pageTitle.ifBlank { "Current Page" }}\nURL: ${pageUrl.ifBlank { "velto://start" }}"
        launchAiInference(
            label = "Free AI Page Summary & Insights",
            prompt = """
                Provide a crisp summary, detailed key takeaways, predicted next actions/topics, and 2-3 follow-up questions starting with "? " for the following webpage:
                $pageContext
            """.trimIndent()
        )
    }

    private fun launchAiInference(label: String, prompt: String) {
        aiJob?.cancel()
        lastAiLabel = label
        lastAiPrompt = prompt
        val activeRepo = repository
        _uiState.update {
            it.copy(
                showAiSheet = true,
                aiPromptLabel = label,
                aiUiState = AiUiState.Loading
            )
        }

        aiJob = viewModelScope.launch {
            val accumulated = StringBuilder()
            try {
                withTimeout(60_000L) {
                    activeRepo.streamAiResponse(prompt = prompt, fallbackWebQuery = lastAiQuery).collect { chunk ->
                        if (chunk.isNotEmpty()) {
                            accumulated.append(chunk)
                            _uiState.update {
                                it.copy(aiUiState = AiUiState.Streaming(accumulated.toString()))
                            }
                        }
                    }
                }
                if (accumulated.isNotBlank()) {
                    _uiState.update {
                        it.copy(aiUiState = AiUiState.Success(accumulated.toString()))
                    }
                } else {
                    _uiState.update {
                        it.copy(aiUiState = AiUiState.Error("Velto AI returned an empty response."))
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Velto AI timed out", e)
                _uiState.update {
                    it.copy(aiUiState = AiUiState.Error("Request timed out after 60 seconds. Try \"On-Device Brief\" below or retry."))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Velto AI inference failed", e)
                _uiState.update {
                    it.copy(
                        aiUiState = AiUiState.Error(
                            e.localizedMessage ?: "Failed to reach Velto AI."
                        )
                    )
                }
            }
        }
    }

    private fun formatTitleFromUrl(url: String): String {
        return when {
            url.startsWith("velto://") -> VeltoPage.fromUrl(url).title
            else -> url.removePrefix("https://").removePrefix("http://")
                .removePrefix("www.")
                .substringBefore("/")
                .replaceFirstChar { it.uppercase() }
                .ifBlank { "Web Page" }
        }
    }
}
