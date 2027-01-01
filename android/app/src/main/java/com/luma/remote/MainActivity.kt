package com.luma.remote

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.ViewModelProvider
import com.luma.remote.ui.OpenTVApp

class MainActivity : AppCompatActivity() {
    private lateinit var model: RemoteViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        model = ViewModelProvider(this)[RemoteViewModel::class.java]
        setContent { OpenTVApp(model) }
    }

    /** Apply the first-install locale after AppCompat has completed onCreate. */
    override fun onPostCreate(savedInstanceState: Bundle?) {
        super.onPostCreate(savedInstanceState)
        initializeDefaultLanguage()
    }

    /** First install defaults to Traditional Chinese; an existing language choice is preserved. */
    private fun initializeDefaultLanguage() {
        val preferences = getSharedPreferences("ui", MODE_PRIVATE)
        if (preferences.getBoolean("language-initialized", false)) return

        // A non-empty AppCompat locale predates this marker and represents an existing choice.
        val hasExistingLocale = !AppCompatDelegate.getApplicationLocales().isEmpty
        val userSelected = preferences.getBoolean("language-user-selected", false) || hasExistingLocale
        preferences.edit()
            .putBoolean("language-user-selected", userSelected)
            .putBoolean("language-initialized", true)
            .commit()

        if (!userSelected) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("zh-TW"))
        }
    }

    override fun onStart() {
        super.onStart()
        if (::model.isInitialized) model.resume()
    }

    override fun onStop() {
        // Locale changes recreate the Activity. Keep the ViewModel's active TV session alive.
        if (::model.isInitialized && !isChangingConfigurations) model.pause()
        super.onStop()
    }
}
