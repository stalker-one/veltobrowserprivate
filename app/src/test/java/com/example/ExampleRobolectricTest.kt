package com.example

import android.app.Application
import android.os.Bundle
import androidx.compose.runtime.saveable.SaverScope
import androidx.test.core.app.ApplicationProvider
import com.example.browser.BrowserEngineState
import com.example.browser.LocalApkUpdater
import com.example.data.BrowserRepository
import com.example.data.OnlineExtensionCatalog
import com.example.model.PlatformMode
import com.example.model.VeltoPage
import com.example.network.NetworkSpeedTestEngine
import com.example.vpn.VpnManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read app name from context`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val appName = app.getString(R.string.app_name)
    assertEquals("Velto-Browser", appName)
  }

  @Test
  fun `browser defaults exclude dummy tabs and include youtube adblock in online store`() {
    assertEquals(6, BrowserRepository.defaultSpeedDial().size)
    assertEquals(6, BrowserRepository.defaultBuiltInExtensions().size)
    assertTrue(
      BrowserRepository.defaultBuiltInExtensions().any {
        it.scriptKey == "fake_fill"
      }
    )
    assertTrue(
      OnlineExtensionCatalog.defaultCatalog.any {
        it.scriptKey == "youtube_total_adblock"
      }
    )

    val engineState = BrowserEngineState()
    assertEquals(1, engineState.tabCount)
    assertTrue(engineState.isStartPage)
    assertFalse(engineState.isTabsPage)
    assertEquals("velto://start", engineState.activeTab.url)
  }

  @Test
  fun `home and refresh work reliably across tabs and incognito`() {
    val engineState = BrowserEngineState()
    engineState.createNewTab(url = "velto://incognito", isIncognito = true)
    assertEquals("velto://incognito", engineState.activeTab.url)
    assertTrue(engineState.isCurrentTabIncognito)

    engineState.goHome(httpsOnlyEnabled = true)
    assertEquals("velto://start", engineState.activeTab.url)
    assertTrue(engineState.isStartPage)

    var internalRefreshed = false
    engineState.reloadCurrentTab { internalRefreshed = true }
    assertTrue(internalRefreshed)
  }

  @Test
  fun `browser engine state saver preserves tabs active tab and navigation stack`() {
    val engineState = BrowserEngineState()
    engineState.updatePlatformMode(PlatformMode.DESKTOP_UI)
    engineState.navigateToUrl("https://kotlinlang.org", "Kotlin")
    engineState.createNewTab(url = "velto://incognito", isIncognito = true)

    val savedBundle: Bundle = with(BrowserEngineState.Saver) {
      SaverScope { true }.save(engineState)
    } ?: error("Saved bundle should not be null")

    val restored = BrowserEngineState.Saver.restore(savedBundle)
    assertNotNull(restored)
    restored!!
    assertEquals(PlatformMode.DESKTOP_UI, restored.platformMode)
    assertEquals(2, restored.tabCount)
    assertTrue(restored.activeTab.isIncognito)
    assertEquals("velto://incognito", restored.activeTab.url)

    restored.selectTab(restored.tabs.first().id)
    assertFalse(restored.activeTab.isIncognito)
    assertEquals("https://kotlinlang.org", restored.activeTab.url)
    assertTrue(restored.canGoBack)
    assertFalse(restored.canGoForward)
    assertEquals(listOf("velto://start"), restored.activeTab.backStack)
  }

  @Test
  fun `github release version comparison detects newer build and semver tags`() {
    assertTrue(
      LocalApkUpdater.isRemoteVersionNewer(
        remoteTag = "v1.1.14",
        currentVersionName = "1.1.0",
        currentVersionCode = 2
      )
    )
    assertFalse(
      LocalApkUpdater.isRemoteVersionNewer(
        remoteTag = "v1.1.2",
        currentVersionName = "1.1.2",
        currentVersionCode = 2
      )
    )
    assertTrue(
      LocalApkUpdater.isRemoteVersionNewer(
        remoteTag = "v1.2.0",
        currentVersionName = "1.1.99",
        currentVersionCode = 99
      )
    )
  }

  @Test
  fun `vpn country list and internal routes resolve properly`() {
    assertTrue(VpnManager.availableCountries.size >= 10)
    assertEquals(VeltoPage.Vpn, VeltoPage.fromUrl("velto://vpn"))
    assertEquals(VeltoPage.SpeedTest, VeltoPage.fromUrl("velto://speedtest"))
    assertEquals(VeltoPage.Auth, VeltoPage.fromUrl("velto://auth"))

    val japan = VpnManager.availableCountries.first { it.code == "JP" }
    VpnManager.selectCountry(japan)
    assertEquals("JP", VpnManager.state.value.selectedCountry.code)
  }

  @Test
  fun `network speed test formatting and quality classification work cleanly`() {
    assertEquals("—", NetworkSpeedTestEngine.formatMbps(null))
    assertEquals("142", NetworkSpeedTestEngine.formatMbps(142.4))
    assertEquals("48.6", NetworkSpeedTestEngine.formatMbps(48.62))
    assertEquals("4.25", NetworkSpeedTestEngine.formatMbps(4.25))
    assertTrue(NetworkSpeedTestEngine.qualityLabel(150.0, 18).contains("Ultra Fast"))
  }

  @Test
  fun `fast download engine formats speeds and computes chunk ranges cleanly`() {
    assertEquals("", com.example.browser.FastDownloadEngine.formatSpeed(0L))
    assertEquals("512 KB/s", com.example.browser.FastDownloadEngine.formatSpeed(512L * 1024L))
    assertEquals("4.5 MB/s", com.example.browser.FastDownloadEngine.formatSpeed((4.5 * 1024 * 1024).toLong()))

    assertEquals(12_345_678L, com.example.browser.FastDownloadEngine.parseContentRangeTotal("bytes 0-0/12345678"))
    val ranges = com.example.browser.FastDownloadEngine.computeChunkRanges(1001L, 4)
    assertEquals(4, ranges.size)
    assertEquals(0L, ranges.first().start)
    assertEquals(1000L, ranges.last().end)
    assertEquals(1001L, ranges.sumOf { it.expectedSize })
  }

  @Test
  fun `in app file reader classifies common download types cleanly`() {
    assertEquals(
      com.example.browser.InAppFileKind.APK,
      com.example.browser.InAppFileReader.classifyFileKind("Velto-Browser-v1.1.19.apk")
    )
    assertEquals(
      com.example.browser.InAppFileKind.PDF,
      com.example.browser.InAppFileReader.classifyFileKind("invoice.pdf")
    )
    assertEquals(
      com.example.browser.InAppFileKind.IMAGE,
      com.example.browser.InAppFileReader.classifyFileKind("photo.webp")
    )
    assertEquals(
      com.example.browser.InAppFileKind.VIDEO,
      com.example.browser.InAppFileReader.classifyFileKind("clip.mp4")
    )
    assertEquals(
      com.example.browser.InAppFileKind.AUDIO,
      com.example.browser.InAppFileReader.classifyFileKind("track.mp3")
    )
    assertEquals(
      com.example.browser.InAppFileKind.TEXT,
      com.example.browser.InAppFileReader.classifyFileKind("config.json")
    )
    assertEquals(
      com.example.browser.InAppFileKind.ARCHIVE,
      com.example.browser.InAppFileReader.classifyFileKind("bundle.zip")
    )
  }

  @Test
  fun `password vault store generates strong passwords imports chrome csv and matches domains`() {
    val generated = com.example.data.PasswordVaultStore.generateStrongPassword(length = 16)
    assertEquals(16, generated.length)
    assertEquals("Strong", com.example.data.PasswordVaultStore.passwordStrengthLabel(generated))
    assertEquals("Weak", com.example.data.PasswordVaultStore.passwordStrengthLabel("1234"))

    val csv = """
      name,url,username,password,note
      GitHub,https://github.com/login,octocat,S3cur3#Pass2026!,Work account
      Google,https://accounts.google.com,user@gmail.com,AnotherStrong!1,Personal
    """.trimIndent()
    val parsed = com.example.data.PasswordVaultStore.parseChromePasswordsCsv(csv)
    assertEquals(2, parsed.size)
    assertEquals("octocat", parsed[0].username)

    val exported = com.example.data.PasswordVaultStore.exportChromePasswordsCsv(parsed)
    assertTrue(exported.contains("name,url,username,password,note"))
    assertTrue(exported.contains("https://github.com/login"))

    val matches = com.example.data.PasswordVaultStore.findMatchingCredentials(parsed, "https://gist.github.com/settings")
    assertEquals(1, matches.size)
    assertEquals("octocat", matches.first().username)
    assertEquals(VeltoPage.Passwords, VeltoPage.fromUrl("velto://passwords"))
  }

  @Test
  fun `chrome extension importer extracts chrome ids matches url patterns and parses userscripts`() {
    val idFromUrl = com.example.browser.ChromeExtensionImporter.extractChromeExtensionId(
      "https://chromewebstore.google.com/detail/dark-reader/eimadpbcbfnmbkopoojfekhnkhdbieeh"
    )
    assertEquals("eimadpbcbfnmbkopoojfekhnkhdbieeh", idFromUrl)

    assertTrue(
      com.example.browser.ChromeExtensionImporter.matchesUrlPattern(
        "https://www.youtube.com/watch?v=123",
        "*youtube.com*"
      )
    )
    assertFalse(
      com.example.browser.ChromeExtensionImporter.matchesUrlPattern(
        "https://github.com",
        "*youtube.com*"
      )
    )

    val userScript = """
      // ==UserScript==
      // @name Smooth Dark Scroll
      // @version 1.4.0
      // @description Enhances dark mode scrolling
      // @match *://*.github.com/*
      // ==/UserScript==
      console.log('velto');
    """.trimIndent()
    val ext = com.example.browser.ChromeExtensionImporter.parseUserScriptExtension(userScript, "smooth.user.js")
    assertEquals("Smooth Dark Scroll", ext.name)
    assertEquals("1.4.0", ext.version)
    assertTrue(ext.urlPattern.contains("github.com"))
    assertTrue(ext.customJs.contains("console.log('velto')"))
  }

  @Test
  fun `reopen closed tab restores recently closed webpage tab`() {
    val engineState = BrowserEngineState()
    engineState.createNewTab(url = "https://github.com", isIncognito = false)
    val closingId = engineState.activeTab.id
    engineState.closeTab(closingId)
    assertTrue(engineState.canReopenClosedTab)
    assertTrue(engineState.reopenLastClosedTab())
    assertEquals("https://github.com", engineState.activeTab.url)
  }

  @Test
  fun `release notes cleaner outputs crisp whats new bullets and filters metadata`() {
    val raw = """
      ## Velto-Browser Automated Release (`v1.1.33`)
      - **Android APK (`com.aistudio.veltobrowser.k7m2px`):** `Velto-Browser.apk`
      - **Windows Desktop EXE:** `Velto-Browser-Windows.exe`
      - **APK Signing Key Match:** true
      - **SHA-256 Fingerprint:** `AB:CD:EF:12`
      ### What's New
      - **10x Turbo Downloader** with adaptive parallel streams
      - Fixed **Dark Mode** text contrast
    """.trimIndent()
    val cleaned = LocalApkUpdater.cleanWhatsNewNotes(raw)
    assertFalse(cleaned.contains("**"))
    assertFalse(cleaned.contains("Windows Desktop"))
    assertFalse(cleaned.contains("APK Signing Key"))
    assertFalse(cleaned.contains("SHA-256"))
    assertTrue(cleaned.contains("• 10x Turbo Downloader with adaptive parallel streams"))
    assertTrue(cleaned.contains("• Fixed Dark Mode text contrast"))
  }

  @Test
  fun `vpn countries include flags and multiple selectable IP nodes and fast downloader scales streams`() {
    val us = VpnManager.availableCountries.first { it.code == "US" }
    assertTrue(us.flagEmoji.isNotBlank())
    assertTrue(us.nodes.size >= 3)
    val ctx = ApplicationProvider.getApplicationContext<Application>()
    VpnManager.selectServerNode(ctx, us, us.nodes[1])
    assertEquals(us.nodes[1].id, VpnManager.state.value.selectedNodeId)
    assertEquals(us.nodes[1].ipLabel, VpnManager.state.value.selectedCountry.virtualIpLabel)

    assertEquals(12, com.example.browser.FastDownloadEngine.adaptiveChunkCount(25L * 1024L * 1024L))
    assertEquals(8, com.example.browser.FastDownloadEngine.adaptiveChunkCount(4L * 1024L * 1024L))
    assertEquals(6, com.example.browser.FastDownloadEngine.adaptiveChunkCount(1024L * 1024L))
  }

  @Test
  fun `download notification builder builds active pause resume and complete notifications`() {
    val ctx = ApplicationProvider.getApplicationContext<Application>()
    val activeItem = com.example.model.DownloadItem(
      id = "dl_notif_1",
      systemDownloadId = -1L,
      fileName = "VeltoUpdate.apk",
      url = "https://example.com/VeltoUpdate.apk",
      totalMb = 40f,
      downloadedMb = 12f,
      status = com.example.model.DownloadStatus.DOWNLOADING,
      fileType = "APK",
      speedLabel = "8.5 MB/s"
    )
    val activeNotif = com.example.browser.VeltoDownloadNotifications.buildActiveForegroundNotification(
      ctx,
      listOf(activeItem)
    )
    assertTrue(activeNotif.actions?.any { it.title == "Pause" } == true)

    com.example.browser.VeltoDownloadManager.ensureInitialized(ctx, "test_bg_user")
    assertEquals(
      com.example.browser.VeltoDownloadManager.mimeTypeForFileName("VeltoUpdate.apk"),
      "application/vnd.android.package-archive"
    )
    assertTrue(
      com.example.browser.VeltoDownloadNotifications.itemNotificationId("dl_a") !=
        com.example.browser.VeltoDownloadNotifications.itemNotificationId("dl_b")
    )
  }

  @Test
  fun `password vault stores encrypted payload without cleartext and enforces master pin`() {
    val ctx = ApplicationProvider.getApplicationContext<Application>()
    val scope = "test_vault_scope_v2"
    val entry = com.example.model.SavedPasswordItem(
      id = "pw_enc_1",
      siteName = "GitHub",
      siteUrl = "https://github.com/login",
      username = "velto_dev",
      password = "SuperSecret#VaultPassword99",
      notes = "CI release account",
      updatedAtLabel = "Dec 9, 2026"
    )

    assertTrue(com.example.data.PasswordVaultStore.savePasswords(ctx, scope, listOf(entry)))

    val prefs = ctx.getSharedPreferences("velto_vault_$scope", android.content.Context.MODE_PRIVATE)
    assertFalse(prefs.contains("vault_plain_fallback"))
    val storedCipher = prefs.getString("vault_cipher_v2", null)
    assertNotNull(storedCipher)
    assertFalse(storedCipher!!.contains("SuperSecret#VaultPassword99"))

    val restored = com.example.data.PasswordVaultStore.loadPasswords(ctx, scope)
    assertEquals(1, restored.size)
    assertEquals("SuperSecret#VaultPassword99", restored.first().password)
    assertEquals(1, com.example.data.PasswordVaultStore.savedEntryCount(ctx, scope))

    // Master Vault PIN lifecycle
    assertFalse(com.example.data.PasswordVaultStore.hasVaultPin(ctx, scope))
    assertFalse(com.example.data.PasswordVaultStore.setVaultPin(ctx, scope, "123"))
    assertTrue(com.example.data.PasswordVaultStore.setVaultPin(ctx, scope, "849201"))
    assertTrue(com.example.data.PasswordVaultStore.hasVaultPin(ctx, scope))
    assertFalse(com.example.data.PasswordVaultStore.verifyVaultPin(ctx, scope, "000000"))
    assertTrue(com.example.data.PasswordVaultStore.verifyVaultPin(ctx, scope, "849201"))
    assertFalse(com.example.data.PasswordVaultStore.removeVaultPin(ctx, scope, "wrong"))
    assertTrue(com.example.data.PasswordVaultStore.hasVaultPin(ctx, scope))
    assertTrue(com.example.data.PasswordVaultStore.removeVaultPin(ctx, scope, "849201"))
    assertFalse(com.example.data.PasswordVaultStore.hasVaultPin(ctx, scope))

    // System Lock preference persistence
    assertFalse(com.example.data.PasswordVaultStore.isSystemLockEnabled(ctx, scope))
    com.example.data.PasswordVaultStore.setSystemLockEnabled(ctx, scope, true)
    assertTrue(com.example.data.PasswordVaultStore.isSystemLockEnabled(ctx, scope))
    com.example.data.PasswordVaultStore.setSystemLockEnabled(ctx, scope, false)
    assertFalse(com.example.data.PasswordVaultStore.isSystemLockEnabled(ctx, scope))
  }

  @Test
  fun `rich history resolves date groups and glass gradient theme exists`() {
    val fixedNow = java.util.Calendar.getInstance().apply {
      set(2026, java.util.Calendar.DECEMBER, 10, 15, 30, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis
    val todayMorning = fixedNow - (3L * 3_600_000L)
    val yesterday = fixedNow - 86_400_000L
    val threeDaysAgo = fixedNow - (3L * 86_400_000L)
    val twentyDaysAgo = fixedNow - (20L * 86_400_000L)

    assertEquals(
      com.example.model.HistoryGroup.TODAY,
      com.example.model.resolveHistoryGroup(todayMorning, fixedNow)
    )
    assertEquals(
      com.example.model.HistoryGroup.YESTERDAY,
      com.example.model.resolveHistoryGroup(yesterday, fixedNow)
    )
    assertEquals(
      com.example.model.HistoryGroup.THIS_WEEK,
      com.example.model.resolveHistoryGroup(threeDaysAgo, fixedNow)
    )
    assertEquals(
      com.example.model.HistoryGroup.OLDER,
      com.example.model.resolveHistoryGroup(twentyDaysAgo, fixedNow)
    )
    assertEquals(
      "github.com",
      com.example.model.extractHistoryDomain("https://www.github.com/velto")
    )
    assertEquals(
      "Glass Gradient",
      com.example.model.ThemeStyle.GLASS_GRADIENT.label
    )
  }

  @Test
  fun `app check error detector identifies invalid token and 403 errors cleanly`() {
    assertTrue(com.example.firebase.isAppCheckErrorMessage("Firebase App Check token is invalid."))
    assertTrue(com.example.firebase.isAppCheckErrorMessage("Unexpected HTTP 403 from Vertex AI"))
    assertFalse(com.example.firebase.isAppCheckErrorMessage("Unable to resolve host"))
    assertFalse(com.example.firebase.isAppCheckErrorMessage(null))
  }

  @Test
  fun `multi account switching isolates passwords vault pin lock and shield counts per uid`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val vm = com.example.viewmodel.BrowserViewModel(app)

    // Account Alpha saves a password and enables a Master PIN
    vm.attachCloudSession(
      firestore = null,
      userId = "uid_alpha_iso",
      displayName = "Alpha User",
      email = "alpha@example.com",
      isSignedIn = true
    )
    vm.addOrUpdatePassword(
      id = null,
      siteName = "AlphaPortal",
      siteUrl = "https://alpha.example.com",
      username = "alpha@example.com",
      password = "Alpha#Password99",
      notes = "alpha"
    )
    assertTrue(vm.setVaultPin("112233"))
    assertEquals(1, vm.uiState.value.savedPasswords.size)

    // Switch to Account Beta: must NOT inherit Alpha's passwords or PIN lock
    vm.attachCloudSession(
      firestore = null,
      userId = "uid_beta_iso",
      displayName = "Beta User",
      email = "beta@example.com",
      isSignedIn = true
    )
    assertEquals("uid_beta_iso", vm.uiState.value.userId)
    assertFalse(vm.uiState.value.isVaultPinEnabled)
    assertTrue(vm.uiState.value.isVaultUnlocked)
    assertEquals(0, vm.uiState.value.savedPasswords.size)
    assertEquals(0, vm.uiState.value.vaultEntryCount)

    vm.addOrUpdatePassword(
      id = null,
      siteName = "BetaPortal",
      siteUrl = "https://beta.example.com",
      username = "beta@example.com",
      password = "Beta#Password77",
      notes = "beta"
    )
    assertEquals(1, vm.uiState.value.savedPasswords.size)
    assertEquals("beta@example.com", vm.uiState.value.savedPasswords.first().username)

    // Switch to Local Device: must NOT inherit Alpha or Beta credentials
    vm.attachCloudSession(
      firestore = null,
      userId = "local_device",
      displayName = "Velto User",
      email = "Local Mode (Sign in to sync)",
      isSignedIn = false
    )
    assertEquals(0, vm.uiState.value.savedPasswords.size)
    assertFalse(vm.uiState.value.isVaultPinEnabled)

    // Switch back to Account Alpha: vault starts locked, unlock reveals only Alpha's password
    vm.attachCloudSession(
      firestore = null,
      userId = "uid_alpha_iso",
      displayName = "Alpha User",
      email = "alpha@example.com",
      isSignedIn = true
    )
    assertTrue(vm.uiState.value.isVaultPinEnabled)
    assertFalse(vm.uiState.value.isVaultUnlocked)
    assertEquals(0, vm.uiState.value.savedPasswords.size)

    assertTrue(vm.unlockVault("112233"))
    assertTrue(vm.uiState.value.isVaultUnlocked)
    assertEquals(1, vm.uiState.value.savedPasswords.size)
    assertEquals("alpha@example.com", vm.uiState.value.savedPasswords.first().username)
  }

  @Test
  fun `qr and barcode classifier distinguishes URLs domains and product barcodes`() {
    val qrUrl = com.example.ui.components.classifyScannedBarcode(
      "https://github.com/velto-browser",
      com.google.mlkit.vision.barcode.common.Barcode.FORMAT_QR_CODE
    )
    assertTrue(qrUrl.isNavigableUrl)
    assertEquals("QR Link", qrUrl.formatLabel)
    assertEquals("https://github.com/velto-browser", qrUrl.targetInput)

    val bareDomain = com.example.ui.components.classifyScannedBarcode(
      "kotlinlang.org/docs",
      com.google.mlkit.vision.barcode.common.Barcode.FORMAT_QR_CODE
    )
    assertTrue(bareDomain.isNavigableUrl)
    assertEquals("https://kotlinlang.org/docs", bareDomain.targetInput)

    val ean13 = com.example.ui.components.classifyScannedBarcode(
      "8901030865239",
      com.google.mlkit.vision.barcode.common.Barcode.FORMAT_EAN_13
    )
    assertFalse(ean13.isNavigableUrl)
    assertEquals("EAN-13 Barcode", ean13.formatLabel)
    assertEquals("8901030865239", ean13.targetInput)

    val code128 = com.example.ui.components.classifyScannedBarcode(
      "VELTO-PASS-2026",
      com.google.mlkit.vision.barcode.common.Barcode.FORMAT_CODE_128
    )
    assertFalse(code128.isNavigableUrl)
    assertEquals("Code 128 Barcode", code128.formatLabel)
  }

  @Test
  fun `encrypted json backup round-trip preserves bookmarks history and passwords and rejects wrong passphrase`() {
    val bookmarks = listOf(
      com.example.model.BookmarkItem(
        id = "bm_1",
        title = "Android Developers",
        url = "https://developer.android.com",
        folder = "Development",
        createdAt = "Dec 13"
      )
    )
    val history = listOf(
      com.example.model.HistoryItem(
        id = "h_1",
        title = "Kotlin Docs",
        url = "https://kotlinlang.org/docs/home.html",
        timeLabel = "10:15 AM",
        group = com.example.model.HistoryGroup.TODAY,
        visitedAtMs = 1_765_600_000_000L,
        domain = "kotlinlang.org"
      )
    )
    val passwords = listOf(
      com.example.model.SavedPasswordItem(
        id = "pw_1",
        siteName = "GitHub",
        siteUrl = "https://github.com/login",
        username = "dev@velto.app",
        password = "Velto#SuperSecret99",
        notes = "2FA enabled",
        updatedAtLabel = "Dec 13, 2026"
      )
    )

    val encryptedJson = com.example.data.VeltoBackupManager.exportEncryptedBackupJson(
      passphrase = "VeltoBackup#Pass2026",
      accountEmail = "dev@velto.app",
      bookmarks = bookmarks,
      history = history,
      passwords = passwords
    )

    val envelope = org.json.JSONObject(encryptedJson)
    assertEquals("velto-encrypted-backup", envelope.getString("format"))
    assertEquals(1, envelope.getInt("version"))
    assertEquals("PBKDF2WithHmacSHA256", envelope.getString("kdf"))
    assertEquals(120_000, envelope.getInt("iterations"))
    assertEquals("AES-256-GCM", envelope.getString("cipher"))
    assertFalse(encryptedJson.contains("Velto#SuperSecret99"))
    assertFalse(encryptedJson.contains("developer.android.com"))

    val decrypted = com.example.data.VeltoBackupManager.decryptEncryptedBackupJson(
      encryptedJson,
      "VeltoBackup#Pass2026"
    )
    assertEquals("dev@velto.app", decrypted.accountEmail)
    assertEquals(1, decrypted.bookmarks.size)
    assertEquals("https://developer.android.com", decrypted.bookmarks.first().url)
    assertEquals(1, decrypted.history.size)
    assertEquals("kotlinlang.org", decrypted.history.first().domain)
    assertEquals(1, decrypted.passwords.size)
    assertEquals("Velto#SuperSecret99", decrypted.passwords.first().password)

    val partialJson = com.example.data.VeltoBackupManager.exportEncryptedBackupJson(
      passphrase = "VeltoBackup#Pass2026",
      accountEmail = "dev@velto.app",
      bookmarks = bookmarks,
      history = history,
      passwords = passwords,
      includeBookmarks = true,
      includeHistory = false,
      includePasswords = false
    )
    val partialDecrypted = com.example.data.VeltoBackupManager.decryptEncryptedBackupJson(
      partialJson,
      "VeltoBackup#Pass2026"
    )
    assertEquals(1, partialDecrypted.bookmarks.size)
    assertEquals(0, partialDecrypted.history.size)
    assertEquals(0, partialDecrypted.passwords.size)

    var wrongPassFailed = false
    try {
      com.example.data.VeltoBackupManager.decryptEncryptedBackupJson(
        encryptedJson,
        "WrongPassphrase123"
      )
    } catch (_: Exception) {
      wrongPassFailed = true
    }
    assertTrue(wrongPassFailed)
  }

  @Test
  fun `viewmodel backup export gates locked passwords while allowing bookmarks and history`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val vm = com.example.viewmodel.BrowserViewModel(app)
    vm.attachCloudSession(
      firestore = null,
      userId = "uid_backup_test",
      displayName = "Backup Tester",
      email = "backup@example.com",
      isSignedIn = true
    )
    vm.addBookmark("Velto Docs", "https://velto.dev/docs", "Bookmarks Bar")
    vm.addOrUpdatePassword(
      id = null,
      siteName = "Velto Cloud",
      siteUrl = "https://velto.dev",
      username = "backup@example.com",
      password = "Cloud#Password42",
      notes = ""
    )
    assertTrue(vm.setVaultPin("2468"))
    vm.lockVault()
    assertFalse(vm.uiState.value.isVaultUnlocked)

    val blockedResult = vm.buildEncryptedBackupJson(
      passphrase = "MyBackupKey!2026",
      includeBookmarks = true,
      includeHistory = true,
      includePasswords = true
    )
    assertTrue(blockedResult.isFailure)

    val bmOnlyResult = vm.buildEncryptedBackupJson(
      passphrase = "MyBackupKey!2026",
      includeBookmarks = true,
      includeHistory = true,
      includePasswords = false
    )
    assertTrue(bmOnlyResult.isSuccess)
    val decrypted = com.example.data.VeltoBackupManager.decryptEncryptedBackupJson(
      bmOnlyResult.getOrThrow(),
      "MyBackupKey!2026"
    )
    assertTrue(decrypted.bookmarks.any { it.url == "https://velto.dev/docs" })
    assertEquals(0, decrypted.passwords.size)
  }
}
