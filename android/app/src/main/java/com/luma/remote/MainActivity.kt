package com.luma.remote

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.activity.compose.setContent
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.ViewModelProvider
import com.luma.remote.ui.OpenTVApp

class MainActivity:AppCompatActivity() {
    private lateinit var model:RemoteViewModel

    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        applyFirstInstallLanguage()
        model=ViewModelProvider(this)[RemoteViewModel::class.java]
        setContent { OpenTVApp(model) }
    }

    /** Migrate installs affected by the previous first-run locale check to Traditional Chinese once. */
    private fun applyFirstInstallLanguage() {
        val preferences=getSharedPreferences("ui",MODE_PRIVATE)
        if(preferences.getBoolean(KEY_LANGUAGE_MIGRATION_V2,false))return

        // The previous implementation treated any existing AppCompat locale (including a
        // stale English locale restored by Android) as an explicit user choice. Use a new
        // migration key so that affected installs receive zh-TW once, then leave the picker
        // and Android's per-app language setting in control on subsequent launches.
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("zh-TW"))
        preferences.edit().putBoolean(KEY_LANGUAGE_MIGRATION_V2,true).apply()
    }

    override fun onStart() { super.onStart(); if(::model.isInitialized)model.resume() }
    override fun onStop() { if(::model.isInitialized)model.pause(); super.onStop() }

    private companion object {
        const val KEY_LANGUAGE_MIGRATION_V2="language-migration-zh-TW-v2"
    }
}
