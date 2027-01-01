package com.luma.remote

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.luma.remote.ui.LanguageDialog
import com.luma.remote.ui.OpenTVApp
import com.luma.remote.ui.OpenTVTheme

class MainActivity : AppCompatActivity() {
    private lateinit var model: RemoteViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        model = ViewModelProvider(this)[RemoteViewModel::class.java]
        setContent {
            ActivityContent(model)
        }
    }

    override fun onStart() {
        super.onStart()
        if (::model.isInitialized) model.resume()
    }

    override fun onStop() {
        // AppCompat recreates the Activity when the app language changes. A configuration
        // recreation must not tear down the retained ViewModel's TV connection.
        if (::model.isInitialized && !isChangingConfigurations) model.pause()
        super.onStop()
    }
}

@Composable
private fun ActivityContent(vm: RemoteViewModel) {
    val accentHex by vm.accentHex.collectAsStateWithLifecycle()
    val welcomed by vm.welcomed.collectAsStateWithLifecycle()
    val page by vm.page.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    var languageDialog by rememberSaveable { mutableStateOf(false) }

    // The main app intentionally hides its full toolbar on the compact remote screen.
    // Keep one accessible language entry there, including while pairing or reconnecting.
    val showCompactLanguageEntry = welcomed && page == 0 && selected != null

    OpenTVTheme(accentHex) {
        Column(Modifier.fillMaxSize()) {
            if (showCompactLanguageEntry) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { languageDialog = true }) {
                        Icon(
                            imageVector = Icons.Outlined.Language,
                            contentDescription = stringResource(R.string.ui_language)
                        )
                    }
                }
            }
            // weight() is available from the ColumnScope receiver here; it must not be
            // imported as a top-level extension (that resolves to an internal declaration).
            Box(Modifier.fillMaxWidth().weight(1f)) {
                OpenTVApp(vm)
            }
        }

        if (languageDialog) {
            LanguageDialog { languageDialog = false }
        }
    }
}
