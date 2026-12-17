package com.stormsaturn.emulator.ui.settings.fragments

import com.stormsaturn.emulator.extensions.setSummarySafe

import android.content.Intent
import android.os.Bundle
import android.view.InputDevice
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.SeekBarPreference
import androidx.preference.SwitchPreference
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.common.vibration.TouchVibrator
import com.stormsaturn.emulator.ui.inputsetup.InputSetupActivity
import com.stormsaturn.emulator.ui.layouts.LayoutListActivity
import com.stormsaturn.emulator.ui.settings.PreferenceFragmentTitleProvider
import com.stormsaturn.emulator.ui.settings.SettingsActivity
import com.stormsaturn.emulator.ui.settings.preferences.InGameLockedPreference
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class InputPreferencesFragment : BasePreferenceFragment(), PreferenceFragmentTitleProvider {

    @Inject lateinit var vibrator: TouchVibrator

    private var softInputBehaviourPreference: ListPreference? = null

    override fun getTitle() = getString(R.string.input)

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.pref_input, rootKey)
        softInputBehaviourPreference = findPreference("soft_input_behaviour")
        softInputBehaviourPreference?.summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
        val touchVibratePreference = findPreference<SwitchPreference>("input_touch_haptic_feedback_enabled")
        val vibrationStrengthPreference = findPreference<SeekBarPreference>("input_touch_haptic_feedback_strength")
        val keyMappingPreference = findPreference<Preference>("input_key_mapping")
        val layoutsPreference = findPreference<Preference>("input_layouts")

        (keyMappingPreference as? InGameLockedPreference)?.apply {
            isInGameLocked = requireActivity().intent.getBooleanExtra(SettingsActivity.KEY_LOCK_INPUT_MAPPING, false)
            inGameLockedMessageRes = R.string.cannot_change_use_rom_settings
        }
        (layoutsPreference as? InGameLockedPreference)?.apply {
            isInGameLocked = requireActivity().intent.getBooleanExtra(SettingsActivity.KEY_LOCK_INPUT_LAYOUT, false)
            inGameLockedMessageRes = R.string.cannot_change_use_rom_settings
        }

        findPreference<SeekBarPreference>("input_opacity")?.let { opPref ->
            val currentOpacity = (opPref.sharedPreferences?.getInt("input_opacity", opPref.value) ?: opPref.value).coerceIn(15, 100)
            opPref.setSummarySafe("$currentOpacity%")
            opPref.setOnPreferenceChangeListener { _, newValue ->
                val v = (newValue as? Int ?: opPref.value).coerceIn(15, 100)
                opPref.setSummarySafe("$v%")
                opPref.sharedPreferences?.edit()?.putInt("soft_input_opacity", v)?.apply()
                true
            }
        }

        val supportsVibe = vibrator.supportsVibration()
        if (!supportsVibe) {
            touchVibratePreference?.isVisible = false
            vibrationStrengthPreference?.isVisible = false
        } else {
            vibrationStrengthPreference?.isVisible = touchVibratePreference?.isChecked ?: true
            vibrationStrengthPreference?.setSummarySafe("${vibrationStrengthPreference?.value ?: 30}%")
            touchVibratePreference?.setOnPreferenceChangeListener { _, newValue ->
                vibrationStrengthPreference?.isVisible = (newValue as? Boolean) == true
                true
            }
        }

        vibrationStrengthPreference?.setOnPreferenceChangeListener { _, newValue ->
            val strength = newValue as? Int ?: vibrationStrengthPreference.value
            vibrationStrengthPreference.setSummarySafe("$strength%")
            vibrator.performTouchHapticFeedback(strength)
            true
        }

        keyMappingPreference?.setOnPreferenceClickListener {
            val intent = InputSetupActivity.getGlobalIntent(requireContext())
            startActivity(intent)
            true
        }
        layoutsPreference?.setOnPreferenceClickListener {
            val intent = Intent(requireContext(), LayoutListActivity::class.java)
            startActivity(intent)
            true
        }

        findPreference<Preference>("input_combo_config")?.setOnPreferenceClickListener {
            startActivity(InputSetupActivity.getGlobalIntent(requireContext()))
            true
        }

        findPreference<Preference>("input_overlay_picker")?.setOnPreferenceClickListener {
            val prefs = preferenceManager.sharedPreferences
            val isStv = prefs?.getString("console_model", "auto")
                ?.equals("sega_stv", ignoreCase = true) == true
            com.stormsaturn.emulator.ui.emulator.ui.SaturnOverlayPickerDialog.show(
                context = requireContext(),
                isArcadeSystem = isStv,
            )
            true
        }

        findPreference<ListPreference>("pref_motion_gyro_mode")?.apply {
            val lang = resources.configuration.locales.get(0)?.language?.lowercase().orEmpty()
            title = when (lang) {
                "ru" -> "Режим работы гироскопа"
                "de" -> "Gyroskop-Modus"
                "fr" -> "Mode gyroscope"
                "zh" -> "陀螺仪模式"
                "ja" -> "ジャイロモード"
                "es" -> "Modo de giroscopio"
                "it" -> "Modalità giroscopio"
                "pt" -> "Modo do giroscópio"
                "id" -> "Mode giroskop"
                else -> "Gyroscope mode"
            }
            entries = when (lang) {
                "ru" -> arrayOf(
                    "Прицеливание по экрану (Шутеры)",
                    "Наклон руля D-Pad / 3D-стик (Гонки)",
                )
                "de" -> arrayOf(
                    "Touchscreen-Zielen (Shooter)",
                    "D-Pad / 3D-Stick-Lenkung (Rennen)",
                )
                "fr" -> arrayOf(
                    "Visée tactile (Tir)",
                    "Direction D-Pad / Stick 3D (Course)",
                )
                "zh" -> arrayOf(
                    "触屏瞄准 (射击)",
                    "十字键 / 3D 摇杆倾斜转向 (赛车)",
                )
                "ja" -> arrayOf(
                    "タッチスクリーン照準 (シューティング)",
                    "十字キー / 3Dパッド傾き操作",
                )
                else -> arrayOf(
                    "Touchscreen aiming (Shooters)",
                    "D-Pad / 3D Control Pad tilt steering (Racing)",
                )
            }
            entryValues = arrayOf("touch_aim", "dpad_steer")
            if (value == "slot2_analog" || value.isNullOrBlank()) {
                value = "touch_aim"
            }
            summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
        }

        findPreference<Preference>("input_gamepad_tester")?.setOnPreferenceClickListener {
            val deadzone = preferenceManager.sharedPreferences?.getInt("input_gamepad_analog_deadzone", 15)?.coerceIn(5, 40) ?: 15
            com.stormsaturn.emulator.ui.settings.dialogs.showGamepadTesterDialog(requireContext(), deadzone)
            true
        }

        findPreference<SeekBarPreference>("input_gamepad_analog_deadzone")?.let { dzPref ->
            dzPref.setSummarySafe(getString(R.string.input_gamepad_analog_deadzone_summary, dzPref.value.coerceIn(5, 40)))
            dzPref.setOnPreferenceChangeListener { pref, newValue ->
                val pct = (newValue as? Int)?.coerceIn(5, 40) ?: 15
                pref.setSummarySafe(getString(R.string.input_gamepad_analog_deadzone_summary, pct))
                true
            }
        }

        findPreference<SwitchPreference>("input_gyro_aiming_enabled")?.setOnPreferenceChangeListener { _, newValue ->
            val enabled = newValue as? Boolean ?: false
            preferenceManager.sharedPreferences?.edit()?.remove("pref_motion_gyro_enabled")?.apply()
            listOf(
                "pref_motion_gyro_mode",
                "input_gyro_activation_mode",
                "input_gyro_sensitivity_x",
                "input_gyro_sensitivity_y",
                "input_gyro_invert_x",
                "input_gyro_invert_y",
                "input_gyro_deadzone_x",
                "input_gyro_deadzone_y",
            ).forEach { key ->
                findPreference<Preference>(key)?.isVisible = enabled
            }
            true
        }
        hideDependentsWhenInactive(
            "input_gyro_aiming_enabled",
            "pref_motion_gyro_mode",
            "input_gyro_activation_mode",
            "input_gyro_sensitivity_x",
            "input_gyro_sensitivity_y",
            "input_gyro_invert_x",
            "input_gyro_invert_y",
            "input_gyro_deadzone_x",
            "input_gyro_deadzone_y",
        )

        updateKeyMappingSummary()
    }

    override fun onDisplayPreferenceDialog(preference: Preference) {
        if (preference.key == "button_color_theme" && preference is ListPreference) {
            val ctx = context ?: return
            com.stormsaturn.emulator.ui.settings.dialogs.showButtonColorThemePickerDialog(
                context = ctx,
                selectedValue = preference.value,
            ) { selectedKey ->
                if (preference.callChangeListener(selectedKey)) {
                    preference.value = selectedKey
                }
            }
            return
        }
        super.onDisplayPreferenceDialog(preference)
    }

    override fun onResume() {
        super.onResume()
        softInputBehaviourPreference?.let { pref ->
            pref.value = pref.sharedPreferences?.getString(pref.key, "hide_system_buttons_when_controller_connected")
        }
        updateKeyMappingSummary()
    }

    private fun updateKeyMappingSummary() {
        val keyMappingPreference = findPreference<Preference>("input_key_mapping") ?: return
        val deviceIds = InputDevice.getDeviceIds()
        val controllerNames = mutableListOf<String>()
        for (id in deviceIds) {
            val dev = InputDevice.getDevice(id) ?: continue
            if (dev.isVirtual) continue
            val sources = dev.sources
            val isGamepad = (sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
            val isJoystick = (sources and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
            if (isGamepad || isJoystick) {
                val name = dev.name.takeIf { !it.isNullOrBlank() } ?: "Gamepad $id"
                if (!controllerNames.contains(name)) {
                    controllerNames.add(name)
                }
            }
        }
        val defaultSummary = getString(R.string.key_mapping_summary)
        if (controllerNames.isNotEmpty()) {
            keyMappingPreference.setSummarySafe("$defaultSummary\n${getString(R.string.v780_connected_controllers_format, controllerNames.joinToString(", "))}")
        } else {
            keyMappingPreference.setSummarySafe(defaultSummary)
        }
    }
}
