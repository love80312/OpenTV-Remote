package com.luma.remote.ui.remote.controls

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luma.remote.R
import com.luma.remote.RemoteViewModel

/** The mic is requested only after the user activates the voice control. */
@Composable internal fun VoiceRemoteButton(vm:RemoteViewModel) {
    val context=LocalContext.current
    val active by vm.voiceActive.collectAsStateWithLifecycle()

    fun requestVoiceStart() {
        Toast.makeText(context,R.string.ui_voice_starting,Toast.LENGTH_SHORT).show()
        vm.startVoice()
    }

    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if(granted)requestVoiceStart()
        else Toast.makeText(context,R.string.ui_voice_permission_denied,Toast.LENGTH_LONG).show()
    }
    DisposableEffect(vm) { onDispose { vm.stopVoice() } }
    FilledTonalIconButton(
        onClick={
            if(active) vm.stopVoice()
            else if(ContextCompat.checkSelfPermission(context,Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED)requestVoiceStart()
            else permission.launch(Manifest.permission.RECORD_AUDIO)
        },
        modifier=Modifier.semantics { contentDescription=context.getString(if(active)R.string.ui_stop_voice else R.string.ui_voice) }
    ) {
        Icon(if(active)Icons.Outlined.Stop else Icons.Outlined.Mic,contentDescription=null)
    }
}
