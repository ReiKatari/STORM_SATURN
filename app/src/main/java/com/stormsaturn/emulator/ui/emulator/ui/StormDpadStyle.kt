package com.stormsaturn.emulator.ui.emulator.ui

import android.content.SharedPreferences
import com.stormsaturn.emulator.domain.model.input.LeftControlMode

/**
 * Shared D-Pad / left control style contract aligned with STORM NES.
 * In Sega ST-V arcade mode (rule22), CROSS renders the 8-way arcade ball-top lever
 * and STICK is normalized back to CROSS (only lever or FLOATING are allowed).
 */
enum class DpadStyle(val prefValue: String) {
    CROSS("cross"),
    STICK("stick"),
    FLOATING("floating");

    fun toLeftControlMode(isArcadeSystem: Boolean): LeftControlMode {
        val raw = when (this) {
            CROSS -> LeftControlMode.DPAD_OR_LEVER
            STICK -> LeftControlMode.VIRTUAL_STICK
            FLOATING -> LeftControlMode.FLOATING_STICK
        }
        return LeftControlMode.normalize(raw, isArcadeSystem)
    }

    companion object {
        const val PREF_DPAD_STYLE = "input_dpad_style"

        fun fromPrefValue(value: String?): DpadStyle = when (value?.trim()?.lowercase()) {
            "stick", "analog" -> STICK
            "floating" -> FLOATING
            else -> CROSS
        }

        fun fromLeftControlMode(mode: LeftControlMode, isArcadeSystem: Boolean): DpadStyle {
            return when (LeftControlMode.normalize(mode, isArcadeSystem)) {
                LeftControlMode.VIRTUAL_STICK -> STICK
                LeftControlMode.FLOATING_STICK -> FLOATING
                else -> CROSS
            }
        }

        fun allowedStyles(isArcadeSystem: Boolean): List<DpadStyle> =
            if (isArcadeSystem) listOf(CROSS, FLOATING) else listOf(CROSS, STICK, FLOATING)

        fun normalize(style: DpadStyle, isArcadeSystem: Boolean): DpadStyle =
            if (isArcadeSystem && style == STICK) CROSS else style

        fun read(prefs: SharedPreferences, isArcadeSystem: Boolean): DpadStyle {
            val savedLeftMode = prefs.getInt(LeftControlMode.PREF_KEY, -1)
            val style = if (savedLeftMode in 0..2) {
                fromLeftControlMode(LeftControlMode.fromPrefValue(savedLeftMode), isArcadeSystem)
            } else {
                val rawStr = prefs.getString(PREF_DPAD_STYLE, null)
                if (!rawStr.isNullOrBlank()) {
                    fromPrefValue(rawStr)
                } else if (prefs.getBoolean("pref_touch_dpad_stick_mode", false)) {
                    STICK
                } else {
                    CROSS
                }
            }
            return normalize(style, isArcadeSystem)
        }

        fun write(prefs: SharedPreferences, style: DpadStyle, isArcadeSystem: Boolean) {
            val normalized = normalize(style, isArcadeSystem)
            val leftMode = normalized.toLeftControlMode(isArcadeSystem)
            prefs.edit()
                .putString(PREF_DPAD_STYLE, normalized.prefValue)
                .putInt(LeftControlMode.PREF_KEY, leftMode.prefValue)
                .putBoolean("pref_touch_dpad_stick_mode", normalized == STICK)
                .apply()
        }
    }
}
