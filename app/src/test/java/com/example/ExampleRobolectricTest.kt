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
    assertEquals(5, BrowserRepository.defaultBuiltInExtensions().size)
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
}
