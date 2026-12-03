package com.stormsaturn.emulator.domain.model.input

enum class FastForwardMode(val prefValue: String) {
    TOGGLE("toggle"),
    HOLD("hold");

    companion object {
        fun fromPreferenceValue(raw: String?): FastForwardMode {
            return entries.firstOrNull { it.prefValue.equals(raw?.trim(), ignoreCase = true) } ?: TOGGLE
        }
    }
}
