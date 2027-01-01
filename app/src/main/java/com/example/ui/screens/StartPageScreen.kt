package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NorthWest
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.EnhancedEncryption
import androidx.compose.material.icons.filled.Wallpaper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.VpnConnectionStatus
import com.example.network.SearchSuggestionsClient
import com.example.vpn.VpnManager
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.browser.rememberVoiceSearchController
import com.example.model.SpeedDialItem
import com.example.ui.components.ScrollableUrlTextField
import com.example.ui.components.SpeedDialBrandIcon
import com.example.ui.components.VeltoCompassLogo
import com.example.ui.theme.DangerRose
import com.example.ui.theme.ShieldEmerald
import com.example.ui.theme.TileColors
import com.example.viewmodel.BrowserUiState

@Composable
fun StartPageScreen(
    uiState: BrowserUiState,
    isDesktopMode: Boolean,
    onSearchSubmit: (String) -> Unit,
    onOpenUrl: (String, String?) -> Unit,
    onAskVeltoAi: (String) -> Unit,
    onCycleWallpaper: () -> Unit,
    onAddSpeedDial: (title: String, url: String) -> Unit,
    onRemoveSpeedDial: (id: String) -> Unit,
    onOpenShieldDashboard: () -> Unit = {},
    onOpenThemeStudio: () -> Unit = {},
    onOpenUserscripts: () -> Unit = {},
    onShowToast: (String) -> Unit
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var webSuggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var showAddShortcutDialog by rememberSaveable { mutableStateOf(false) }
    var editShortcutsMode by rememberSaveable { mutableStateOf(false) }

    val wallpaperIndex = uiState.settings.wallpaperIndex
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val vpnState by VpnManager.state.collectAsStateWithLifecycle()

    LaunchedEffect(
        searchQuery,
        uiState.settings.searchEngine,
        uiState.settings.searchSuggestionsEnabled
    ) {
        val trimmed = searchQuery.trim()
        if (!uiState.settings.searchSuggestionsEnabled || trimmed.length < 2) {
            webSuggestions = emptyList()
            return@LaunchedEffect
        }
        delay(190L)
        webSuggestions = SearchSuggestionsClient.fetchSuggestions(
            query = trimmed,
            engine = uiState.settings.searchEngine,
            maxResults = 5
        )
    }

    val startSuggestions = remember(
        searchQuery,
        webSuggestions,
        uiState.bookmarks,
        uiState.history
    ) {
        val q = searchQuery.trim()
        if (q.length < 2) return@remember emptyList<StartSuggestionEntry>()
        val lowered = q.lowercase()
        val combined = mutableListOf<StartSuggestionEntry>()
        val seenKeys = mutableSetOf<String>()

        if (lowered.contains('.') && !lowered.contains(' ')) {
            val normalizedUrl = if (q.startsWith("http://", true) || q.startsWith("https://", true)) q else "https://$q"
            combined.add(
                StartSuggestionEntry(
                    label = q,
                    subtitle = "Open website directly",
                    actionTarget = normalizedUrl,
                    kind = StartSuggestionKind.URL
                )
            )
            seenKeys.add(lowered)
        }

        uiState.bookmarks.asSequence()
            .filter {
                it.title.contains(q, ignoreCase = true) ||
                    it.url.contains(q, ignoreCase = true)
            }
            .take(2)
            .forEach { bm ->
                if (seenKeys.add(bm.url.lowercase())) {
                    combined.add(
                        StartSuggestionEntry(
                            label = bm.title.ifBlank { bm.url },
                            subtitle = bm.url,
                            actionTarget = bm.url,
                            kind = StartSuggestionKind.BOOKMARK,
                            titleForOpen = bm.title
                        )
                    )
                }
            }

        uiState.history.asSequence()
            .filter {
                it.title.contains(q, ignoreCase = true) ||
                    it.url.contains(q, ignoreCase = true) ||
                    it.domain.contains(q, ignoreCase = true)
            }
            .take(2)
            .forEach { visit ->
                if (seenKeys.add(visit.url.lowercase())) {
                    combined.add(
                        StartSuggestionEntry(
                            label = visit.title.ifBlank { visit.domain },
                            subtitle = visit.url,
                            actionTarget = visit.url,
                            kind = StartSuggestionKind.HISTORY,
                            titleForOpen = visit.title
                        )
                    )
                }
            }

        webSuggestions.forEach { suggestion ->
            if (seenKeys.add(suggestion.lowercase()) && combined.size < 7) {
                combined.add(
                    StartSuggestionEntry(
                        label = suggestion,
                        subtitle = "${uiState.settings.searchEngine.label} search",
                        actionTarget = suggestion,
                        kind = StartSuggestionKind.SEARCH
                    )
                )
            }
        }
        combined
    }

    val voiceController = rememberVoiceSearchController(
        onPartialResult = { partial -> searchQuery = partial },
        onFinalResult = { spoken ->
            searchQuery = spoken
            onSearchSubmit(spoken)
        },
        onError = onShowToast
    )

    Box(modifier = Modifier.fillMaxSize()) {
        when (wallpaperIndex) {
            1 -> {
                Image(
                    painter = painterResource(id = R.drawable.img_wallpaper_aurora),
                    contentDescription = "Aurora wallpaper",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().alpha(0.32f)
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background.copy(alpha = 0.44f))
                )
            }
            2 -> {
                Image(
                    painter = painterResource(id = R.drawable.img_wallpaper_horizon),
                    contentDescription = "Horizon wallpaper",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().alpha(0.28f)
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background.copy(alpha = 0.44f))
                )
            }
            else -> {
                val bgSurface = MaterialTheme.colorScheme.background
                val isGlassTheme = uiState.settings.themeStyle == com.example.model.ThemeStyle.GLASS_GRADIENT
                val bgGradient = remember(bgSurface, primaryColor, secondaryColor, isGlassTheme) {
                    if (isGlassTheme) {
                        Brush.linearGradient(
                            listOf(
                                primaryColor.copy(alpha = 0.24f),
                                secondaryColor.copy(alpha = 0.20f),
                                Color(0xFFEC4899).copy(alpha = 0.14f),
                                bgSurface
                            )
                        )
                    } else {
                        Brush.verticalGradient(
                            listOf(
                                primaryColor.copy(alpha = 0.08f),
                                secondaryColor.copy(alpha = 0.04f),
                                bgSurface
                            )
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(bgGradient)
                )
            }
        }

        LazyColumn(
            horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "start_top_bar", contentType = "top_bar") {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .widthIn(max = 820.dp)
                        .fillMaxWidth()
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val isVpnOn = vpnState.status == VpnConnectionStatus.CONNECTED
                        val vpnTint = if (isVpnOn) ShieldEmerald else MaterialTheme.colorScheme.primary
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = vpnTint.copy(alpha = 0.14f),
                            border = androidx.compose.foundation.BorderStroke(1.dp, vpnTint.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .clickable { onOpenUrl("velto://vpn", "Velto VPN & IP") }
                                .testTag("start_vpn_chip")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    Icons.Filled.EnhancedEncryption,
                                    contentDescription = "Velto VPN",
                                    tint = vpnTint,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = if (isVpnOn) {
                                        "VPN ${vpnState.selectedCountry.flagEmoji} ${vpnState.selectedCountry.code}"
                                    } else {
                                        "VPN Off"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = vpnTint,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = ShieldEmerald.copy(alpha = 0.14f),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                ShieldEmerald.copy(alpha = 0.35f)
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .clickable { onOpenShieldDashboard() }
                                .testTag("start_shield_chip")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    Icons.Filled.Shield,
                                    contentDescription = "Velto Shield",
                                    tint = ShieldEmerald,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                val chipLabel = if (uiState.shieldStats.totalBlocked > 0) {
                                    "${uiState.shieldStats.totalBlocked} blocked · ${uiState.shieldStats.formattedSavedData()}"
                                } else {
                                    "Shield Active"
                                }
                                Text(
                                    text = chipLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ShieldEmerald,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!uiState.isSignedIn) {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(20.dp))
                                    .clickable { onOpenUrl("velto://auth", "Account Sign In") }
                                    .testTag("start_signin_chip")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.AccountCircle,
                                        contentDescription = "Sign In",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = "Sign In",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        if (uiState.settings.showStartPageClock) {
                            var nowMillis by remember { mutableStateOf(System.currentTimeMillis()) }
                            LaunchedEffect(Unit) {
                                while (true) {
                                    delay(30_000L)
                                    nowMillis = System.currentTimeMillis()
                                }
                            }
                            val timeText = remember(nowMillis) {
                                SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(nowMillis))
                            }
                            val dayText = remember(nowMillis) {
                                SimpleDateFormat("EEE", Locale.getDefault()).format(Date(nowMillis))
                            }
                            val dateText = remember(nowMillis) {
                                SimpleDateFormat("M/d", Locale.getDefault()).format(Date(nowMillis))
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                                modifier = Modifier.testTag("start_clock_widget")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        text = timeText,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Column {
                                        Text(
                                            text = dayText,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, lineHeight = 10.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = dateText,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, lineHeight = 10.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.outline
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .clickable { onOpenUrl("velto://settings", "Settings") }
                                .testTag("start_settings_button")
                        ) {
                            Icon(
                                Icons.Filled.Settings,
                                contentDescription = "Open Settings",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .padding(7.dp)
                                    .size(16.dp)
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.outline
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(20.dp))
                                .clickable { onCycleWallpaper() }
                                .testTag("start_wallpaper_switcher")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    Icons.Filled.Wallpaper,
                                    contentDescription = "Switch wallpaper",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(15.dp)
                                )
                                if (isDesktopMode) {
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Wallpaper",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "start_hero_search", contentType = "hero") {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        VeltoCompassLogo(size = 44.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Velto-Browser",
                            style = TextStyle(
                                brush = Brush.linearGradient(listOf(primaryColor, secondaryColor)),
                                fontSize = 30.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-0.5).sp
                            )
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "${uiState.settings.themeStyle.label} · ${uiState.settings.fontStyle.label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(18.dp))

                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val isCompactSearchBar = maxWidth < 380.dp
                        val placeholderText = if (voiceController.isListening) {
                            voiceController.statusText ?: "Listening..."
                        } else if (isCompactSearchBar) {
                            "Search ${uiState.settings.searchEngine.label}..."
                        } else {
                            "Search ${uiState.settings.searchEngine.label} or enter URL"
                        }

                        Column(modifier = Modifier.fillMaxWidth()) {
                            var startSearchFocused by remember { mutableStateOf(false) }
                            Surface(
                                shape = if (startSuggestions.isNotEmpty()) {
                                    RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp, bottomStart = 12.dp, bottomEnd = 12.dp)
                                } else {
                                    RoundedCornerShape(28.dp)
                                },
                                color = if (startSearchFocused) {
                                    MaterialTheme.colorScheme.surface
                                } else {
                                    MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)
                                },
                                border = BorderStroke(
                                    width = if (startSearchFocused) 1.8.dp else 1.2.dp,
                                    color = if (startSearchFocused) primaryColor else MaterialTheme.colorScheme.outline.copy(alpha = 0.75f)
                                ),
                                shadowElevation = if (startSearchFocused) 3.dp else 1.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(start = 16.dp, end = 6.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.Search,
                                        contentDescription = "Search",
                                        tint = primaryColor,
                                        modifier = Modifier.size(21.dp)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    ScrollableUrlTextField(
                                        text = searchQuery,
                                        onTextChange = { searchQuery = it },
                                        placeholderText = placeholderText,
                                        inputTestTag = "start_search_input",
                                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                                            color = MaterialTheme.colorScheme.onSurface
                                        ),
                                        imeAction = ImeAction.Search,
                                        onImeAction = {
                                            if (searchQuery.isNotBlank()) {
                                                voiceController.stopVoiceSearch()
                                                val q = searchQuery
                                                webSuggestions = emptyList()
                                                onSearchSubmit(q)
                                            }
                                        },
                                        onFocusChanged = { focused -> startSearchFocused = focused },
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (searchQuery.isNotEmpty()) {
                                        IconButton(
                                            onClick = {
                                                searchQuery = ""
                                                webSuggestions = emptyList()
                                            },
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("start_clear_search_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Close,
                                                contentDescription = "Clear search",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { voiceController.startVoiceSearch() },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("start_voice_search_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Mic,
                                            contentDescription = if (voiceController.isListening) "Stop voice search" else "Voice search",
                                            tint = if (voiceController.isListening) DangerRose else primaryColor,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(22.dp))
                                            .background(Brush.linearGradient(listOf(primaryColor, secondaryColor)))
                                            .clickable {
                                                voiceController.stopVoiceSearch()
                                                onAskVeltoAi(
                                                    searchQuery.ifBlank {
                                                        "What can Velto-Browser help me research today?"
                                                    }
                                                )
                                            }
                                            .padding(
                                                horizontal = if (isCompactSearchBar) 10.dp else 12.dp,
                                                vertical = 8.dp
                                            )
                                            .testTag("start_velto_ai_button")
                                    ) {
                                        Icon(
                                            Icons.Filled.AutoAwesome,
                                            contentDescription = "Velto AI",
                                            tint = Color.White,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = if (isCompactSearchBar || searchQuery.isNotEmpty()) "AI" else "Velto AI",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }

                            AnimatedVisibility(
                                visible = startSuggestions.isNotEmpty(),
                                enter = fadeIn() + expandVertically(),
                                exit = fadeOut() + shrinkVertically()
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(
                                        topStart = 10.dp,
                                        topEnd = 10.dp,
                                        bottomStart = 22.dp,
                                        bottomEnd = 22.dp
                                    ),
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
                                    tonalElevation = 6.dp,
                                    shadowElevation = 6.dp,
                                    border = BorderStroke(
                                        1.dp,
                                        primaryColor.copy(alpha = 0.28f)
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 4.dp)
                                        .testTag("start_search_suggestions_panel")
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        startSuggestions.forEachIndexed { idx, entry ->
                                            val leadIcon = when (entry.kind) {
                                                StartSuggestionKind.BOOKMARK -> Icons.Filled.Bookmark
                                                StartSuggestionKind.HISTORY -> Icons.Filled.History
                                                StartSuggestionKind.URL -> Icons.Filled.Public
                                                StartSuggestionKind.SEARCH -> Icons.Filled.Search
                                            }
                                            val leadTint = when (entry.kind) {
                                                StartSuggestionKind.BOOKMARK -> MaterialTheme.colorScheme.secondary
                                                StartSuggestionKind.HISTORY -> ShieldEmerald
                                                StartSuggestionKind.URL -> primaryColor
                                                StartSuggestionKind.SEARCH -> MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        voiceController.stopVoiceSearch()
                                                        webSuggestions = emptyList()
                                                        when (entry.kind) {
                                                            StartSuggestionKind.BOOKMARK,
                                                            StartSuggestionKind.HISTORY,
                                                            StartSuggestionKind.URL -> {
                                                                searchQuery = ""
                                                                onOpenUrl(entry.actionTarget, entry.titleForOpen)
                                                            }
                                                            StartSuggestionKind.SEARCH -> {
                                                                searchQuery = entry.actionTarget
                                                                onSearchSubmit(entry.actionTarget)
                                                            }
                                                        }
                                                    }
                                                    .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                                                    .testTag("start_suggestion_item_$idx")
                                            ) {
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier
                                                        .size(32.dp)
                                                        .clip(CircleShape)
                                                        .background(leadTint.copy(alpha = 0.12f))
                                                ) {
                                                    Icon(
                                                        imageVector = leadIcon,
                                                        contentDescription = null,
                                                        tint = leadTint,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                                Spacer(Modifier.width(12.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = entry.label,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.Medium,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = entry.subtitle,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                IconButton(
                                                    onClick = { searchQuery = entry.actionTarget },
                                                    modifier = Modifier.minimumInteractiveComponentSize()
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.NorthWest,
                                                        contentDescription = "Fill query",
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }
                                            if (idx < startSuggestions.lastIndex) {
                                                HorizontalDivider(
                                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                                    modifier = Modifier.padding(horizontal = 14.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val chips = if (isDesktopMode) {
                            listOf(
                                Triple("Passwords", Icons.Filled.Key) { onOpenUrl("velto://passwords", "Passwords") },
                                Triple("Extensions", Icons.Filled.Extension) { onOpenUrl("velto://extensions", "Extensions") },
                                Triple("Downloads", Icons.Filled.Download) { onOpenUrl("velto://downloads", "Downloads") },
                                Triple("Speed Test", Icons.Filled.Speed) { onOpenUrl("velto://speedtest", "Speed Test") },
                                Triple("Theme Studio", Icons.Filled.Palette, onOpenThemeStudio)
                            )
                        } else {
                            listOf(
                                Triple("Bookmarks", Icons.Filled.Bookmark) { onOpenUrl("velto://bookmarks", "Bookmarks") },
                                Triple("History", Icons.Filled.History) { onOpenUrl("velto://history", "History") },
                                Triple("Downloads", Icons.Filled.Download) { onOpenUrl("velto://downloads", "Downloads") },
                                Triple("Scripts", Icons.Filled.Extension, onOpenUserscripts),
                                Triple("Theme Studio", Icons.Filled.Palette, onOpenThemeStudio)
                            )
                        }
                        chips.forEach { (label, icon, action) ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                                contentColor = MaterialTheme.colorScheme.onSurface,
                                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { action() }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = label,
                                        tint = primaryColor,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "start_speed_dial", contentType = "speed_dial") {
                BoxWithConstraints(
                    modifier = Modifier
                        .widthIn(max = 880.dp)
                        .fillMaxWidth()
                ) {
                    val columns = when {
                        maxWidth >= 800.dp -> 6
                        maxWidth >= 560.dp -> 5
                        else -> 4
                    }
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp)
                        ) {
                            Text(
                                text = "Speed Dial & Favorites",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                                fontWeight = FontWeight.SemiBold
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (uiState.speedDial.isNotEmpty()) {
                                    TextButton(
                                        onClick = { editShortcutsMode = !editShortcutsMode },
                                        modifier = Modifier.testTag("speed_dial_edit_toggle")
                                    ) {
                                        Text(if (editShortcutsMode) "Done" else "Edit")
                                    }
                                }
                                TextButton(
                                    onClick = { showAddShortcutDialog = true },
                                    modifier = Modifier.testTag("speed_dial_add_button")
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Add Shortcut")
                                }
                            }
                        }

                        val rows = remember(uiState.speedDial, columns) {
                            uiState.speedDial.chunked(columns)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            rows.forEach { rowItems ->
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    rowItems.forEach { tile ->
                                        SpeedDialTileCard(
                                            item = tile,
                                            showRemove = editShortcutsMode,
                                            onClick = { onOpenUrl(tile.url, tile.title) },
                                            onRemove = { onRemoveSpeedDial(tile.id) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    repeat(columns - rowItems.size) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (uiState.history.isNotEmpty()) {
                item(key = "start_recent_visits", contentType = "recent_visits") {
                    val recents = remember(uiState.history) { uiState.history.take(4) }
                    Column(
                        modifier = Modifier
                            .widthIn(max = 880.dp)
                            .fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                        ) {
                            Text(
                                text = "Recent Visits",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                                fontWeight = FontWeight.SemiBold
                            )
                            TextButton(onClick = { onOpenUrl("velto://history", "History") }) {
                                Text("View all")
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            recents.forEach { visit ->
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(MaterialTheme.shapes.medium)
                                        .clickable { onOpenUrl(visit.url, visit.title) }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                    ) {
                                        Icon(
                                            Icons.Filled.History,
                                            contentDescription = null,
                                            tint = primaryColor,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = visit.title.ifBlank { visit.domain },
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = visit.url,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            text = visit.timeLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddShortcutDialog) {
        AddSpeedDialDialog(
            onDismiss = { showAddShortcutDialog = false },
            onConfirm = { title, url ->
                showAddShortcutDialog = false
                onAddSpeedDial(title, url)
            }
        )
    }
}

@Composable
private fun SpeedDialTileCard(
    item: SpeedDialItem,
    showRemove: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = TileColors[item.colorIndex % TileColors.size]
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 1.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable { onClick() }
            .testTag("speed_dial_${item.id}")
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 13.dp, horizontal = 6.dp)
            ) {
                SpeedDialBrandIcon(
                    url = item.url,
                    title = item.title,
                    badge = item.badge,
                    accentColor = accent,
                    size = 44.dp
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }

            if (showRemove) {
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .minimumInteractiveComponentSize()
                        .testTag("remove_speed_dial_${item.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Remove ${item.title}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddSpeedDialDialog(
    onDismiss: () -> Unit,
    onConfirm: (title: String, url: String) -> Unit
) {
    var title by rememberSaveable { mutableStateOf("") }
    var url by rememberSaveable { mutableStateOf("") }

    val quickSites = remember {
        listOf(
            "YouTube" to "https://m.youtube.com",
            "X" to "https://x.com",
            "Instagram" to "https://www.instagram.com",
            "Reddit" to "https://www.reddit.com",
            "ChatGPT" to "https://chatgpt.com",
            "Android Dev" to "https://developer.android.com"
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Speed Dial Shortcut") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Quick picks:",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    quickSites.forEach { (presetTitle, presetUrl) ->
                        AssistChip(
                            onClick = {
                                title = presetTitle
                                url = presetUrl
                            },
                            label = { Text(presetTitle, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    placeholder = { Text("e.g. YouTube") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("speed_dial_title_input")
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Website URL") },
                    placeholder = { Text("https://m.youtube.com") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("speed_dial_url_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(title, url) },
                enabled = url.isNotBlank(),
                modifier = Modifier.testTag("confirm_add_speed_dial")
            ) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

private enum class StartSuggestionKind {
    SEARCH, BOOKMARK, HISTORY, URL
}

private data class StartSuggestionEntry(
    val label: String,
    val subtitle: String,
    val actionTarget: String,
    val kind: StartSuggestionKind,
    val titleForOpen: String? = null
)
