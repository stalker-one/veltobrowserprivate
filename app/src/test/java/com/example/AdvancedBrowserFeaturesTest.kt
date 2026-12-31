package com.example

import com.example.browser.BrowserEngineState
import com.example.model.BrowserWorkspace
import com.example.model.MouseGestureAction
import com.example.model.MouseGesturePattern
import com.example.model.ShortcutAction
import com.example.model.SplitViewOrientation
import com.example.ui.components.KeyboardShortcutManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AdvancedBrowserFeaturesTest {

    @Test
    fun workspacesCrudAndReassignment() {
        val engine = BrowserEngineState()
        assertTrue(engine.workspaces.size >= 3)
        val created = engine.createWorkspace("Research", colorHex = 0xFF06B6D4)
        assertNotNull(created)
        val wsId = created!!.id

        engine.renameWorkspace(wsId, "Deep Dive")
        assertEquals("Deep Dive", engine.workspaces.first { it.id == wsId }.name)

        engine.createNewTab("https://example.org", isIncognito = false)
        val tabId = engine.activeTabId
        engine.moveTabToWorkspace(tabId, wsId)
        assertEquals(wsId, engine.tabs.first { it.id == tabId }.workspaceId)

        // Delete workspace reassigns its tab to fallback workspace instead of losing it
        assertTrue(engine.deleteWorkspace(wsId))
        val survived = engine.tabs.firstOrNull { it.id == tabId }
        assertNotNull(survived)
        assertTrue(survived!!.workspaceId != wsId)
    }

    @Test
    fun workspacePreventsDeletingLastWorkspace() {
        val engine = BrowserEngineState()
        while (engine.workspaces.size > 1) {
            assertTrue(engine.deleteWorkspace(engine.workspaces.last().id))
        }
        assertFalse(engine.deleteWorkspace(engine.workspaces.first().id))
    }

    @Test
    fun tabGroupsPinningAndCloseRelatives() {
        val engine = BrowserEngineState()
        engine.createNewTab("https://one.example", isIncognito = false)
        val t1 = engine.activeTabId
        engine.createNewTab("https://two.example", isIncognito = false)
        val t2 = engine.activeTabId
        engine.createNewTab("https://three.example", isIncognito = false)
        val t3 = engine.activeTabId

        assertTrue(engine.togglePinTab(t1))
        val group = engine.createTabGroup("Docs", 0xFF2563EB, initialTabId = t2)
        assertNotNull(group)
        engine.assignTabToGroup(t3, group!!.id)

        engine.toggleTabGroupCollapsed(group.id)
        assertTrue(engine.tabGroups.first { it.id == group.id }.isCollapsed)

        // Closing others around t2 preserves pinned t1
        val closed = engine.closeOtherTabs(t2)
        assertTrue(closed >= 1)
        assertTrue(engine.tabs.any { it.id == t1 })
        assertTrue(engine.tabs.any { it.id == t2 })
    }

    @Test
    fun splitViewGuardsDuplicateAndSwaps() {
        val engine = BrowserEngineState()
        engine.createNewTab("https://alpha.example", isIncognito = false)
        val first = engine.activeTabId
        engine.createNewTab("https://beta.example", isIncognito = false)
        val second = engine.activeTabId

        engine.openSplitView(secondaryTabId = second, orientation = SplitViewOrientation.HORIZONTAL)
        // Guard: setting secondary to same as active is ignored
        engine.setSplitSecondaryTab(engine.activeTabId)
        assertEquals(second, engine.activeTabId)

        engine.setSplitSecondaryTab(first)
        assertEquals(first, engine.splitSecondaryTabId)

        engine.swapSplitPanes()
        assertEquals(first, engine.activeTabId)
        assertEquals(second, engine.splitSecondaryTabId)

        engine.exitSplitView()
        assertFalse(engine.isSplitViewEnabled)
        assertNull(engine.splitSecondaryTabId)
    }

    @Test
    fun unloadInactiveTabsProtectsPinnedActiveSplitAndDownloads() {
        val engine = BrowserEngineState()
        val now = 1_000_000_000L
        val staleMs = now - 60 * 60_000L

        engine.createNewTab("https://pinned.example", isIncognito = false)
        val pinnedId = engine.activeTabId
        engine.updateActiveWebMetadata(pinnedId, null, false, null, 100)
        engine.togglePinTab(pinnedId)

        engine.createNewTab("https://download.example", isIncognito = false)
        val downloadId = engine.activeTabId
        engine.updateActiveWebMetadata(downloadId, null, false, null, 100)

        engine.createNewTab("https://idle.example", isIncognito = false)
        val idleId = engine.activeTabId
        engine.updateActiveWebMetadata(idleId, null, false, null, 100)

        engine.createNewTab("https://active.example", isIncognito = false)
        val activeId = engine.activeTabId
        engine.updateActiveWebMetadata(activeId, null, false, null, 100)

        val futureNow = System.currentTimeMillis() + 60 * 60_000L
        val unloadedCount = engine.unloadInactiveTabs(
            thresholdMinutes = 15,
            protectedTabIds = setOf(downloadId),
            nowMs = futureNow
        )
        assertEquals(1, unloadedCount)
        assertTrue(engine.tabs.first { it.id == idleId }.isUnloaded)
        assertFalse(engine.tabs.first { it.id == pinnedId }.isUnloaded)
        assertFalse(engine.tabs.first { it.id == downloadId }.isUnloaded)
        assertFalse(engine.tabs.first { it.id == activeId }.isUnloaded)

        // Selecting an unloaded tab restores it automatically
        engine.selectTab(idleId)
        assertFalse(engine.tabs.first { it.id == idleId }.isUnloaded)
    }

    @Test
    fun shortcutNormalizationAndConflictDetection() {
        assertEquals("Ctrl+Shift+K", KeyboardShortcutManager.normalizeCombo("ctrl + shift + k"))
        val defaults = ShortcutAction.entries.associateWith { it.defaultCombo }
        val conflict = KeyboardShortcutManager.findConflict(
            defaults,
            ShortcutAction.TOGGLE_ZEN_MODE,
            "ctrl+k"
        )
        assertEquals(ShortcutAction.COMMAND_PALETTE, conflict)
        assertNull(
            KeyboardShortcutManager.findConflict(
                defaults,
                ShortcutAction.COMMAND_PALETTE,
                "Ctrl+K"
            )
        )
    }

    @Test
    fun mouseGestureDefaultsDefined() {
        assertEquals(MouseGestureAction.GO_BACK, MouseGesturePattern.LEFT.defaultAction)
        assertEquals(MouseGestureAction.GO_FORWARD, MouseGesturePattern.RIGHT.defaultAction)
        assertEquals(MouseGestureAction.RELOAD, MouseGesturePattern.DOWN.defaultAction)
        assertEquals(MouseGestureAction.NEW_TAB, MouseGesturePattern.UP.defaultAction)
    }

    @Test
    fun defaultWorkspacesHaveUniqueIdsAndColors() {
        val defaults = BrowserWorkspace.defaults()
        assertEquals(defaults.size, defaults.map { it.id }.toSet().size)
        assertEquals(defaults.size, defaults.map { it.colorHex }.toSet().size)
    }
}
