package com.luma.remote.ui.remote.controls

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.luma.remote.protocol.AndroidTvProtocol
import com.luma.remote.protocol.Command
import com.luma.remote.protocol.KeyDirection
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PowerPressGestureUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test fun powerTapSendsOnlyOneShortKey() {
        val messages = mutableListOf<ByteArray>()
        composeRule.setContent {
            Box(
                Modifier
                    .size(120.dp)
                    .testTag("power-key")
                    .pressHoldGesture(
                        onTap = { messages += AndroidTvProtocol.key(Command.POWER, KeyDirection.SHORT) },
                        onLongPress = { messages += AndroidTvProtocol.key(Command.POWER, KeyDirection.DOWN) },
                        onLongPressEnd = { messages += AndroidTvProtocol.key(Command.POWER, KeyDirection.UP) }
                    )
            )
        }

        composeRule.onNodeWithTag("power-key").performTouchInput { click() }
        composeRule.runOnIdle {
            assertEquals(1, messages.size)
            assertArrayEquals(
                AndroidTvProtocol.key(Command.POWER, KeyDirection.SHORT),
                messages.single()
            )
        }
    }

    @Test fun powerLongPressSendsDownThenUpWithoutShortKey() {
        val messages = mutableListOf<ByteArray>()
        composeRule.setContent {
            Box(
                Modifier
                    .size(120.dp)
                    .testTag("power-key")
                    .pressHoldGesture(
                        onTap = { messages += AndroidTvProtocol.key(Command.POWER, KeyDirection.SHORT) },
                        onLongPress = { messages += AndroidTvProtocol.key(Command.POWER, KeyDirection.DOWN) },
                        onLongPressEnd = { messages += AndroidTvProtocol.key(Command.POWER, KeyDirection.UP) }
                    )
            )
        }

        composeRule.onNodeWithTag("power-key").performTouchInput { longClick() }
        composeRule.runOnIdle {
            assertEquals(2, messages.size)
            assertArrayEquals(
                AndroidTvProtocol.key(Command.POWER, KeyDirection.DOWN),
                messages[0]
            )
            assertArrayEquals(
                AndroidTvProtocol.key(Command.POWER, KeyDirection.UP),
                messages[1]
            )
        }
    }
}
