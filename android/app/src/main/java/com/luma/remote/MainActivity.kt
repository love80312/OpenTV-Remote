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

    /** Use Traditional Chinese on first launch unless the user/system already selected an app locale. */
    private fun applyFirstInstallLanguage() {
        val preferences=getSharedPreferences("ui",MODE_PRIVATE)
        if(preferences.getBoolean(KEY_LANGUAGE_CONFIGURED,false))return

        if(AppCompatDelegate.getApplicationLocales().isEmpty) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("zh-TW"))
        }
        preferences.edit().putBoolean(KEY_LANGUAGE_CONFIGURED,true).apply()
    }

    override fun onStart() { super.onStart(); if(::model.isInitialized)model.resume() }
    override fun onStop() { if(::model.isInitialized)model.pause(); super.onStop() }

    private companion object {
        const val KEY_LANGUAGE_CONFIGURED="language-configured"
    }
}
