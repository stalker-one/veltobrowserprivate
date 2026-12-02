package com.example

import android.app.Application
import android.os.Bundle
import androidx.compose.runtime.saveable.SaverScope
import androidx.test.core.app.ApplicationProvider
import com.example.browser.BrowserEngineState
import com.example.model.PlatformMode
import com.example.viewmodel.BrowserViewModel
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
  fun `browser initializes cleanly without dummy tabs or records`() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val viewModel = BrowserViewModel(app)
    val state = viewModel.uiState.value

    assertTrue(state.bookmarks.isEmpty())
    assertTrue(state.history.isEmpty())
    assertTrue(state.downloads.isEmpty())
    assertEquals(5, state.extensions.size)

    val engineState = BrowserEngineState()
    assertEquals(1, engineState.tabs.size)
    assertEquals("velto://start", engineState.activeTab.url)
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
    assertEquals(2, restored.tabs.size)
    assertTrue(restored.activeTab.isIncognito)
    assertEquals("velto://incognito", restored.activeTab.url)

    restored.selectTab(restored.tabs.first().id)
    assertFalse(restored.activeTab.isIncognito)
    assertEquals("https://kotlinlang.org", restored.activeTab.url)
    assertTrue(restored.canCurrentTabGoBack())
    assertEquals(listOf("velto://start"), restored.activeTab.backStack)
  }
}
