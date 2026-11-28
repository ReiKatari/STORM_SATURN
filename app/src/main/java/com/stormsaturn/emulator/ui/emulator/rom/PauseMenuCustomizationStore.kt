package com.stormsaturn.emulator.ui.emulator.rom

import android.content.Context
import androidx.preference.PreferenceManager

class PauseMenuCustomizationStore(
    private val context: Context,
    private val isFirmwareMode: Boolean = false,
) {
    private val prefs by lazy { PreferenceManager.getDefaultSharedPreferences(context) }
    private val keyPrefix: String = if (isFirmwareMode) "firmware_" else ""

    companion object {
        const val KEY_CUSTOM_ORDER = "pause_menu_custom_order"
        const val KEY_HIDDEN_ITEMS = "pause_menu_hidden_items"
        const val KEY_INDIVIDUALLY_PINNED = "pause_menu_individually_pinned"
    }

    private val customOrderKey: String get() = "${keyPrefix}$KEY_CUSTOM_ORDER"
    private val hiddenItemsKey: String get() = "${keyPrefix}$KEY_HIDDEN_ITEMS"
    private val individuallyPinnedKey: String get() = "${keyPrefix}$KEY_INDIVIDUALLY_PINNED"

    fun getCustomOrder(): List<String> {
        val raw = prefs.getString(customOrderKey, null) ?: return emptyList()
        return raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    }

    fun getHiddenItems(): Set<String> {
        val raw = prefs.getString(hiddenItemsKey, null) ?: return emptySet()
        return raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    fun getIndividuallyPinned(): Set<String> {
        val raw = prefs.getString(individuallyPinnedKey, null) ?: return emptySet()
        return raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    fun saveCustomOrder(order: List<String>) {
        prefs.edit().putString(customOrderKey, order.joinToString(",")).apply()
    }

    fun saveHiddenItems(hidden: Set<String>) {
        prefs.edit().putString(hiddenItemsKey, hidden.joinToString(",")).apply()
    }

    fun resetToDefaults() {
        prefs.edit()
            .remove(customOrderKey)
            .remove(hiddenItemsKey)
            .remove(individuallyPinnedKey)
            .apply()
    }
}
