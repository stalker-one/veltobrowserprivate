package com.example.data

import android.content.Context
import android.util.Log
import com.example.firebase.OperationType
import com.example.firebase.handleFirestoreError
import com.example.firebase.isAppCheckErrorMessage
import com.example.firebase.switchAppCheckProviderAndRefresh
import com.example.model.BookmarkItem
import com.example.model.BrowserSettings
import com.example.model.DownloadItem
import com.example.model.DownloadStatus
import com.example.model.ExtensionItem
import com.example.model.FontStyle
import com.example.model.HistoryGroup
import com.example.model.HistoryItem
import com.example.model.OnlineExtensionCatalogItem
import com.example.model.SavedPasswordItem
import com.example.model.SearchEngine
import com.example.model.ShieldBlockCategory
import com.example.model.ShieldDomainStat
import com.example.model.ShieldStatistics
import com.example.model.SpeedDialItem
import com.example.model.SpeedTestHistoryEntry
import com.example.model.ThemeStyle
import com.example.model.UiCornerStyle
import com.example.model.extractHistoryDomain
import com.example.model.resolveHistoryGroup
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "BrowserRepository"
private const val PRIMARY_AI_TIMEOUT_MS = 25_000L
private const val FALLBACK_AI_TIMEOUT_MS = 35_000L
private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
)

data class UserProfileState(
    val settings: BrowserSettings = BrowserSettings(),
    val totalTrackersBlocked: Int = 0
)

