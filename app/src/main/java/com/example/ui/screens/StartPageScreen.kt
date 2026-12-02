package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.example.ui.components.VeltoCompassLogo
import com.example.ui.theme.DangerRose
import com.example.ui.theme.ShieldEmerald
import com.example.ui.theme.TileColors
import com.example.ui.theme.VeltoBlue
import com.example.ui.theme.VeltoCyan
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
    onShowToast: (String) -> Unit
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showAddShortcutDialog by rememberSaveable { mutableStateOf(false) }
    var editShortcutsMode by rememberSaveable { mutableStateOf(false) }
    val wallpaperIndex = uiState.settings.wallpaperIndex

    val voiceController = rememberVoiceSearchController(
        onPartialResult = { partial -> searchQuery = partial },
        onFinalResult = { spoken ->
            searchQuery = spoken
            onSearchSubmit(spoken)
        },
        onError = onShowToast
    )

    Box(modifier = Modifier.fillMaxSize()) {
        // Wallpaper Background Layer
        when (wallpaperIndex) {
            1 -> {
                Image(
                    painter = painterResource(id = R.drawable.img_wallpaper_aurora),
                    contentDescription = "Aurora wallpaper",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().alpha(0.32f)
                )
            }
            2 -> {
                Image(
                    painter = painterResource(id = R.drawable.img_wallpaper_horizon),
                    contentDescription = "Horizon wallpaper",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().alpha(0.28f)
                )
            }
            else -> {
                val bgSurface = MaterialTheme.colorScheme.background
                val bgGradient = remember(bgSurface) {
                    Brush.verticalGradient(
                        listOf(
                            VeltoBlue.copy(alpha = 0.08f),
                            VeltoCyan.copy(alpha = 0.04f),
                            bgSurface
                        )
                    )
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
            // Top Controls: Real Velto Shield Counter (when > 0) + Wallpaper Switcher
            item {
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .widthIn(max = 820.dp)
                        .fillMaxWidth()
                ) {
                    if (uiState.totalTrackersBlocked > 0) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = ShieldEmerald.copy(alpha = 0.14f),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                ShieldEmerald.copy(alpha = 0.35f)
                            )
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    Icons.Filled.Shield,
                                    contentDescription = "Velto Shield",
                                    tint = ShieldEmerald,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "${uiState.totalTrackersBlocked} trackers blocked",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ShieldEmerald,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }

                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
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
                                Text("Wallpaper", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }

            // Hero Branding + Search Bar with Voice Mic & Velto AI Action
            item {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        VeltoCompassLogo(size = 44.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Velto-Browser",
                            style = TextStyle(
                                brush = Brush.linearGradient(listOf(VeltoBlue, VeltoCyan)),
                                fontSize = 30.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-0.5).sp
                            )
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Fast · Private · AI-Powered",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(18.dp))

                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = {
                            Text(
                                if (voiceController.isListening) {
                                    voiceController.statusText ?: "Listening..."
                                } else {
                                    "Search ${uiState.settings.searchEngine.label} or enter URL..."
                                }
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(28.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surface,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surface
                        ),
                        leadingIcon = {
                            Icon(
                                Icons.Filled.Search,
                                contentDescription = "Search",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        trailingIcon = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(end = 6.dp)
                            ) {
                                IconButton(
                                    onClick = { voiceController.startVoiceSearch() },
                                    modifier = Modifier
                                        .size(36.dp)
                                        .testTag("start_voice_search_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Mic,
                                        contentDescription = if (voiceController.isListening) "Stop voice search" else "Voice search",
                                        tint = if (voiceController.isListening) DangerRose else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                Spacer(Modifier.width(2.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(Brush.linearGradient(listOf(VeltoBlue, VeltoCyan)))
                                        .clickable {
                                            voiceController.stopVoiceSearch()
                                            onAskVeltoAi(
                                                searchQuery.ifBlank {
                                                    "What can Velto-Browser help me research today?"
                                                }
                                            )
                                        }
                                        .padding(horizontal = 12.dp, vertical = 7.dp)
                                        .testTag("start_velto_ai_button")
                                ) {
                                    Icon(
                                        Icons.Filled.AutoAwesome,
                                        contentDescription = "Velto AI",
                                        tint = Color.White,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = "Velto AI",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                if (searchQuery.isNotBlank()) {
                                    voiceController.stopVoiceSearch()
                                    onSearchSubmit(searchQuery)
                                }
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("start_search_input")
                    )
                }
            }

            // Speed Dial Customizable Shortcut Grid
            item {
                Column(
                    modifier = Modifier
                        .widthIn(max = 820.dp)
                        .fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                    ) {
                        Text(
                            text = "Speed Dial",
                            style = MaterialTheme.typography.titleMedium,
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

                    val columns = 4
                    val rows = uiState.speedDial.chunked(columns)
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
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        tonalElevation = 1.dp,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .testTag("speed_dial_${item.id}")
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 14.dp, horizontal = 6.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.15f))
                ) {
                    Text(
                        text = item.badge,
                        style = MaterialTheme.typography.labelLarge,
                        color = accent,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.labelMedium,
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
                        .size(26.dp)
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

@Composable
private fun AddSpeedDialDialog(
    onDismiss: () -> Unit,
    onConfirm: (title: String, url: String) -> Unit
) {
    var title by rememberSaveable { mutableStateOf("") }
    var url by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Speed Dial Shortcut") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    placeholder = { Text("e.g. Android Developers") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("speed_dial_title_input")
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Website URL") },
                    placeholder = { Text("https://developer.android.com") },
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
