package com.luma.remote.ui.remote.controls

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput

/** Shared pointer gesture contract for controls that distinguish a tap from a native hold. */
@Composable
fun Modifier.pressHoldGesture(
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onLongPressEnd: () -> Unit
): Modifier {
    val latestTap = rememberUpdatedState(onTap)
    val latestLongPress = rememberUpdatedState(onLongPress)
    val latestLongPressEnd = rememberUpdatedState(onLongPressEnd)

    return pointerInput(Unit) {
        var longPressActive = false
        detectTapGestures(
            onPress = {
                try {
                    tryAwaitRelease()
                } finally {
                    if (longPressActive) {
                        longPressActive = false
                        latestLongPressEnd.value()
                    }
                }
            },
            onLongPress = {
                longPressActive = true
                latestLongPress.value()
            },
            onTap = { latestTap.value() }
        )
    }
}
