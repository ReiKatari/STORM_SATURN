package com.stormsaturn.emulator.ui.romlist

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object RomDisplayNameManager {
    private val _modeFlow = MutableStateFlow("file_name")
    val modeFlow: StateFlow<String> = _modeFlow.asStateFlow()

    var currentMode: String = "file_name"
        private set

    // Keep strong reference because SharedPreferences stores listeners in a WeakHashMap.
    private var prefListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    fun init(context: Context) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
        val initial = prefs.getString("rom_display_name_mode", "file_name") ?: "file_name"
        currentMode = initial
        _modeFlow.value = initial

        prefListener?.let { prefs.unregisterOnSharedPreferenceChangeListener(it) }
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
            if (key == "rom_display_name_mode") {
                val updated = sp.getString("rom_display_name_mode", "file_name") ?: "file_name"
                currentMode = updated
                _modeFlow.value = updated
            }
        }
        prefListener = listener
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }
}
