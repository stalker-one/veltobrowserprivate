package com.example.ui.components

import android.content.Context
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.type
import com.example.model.ShortcutAction

/**
 * Manages configurable desktop/hardware keyboard shortcuts with SharedPreferences persistence,
 * conflict detection, restore-defaults, and Compose KeyEvent matching.
 */
object KeyboardShortcutManager {
    private const val PREFS_NAME = "velto_keyboard_shortcuts"

    fun loadBindings(context: Context): Map<ShortcutAction, String> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return ShortcutAction.entries.associateWith { action ->
            prefs.getString(action.name, action.defaultCombo)
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: action.defaultCombo
        }
    }

    fun saveBinding(context: Context, action: ShortcutAction, combo: String): Map<ShortcutAction, String> {
        val normalized = normalizeCombo(combo)
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(action.name, normalized).apply()
        return loadBindings(context)
    }

    fun resetDefaults(context: Context): Map<ShortcutAction, String> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().clear().apply()
        return ShortcutAction.entries.associateWith { it.defaultCombo }
    }

    /**
     * Returns any existing action already bound to the same normalized combo.
     */
    fun findConflict(
        bindings: Map<ShortcutAction, String>,
        targetAction: ShortcutAction,
        candidateCombo: String
    ): ShortcutAction? {
        val norm = normalizeCombo(candidateCombo)
        if (norm.isBlank()) return null
        return bindings.entries.firstOrNull { (action, existing) ->
            action != targetAction && normalizeCombo(existing) == norm
        }?.key
    }

    fun normalizeCombo(raw: String): String {
        val parts = raw.split("+").map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return ""
        var ctrl = false
        var shift = false
        var alt = false
        var key = ""
        parts.forEach { token ->
            when (token.lowercase()) {
                "ctrl", "control" -> ctrl = true
                "shift" -> shift = true
                "alt" -> alt = true
                else -> key = token.uppercase().let { if (it == "TAB") "Tab" else it }
            }
        }
        return buildList {
            if (ctrl) add("Ctrl")
            if (shift) add("Shift")
            if (alt) add("Alt")
            if (key.isNotEmpty()) add(key)
        }.joinToString("+")
    }

    fun comboFromKeyEvent(event: KeyEvent): String? {
        if (event.type != KeyEventType.KeyDown) return null
        val native = event.nativeKeyEvent
        val keyName = when (native.keyCode) {
            AndroidKeyEvent.KEYCODE_TAB -> "Tab"
            AndroidKeyEvent.KEYCODE_ENTER -> "Enter"
            AndroidKeyEvent.KEYCODE_ESCAPE -> "Esc"
            AndroidKeyEvent.KEYCODE_SPACE -> "Space"
            in AndroidKeyEvent.KEYCODE_A..AndroidKeyEvent.KEYCODE_Z -> {
                ('A' + (native.keyCode - AndroidKeyEvent.KEYCODE_A)).toString()
            }
            in AndroidKeyEvent.KEYCODE_0..AndroidKeyEvent.KEYCODE_9 -> {
                ('0' + (native.keyCode - AndroidKeyEvent.KEYCODE_0)).toString()
            }
            AndroidKeyEvent.KEYCODE_LEFT_BRACKET -> "["
            AndroidKeyEvent.KEYCODE_RIGHT_BRACKET -> "]"
            AndroidKeyEvent.KEYCODE_COMMA -> ","
            AndroidKeyEvent.KEYCODE_PERIOD -> "."
            AndroidKeyEvent.KEYCODE_SLASH -> "/"
            AndroidKeyEvent.KEYCODE_EQUALS, AndroidKeyEvent.KEYCODE_PLUS -> "Plus"
            AndroidKeyEvent.KEYCODE_MINUS -> "Minus"
            else -> return null
        }
        if (!event.isCtrlPressed && !event.isAltPressed) return null
        return buildList {
            if (event.isCtrlPressed) add("Ctrl")
            if (event.isShiftPressed) add("Shift")
            if (event.isAltPressed) add("Alt")
            add(keyName)
        }.joinToString("+")
    }

    /**
     * Returns true for OS/text-editor shortcuts that must never be hijacked while typing.
     */
    fun isStandardTextEditCombo(combo: String): Boolean {
        return normalizeCombo(combo) in setOf(
            "Ctrl+C", "Ctrl+V", "Ctrl+X", "Ctrl+A", "Ctrl+Z", "Ctrl+Y", "Ctrl+Shift+Z"
        )
    }

    fun matchAction(
        event: KeyEvent,
        bindings: Map<ShortcutAction, String>
    ): ShortcutAction? {
        val combo = comboFromKeyEvent(event) ?: return null
        return bindings.entries.firstOrNull { (_, bound) ->
            normalizeCombo(bound) == combo
        }?.key
    }
}
