package com.luma.remote.ui.remote.controls

import androidx.compose.runtime.Composable
import com.luma.remote.RemoteViewModel

/** Compatibility wrapper; keep one implementation of the voice control and its lifecycle. */
@Composable
internal fun VoiceRemoteButton(vm: RemoteViewModel) {
    com.luma.remote.ui.remote.VoiceRemoteButton(vm)
}
