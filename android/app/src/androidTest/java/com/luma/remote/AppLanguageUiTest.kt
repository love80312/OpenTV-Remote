package com.luma.remote

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.luma.remote.protocol.Capabilities
import com.luma.remote.protocol.Command
import com.luma.remote.protocol.Phase
import com.luma.remote.protocol.Platform
import com.luma.remote.protocol.RemoteState
import com.luma.remote.protocol.TvDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        composeRule.waitForIdle()

        val viewModel = ViewModelProvider(composeRule.activity)[RemoteViewModel::class.java]
        composeRule.runOnIdle {
            viewModel.welcomed.value = false
            viewModel.page.value = 0
            viewModel.selected.value = null
        }

        // First-run Welcome must not start network discovery before the user taps the button.
        assertFalse("Welcome must not start TV discovery automatically", viewModel.discovery.scanning.value)

        // The language control is available on the first-run Welcome screen.
        composeRule.onNodeWithText("尋找我的電視").assertExists()
        composeRule.onNodeWithContentDescription("語言")
            .assertExists()
            .performClick()
        composeRule.onNodeWithText("English")
            .assertExists()
            .performClick()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            AppCompatDelegate.getApplicationLocales().toLanguageTags() == "en"
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Find my TV").assertExists()
        composeRule.onNodeWithContentDescription("Language").assertExists()

        // Simulate a connected compact remote. Its language entry is in the original
        // top-right overflow menu, so test that real interaction instead of looking
        // for a standalone button that the production UI does not display.
        composeRule.runOnIdle {
            viewModel.welcomed.value = true
            viewModel.page.value = 0
            viewModel.selected.value = TvDevice(
                id = "language-ui-test",
                name = "UI test TV",
                host = "192.168.1.20",
                platform = Platform.ANDROID_TV
            )
            viewModel.remote.value = RemoteState(
                phase = Phase.READY,
                capabilities = Capabilities(
                    commands = setOf(
                        Command.UP,
                        Command.DOWN,
                        Command.LEFT,
                        Command.RIGHT,
                        Command.OK,
                        Command.POWER
                    )
                )
            )
        }
        composeRule.waitForIdle()

        // Voice input is hidden until the connected TV advertises VOICE capability.
        val voiceLabel = composeRule.activity.getString(R.string.ui_voice)
        composeRule.onNodeWithContentDescription(voiceLabel).assertDoesNotExist()
        composeRule.runOnIdle {
            viewModel.remote.value = viewModel.remote.value.copy(
                capabilities = viewModel.remote.value.capabilities.copy(voice = true)
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(voiceLabel).assertExists()
        // Showing the control alone must not request microphone permission.
        composeRule.runOnIdle {
            viewModel.remote.value = viewModel.remote.value.copy(
                capabilities = viewModel.remote.value.capabilities.copy(voice = false)
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription(voiceLabel).assertDoesNotExist()

        composeRule.onNodeWithContentDescription("Remote menu")
            .assertExists()
            .performClick()
        composeRule.onNodeWithText("Language")
            .assertExists()
            .performClick()
        composeRule.onNodeWithText("正體中文")
            .assertExists()
            .performClick()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            AppCompatDelegate.getApplicationLocales().toLanguageTags() == "zh-TW"
        }
        composeRule.waitForIdle()

        // The connection state should survive the locale-driven Activity recreation.
        assertEquals(Phase.READY, viewModel.remote.value.phase)
        composeRule.onNodeWithContentDescription("遙控器選單")
            .assertExists()
            .performClick()
        composeRule.onNodeWithText("語言").assertExists()
        assertEquals("zh-TW", AppCompatDelegate.getApplicationLocales().toLanguageTags())
    }
}
