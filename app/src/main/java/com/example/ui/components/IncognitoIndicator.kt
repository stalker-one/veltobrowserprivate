package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.theme.IncognitoAccent
import com.example.ui.theme.IncognitoAccentGlow
import com.example.ui.theme.IncognitoBackground
import com.example.ui.theme.IncognitoBorder
import com.example.ui.theme.IncognitoSurfaceElevated
import com.example.ui.theme.IncognitoTextSecondary

/**
 * Persistent stealth banner displayed whenever the active tab is in Incognito mode.
 * Clearly separates private browsing from standard mode and provides one-tap exit & clear.
 */
@Composable
fun IncognitoPrivacyIndicatorBanner(
    visible: Boolean,
    incognitoTabCount: Int,
    onExitAndClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(tween(180)),
        exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(tween(150)),
        modifier = modifier
    ) {
        val pulseTransition = rememberInfiniteTransition(label = "incognito_pulse")
        val pulseAlpha by pulseTransition.animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200),
                repeatMode = RepeatMode.Reverse
            ),
            label = "incognito_dot_alpha"
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color(0xFF1A1233),
                            IncognitoSurfaceElevated,
                            Color(0xFF17112B)
                        )
                    )
                )
                .border(
                    width = 0.5.dp,
                    color = IncognitoBorder.copy(alpha = 0.85f)
                )
                .padding(start = 14.dp, end = 6.dp, top = 2.dp, bottom = 2.dp)
                .testTag("incognito_privacy_banner")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(18.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .alpha(pulseAlpha * 0.4f)
                            .clip(CircleShape)
                            .background(IncognitoAccentGlow)
                    )
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .alpha(pulseAlpha)
                            .clip(CircleShape)
                            .background(IncognitoAccent)
                    )
                }

                Icon(
                    imageVector = Icons.Outlined.VisibilityOff,
                    contentDescription = "Incognito privacy indicator",
                    tint = IncognitoAccent,
                    modifier = Modifier.size(15.dp)
                )

                Text(
                    text = "Incognito Active",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )

                Text(
                    text = if (incognitoTabCount > 1) {
                        "· $incognitoTabCount private tabs · No history"
                    } else {
                        "· No history saved"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = IncognitoTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(14.dp))
                        .background(IncognitoBackground.copy(alpha = 0.72f))
                        .border(1.dp, IncognitoAccent.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                        .clickable { onExitAndClear() }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                        .testTag("incognito_banner_exit_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Exit Incognito and clear private tabs",
                        tint = IncognitoAccent,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Exit",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * Compact pill toggle button for switching between Standard and Incognito stealth mode.
 */
@Composable
fun IncognitoModeTogglePill(
    isIncognito: Boolean,
    showLabel: Boolean,
    onToggle: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val accent = if (isIncognito) IncognitoAccent else MaterialTheme.colorScheme.onSurfaceVariant
    val bgColor = if (isIncognito) {
        IncognitoAccent.copy(alpha = 0.22f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    }
    val borderColor = if (isIncognito) {
        IncognitoAccent.copy(alpha = 0.75f)
    } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(18.dp))
            .clickable { onToggle() }
            .testTag(testTag)
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = bgColor,
            border = BorderStroke(1.dp, borderColor)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.padding(horizontal = if (showLabel) 10.dp else 8.dp, vertical = 6.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.VisibilityOff,
                    contentDescription = if (isIncognito) "Turn off Incognito Mode" else "Turn on Incognito Mode",
                    tint = accent,
                    modifier = Modifier.size(16.dp)
                )
                if (showLabel) {
                    Text(
                        text = if (isIncognito) "Stealth" else "Private",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isIncognito) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
