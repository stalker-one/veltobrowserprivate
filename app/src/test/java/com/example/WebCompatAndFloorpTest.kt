package com.example

import com.example.browser.BrowserEngineState
import com.example.browser.UrlNavigationResolution
import com.example.browser.WebViewPool
import com.example.model.ShortcutAction
import com.example.model.SplitViewOrientation
import com.example.ui.components.KeyboardShortcutManager
import com.example.vpn.VpnManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WebCompatAndFloorpTest {

    @After
    fun tearDown() {
        VpnManager.setBypassDomainsForTest(emptyList())
    }

    @Test
    fun urlResolutionHandlesWebIntentExternalAndUnsafeSchemes() {
        assertEquals(
            UrlNavigationResolution.LoadInWebView("https://www.youtube.com/watch?v=abc"),
            WebViewPool.resolveExternalOrFallbackUrl("https://www.youtube.com/watch?v=abc")
        )
        assertEquals(
            UrlNavigationResolution.LoadInWebView("http://example.com/file.pdf"),
            WebViewPool.resolveExternalOrFallbackUrl("http://example.com/file.pdf")
        )

        val fallbackIntent =
            "intent://watch?v=123#Intent;scheme=vnd.youtube;package=com.google.android.youtube;S.browser_fallback_url=https%3A%2F%2Fm.youtube.com%2Fwatch%3Fv%3D123;end"
        assertEquals(
            UrlNavigationResolution.LoadInWebView("https://m.youtube.com/watch?v=123"),
            WebViewPool.resolveExternalOrFallbackUrl(fallbackIntent)
        )

        val noFallbackIntent = "intent://profile/123#Intent;scheme=fb;package=com.facebook.katana;end"
        assertEquals(UrlNavigationResolution.Block, WebViewPool.resolveExternalOrFallbackUrl(noFallbackIntent))

        assertEquals(
            UrlNavigationResolution.ExternalAction("mailto:hello@example.com"),
            WebViewPool.resolveExternalOrFallbackUrl("mailto:hello@example.com")
        )
        assertEquals(
            UrlNavigationResolution.ExternalAction("tel:+15551234567"),
            WebViewPool.resolveExternalOrFallbackUrl("tel:+15551234567")
        )
        assertEquals(UrlNavigationResolution.Block, WebViewPool.resolveExternalOrFallbackUrl("fb://profile/42"))
        assertEquals(UrlNavigationResolution.Block, WebViewPool.resolveExternalOrFallbackUrl("javascript:alert(1)"))
    }

    @Test
    fun sanitizeMobileUserAgentStripsWebViewMarkers() {
        val raw = "Mozilla/5.0 (Linux; Android 14; Pixel 8; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/126.0.6478.122 Mobile Safari/537.36"
        val cleaned = WebViewPool.sanitizeMobileUserAgent(raw)
        assertFalse(cleaned.contains("; wv"))
        assertFalse(cleaned.contains("Version/4.0"))
        assertTrue(cleaned.contains("Chrome/126.0.6478.122"))
        assertTrue(cleaned.contains("Mobile Safari/537.36"))
    }

    @Test
    fun parseAndValidateWebAppManifestHandlesValidRelativeIncompleteAndMalformed() {
        val validJson = """
            {
              "name": "Velto Notes",
              "short_name": "Notes",
              "start_url": "/app/",
              "scope": "/",
              "display": "standalone",
              "icons": [
                {"src": "icons/192.png", "sizes": "192x192"},
                {"src": "https://cdn.example.com/512.png", "sizes": "512x512"}
              ]
            }
        """.trimIndent()
        val valid = WebViewPool.parseAndValidateWebAppManifest(
            manifestJson = validJson,
            pageUrl = "https://notes.example.com/",
            manifestUrl = "https://notes.example.com/manifest.json",
            fallbackName = "Fallback"
        )
        assertTrue(valid.hasManifest)
        assertTrue(valid.isValid)
        assertEquals("Velto Notes", valid.name)
        assertEquals("Notes", valid.shortName)
        assertEquals("standalone", valid.displayMode)
        assertEquals("https://notes.example.com/app/", valid.startUrl)
        assertEquals("https://notes.example.com/", valid.scope)
        assertEquals(2, valid.iconUrls.size)
        assertEquals("https://notes.example.com/icons/192.png", valid.iconUrls[0])
        assertEquals("https://cdn.example.com/512.png", valid.iconUrls[1])

        val invalidDisplay = WebViewPool.parseAndValidateWebAppManifest(
            manifestJson = """{"display":"invalid_mode"}""",
            pageUrl = "https://example.com/",
            manifestUrl = "https://example.com/manifest.json",
            fallbackName = ""
        )
        assertFalse(invalidDisplay.isValid)

        val malformed = WebViewPool.parseAndValidateWebAppManifest(
            manifestJson = "{not-valid-json",
            pageUrl = "https://example.com/",
            manifestUrl = "https://example.com/manifest.json",
            fallbackName = "Example"
        )
        assertFalse(malformed.isValid)
        assertTrue(malformed.hasManifest)
    }

    @Test
    fun advancedTabOperationsMuteRenameMoveDuplicatesAutoRefreshAndGroupDelete() {
        val engine = BrowserEngineState()
        val firstId = engine.activeTabId
        val rightTab = engine.newTabToRight(firstId, "https://dup.example.com", "Dup 1")
        assertEquals(rightTab.id, engine.activeTabId)
        assertEquals(1, engine.workspaceTabs.indexOfFirst { it.id == rightTab.id })

        engine.newTabToRight(rightTab.id, "https://dup.example.com/", "Dup 2")
        val dup2Id = engine.activeTabId
        engine.newTabToRight(dup2Id, "https://dup.example.com", "Pinned Dup")
        val pinnedDupId = engine.activeTabId
        engine.togglePinTab(pinnedDupId)

        val closed = engine.closeDuplicateTabs()
        assertEquals(2, closed)
        assertNull(engine.tabs.firstOrNull { it.id == rightTab.id })
        assertNull(engine.tabs.firstOrNull { it.id == dup2Id })
        assertNotNull(engine.tabs.firstOrNull { it.id == pinnedDupId })

        val target = engine.newTabToRight(firstId, "https://active.example.com", "Active")
        assertTrue(engine.toggleMuteTab(target.id))
        assertTrue(engine.tabs.first { it.id == target.id }.isMuted)
        assertFalse(engine.toggleMuteTab(target.id))

        engine.renameTab(target.id, "  My Label  ")
        assertEquals("My Label", engine.tabs.first { it.id == target.id }.customLabel)
        engine.renameTab(target.id, "   ")
        assertNull(engine.tabs.first { it.id == target.id }.customLabel)

        val beforeMove = engine.workspaceTabs.indexOfFirst { it.id == target.id }
        engine.moveTabRelative(target.id, -1)
        val afterMove = engine.workspaceTabs.indexOfFirst { it.id == target.id }
        assertTrue(afterMove < beforeMove)

        engine.setAutoRefresh(target.id, 5, true)
        assertEquals(10, engine.tabs.first { it.id == target.id }.autoRefreshSeconds)
        assertTrue(engine.tabs.first { it.id == target.id }.autoRefreshEnabled)
        engine.setAutoRefresh(target.id, 0, false)
        assertFalse(engine.tabs.first { it.id == target.id }.autoRefreshEnabled)

        val grp = engine.createTabGroup("Social", 0xFF2563EB, target.id)
        assertNotNull(grp)
        engine.deleteTabGroup(grp!!.id)
        assertNull(engine.tabs.first { it.id == target.id }.groupId)
        assertTrue(engine.tabGroups.none { it.id == grp.id })
    }

    @Test
    fun splitViewConstructorRestoresValidSecondaryAndGuardsMissingTab() {
        val engine = BrowserEngineState()
        val t1 = engine.activeTabId
        engine.createNewTab("https://two.example.org", isIncognito = false)
        val t2 = engine.activeTabId

        val restoredValid = BrowserEngineState(
            initialTabs = engine.tabs,
            initialActiveTabId = t1,
            initialIsSplitViewEnabled = true,
            initialSplitSecondaryTabId = t2,
            initialSplitOrientation = SplitViewOrientation.VERTICAL,
            initialSplitFraction = 0.6f
        )
        assertTrue(restoredValid.isSplitViewEnabled)
        assertEquals(t2, restoredValid.splitSecondaryTabId)
        assertEquals(SplitViewOrientation.VERTICAL, restoredValid.splitOrientation)
        assertEquals(0.6f, restoredValid.splitFraction, 0.001f)

        val restoredInvalid = BrowserEngineState(
            initialTabs = engine.tabs,
            initialActiveTabId = t1,
            initialIsSplitViewEnabled = true,
            initialSplitSecondaryTabId = "missing_tab_id"
        )
        assertFalse(restoredInvalid.isSplitViewEnabled)
    }

    @Test
    fun vpnBypassRulesSupportExactSubdomainWwwAndRejectInvalid() {
        assertTrue(VpnManager.addBypassDomain("https://www.Example.COM/path"))
        assertTrue(VpnManager.isHostBypassed("example.com"))
        assertTrue(VpnManager.isHostBypassed("sub.example.com"))
        assertTrue(VpnManager.isHostBypassed("www.sub.example.com"))
        assertFalse(VpnManager.isHostBypassed("notexample.com"))
        assertFalse(VpnManager.addBypassDomain("localhost"))
        assertFalse(VpnManager.addBypassDomain("   "))

        VpnManager.removeBypassDomain("example.com")
        assertFalse(VpnManager.isHostBypassed("example.com"))
    }

    @Test
    fun keyboardShortcutsProtectTextEditingAndIncludeZoomAndMuteDefaults() {
        assertTrue(KeyboardShortcutManager.isStandardTextEditCombo("Ctrl+C"))
        assertTrue(KeyboardShortcutManager.isStandardTextEditCombo("Ctrl+V"))
        assertTrue(KeyboardShortcutManager.isStandardTextEditCombo("Ctrl+X"))
        assertTrue(KeyboardShortcutManager.isStandardTextEditCombo("Ctrl+A"))
        assertTrue(KeyboardShortcutManager.isStandardTextEditCombo("Ctrl+Z"))
        assertTrue(KeyboardShortcutManager.isStandardTextEditCombo("Ctrl+Y"))
        assertTrue(KeyboardShortcutManager.isStandardTextEditCombo("Ctrl+Shift+Z"))
        assertFalse(KeyboardShortcutManager.isStandardTextEditCombo("Ctrl+K"))
        assertFalse(KeyboardShortcutManager.isStandardTextEditCombo("Ctrl+T"))

        assertEquals("Ctrl+Plus", ShortcutAction.ZOOM_IN.defaultCombo)
        assertEquals("Ctrl+Minus", ShortcutAction.ZOOM_OUT.defaultCombo)
        assertEquals("Ctrl+0", ShortcutAction.RESET_ZOOM.defaultCombo)
        assertEquals("Ctrl+M", ShortcutAction.MUTE_TAB.defaultCombo)
    }

    @Test
    fun reloadAndStopClearStuckLoadingState() {
        val engine = BrowserEngineState()
        val tabId = engine.activeTabId
        engine.navigateToUrl("https://studiosehat.com/", customTitle = "Studio Sehat", httpsOnlyEnabled = true)

        engine.reloadCurrentTab()
        assertEquals(12, engine.progressForTab(tabId))
        assertTrue(engine.activeTab.isLoading)

        engine.updateActiveWebMetadata(tabId, "Studio Sehat", isLoading = true, currentUrl = "https://studiosehat.com/", progress = 100)
        assertEquals(100, engine.progressForTab(tabId))
        assertFalse(engine.activeTab.isLoading)

        engine.reloadCurrentTab()
        assertEquals(12, engine.progressForTab(tabId))
        assertTrue(engine.activeTab.isLoading)

        engine.stopLoadingCurrentTab()
        assertEquals(100, engine.progressForTab(tabId))
        assertFalse(engine.activeTab.isLoading)
    }

    @Test
    fun omniboxParsingHandlesLocalhostIpv4Ipv6PortsIdnQueriesAndUnsafeSchemes() {
        val engine = com.example.model.SearchEngine.GOOGLE

        assertEquals("velto://start", BrowserEngineState.resolveOmniboxInput("   ", engine))
        assertEquals("velto://settings", BrowserEngineState.resolveOmniboxInput("VELTO://Settings", engine))
        assertEquals("http://localhost:3000/app", BrowserEngineState.resolveOmniboxInput("localhost:3000/app", engine))
        assertEquals("http://localhost", BrowserEngineState.resolveOmniboxInput("localhost", engine))
        assertEquals("http://127.0.0.1:8080", BrowserEngineState.resolveOmniboxInput("127.0.0.1:8080", engine))
        assertEquals("http://192.168.1.1/admin", BrowserEngineState.resolveOmniboxInput("192.168.1.1/admin", engine))
        assertEquals("http://[::1]:5173", BrowserEngineState.resolveOmniboxInput("[::1]:5173", engine))
        assertEquals("https://studiosehat.com/", BrowserEngineState.resolveOmniboxInput("  studiosehat.com/  ", engine))
        assertEquals("https://münchen.de/info?a=1", BrowserEngineState.resolveOmniboxInput("münchen.de/info?a=1", engine))
        assertEquals("https://example.com:8443/path", BrowserEngineState.resolveOmniboxInput("https://example.com:8443/path", engine))

        val searchResult = BrowserEngineState.resolveOmniboxInput("how to bake sourdough", engine)
        assertTrue(searchResult.startsWith("https://"))
        assertTrue(searchResult.contains("sourdough"))

        val jsAttempt = BrowserEngineState.resolveOmniboxInput("javascript:alert(1)", engine)
        assertFalse(jsAttempt.startsWith("javascript:"))
        assertTrue(jsAttempt.startsWith("https://"))

        val dataAttempt = BrowserEngineState.resolveOmniboxInput("data:text/html,<script>alert(1)</script>", engine)
        assertFalse(dataAttempt.startsWith("data:"))
    }

    @Test
    fun localAndPrivateHostsSkipForcedHttpsUpgrade() {
        assertTrue(WebViewPool.isLocalOrPrivateHost("localhost"))
        assertTrue(WebViewPool.isLocalOrPrivateHost("127.0.0.1"))
        assertTrue(WebViewPool.isLocalOrPrivateHost("10.0.2.2"))
        assertTrue(WebViewPool.isLocalOrPrivateHost("[::1]"))
        assertTrue(WebViewPool.isLocalOrPrivateHost("192.168.1.42"))
        assertTrue(WebViewPool.isLocalOrPrivateHost("172.16.0.5"))
        assertTrue(WebViewPool.isLocalOrPrivateHost("172.31.255.1"))
        assertFalse(WebViewPool.isLocalOrPrivateHost("172.15.0.1"))
        assertFalse(WebViewPool.isLocalOrPrivateHost("172.32.0.1"))
        assertFalse(WebViewPool.isLocalOrPrivateHost("studiosehat.com"))
    }

    @Test
    fun closingLoadingTabClearsFindAndProgressAndRecordsRecentlyClosed() {
        val engine = BrowserEngineState()
        val firstId = engine.activeTabId
        engine.createNewTab("https://example.org/article", isIncognito = false)
        val secondId = engine.activeTabId
        engine.updateActiveWebMetadata(secondId, "Example Article", isLoading = true, currentUrl = "https://example.org/article", progress = 42)
        assertEquals(42, engine.progressForTab(secondId))

        engine.setFindInPageVisible(true)
        engine.closeTab(secondId)

        assertEquals(firstId, engine.activeTabId)
        assertFalse(engine.showFindInPage)
        assertEquals(100, engine.progressForTab(secondId))
        assertTrue(engine.canReopenClosedTab)
        assertEquals("https://example.org/article", engine.recentlyClosedTabs.first().url)
    }
}
