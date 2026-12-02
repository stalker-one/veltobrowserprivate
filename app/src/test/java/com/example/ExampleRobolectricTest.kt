package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.viewmodel.BrowserViewModel
import org.junit.Assert.assertEquals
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

    assertEquals(1, state.tabs.size)
    assertEquals("velto://start", state.activeTab.url)
    assertTrue(state.bookmarks.isEmpty())
    assertTrue(state.history.isEmpty())
    assertTrue(state.downloads.isEmpty())
    assertEquals(5, state.extensions.size)
  }
}
