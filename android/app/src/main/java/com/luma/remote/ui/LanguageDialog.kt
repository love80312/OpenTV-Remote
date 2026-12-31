package com.luma.remote.ui

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import com.luma.remote.R

@Composable internal fun LanguageDialog(dismiss:()->Unit) {
    val context=LocalContext.current
    val strings=context.resources
    val currentLocale=AppCompatDelegate.getApplicationLocales()[0]
    val selected=when {
        currentLocale==null -> ""
        currentLocale.language=="zh" -> "zh-TW"
        else -> currentLocale.language
    }
    AlertDialog(containerColor=Panel,onDismissRequest=dismiss,
        title={Text(strings.getString(R.string.ui_language))},
        text={Column {
            listOf(
                "" to strings.getString(R.string.ui_language_system),
                "en" to "English",
                "ru" to "Русский",
                "zh-TW" to "正體中文"
            ).forEach { (code,title) ->
                fun choose() {
                    // Remember an explicit choice, including "system default", so first-run
                    // initialization does not overwrite the user's preference on a later launch.
                    context.getSharedPreferences("ui",0).edit().putBoolean("language-configured",true).apply()
                    dismiss()
                    AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(code))
                }
                Row(Modifier.fillMaxWidth().heightIn(min=56.dp).clickable(role=Role.RadioButton,onClick=::choose),verticalAlignment=Alignment.CenterVertically) {
                    RadioButton(selected=selected==code,onClick=null)
                    Spacer(Modifier.width(12.dp));Text(title)
                }
            }
        }},confirmButton={TextButton(onClick=dismiss) {Text(strings.getString(R.string.ui_done))}})
}
