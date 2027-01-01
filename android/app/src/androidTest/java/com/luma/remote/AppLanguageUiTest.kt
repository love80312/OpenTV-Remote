package com.luma.remote

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.luma.remote.protocol.Platform
import com.luma.remote.protocol.TvDevice
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppLanguageUiTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun defaultsToTraditionalChineseAndLanguagePickerWorksInWelcomeAndCompactRemote() {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            AppCompatDelegate.getApplicationLocales().toLanguageTags() == "zh-TW"
        }

        val viewModel = ViewModelProvider(composeRule.activity)[RemoteViewModel::class.java]
        composeRule.runOnIdle {
            viewModel.welcomed.value = false
            viewModel.page.value = 0
            viewModel.selected.value = null
        }

        // The language control must be discoverable on the first-run Welcome screen.
        composeRule.onNodeWithText("尋找我的電視").assertExists()
        composeRule.onNodeWithContentDescription("語言", useUnmergedTree = true)
            .assertExists()
            .performClick()
        composeRule.onNodeWithText("English", useUnmergedTree = true)
            .assertExists()
            .performClick()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            AppCompatDelegate.getApplicationLocales().toLanguageTags() == "en"
        }
        composeRule.onNodeWithText("Find my TV").assertExists()
        composeRule.onNodeWithContentDescription("Language", useUnmergedTree = true).assertExists()

        // Simulate the compact remote state without connecting to a physical TV.
        composeRule.runOnIdle {
            viewModel.welcomed.value = true
            viewModel.page.value = 0
            viewModel.selected.value = TvDevice(
                id = "language-ui-test",
                name = "UI test TV",
                host = "192.168.1.20",
                platform = Platform.ANDROID_TV
            )
        }
        composeRule.waitForIdle()

        // Compact mode must show a labelled button, not hide the only language entry in a menu.
        composeRule.onNodeWithText("Language", useUnmergedTree = true)
            .assertExists()
            .performClick()
        composeRule.onNodeWithText("正體中文", useUnmergedTree = true)
            .assertExists()
            .performClick()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            AppCompatDelegate.getApplicationLocales().toLanguageTags() == "zh-TW"
        }
        composeRule.onNodeWithText("語言", useUnmergedTree = true).assertExists()
        assertEquals("zh-TW", AppCompatDelegate.getApplicationLocales().toLanguageTags())
    }
}
