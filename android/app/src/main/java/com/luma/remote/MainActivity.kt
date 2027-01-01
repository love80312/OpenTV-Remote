package com.luma.remote

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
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

    /**
     * Choose Traditional Chinese only for a fresh install with no saved app-language choice.
     * Respect an existing AppCompat/system per-app language and every later user selection.
     * onPostCreate is used because AppCompat requires setApplicationLocales after onCreate.
     */
    override fun onPostCreate(savedInstanceState: Bundle?) {
        super.onPostCreate(savedInstanceState)
        initializeDefaultAppLanguage()
    }

    private fun initializeDefaultAppLanguage() {
        val preferences = getSharedPreferences("ui", MODE_PRIVATE)
        if (preferences.getBoolean("language-configured", false)) return

        val currentLocales = AppCompatDelegate.getApplicationLocales()
        preferences.edit().putBoolean("language-configured", true).apply()
        if (currentLocales.isEmpty) {
            AppCompatDelegate.setApplicationLocales(
                LocaleListCompat.forLanguageTags("zh-TW")
            )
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

    // OpenTVApp keeps its original toolbar on Welcome and Devices. The compact remote hides
    // that toolbar, so expose a clearly labelled language button in the same Activity shell.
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
                    TextButton(onClick = { languageDialog = true }) {
                        Icon(
                            imageVector = Icons.Outlined.Language,
                            contentDescription = null
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.ui_language))
                    }
                }
            }

            // weight() is provided by ColumnScope; do not import the internal top-level symbol.
            Box(Modifier.fillMaxWidth().weight(1f)) {
                OpenTVApp(vm)
            }
        }

        if (languageDialog) {
            LanguageDialog { languageDialog = false }
        }
    }
}
