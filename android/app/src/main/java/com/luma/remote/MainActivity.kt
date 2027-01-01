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
        initializeDefaultLanguage()
        model=ViewModelProvider(this)[RemoteViewModel::class.java]
        setContent { OpenTVApp(model) }
    }

    /** First install defaults to Traditional Chinese; a language chosen in Settings is preserved. */
    private fun initializeDefaultLanguage() {
        val preferences=getSharedPreferences("ui",MODE_PRIVATE)
        if(preferences.getBoolean("language-initialized",false))return

        // Before this marker existed, a non-empty AppCompat locale was already an
        // explicit user choice. Preserve it instead of unexpectedly resetting it.
        val hasExistingLocale=!AppCompatDelegate.getApplicationLocales().isEmpty
        val userSelected=preferences.getBoolean("language-user-selected",false) || hasExistingLocale
        preferences.edit()
            .putBoolean("language-user-selected",userSelected)
            .putBoolean("language-initialized",true)
            .commit()

        if(!userSelected) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("zh-TW"))
        }
    }

    override fun onStart() { super.onStart(); if(::model.isInitialized)model.resume() }
    override fun onStop() { if(::model.isInitialized)model.pause(); super.onStop() }
}
