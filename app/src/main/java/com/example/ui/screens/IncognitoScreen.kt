package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ui.theme.IncognitoAccent
import com.example.ui.theme.IncognitoAccentGlow
import com.example.ui.theme.IncognitoBackground
import com.example.ui.theme.IncognitoBorder
import com.example.ui.theme.IncognitoSurface
import com.example.ui.theme.IncognitoSurfaceElevated
import com.example.ui.theme.IncognitoTextSecondary
import com.example.ui.theme.ShieldEmerald

@Composable
fun IncognitoScreen(
    trackersBlocked: Int,
    onPrivateSearch: (String) -> Unit,
    incognitoTabCount: Int = 1,
    onExitIncognito: () -> Unit = {}
) {
    var query by rememberSaveable { mutableStateOf("") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        IncognitoBackground,
                        Color(0xFF150F2B),
                        IncognitoBackground
                    )
                )
            )
    ) {
        LazyColumn(
            horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = PaddingValues(18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = IncognitoSurfaceElevated,
                        border = BorderStroke(1.dp, IncognitoAccent.copy(alpha = 0.55f))
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(IncognitoAccentGlow)
                            )
                            Text(
                                text = if (incognitoTabCount > 1) {
                                    "STEALTH MODE ACTIVE · $incognitoTabCount PRIVATE TABS"
                                } else {
                                    "STEALTH MODE ACTIVE"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = IncognitoAccentGlow,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Spacer(Modifier.height(16.dp))

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(84.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.radialGradient(
                                    listOf(
                                        IncognitoAccent.copy(alpha = 0.34f),
                                        IncognitoAccent.copy(alpha = 0.10f),
                                        Color.Transparent
                                    )
                                )
                            )
                            .border(1.5.dp, IncognitoAccent.copy(alpha = 0.6f), CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.VisibilityOff,
                            contentDescription = "Private Incognito",
                            tint = IncognitoAccentGlow,
                            modifier = Modifier.size(38.dp)
                        )
                    }

                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "Stealth Incognito Mode",
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Browse privately with zero local history and active anti-fingerprinting.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = IncognitoTextSecondary,
                        textAlign = TextAlign.Center
                    )

                    Spacer(Modifier.height(18.dp))

                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = {
                            Text("Private search or enter URL...", color = Color(0xFF94A3B8))
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(26.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = IncognitoSurface,
                            unfocusedContainerColor = IncognitoSurface,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = IncognitoAccent,
                            unfocusedBorderColor = IncognitoBorder
                        ),
                        leadingIcon = {
                            Icon(Icons.Filled.Search, null, tint = IncognitoAccent)
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                if (query.isNotBlank()) onPrivateSearch(query)
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("incognito_search_input")
                    )

                    Spacer(Modifier.height(12.dp))

                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = IncognitoSurfaceElevated,
                        border = BorderStroke(1.dp, IncognitoAccent.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(20.dp))
                            .clickable { onExitIncognito() }
                            .testTag("incognito_screen_exit_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Exit and clear Incognito",
                                tint = IncognitoAccentGlow,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Exit & Clear Incognito",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // Tracker Shield Stats Pill
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = IncognitoSurface,
                    border = androidx.compose.foundation.BorderStroke(1.dp, IncognitoBorder),
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Filled.Shield,
                                contentDescription = null,
                                tint = ShieldEmerald,
                                modifier = Modifier.size(26.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = "Velto Stealth Shield Active",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White
                                )
                                Text(
                                    text = "Strict third-party cookie & script isolation",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFA5B4FC)
                                )
                            }
                        }
                        Text(
                            text = "$trackersBlocked blocked",
                            style = MaterialTheme.typography.labelLarge,
                            color = ShieldEmerald,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Won't Save vs Active Stealth Protections
            item {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxWidth()
                ) {
                    StealthInfoCard(
                        title = "What Velto won't save",
                        isProtection = false,
                        bullets = listOf(
                            "Your browsing history and search queries",
                            "Cookies, session tokens, and site storage after closing",
                            "Autofill form entries and temporary cache"
                        )
                    )
                    StealthInfoCard(
                        title = "Active stealth protections",
                        isProtection = true,
                        bullets = listOf(
                            "Canvas & WebGL fingerprint randomization",
                            "HTTPS-Only automatic upgrade enforcement",
                            "Cross-site CNAME tracker & telemetry blocking"
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun StealthInfoCard(
    title: String,
    isProtection: Boolean,
    bullets: List<String>
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = IncognitoSurface,
        border = androidx.compose.foundation.BorderStroke(1.dp, IncognitoBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(16.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = if (isProtection) ShieldEmerald else Color(0xFFE9D5FF),
                fontWeight = FontWeight.Bold
            )
            bullets.forEach { bullet ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (isProtection) Icons.Filled.CheckCircle else Icons.Filled.Close,
                        contentDescription = null,
                        tint = if (isProtection) ShieldEmerald else Color(0xFF94A3B8),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = bullet,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFE2E8F0)
                    )
                }
            }
        }
    }
}
