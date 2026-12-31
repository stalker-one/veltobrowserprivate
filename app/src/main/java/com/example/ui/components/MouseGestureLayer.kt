package com.example.ui.components

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.MouseGestureAction
import com.example.model.MouseGesturePattern
import kotlin.math.abs

object MouseGestureManager {
    private const val PREFS_NAME = "velto_mouse_gestures"

    fun loadMappings(context: Context): Map<MouseGesturePattern, MouseGestureAction> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return MouseGesturePattern.entries.associateWith { pattern ->
            val saved = prefs.getString(pattern.name, pattern.defaultAction.name)
            MouseGestureAction.entries.firstOrNull { it.name == saved } ?: pattern.defaultAction
        }
    }

    fun saveMapping(
        context: Context,
        pattern: MouseGesturePattern,
        action: MouseGestureAction
    ): Map<MouseGesturePattern, MouseGestureAction> {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(pattern.name, action.name)
            .apply()
        return loadMappings(context)
    }

    fun resetDefaults(context: Context): Map<MouseGesturePattern, MouseGestureAction> {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().apply()
        return MouseGesturePattern.entries.associateWith { it.defaultAction }
    }
}

/**
 * Desktop-only right-drag mouse gesture overlay.
 * Strictly ignores touch/stylus events so normal scrolling and text selection are never blocked.
 */
@Composable
fun MouseGestureLayer(
    enabled: Boolean,
    mappings: Map<MouseGesturePattern, MouseGestureAction>,
    onAction: (MouseGestureAction) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val trail = remember { mutableStateListOf<Offset>() }
    var gestureCode by remember { mutableStateOf("") }
    var lastAnchor by remember { mutableStateOf<Offset?>(null) }
    var isDraggingRight by remember { mutableStateOf(false) }

    val matchedPattern = remember(gestureCode) {
        MouseGesturePattern.entries.firstOrNull { it.code == gestureCode }
    }
    val matchedAction = matchedPattern?.let { mappings[it] ?: it.defaultAction }
    val trailColor = MaterialTheme.colorScheme.primary

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(enabled, mappings) {
                if (!enabled) return@pointerInput
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                        val change = event.changes.firstOrNull() ?: continue
                        // Never interfere with touch or stylus gestures
                        if (change.type != PointerType.Mouse) continue

                        val secondaryHeld = event.buttons.isSecondaryPressed
                        if (secondaryHeld && !isDraggingRight) {
                            isDraggingRight = true
                            trail.clear()
                            trail.add(change.position)
                            lastAnchor = change.position
                            gestureCode = ""
                        } else if (secondaryHeld && isDraggingRight) {
                            val current = change.position
                            val anchor = lastAnchor ?: current
                            trail.add(current)
                            val dx = current.x - anchor.x
                            val dy = current.y - anchor.y
                            if (abs(dx) > 48f || abs(dy) > 48f) {
                                val dir = if (abs(dx) > abs(dy)) {
                                    if (dx > 0) "R" else "L"
                                } else {
                                    if (dy > 0) "D" else "U"
                                }
                                if (!gestureCode.endsWith(dir) && gestureCode.length < 2) {
                                    gestureCode += dir
                                }
                                lastAnchor = current
                            }
                            if (gestureCode.isNotEmpty()) {
                                change.consume()
                            }
                        } else if (!secondaryHeld && isDraggingRight) {
                            val action = MouseGesturePattern.entries
                                .firstOrNull { it.code == gestureCode }
                                ?.let { mappings[it] ?: it.defaultAction }
                            if (action != null && action != MouseGestureAction.NONE) {
                                change.consume()
                                onAction(action)
                            }
                            isDraggingRight = false
                            trail.clear()
                            gestureCode = ""
                            lastAnchor = null
                        }
                    }
                }
            }
    ) {
        content()

        if (isDraggingRight && trail.size > 1) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val path = Path().apply {
                    moveTo(trail.first().x, trail.first().y)
                    for (i in 1 until trail.size) {
                        lineTo(trail[i].x, trail[i].y)
                    }
                }
                drawPath(
                    path = path,
                    color = trailColor.copy(alpha = 0.85f),
                    style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
        }

        if (isDraggingRight && gestureCode.isNotEmpty()) {
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(16.dp),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.92f),
                shadowElevation = 6.dp
            ) {
                Text(
                    text = if (matchedAction != null && matchedAction != MouseGestureAction.NONE) {
                        "$gestureCode  ·  ${matchedAction.label}"
                    } else {
                        "Gesture: $gestureCode"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.inverseOnSurface,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                )
            }
        }
    }
}
