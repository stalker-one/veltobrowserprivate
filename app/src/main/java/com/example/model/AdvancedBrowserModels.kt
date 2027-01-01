package com.example.model

import androidx.compose.runtime.Immutable

/**
 * Named browser workspace grouping its own open tab collection and visual identity.
 */
@Immutable
data class BrowserWorkspace(
    val id: String,
    val name: String,
    val iconKey: String = "globe", // globe, work, study, spark, code, bookmark
    val colorHex: Long = 0xFF2563EB,
    val sortOrder: Int = 0
) {
    companion object {
        const val DEFAULT_PERSONAL_ID = "ws_personal"
        const val DEFAULT_WORK_ID = "ws_work"
        const val DEFAULT_STUDY_ID = "ws_study"

        val paletteHexes: List<Long> = listOf(
            0xFF2563EB, // Velto Blue
            0xFF059669, // Emerald
            0xFF7C3AED, // Violet
            0xFFE11D48, // Coral Rose
            0xFFF59E0B, // Amber
            0xFF06B6D4, // Cyan
            0xFF475569  // Slate
        )

        val iconKeys: List<String> = listOf("globe", "work", "study", "code", "spark", "bookmark")

        fun defaults(): List<BrowserWorkspace> = listOf(
            BrowserWorkspace(
                id = DEFAULT_PERSONAL_ID,
                name = "Personal",
                iconKey = "globe",
                colorHex = 0xFF2563EB,
                sortOrder = 0
            ),
            BrowserWorkspace(
                id = DEFAULT_WORK_ID,
                name = "Work",
                iconKey = "work",
                colorHex = 0xFF059669,
                sortOrder = 1
            ),
            BrowserWorkspace(
                id = DEFAULT_STUDY_ID,
                name = "Study",
                iconKey = "study",
                colorHex = 0xFF7C3AED,
                sortOrder = 2
            )
        )
    }
}

/**
 * Visual collapsible tab group attached to tabs within a workspace.
 */
@Immutable
data class TabGroup(
    val id: String,
    val name: String,
    val colorHex: Long = 0xFF2563EB,
    val isCollapsed: Boolean = false,
    val workspaceId: String = BrowserWorkspace.DEFAULT_PERSONAL_ID
)

enum class SplitViewOrientation(val label: String) {
    HORIZONTAL("Side by Side"),
    VERTICAL("Top & Bottom")
}

enum class TabStripDensity(val label: String) {
    COMPACT("Compact"),
    EXPANDED("Expanded")
}

enum class SidebarPosition(val label: String) {
    LEFT("Left"),
    RIGHT("Right")
}

enum class ShortcutAction(
    val label: String,
    val defaultCombo: String,
    val description: String
) {
    NEW_TAB("New Tab", "Ctrl+T", "Open a new standard tab in the active workspace"),
    NEW_INCOGNITO_TAB("New Incognito Tab", "Ctrl+Shift+N", "Open a private browsing tab"),
    CLOSE_TAB("Close Tab", "Ctrl+W", "Close the active tab"),
    REOPEN_CLOSED_TAB("Reopen Closed Tab", "Ctrl+Shift+T", "Restore the most recently closed tab"),
    NEXT_TAB("Next Tab", "Ctrl+Tab", "Switch to the next tab in this workspace"),
    PREV_TAB("Previous Tab", "Ctrl+Shift+Tab", "Switch to the previous tab in this workspace"),
    RELOAD_PAGE("Reload Page", "Ctrl+R", "Reload the active page"),
    FOCUS_ADDRESS_BAR("Focus Address Bar", "Ctrl+L", "Jump to search or URL bar"),
    COMMAND_PALETTE("Command Palette", "Ctrl+K", "Open searchable quick-action overlay"),
    TOGGLE_SPLIT_VIEW("Toggle Split View", "Ctrl+Shift+S", "Open or close two-pane split browsing"),
    NEXT_WORKSPACE("Next Workspace", "Ctrl+Shift+W", "Cycle to the next browser workspace"),
    TOGGLE_SIDEBAR("Toggle Sidebar", "Ctrl+B", "Show or hide the desktop sidebar panel"),
    TOGGLE_ZEN_MODE("Distraction-Free Mode", "Ctrl+Shift+Z", "Hide or restore nonessential browser chrome"),
    FIND_IN_PAGE("Find in Page", "Ctrl+F", "Search text inside the active webpage"),
    ZOOM_IN("Zoom In", "Ctrl+Plus", "Increase page text zoom"),
    ZOOM_OUT("Zoom Out", "Ctrl+Minus", "Decrease page text zoom"),
    RESET_ZOOM("Reset Zoom", "Ctrl+0", "Reset page zoom to 100%"),
    MUTE_TAB("Mute / Unmute Tab", "Ctrl+M", "Toggle audio playback mute for the active tab")
}

@Immutable
data class WebAppManifestInfo(
    val hasManifest: Boolean,
    val name: String = "",
    val shortName: String = "",
    val manifestUrl: String = "",
    val displayMode: String = "",
    val startUrl: String = "",
    val scope: String = "",
    val iconUrls: List<String> = emptyList(),
    val isValid: Boolean = false
)

@Immutable
data class InstalledWebApp(
    val id: String,
    val name: String,
    val url: String,
    val manifestUrl: String = "",
    val scope: String = "",
    val displayMode: String = "browser",
    val isManifestPwa: Boolean = false,
    val installedAtMs: Long = System.currentTimeMillis()
)

enum class MouseGestureAction(val label: String) {
    NONE("Disabled"),
    GO_BACK("Go Back"),
    GO_FORWARD("Go Forward"),
    RELOAD("Reload Page"),
    NEW_TAB("New Tab"),
    CLOSE_TAB("Close Tab"),
    NEXT_TAB("Next Tab"),
    PREV_TAB("Previous Tab")
}

enum class MouseGesturePattern(
    val code: String,
    val label: String,
    val defaultAction: MouseGestureAction
) {
    LEFT("L", "Right-Drag Left", MouseGestureAction.GO_BACK),
    RIGHT("R", "Right-Drag Right", MouseGestureAction.GO_FORWARD),
    DOWN("D", "Right-Drag Down", MouseGestureAction.RELOAD),
    UP("U", "Right-Drag Up", MouseGestureAction.NEW_TAB),
    DOWN_RIGHT("DR", "Down then Right", MouseGestureAction.CLOSE_TAB),
    RIGHT_UP("RU", "Right then Up", MouseGestureAction.NEXT_TAB),
    LEFT_UP("LU", "Left then Up", MouseGestureAction.PREV_TAB)
}
