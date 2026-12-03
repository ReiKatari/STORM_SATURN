package com.stormsaturn.emulator.ui

import androidx.appcompat.app.AppCompatDelegate

enum class Theme(val nightMode: Int, val preferenceValue: String) {
    DARK(AppCompatDelegate.MODE_NIGHT_YES, "dark"),
    LIGHT(AppCompatDelegate.MODE_NIGHT_NO, "light"),
    MIDNIGHT(AppCompatDelegate.MODE_NIGHT_YES, "midnight"),
    CYBERPUNK(AppCompatDelegate.MODE_NIGHT_YES, "cyberpunk"),
    GOTHIC(AppCompatDelegate.MODE_NIGHT_YES, "gothic"),
    MATRIX(AppCompatDelegate.MODE_NIGHT_YES, "matrix"),
    SOLAR(AppCompatDelegate.MODE_NIGHT_YES, "solar"),
    SAKURA(AppCompatDelegate.MODE_NIGHT_NO, "sakura"),
    CLASSIC_OLED(AppCompatDelegate.MODE_NIGHT_YES, "classic_oled"),
    SYSTEM(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM, "system");

    fun getThemeResId(): Int {
        return when (this) {
            DARK -> com.stormsaturn.emulator.R.style.AppTheme_Dark
            LIGHT -> com.stormsaturn.emulator.R.style.AppTheme_Light
            MIDNIGHT -> com.stormsaturn.emulator.R.style.AppTheme_Midnight
            CYBERPUNK -> com.stormsaturn.emulator.R.style.AppTheme_Cyberpunk
            GOTHIC -> com.stormsaturn.emulator.R.style.AppTheme_Gothic
            MATRIX -> com.stormsaturn.emulator.R.style.AppTheme_Matrix
            SOLAR -> com.stormsaturn.emulator.R.style.AppTheme_Solar
            SAKURA -> com.stormsaturn.emulator.R.style.AppTheme_Sakura
            CLASSIC_OLED -> com.stormsaturn.emulator.R.style.AppTheme_Dark
            SYSTEM -> {
                val sysDark = (android.content.res.Resources.getSystem().configuration.uiMode and
                    android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
                if (sysDark) com.stormsaturn.emulator.R.style.AppTheme_Dark else com.stormsaturn.emulator.R.style.AppTheme_Light
            }
        }
    }

    companion object {
        fun fromPreference(value: String?): Theme {
            return entries.firstOrNull { it.preferenceValue == value } ?: DARK
        }
    }
}