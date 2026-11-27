package com.screen2sleep.ui

import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import com.screen2sleep.R

/**
 * The in-app language: follow the phone, or Turkish / English for this app only. Uses Android's per-app
 * language (13+), so the choice also shows in system settings and the screen redraws in the new language.
 * Older phones follow the phone's language and the row is hidden.
 */
enum class AppLanguage(
    val tag: String?,
    @StringRes val label: Int,
) {
    SYSTEM(null, R.string.lang_system),
    TURKISH("tr", R.string.lang_tr),
    ENGLISH("en", R.string.lang_en),
    ;

    companion object {
        val supported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

        fun current(context: Context): AppLanguage {
            if (!supported) return SYSTEM
            val first = manager(context).applicationLocales.takeIf { !it.isEmpty }?.get(0)?.language ?: return SYSTEM
            return entries.firstOrNull { it.tag == first } ?: SYSTEM
        }

        fun set(
            context: Context,
            language: AppLanguage,
        ) {
            if (!supported) return
            manager(context).applicationLocales = language.tag?.let { LocaleList.forLanguageTags(it) } ?: LocaleList.getEmptyLocaleList()
        }

        @RequiresApi(Build.VERSION_CODES.TIRAMISU)
        private fun manager(context: Context): LocaleManager = context.getSystemService(LocaleManager::class.java)
    }
}
