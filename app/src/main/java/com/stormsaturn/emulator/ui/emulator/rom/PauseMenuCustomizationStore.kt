package com.stormsaturn.emulator.ui.emulator.rom

import android.content.Context
import androidx.annotation.StringRes
import androidx.preference.PreferenceManager
import com.stormsaturn.emulator.R

enum class SaturnPauseOption(
    @StringRes val textResource: Int,
    val isExtended: Boolean = false,
    val isProtected: Boolean = false,
) {
    QUICK_SAVE(R.string.input_quick_save),
    QUICK_LOAD(R.string.input_quick_load),
    SAVE_SLOTS(R.string.quick_slot_carousel_title),
    REWIND(R.string.rewind),
    FAST_FORWARD(R.string.input_fast_forward),
    DISC_SWAP(R.string.saturn_swap_disc_title),
    AUTO_TRANSLATOR(R.string.saturn_translator_ai_title),
    CHEATS_RAM(R.string.saturn_ram_finder_title),
    SCREEN_LAYOUT(R.string.screen_layout),
    CONTROLLER_MODE(R.string.saturn_pause_controller_mode),
    RETRO_ACHIEVEMENTS(R.string.retroachievements),
    SETTINGS(R.string.settings, isProtected = true),
    RESET(R.string.reset),
    EXIT(R.string.exit),
    DEPTH_3D_MODE(R.string.saturn_depth_3d_mode, isExtended = true),
    SKIN_3D(R.string.saturn_skin_picker_title, isExtended = true),
    BUTTON_THEME(R.string.button_color_theme_title, isExtended = true),
    LAYOUT_EDITOR(R.string.layout_open_editor, isExtended = true),
    TRANSLATOR_SETTINGS(R.string.saturn_translator_settings_title, isExtended = true),
    ROM_SETTINGS(R.string.rom_settings, isExtended = true),
    AUDIO_TOGGLE(R.string.saturn_audio_toggle_title, isExtended = true),
    SCREENSHOT(R.string.take_clean_screenshot, isExtended = true),
}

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

    fun saveIndividuallyPinned(pinned: Set<String>) {
        prefs.edit().putString(individuallyPinnedKey, pinned.joinToString(",")).apply()
    }

    fun isOptionVisible(
        option: SaturnPauseOption,
        isExtendedEnabled: Boolean,
        hidden: Set<String> = getHiddenItems(),
        pinned: Set<String> = getIndividuallyPinned(),
    ): Boolean {
        if (option.isProtected) return true
        val name = option.name
        if (name in hidden) return false
        return if (option.isExtended) {
            isExtendedEnabled || name in pinned
        } else {
            true
        }
    }

    fun getVisibleOrderedOptions(
        availableOptions: List<SaturnPauseOption>,
        isExtendedEnabled: Boolean,
    ): List<SaturnPauseOption> {
        val customOrder = getCustomOrder()
        val hidden = getHiddenItems()
        val pinned = getIndividuallyPinned()
        val sorted = if (customOrder.isNotEmpty()) {
            val orderMap = customOrder.mapIndexed { idx, s -> s to idx }.toMap()
            availableOptions.sortedWith { a, b ->
                val ia = orderMap[a.name] ?: Int.MAX_VALUE
                val ib = orderMap[b.name] ?: Int.MAX_VALUE
                if (ia != ib) ia.compareTo(ib) else availableOptions.indexOf(a).compareTo(availableOptions.indexOf(b))
            }
        } else {
            availableOptions
        }
        return sorted.filter { isOptionVisible(it, isExtendedEnabled, hidden, pinned) }
    }

    fun resetToDefaults() {
        prefs.edit()
            .remove(customOrderKey)
            .remove(hiddenItemsKey)
            .remove(individuallyPinnedKey)
            .apply()
    }
}
