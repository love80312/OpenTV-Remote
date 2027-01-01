package com.luma.remote.ui.remote

import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luma.remote.R
import com.luma.remote.RemoteViewModel

@Composable
internal fun VoiceRemoteButton(vm: RemoteViewModel) {
    val context = LocalContext.current
    val busy by vm.voiceBusy.collectAsStateWithLifecycle()

    // Leaving the remote screen must stop recording and release AudioRecord.
    DisposableEffect(vm) {
        onDispose { vm.stopVoice() }
    }

    val permission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) vm.startVoice()
        else vm.notice.value = context.getString(R.string.status_voice_permission_denied)
    }

    val label = context.getString(if (busy) R.string.ui_voice_stop else R.string.ui_voice)
    IconButton(
        onClick = {
            if (busy) {
                vm.stopVoice()
            } else if (
                ContextCompat.checkSelfPermission(
                    context,
                    android.Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
            ) {
                vm.startVoice()
            } else {
                permission.launch(android.Manifest.permission.RECORD_AUDIO)
            }
        },
        modifier = Modifier.semantics { contentDescription = label }
    ) {
        Icon(
            imageVector = if (busy) Icons.Outlined.MicOff else Icons.Outlined.Mic,
            contentDescription = label
        )
    }
}