class BrowserRepository(
    context: Context,
    private val firestore: FirebaseFirestore?,
    private val userId: String,
    private val userDisplayName: String,
    private val userEmail: String
) {
    private val appContext = context.applicationContext
    private val prefs by lazy {
        appContext.getSharedPreferences("velto_local_downloads_$userId", Context.MODE_PRIVATE)
    }

    private fun requireDb(): FirebaseFirestore? = firestore
    private val userDocRef get() = firestore?.collection("users")?.document(userId)
    private val bookmarksCol get() = userDocRef?.collection("bookmarks")
    private val speedDialCol get() = userDocRef?.collection("speedDial")
    private val historyCol get() = userDocRef?.collection("history")
    private val speedTestHistoryCol get() = userDocRef?.collection("speedTestHistory")
    private val extensionsCol get() = userDocRef?.collection("extensions")
    private val shieldStatsDocRef get() = userDocRef?.collection("shieldStats")?.document("summary")
    private val passwordsCol get() = userDocRef?.collection("passwords")

    private fun createAiModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryAiModel by lazy {
        createAiModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackAiModel by lazy {
        createAiModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private val extensionSuggestionSchema by lazy {
        Schema.obj(
            mapOf(
                "extensions" to Schema.array(
                    Schema.obj(
                        mapOf(
                            "id" to Schema.string(),
                            "name" to Schema.string(),
                            "author" to Schema.string(),
                            "version" to Schema.string(),
                            "description" to Schema.string(),
                            "capabilitySummary" to Schema.string(),
                            "category" to Schema.string(),
                            "scriptKey" to Schema.string()
                        )
                    )
                )
            )
        )
    }

    private val primaryExtensionAiModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
                responseMimeType = "application/json"
                responseSchema = extensionSuggestionSchema
                maxOutputTokens = 4096
            }
        )
    }

    private val fallbackExtensionAiModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
                responseMimeType = "application/json"
                responseSchema = extensionSuggestionSchema
                maxOutputTokens = 4096
            }
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    fun streamAiResponse(prompt: String): Flow<String> = flow {
        var emittedAny = false
        try {
            withTimeout(PRIMARY_AI_TIMEOUT_MS) {
                primaryAiModel.generateContentStream(prompt).collect { chunk ->
                    val txt = chunk.text.orEmpty()
                    if (txt.isNotEmpty()) {
                        emittedAny = true
                        emit(txt)
                    }
                }
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            if (emittedAny) throw e
            withTimeout(FALLBACK_AI_TIMEOUT_MS) {
                fallbackAiModel.generateContentStream(prompt).collect { chunk ->
                    val txt = chunk.text.orEmpty()
                    if (txt.isNotEmpty()) emit(txt)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!emittedAny && isAppCheckErrorMessage(e.message)) {
                val refreshed = switchAppCheckProviderAndRefresh(appContext)
                if (!refreshed.isNullOrBlank()) {
                    currentCoroutineContext().ensureActive()
                    withTimeout(PRIMARY_AI_TIMEOUT_MS) {
                        primaryAiModel.generateContentStream(prompt).collect { chunk ->
                            val txt = chunk.text.orEmpty()
                            if (txt.isNotEmpty()) {
                                emittedAny = true
                                emit(txt)
                            }
                        }
                    }
                    return@flow
                }
            }
            if (!emittedAny && isTransientAiFailure(e)) {
                currentCoroutineContext().ensureActive()
                withTimeout(FALLBACK_AI_TIMEOUT_MS) {
                    fallbackAiModel.generateContentStream(prompt).collect { chunk ->
                        val txt = chunk.text.orEmpty()
                        if (txt.isNotEmpty()) emit(txt)
                    }
                }
            } else {
                throw e
            }
        }
    }

    suspend fun suggestOnlineExtensions(query: String): Result<List<OnlineExtensionCatalogItem>> {
        val cleanQuery = query.trim().ifBlank { "youtube adblock sponsorblock themes fonts privacy" }
        val prompt = """
            Suggest 4 practical browser extensions for an Android mobile/desktop browser based on this search request: "$cleanQuery".
            For each extension return a clean snake_case id (starting with ext_ai_), concise name, author, version (like 2.1.0),
            clear 1-2 sentence description, short capabilitySummary (under 36 chars), category (e.g. Video & AdBlock, Themes & Style, Fonts & Design, Privacy),
            and scriptKey from one of: youtube_total_adblock, sponsorblock_skip, cookie_hider, amoled_web, reader_focus, video_boost, utm_stripper, velvet_polish, dark_reader.
        """.trimIndent()

        suspend fun runModel(model: GenerativeModel, timeoutMs: Long): String {
            val sb = StringBuilder()
            withTimeout(timeoutMs) {
                model.generateContentStream(prompt).collect { chunk ->
                    sb.append(chunk.text.orEmpty())
                }
            }
            return sb.toString()
        }

        return try {
            val rawJson = try {
                runModel(primaryExtensionAiModel, PRIMARY_AI_TIMEOUT_MS)
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                runModel(fallbackExtensionAiModel, FALLBACK_AI_TIMEOUT_MS)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isAppCheckErrorMessage(e.message) &&
                    !switchAppCheckProviderAndRefresh(appContext).isNullOrBlank()
                ) {
                    currentCoroutineContext().ensureActive()
                    runModel(primaryExtensionAiModel, PRIMARY_AI_TIMEOUT_MS)
                } else if (isTransientAiFailure(e)) {
                    currentCoroutineContext().ensureActive()
                    runModel(fallbackExtensionAiModel, FALLBACK_AI_TIMEOUT_MS)
                } else {
                    throw e
                }
            }

            val root = JSONObject(rawJson)
            val arr = root.optJSONArray("extensions") ?: JSONArray()
            val parsed = (0 until arr.length()).mapNotNull { idx ->
                val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
                val rawId = obj.optString("id", "").replace(Regex("[^a-zA-Z0-9_.-]"), "")
                val safeId = (if (rawId.startsWith("ext_")) rawId else "ext_ai_${UUID.randomUUID().toString().take(6)}")
                    .take(64)
                val name = obj.optString("name", "").trim()
                if (name.isEmpty()) return@mapNotNull null
                OnlineExtensionCatalogItem(
                    id = safeId,
                    name = name.take(110),
                    author = obj.optString("author", "Velto Community").take(60),
                    version = obj.optString("version", "1.0.0").take(24),
                    description = obj.optString("description", "Browser enhancement module.").take(560),
                    capabilitySummary = obj.optString("capabilitySummary", "Live page enhancement").take(180),
                    category = obj.optString("category", "Browser Tools").take(50),
                    rating = "4.8",
                    downloadsLabel = "AI Pick",
                    scriptKey = obj.optString("scriptKey", "velvet_polish").take(60),
                    accentIndex = idx % 8,
                    tags = cleanQuery.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
                )
            }
            Result.success(parsed)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI extension suggestion failed", e)
            Result.failure(e)
        }
    }

    // --- Firestore Seeding & Snapshot Listeners ---

    suspend fun ensureUserSeeded(): Result<Unit> {
        val db = requireDb() ?: return Result.success(Unit)
        val userDoc = userDocRef ?: return Result.success(Unit)
        val speedCol = speedDialCol ?: return Result.success(Unit)
        val extCol = extensionsCol ?: return Result.success(Unit)
        return try {
            val profileSnap = userDoc.get().await()
            if (!profileSnap.exists()) {
                val initialProfile = mapOf(
                    "userId" to userId,
                    "displayName" to userDisplayName.take(120),
                    "email" to userEmail.take(180),
                    "darkMode" to false,
                    "showBookmarksBar" to true,
                    "zoomPercent" to 100,
                    "bottomAddressBar" to false,
                    "desktopSite" to false,
                    "adBlockerEnabled" to true,
                    "trackerShieldEnabled" to true,
                    "httpsOnlyEnabled" to true,
                    "searchEngine" to SearchEngine.GOOGLE.name,
                    "wallpaperIndex" to 0,
                    "themeStyle" to ThemeStyle.VELTO_OCEAN.name,
                    "fontStyle" to FontStyle.INTER_MODERN.name,
                    "cornerStyle" to UiCornerStyle.ROUNDED.name,
                    "totalTrackersBlocked" to 0,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                userDoc.set(initialProfile).await()
            }

            val speedSnap = speedCol.limit(1).get().await()
            if (speedSnap.isEmpty) {
                val batch = db.batch()
                defaultSpeedDial().forEach { item ->
                    val ref = speedCol.document(item.id)
                    batch.set(
                        ref,
                        mapOf(
                            "title" to item.title,
                            "url" to item.url,
                            "badge" to item.badge,
                            "colorIndex" to item.colorIndex,
                            "sortOrder" to item.sortOrder,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                batch.commit().await()
            }

            val extSnap = extCol.limit(1).get().await()
            if (extSnap.isEmpty) {
                val batch = db.batch()
                defaultBuiltInExtensions().forEach { ext ->
                    val ref = extCol.document(ext.id)
                    batch.set(
                        ref,
                        mapOf(
                            "name" to ext.name,
                            "version" to ext.version,
                            "description" to ext.description,
                            "capabilitySummary" to ext.capabilitySummary,
                            "category" to ext.category,
                            "accentIndex" to ext.accentIndex,
                            "enabled" to ext.isEnabled,
                            "builtIn" to ext.isBuiltIn,
                            "scriptKey" to ext.scriptKey,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$userId")
            Result.failure(e)
        }
    }

    fun observeProfile(): Flow<UserProfileState> {
        val userDoc = userDocRef ?: return emptyFlow()
        return userDoc.snapshots()
            .map { snapshot ->
                val dto = snapshot.toObject(
                    FirestoreUserProfile::class.java,
                    ServerTimestampBehavior.ESTIMATE
                )
                if (dto == null) {
                    UserProfileState()
                } else {
                    UserProfileState(
                        settings = BrowserSettings(
                            isDarkMode = dto.darkMode,
                            showBookmarksBar = dto.showBookmarksBar,
                            zoomPercent = dto.zoomPercent.coerceIn(75, 150),
                            isBottomAddressBar = dto.bottomAddressBar,
                            isDesktopSite = dto.desktopSite,
                            adBlockerEnabled = dto.adBlockerEnabled,
                            trackerShieldEnabled = dto.trackerShieldEnabled,
                            httpsOnlyEnabled = dto.httpsOnlyEnabled,
                            searchEngine = SearchEngine.entries.firstOrNull { it.name == dto.searchEngine }
                                ?: SearchEngine.GOOGLE,
                            wallpaperIndex = dto.wallpaperIndex.coerceIn(0, 2),
                            themeStyle = ThemeStyle.entries.firstOrNull { it.name == dto.themeStyle }
                                ?: ThemeStyle.VELTO_OCEAN,
                            fontStyle = FontStyle.entries.firstOrNull { it.name == dto.fontStyle }
                                ?: FontStyle.INTER_MODERN,
                            cornerStyle = UiCornerStyle.entries.firstOrNull { it.name == dto.cornerStyle }
                                ?: UiCornerStyle.ROUNDED
                        ),
                        totalTrackersBlocked = dto.totalTrackersBlocked.coerceAtLeast(0)
                    )
                }
            }
            .catch { error ->
                if (error is CancellationException) throw error
                if (error is Exception) handleFirestoreError(error, OperationType.GET, "users/$userId")
            }
    }

    fun observeSpeedDial(): Flow<List<SpeedDialItem>> {
        val col = speedDialCol ?: return emptyFlow()
        return col.orderBy("sortOrder", Query.Direction.ASCENDING)
            .snapshots()
            .map { snapshot ->
                snapshot.documents.mapNotNull { doc ->
                    val dto = doc.toObject(
                        FirestoreSpeedDial::class.java,
                        ServerTimestampBehavior.ESTIMATE
                    ) ?: return@mapNotNull null
                    SpeedDialItem(
                        id = dto.id,
                        title = dto.title,
                        url = dto.url,
                        badge = dto.badge,
                        colorIndex = dto.colorIndex,
                        sortOrder = dto.sortOrder
                    )
                }
            }
            .catch { error ->
                if (error is CancellationException) throw error
                if (error is Exception) handleFirestoreError(error, OperationType.LIST, "users/$userId/speedDial")
            }
    }

    fun observeBookmarks(): Flow<List<BookmarkItem>> {
        val col = bookmarksCol ?: return emptyFlow()
        return col.orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snapshot ->
                snapshot.documents.mapNotNull { doc ->
                    val dto = doc.toObject(
                        FirestoreBookmark::class.java,
                        ServerTimestampBehavior.ESTIMATE
                    ) ?: return@mapNotNull null
                    BookmarkItem(
                        id = dto.id,
                        title = dto.title,
                        url = dto.url,
                        folder = dto.folder,
                        createdAt = dto.createdAtLabel
                    )
                }
            }
            .catch { error ->
                if (error is CancellationException) throw error
                if (error is Exception) handleFirestoreError(error, OperationType.LIST, "users/$userId/bookmarks")
            }
    }

    fun observeHistory(): Flow<List<HistoryItem>> {
        val col = historyCol ?: return emptyFlow()
        return col.orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(500)
            .snapshots()
            .map { snapshot ->
                val nowMs = System.currentTimeMillis()
                snapshot.documents.mapNotNull { doc ->
                    val dto = doc.toObject(
                        FirestoreHistory::class.java,
                        ServerTimestampBehavior.ESTIMATE
                    ) ?: return@mapNotNull null
                    val tsMs = dto.visitedAtMs.takeIf { it > 0L }
                        ?: dto.createdAt?.toDate()?.time
                        ?: nowMs
                    HistoryItem(
                        id = dto.id,
                        title = dto.title,
                        url = dto.url,
                        timeLabel = dto.timeLabel,
                        group = if (dto.visitedAtMs > 0L || dto.createdAt != null) {
                            resolveHistoryGroup(tsMs, nowMs)
                        } else {
                            HistoryGroup.fromWire(dto.groupName, tsMs, nowMs)
                        },
                        visitedAtMs = tsMs,
                        domain = dto.domain.ifBlank { extractHistoryDomain(dto.url) }
                    )
                }
            }
            .catch { error ->
                if (error is CancellationException) throw error
                if (error is Exception) handleFirestoreError(error, OperationType.LIST, "users/$userId/history")
            }
    }

    fun observeSpeedTestHistory(): Flow<List<SpeedTestHistoryEntry>> {
        val col = speedTestHistoryCol ?: return emptyFlow()
        return col.orderBy("testedAtMs", Query.Direction.DESCENDING)
            .limit(200)
            .snapshots()
            .map { snapshot ->
                snapshot.documents.mapNotNull { doc ->
                    val dto = doc.toObject(
                        FirestoreSpeedTestHistory::class.java,
                        ServerTimestampBehavior.ESTIMATE
                    ) ?: return@mapNotNull null
                    val ts = dto.testedAtMs.takeIf { it > 0L }
                        ?: dto.createdAt?.toDate()?.time
                        ?: 0L
                    SpeedTestHistoryEntry(
                        id = dto.id.ifBlank { doc.id },
                        networkLabel = dto.networkLabel,
                        pingMs = dto.pingMs,
                        jitterMs = dto.jitterMs,
                        downloadMbps = dto.downloadMbps,
                        uploadMbps = dto.uploadMbps,
                        timestampLabel = dto.timestampLabel,
                        dateKey = dto.dateKey,
                        dateLabel = dto.dateLabel,
                        testedAtMs = ts,
                        ispName = dto.ispName,
                        publicIp = dto.publicIp,
                        locationLabel = dto.locationLabel,
                        serverLabel = dto.serverLabel,
                        packetLossPercent = dto.packetLossPercent,
                        syncedToCloud = true
                    )
                }
            }
            .catch { error ->
                if (error is CancellationException) throw error
                if (error is Exception) handleFirestoreError(error, OperationType.LIST, "users/$userId/speedTestHistory")
            }
    }

    fun observeExtensions(): Flow<List<ExtensionItem>> {
        val col = extensionsCol ?: return emptyFlow()
        return col.orderBy("createdAt", Query.Direction.ASCENDING)
            .snapshots()
            .map { snapshot ->
                snapshot.documents.mapNotNull { doc ->
                    val dto = doc.toObject(
                        FirestoreExtension::class.java,
                        ServerTimestampBehavior.ESTIMATE
                    ) ?: return@mapNotNull null
                    ExtensionItem(
                        id = dto.id,
                        name = dto.name,
                        version = dto.version,
                        description = dto.description,
                        capabilitySummary = dto.capabilitySummary,
                        category = dto.category,
                        isEnabled = dto.enabled,
                        accentIndex = dto.accentIndex,
                        isBuiltIn = dto.builtIn,
                        scriptKey = dto.scriptKey,
                        urlPattern = dto.urlPattern.ifBlank { "*" },
                        customJs = dto.customJs,
                        customCss = dto.customCss,
                        sourceLabel = dto.sourceLabel.ifBlank {
                            if (dto.builtIn) "Velto Built-in" else "Velto Web Store"
                        }
                    )
                }
            }
            .catch { error ->
                if (error is CancellationException) throw error
                if (error is Exception) handleFirestoreError(error, OperationType.LIST, "users/$userId/extensions")
            }
    }

    fun observeShieldStats(): Flow<ShieldStatistics?> {
        val docRef = shieldStatsDocRef ?: return emptyFlow()
        return docRef.snapshots()
            .map { snapshot ->
                if (!snapshot.exists()) return@map null
                val dto = snapshot.toObject(
                    FirestoreShieldStats::class.java,
                    ServerTimestampBehavior.ESTIMATE
                ) ?: return@map null
                ShieldStatistics(
                    adsBlocked = dto.adsBlocked.coerceAtLeast(0),
                    youtubeAdsBlocked = dto.youtubeAdsBlocked.coerceAtLeast(0),
                    trackersBlocked = dto.trackersBlocked.coerceAtLeast(0),
                    savedBytes = dto.savedBytes.coerceAtLeast(0L),
                    topDomains = parseTopDomainsJson(dto.topDomainsJson)
                )
            }
            .catch { error ->
                if (error is CancellationException) throw error
                if (error is Exception) handleFirestoreError(error, OperationType.GET, "users/$userId/shieldStats/summary")
            }
    }

    fun observeCloudPasswords(): Flow<List<FirestorePassword>> {
        val col = passwordsCol ?: return emptyFlow()
        return col.snapshots()
            .map { snapshot ->
                snapshot.documents.mapNotNull { doc ->
                    doc.toObject(FirestorePassword::class.java, ServerTimestampBehavior.ESTIMATE)
                }
            }
            .catch { error ->
                if (error is CancellationException) throw error
                if (error is Exception) handleFirestoreError(error, OperationType.LIST, "users/$userId/passwords")
            }
    }

    // --- Mutations ---

    suspend fun saveSettings(settings: BrowserSettings): Result<Unit> {
        val userDoc = userDocRef ?: return Result.success(Unit)
        return try {
            val existing = userDoc.get().await()
            if (!existing.exists()) {
                ensureUserSeeded()
            }
            userDoc.update(
                mapOf(
                    "darkMode" to settings.isDarkMode,
                    "showBookmarksBar" to settings.showBookmarksBar,
                    "zoomPercent" to settings.zoomPercent.coerceIn(75, 150),
                    "bottomAddressBar" to settings.isBottomAddressBar,
                    "desktopSite" to settings.isDesktopSite,
                    "adBlockerEnabled" to settings.adBlockerEnabled,
                    "trackerShieldEnabled" to settings.trackerShieldEnabled,
                    "httpsOnlyEnabled" to settings.httpsOnlyEnabled,
                    "searchEngine" to settings.searchEngine.name,
                    "wallpaperIndex" to settings.wallpaperIndex,
                    "themeStyle" to settings.themeStyle.name,
                    "fontStyle" to settings.fontStyle.name,
                    "cornerStyle" to settings.cornerStyle.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$userId")
            Result.failure(e)
        }
    }

    suspend fun incrementTrackersBlocked(): Result<Unit> {
        val userDoc = userDocRef ?: return Result.success(Unit)
        return try {
            userDoc.update(
                mapOf(
                    "totalTrackersBlocked" to FieldValue.increment(1L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$userId")
            Result.failure(e)
        }
    }

    suspend fun upsertShieldStats(stats: ShieldStatistics): Result<Unit> {
        val docRef = shieldStatsDocRef ?: return Result.success(Unit)
        val userDoc = userDocRef
        val path = "users/$userId/shieldStats/summary"
        return try {
            val domainsJson = serializeTopDomainsJson(stats.topDomains)
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "adsBlocked" to stats.adsBlocked.coerceAtLeast(0),
                        "youtubeAdsBlocked" to stats.youtubeAdsBlocked.coerceAtLeast(0),
                        "trackersBlocked" to stats.trackersBlocked.coerceAtLeast(0),
                        "totalBlocked" to stats.totalBlocked.coerceAtLeast(0),
                        "savedBytes" to stats.savedBytes.coerceAtLeast(0L),
                        "topDomainsJson" to domainsJson,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "adsBlocked" to stats.adsBlocked.coerceAtLeast(0),
                        "youtubeAdsBlocked" to stats.youtubeAdsBlocked.coerceAtLeast(0),
                        "trackersBlocked" to stats.trackersBlocked.coerceAtLeast(0),
                        "totalBlocked" to stats.totalBlocked.coerceAtLeast(0),
                        "savedBytes" to stats.savedBytes.coerceAtLeast(0L),
                        "topDomainsJson" to domainsJson,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            if (userDoc != null) {
                runCatching {
                    val userSnap = userDoc.get().await()
                    if (userSnap.exists()) {
                        userDoc.update(
                            mapOf(
                                "totalTrackersBlocked" to stats.totalBlocked.coerceAtLeast(0),
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                    }
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun upsertCloudPassword(uid: String, item: SavedPasswordItem): Result<Unit> {
        val col = passwordsCol ?: return Result.success(Unit)
        if (uid.isBlank() || uid == "local_device") return Result.success(Unit)
        val safeId = item.id.replace(Regex("[^a-zA-Z0-9_.-]"), "_").take(128).ifBlank { return Result.success(Unit) }
        val path = "users/$userId/passwords/$safeId"
        return try {
            val encrypted = PasswordVaultStore.encryptForCloudSync(uid, item.password)
            if (encrypted.length > 4096) {
                return Result.failure(IllegalArgumentException("Encrypted password exceeds size limit"))
            }
            val safeSiteName = item.siteName.trim().ifBlank { "Saved Login" }.take(160)
            val safeSiteUrl = item.siteUrl.trim().ifBlank { "https://$safeSiteName" }.take(2048)
            val safeUsername = item.username.take(320)
            val safeNotes = item.notes.take(2048)
            val safeLabel = item.updatedAtLabel.take(64)
            val docRef = col.document(safeId)
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "siteName" to safeSiteName,
                        "siteUrl" to safeSiteUrl,
                        "username" to safeUsername,
                        "encryptedPassword" to encrypted,
                        "notes" to safeNotes,
                        "updatedAtLabel" to safeLabel,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "siteName" to safeSiteName,
                        "siteUrl" to safeSiteUrl,
                        "username" to safeUsername,
                        "encryptedPassword" to encrypted,
                        "notes" to safeNotes,
                        "updatedAtLabel" to safeLabel,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteCloudPassword(id: String): Result<Unit> {
        val col = passwordsCol ?: return Result.success(Unit)
        val safeId = id.replace(Regex("[^a-zA-Z0-9_.-]"), "_").take(128).ifBlank { return Result.success(Unit) }
        val path = "users/$userId/passwords/$safeId"
        return try {
            col.document(safeId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun addSpeedDial(item: SpeedDialItem): Result<Unit> {
        val col = speedDialCol ?: return Result.success(Unit)
        val path = "users/$userId/speedDial/${item.id}"
        return try {
            col.document(item.id).set(
                mapOf(
                    "title" to item.title.take(120),
                    "url" to item.url.take(2048),
                    "badge" to item.badge.take(6),
                    "colorIndex" to item.colorIndex,
                    "sortOrder" to item.sortOrder,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun removeSpeedDial(id: String): Result<Unit> {
        val col = speedDialCol ?: return Result.success(Unit)
        val path = "users/$userId/speedDial/$id"
        return try {
            col.document(id).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun addBookmark(item: BookmarkItem): Result<Unit> {
        val col = bookmarksCol ?: return Result.success(Unit)
        val path = "users/$userId/bookmarks/${item.id}"
        return try {
            col.document(item.id).set(
                mapOf(
                    "title" to item.title.take(240),
                    "url" to item.url.take(2048),
                    "folder" to item.folder.take(80),
                    "createdAtLabel" to item.createdAt.take(64),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteBookmark(id: String): Result<Unit> {
        val col = bookmarksCol ?: return Result.success(Unit)
        val path = "users/$userId/bookmarks/$id"
        return try {
            col.document(id).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun addHistory(item: HistoryItem): Result<Unit> {
        val col = historyCol ?: return Result.success(Unit)
        val path = "users/$userId/history/${item.id}"
        val cleanDomain = item.domain.ifBlank { extractHistoryDomain(item.url) }.take(180)
        return try {
            col.document(item.id).set(
                mapOf(
                    "title" to item.title.take(240),
                    "url" to item.url.take(2048),
                    "timeLabel" to item.timeLabel.take(64),
                    "groupName" to item.group.name,
                    "visitedAtMs" to item.visitedAtMs.coerceAtLeast(0L),
                    "domain" to cleanDomain,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteHistoryItem(id: String): Result<Unit> {
        val col = historyCol ?: return Result.success(Unit)
        val path = "users/$userId/history/$id"
        return try {
            col.document(id).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun addSpeedTestHistory(entry: SpeedTestHistoryEntry): Result<Unit> {
        val col = speedTestHistoryCol ?: return Result.success(Unit)
        val safeId = entry.id.replace(Regex("[^a-zA-Z0-9_.-]"), "_").take(120).ifBlank {
            "st_${UUID.randomUUID().toString().take(8)}"
        }
        val path = "users/$userId/speedTestHistory/$safeId"
        return try {
            col.document(safeId).set(
                mapOf(
                    "networkLabel" to entry.networkLabel.ifBlank { "Network" }.take(80),
                    "pingMs" to entry.pingMs.coerceIn(0, 10_000),
                    "jitterMs" to entry.jitterMs.coerceIn(0, 10_000),
                    "packetLossPercent" to entry.packetLossPercent.coerceIn(0, 100),
                    "downloadMbps" to entry.downloadMbps.coerceIn(0.0, 100_000.0),
                    "uploadMbps" to entry.uploadMbps.coerceIn(0.0, 100_000.0),
                    "timestampLabel" to entry.timestampLabel.ifBlank { "Now" }.take(64),
                    "dateKey" to entry.dateKey.ifBlank { "unknown" }.take(24),
                    "dateLabel" to entry.dateLabel.ifBlank { "Today" }.take(48),
                    "testedAtMs" to entry.testedAtMs.coerceAtLeast(0L),
                    "ispName" to entry.ispName.take(120),
                    "publicIp" to entry.publicIp.take(80),
                    "locationLabel" to entry.locationLabel.take(120),
                    "serverLabel" to entry.serverLabel.take(120),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteSpeedTestHistoryItem(id: String): Result<Unit> {
        val col = speedTestHistoryCol ?: return Result.success(Unit)
        val path = "users/$userId/speedTestHistory/$id"
        return try {
            col.document(id).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun clearAllSpeedTestHistory(): Result<Unit> {
        val col = speedTestHistoryCol ?: return Result.success(Unit)
        val path = "users/$userId/speedTestHistory"
        return try {
            val docs = col.get().await().documents
            docs.chunked(400).forEach { chunk ->
                val batch = firestore?.batch() ?: return Result.success(Unit)
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun clearAllHistory(): Result<Unit> = clearHistorySince(null)

    suspend fun clearHistorySince(cutoffMs: Long?): Result<Unit> {
        val db = requireDb() ?: return Result.success(Unit)
        val col = historyCol ?: return Result.success(Unit)
        return try {
            val snap = col.get().await()
            val matching = if (cutoffMs == null) {
                snap.documents
            } else {
                snap.documents.filter { doc ->
                    val visitedAt = (doc.get("visitedAtMs") as? Number)?.toLong()
                        ?: doc.getTimestamp("createdAt")?.toDate()?.time
                        ?: 0L
                    visitedAt >= cutoffMs
                }
            }
            if (matching.isNotEmpty()) {
                matching.chunked(400).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { batch.delete(it.reference) }
                    batch.commit().await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$userId/history")
            Result.failure(e)
        }
    }

    suspend fun installExtension(item: OnlineExtensionCatalogItem): Result<Unit> {
        val col = extensionsCol ?: return Result.success(Unit)
        val safeId = item.id.replace(Regex("[^a-zA-Z0-9_.-]"), "").take(100)
        val path = "users/$userId/extensions/$safeId"
        return try {
            val docRef = col.document(safeId)
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "enabled" to true,
                        "version" to item.version.take(32),
                        "description" to item.description.take(600),
                        "capabilitySummary" to item.capabilitySummary.take(200),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "name" to item.name.take(120),
                        "version" to item.version.take(32),
                        "description" to item.description.take(600),
                        "capabilitySummary" to item.capabilitySummary.take(200),
                        "category" to item.category.take(64),
                        "accentIndex" to item.accentIndex,
                        "enabled" to true,
                        "builtIn" to false,
                        "scriptKey" to item.scriptKey.take(64),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun setExtensionEnabled(id: String, enabled: Boolean): Result<Unit> {
        val col = extensionsCol ?: return Result.success(Unit)
        val path = "users/$userId/extensions/$id"
        return try {
            col.document(id).update(
                mapOf(
                    "enabled" to enabled,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun uninstallExtension(id: String): Result<Unit> {
        val col = extensionsCol ?: return Result.success(Unit)
        val path = "users/$userId/extensions/$id"
        return try {
            col.document(id).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun installCustomExtension(item: ExtensionItem): Result<Unit> {
        val col = extensionsCol ?: return Result.success(Unit)
        val safeId = item.id.replace(Regex("[^a-zA-Z0-9_.-]"), "").take(100)
        val path = "users/$userId/extensions/$safeId"
        return try {
            val docRef = col.document(safeId)
            val existing = docRef.get().await()
            if (existing.exists()) {
                docRef.update(
                    mapOf(
                        "enabled" to item.isEnabled,
                        "version" to item.version.take(32),
                        "description" to item.description.ifBlank { "Custom extension" }.take(600),
                        "capabilitySummary" to item.capabilitySummary.ifBlank { "Custom JS / CSS" }.take(200),
                        "urlPattern" to item.urlPattern.take(500),
                        "customJs" to item.customJs.take(20000),
                        "customCss" to item.customCss.take(10000),
                        "sourceLabel" to item.sourceLabel.take(120),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "name" to item.name.ifBlank { "Custom Extension" }.take(120),
                        "version" to item.version.ifBlank { "1.0.0" }.take(32),
                        "description" to item.description.ifBlank { "Custom extension" }.take(600),
                        "capabilitySummary" to item.capabilitySummary.ifBlank { "Custom JS / CSS" }.take(200),
                        "category" to item.category.ifBlank { "Custom Script" }.take(64),
                        "accentIndex" to item.accentIndex.coerceIn(0, 32),
                        "enabled" to item.isEnabled,
                        "builtIn" to false,
                        "scriptKey" to item.scriptKey.ifBlank { "custom_inline" }.take(64),
                        "urlPattern" to item.urlPattern.take(500),
                        "customJs" to item.customJs.take(20000),
                        "customCss" to item.customCss.take(10000),
                        "sourceLabel" to item.sourceLabel.take(120),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    fun loadCustomExtensions(): List<ExtensionItem> {
        val raw = prefs.getString("custom_extensions_json", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { idx ->
                val o = arr.getJSONObject(idx)
                ExtensionItem(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    version = o.optString("version", "1.0.0"),
                    description = o.optString("description", ""),
                    capabilitySummary = o.optString("capabilitySummary", "Custom JS / CSS"),
                    category = o.optString("category", "Custom Script"),
                    isEnabled = o.optBoolean("isEnabled", true),
                    accentIndex = o.optInt("accentIndex", idx % 8),
                    isBuiltIn = false,
                    scriptKey = o.optString("scriptKey", "custom_inline"),
                    urlPattern = o.optString("urlPattern", "*"),
                    customJs = o.optString("customJs", ""),
                    customCss = o.optString("customCss", ""),
                    sourceLabel = o.optString("sourceLabel", "Custom Extension")
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveCustomExtensions(items: List<ExtensionItem>) {
        val customOnly = items.filter {
            !it.isBuiltIn && (it.customJs.isNotBlank() || it.customCss.isNotBlank() || it.sourceLabel != "Velto Built-in")
        }
        val arr = JSONArray()
        customOnly.forEach { ext ->
            arr.put(JSONObject().apply {
                put("id", ext.id)
                put("name", ext.name)
                put("version", ext.version)
                put("description", ext.description)
                put("capabilitySummary", ext.capabilitySummary)
                put("category", ext.category)
                put("isEnabled", ext.isEnabled)
                put("accentIndex", ext.accentIndex)
                put("scriptKey", ext.scriptKey)
                put("urlPattern", ext.urlPattern)
                put("customJs", ext.customJs)
                put("customCss", ext.customCss)
                put("sourceLabel", ext.sourceLabel)
            })
        }
        prefs.edit().putString("custom_extensions_json", arr.toString()).apply()
    }

    // --- Device-local DownloadManager history ---

    fun loadDownloads(): List<DownloadItem> {
        val raw = prefs.getString("downloads_json", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { idx ->
                val o = arr.getJSONObject(idx)
                val sysId = o.optLong("systemDownloadId", -1L)
                val savedStatus = DownloadStatus.entries.firstOrNull {
                    it.name == o.optString("status", DownloadStatus.COMPLETED.name)
                } ?: DownloadStatus.COMPLETED
                val restoredStatus = if (savedStatus == DownloadStatus.DOWNLOADING && sysId <= 0L) {
                    DownloadStatus.PAUSED
                } else {
                    savedStatus
                }
                val savedPath = o.optString("localFilePath", "").takeIf { it.isNotBlank() }
                DownloadItem(
                    id = o.getString("id"),
                    systemDownloadId = sysId,
                    fileName = o.getString("fileName"),
                    url = o.getString("url"),
                    totalMb = o.optDouble("totalMb", 0.0).toFloat(),
                    downloadedMb = o.optDouble("downloadedMb", 0.0).toFloat(),
                    status = restoredStatus,
                    fileType = o.optString("fileType", "FILE"),
                    speedLabel = if (restoredStatus == DownloadStatus.PAUSED) "Paused" else "",
                    localFilePath = savedPath
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveDownloads(items: List<DownloadItem>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(JSONObject().apply {
                put("id", item.id)
                put("systemDownloadId", item.systemDownloadId)
                put("fileName", item.fileName)
                put("url", item.url)
                put("totalMb", item.totalMb.toDouble())
                put("downloadedMb", item.downloadedMb.toDouble())
                put("status", item.status.name)
                put("fileType", item.fileType)
                if (!item.localFilePath.isNullOrBlank()) {
                    put("localFilePath", item.localFilePath)
                }
            })
        }
        prefs.edit().putString("downloads_json", arr.toString()).apply()
    }

    companion object {
        fun defaultSpeedDial(): List<SpeedDialItem> = listOf(
            SpeedDialItem("sd_google", "Google", "https://www.google.com", "G", 0, 0),
            SpeedDialItem("sd_youtube", "YouTube", "https://m.youtube.com", "YT", 6, 1),
            SpeedDialItem("sd_github", "GitHub", "https://github.com", "GH", 2, 2),
            SpeedDialItem("sd_wiki", "Wikipedia", "https://www.wikipedia.org", "W", 1, 3),
            SpeedDialItem("sd_reddit", "Reddit", "https://www.reddit.com", "R", 4, 4),
            SpeedDialItem("sd_stackoverflow", "Stack Overflow", "https://stackoverflow.com", "SO", 7, 5)
        )

        fun defaultBuiltInExtensions(): List<ExtensionItem> = listOf(
            ExtensionItem(
                id = "ext_adblock",
                name = "Velto Ad & Tracker Blocker",
                version = "2.5.0",
                description = "Actively intercepts and blocks ad networks, trackers, and YouTube ad endpoints inside the browser engine.",
                capabilitySummary = "Active network request filtering",
                category = "Privacy",
                isEnabled = true,
                accentIndex = 3,
                isBuiltIn = true,
                scriptKey = "velto_adblock"
            ),
            ExtensionItem(
                id = "ext_darkreader",
                name = "Dark Reader",
                version = "2.2.0",
                description = "Applies an adaptive dark stylesheet directly to loaded webpages for comfortable night reading.",
                capabilitySummary = "Live CSS page theme injection",
                category = "Appearance",
                isEnabled = false,
                accentIndex = 2,
                isBuiltIn = true,
                scriptKey = "dark_reader"
            ),
            ExtensionItem(
                id = "ext_ai_summarizer",
                name = "Velto AI Page Summarizer",
                version = "1.8.0",
                description = "Uses Gemini via Firebase AI Logic to summarize the active webpage or answer questions about it.",
                capabilitySummary = "Gemini streaming page analysis",
                category = "AI Engine",
                isEnabled = true,
                accentIndex = 0,
                isBuiltIn = true,
                scriptKey = "ai_summarizer"
            ),
            ExtensionItem(
                id = "ext_desktop_view",
                name = "Desktop View Enhancer",
                version = "1.3.0",
                description = "Switches WebView User-Agent and viewport scaling to full desktop layout on any site.",
                capabilitySummary = "Desktop User-Agent & wide viewport",
                category = "Layout",
                isEnabled = false,
                accentIndex = 1,
                isBuiltIn = true,
                scriptKey = "desktop_view"
            ),
            ExtensionItem(
                id = "ext_https_guard",
                name = "HTTPS Upgrade Guard",
                version = "1.4.0",
                description = "Automatically upgrades insecure HTTP addresses to encrypted HTTPS connections before loading.",
                capabilitySummary = "Automatic TLS URL enforcement",
                category = "Security",
                isEnabled = true,
                accentIndex = 4,
                isBuiltIn = true,
                scriptKey = "https_guard"
            ),
            ExtensionItem(
                id = "ext_fake_fill",
                name = "Fake Fill · Auto Form Filler",
                version = "2.1.0",
                description = "Populates all visible form inputs, selects, checkboxes, and signup fields with realistic demo data in one tap.",
                capabilitySummary = "Instant demo form autofill",
                category = "Developer & Forms",
                isEnabled = true,
                accentIndex = 5,
                isBuiltIn = true,
                scriptKey = "fake_fill"
            )
        )

        fun parseTopDomainsJson(raw: String?): List<ShieldDomainStat> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                (0 until arr.length()).mapNotNull { idx ->
                    val o = arr.optJSONObject(idx) ?: return@mapNotNull null
                    val domain = o.optString("Domain").ifBlank { o.optString("domain") }.trim().lowercase(Locale.US)
                    if (domain.isBlank()) return@mapNotNull null
                    val categoryStr = o.optString("Category").ifBlank { o.optString("category") }
                    val count = if (o.has("Count")) o.optInt("Count", 0) else o.optInt("count", 0)
                    val savedBytes = if (o.has("SavedBytes")) o.optLong("SavedBytes", 0L) else o.optLong("savedBytes", 0L)
                    if (count <= 0) return@mapNotNull null
                    ShieldDomainStat(
                        domain = domain,
                        category = ShieldBlockCategory.fromWire(categoryStr),
                        count = count.coerceAtLeast(0),
                        savedBytes = savedBytes.coerceAtLeast(0L)
                    )
                }.sortedByDescending { it.count }.take(15)
            }.getOrDefault(emptyList())
        }

        fun serializeTopDomainsJson(domains: List<ShieldDomainStat>): String {
            var trimmed = domains.sortedByDescending { it.count }.take(15)
            while (trimmed.isNotEmpty()) {
                val arr = JSONArray()
                trimmed.forEach { d ->
                    arr.put(
                        JSONObject().apply {
                            put("Domain", d.domain.take(120))
                            put("Category", d.category.wireValue)
                            put("Count", d.count.coerceAtLeast(0))
                            put("SavedBytes", d.savedBytes.coerceAtLeast(0L))
                        }
                    )
                }
                val encoded = arr.toString()
                if (encoded.length <= 8000) return encoded
                trimmed = trimmed.dropLast(1)
            }
            return "[]"
        }
    }
}
