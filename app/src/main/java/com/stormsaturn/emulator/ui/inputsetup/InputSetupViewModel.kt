package com.stormsaturn.emulator.ui.inputsetup

import android.view.KeyEvent
import android.view.MotionEvent
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stormsaturn.emulator.domain.model.ControllerConfiguration
import com.stormsaturn.emulator.domain.model.Input
import com.stormsaturn.emulator.domain.model.InputConfig
import com.stormsaturn.emulator.domain.model.rom.config.RomInputMode
import com.stormsaturn.emulator.domain.repositories.RomsRepository
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.parcelables.RomParcelable
import com.stormsaturn.emulator.utils.EventSharedFlow
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class InputSetupViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val romsRepository: RomsRepository,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private var rom = savedStateHandle.get<RomParcelable>(InputSetupActivity.KEY_ROM)?.rom

    private val initialConfiguration = rom?.config?.customControllerConfiguration
        ?: settingsRepository.getControllerConfiguration()
    private val _inputConfig = MutableStateFlow(initialConfiguration.copy().inputMapper)
    val inputConfiguration = _inputConfig.asStateFlow()

    private val _inputUnderAssignment = MutableStateFlow<Input?>(null)
    val inputUnderAssignment = _inputUnderAssignment.asStateFlow()

    private val _onInputAssignedEvent = EventSharedFlow<Input>()
    val onInputAssignedEvent = _onInputAssignedEvent.asSharedFlow()

    private var hasLocalChanges = false

    init {
        rom?.let { initialRom ->
            viewModelScope.launch {
                val refreshedRom = romsRepository.getRomAtUri(initialRom.uri) ?: return@launch
                if (hasLocalChanges) return@launch
                val refreshedConfiguration = refreshedRom.config.customControllerConfiguration
                    ?: settingsRepository.getControllerConfiguration()
                rom = refreshedRom
                _inputConfig.value = refreshedConfiguration.copy().inputMapper
            }
        }
    }

    fun startInputAssignment(input: Input) {
        _inputUnderAssignment.value = input
    }

    fun stopInputAssignment() {
        _inputUnderAssignment.value = null
    }

    fun stopAnyAssignment() {
        _inputUnderAssignment.value = null
    }

    fun updateInputAssignedKey(key: Int) {
        val inputUnderAssignment = _inputUnderAssignment.value ?: return
        setInputAssignment(inputUnderAssignment, InputConfig.Assignment.Key(null, key))
        focusOnNextInput(inputUnderAssignment)
    }

    fun updateInputAssignedChord(modifierKey: Int, triggerKey: Int) {
        val inputUnderAssignment = _inputUnderAssignment.value ?: return
        setInputAssignment(inputUnderAssignment, InputConfig.Assignment.Chord(null, modifierKey, triggerKey))
        focusOnNextInput(inputUnderAssignment)
    }

    fun updateInputAssignedAxis(axis: Int, direction: InputConfig.Assignment.Axis.Direction) {
        val inputUnderAssignment = _inputUnderAssignment.value ?: return
        setInputAssignment(inputUnderAssignment, InputConfig.Assignment.Axis(null, axis, direction))
        focusOnNextInput(inputUnderAssignment)
    }

    fun clearInputAssignment(input: Input) {
        setInputAssignment(input, InputConfig.Assignment.None)
        _inputUnderAssignment.value = null
    }

    private fun setInputAssignment(input: Input, assignment: InputConfig.Assignment) {
        val inputIndex = _inputConfig.value.indexOfFirst { it.input == input }
        if (inputIndex >= 0) {
            _inputConfig.update { config ->
                config.toMutableList().apply {
                    val current = this[inputIndex]
                    var primary = current.assignment
                    var secondary = current.altAssignment
                    when (assignment) {
                        InputConfig.Assignment.None -> {
                            primary = InputConfig.Assignment.None
                            secondary = InputConfig.Assignment.None
                        }
                        is InputConfig.Assignment.Key -> {
                            if (primary == InputConfig.Assignment.None || primary == assignment) {
                                primary = assignment
                            } else {
                                secondary = assignment
                            }
                        }
                        is InputConfig.Assignment.Chord -> {
                            if (primary == InputConfig.Assignment.None || primary == assignment) {
                                primary = assignment
                            } else {
                                secondary = assignment
                            }
                        }
                        is InputConfig.Assignment.Axis -> {
                            if (primary == InputConfig.Assignment.None || primary == assignment) {
                                primary = assignment
                            } else {
                                secondary = assignment
                            }
                        }
                    }
                    this[inputIndex] = current.copy(assignment = primary, altAssignment = secondary)
                }.also { onConfigsChanged(it) }
            }
        }
        _inputUnderAssignment.value = null
    }

    private fun onConfigsChanged(newConfig: List<InputConfig>) {
        persistConfiguration(newConfig)
    }

    private fun persistConfiguration(newConfig: List<InputConfig>) {
        val currentConfiguration = ControllerConfiguration(configList = newConfig)
        hasLocalChanges = true
        val currentRom = rom
        if (currentRom != null) {
            val updatedConfig = currentRom.config.copy(
                inputMode = RomInputMode.CUSTOM,
                customControllerConfiguration = currentConfiguration,
            )
            viewModelScope.launch {
                romsRepository.updateRomConfig(currentRom, updatedConfig)
            }
            rom = currentRom.copy(config = updatedConfig)
        } else {
            settingsRepository.setControllerConfiguration(currentConfiguration)
        }
    }

    private fun focusOnNextInput(currentInput: Input) {
        val currentInputIndex = _inputConfig.value.indexOfFirst { it.input == currentInput }
        val nextInput = _inputConfig.value.getOrNull(currentInputIndex + 1)
        if (nextInput != null) {
            _onInputAssignedEvent.tryEmit(nextInput.input)
        }
    }

    fun autoMapStandardGamepad() {
        val standardMappings = mapOf(
            Input.UP to Pair(
                InputConfig.Assignment.Key(null, KeyEvent.KEYCODE_DPAD_UP),
                InputConfig.Assignment.Axis(null, MotionEvent.AXIS_HAT_Y, InputConfig.Assignment.Axis.Direction.NEGATIVE)
            ),
            Input.DOWN to Pair(
                InputConfig.Assignment.Key(null, KeyEvent.KEYCODE_DPAD_DOWN),
                InputConfig.Assignment.Axis(null, MotionEvent.AXIS_HAT_Y, InputConfig.Assignment.Axis.Direction.POSITIVE)
            ),
            Input.LEFT to Pair(
                InputConfig.Assignment.Key(null, KeyEvent.KEYCODE_DPAD_LEFT),
                InputConfig.Assignment.Axis(null, MotionEvent.AXIS_HAT_X, InputConfig.Assignment.Axis.Direction.NEGATIVE)
            ),
            Input.RIGHT to Pair(
                InputConfig.Assignment.Key(null, KeyEvent.KEYCODE_DPAD_RIGHT),
                InputConfig.Assignment.Axis(null, MotionEvent.AXIS_HAT_X, InputConfig.Assignment.Axis.Direction.POSITIVE)
            ),
            Input.A to Pair(InputConfig.Assignment.Key(null, KeyEvent.KEYCODE_BUTTON_X), InputConfig.Assignment.None),
            Input.B to Pair(InputConfig.Assignment.Key(null, KeyEvent.KEYCODE_BUTTON_A), InputConfig.Assignment.None),
            Input.C to Pair(InputConfig.Assignment.Key(null, KeyEvent.KEYCODE_BUTTON_B), InputConfig.Assignment.None),
            Input.X to Pair(InputConfig.Assignment.Key(null, KeyEvent.KEYCODE_BUTTON_Y), InputConfig.Assignment.None),
            Input.Y to Pair(InputConfig.Assignment.Key(null, KeyEvent.KEYCODE_BUTTON_L2), InputConfig.Assignment.None),
            Input.Z to Pair(InputConfig.Assignment.Key(null, KeyEvent.KEYCODE_BUTTON_R2), InputConfig.Assignment.None),
            Input.L to Pair(InputConfig.Assignment.Key(null, KeyEvent.KEYCODE_BUTTON_L1), InputConfig.Assignment.None),
            Input.R to Pair(InputConfig.Assignment.Key(null, KeyEvent.KEYCODE_BUTTON_R1), InputConfig.Assignment.None),
            Input.START to Pair(InputConfig.Assignment.Key(null, KeyEvent.KEYCODE_BUTTON_START), InputConfig.Assignment.None),
            Input.DISC_SWAP to Pair(InputConfig.Assignment.Key(null, KeyEvent.KEYCODE_BUTTON_SELECT), InputConfig.Assignment.None),
            Input.FAST_FORWARD to Pair(InputConfig.Assignment.Key(null, KeyEvent.KEYCODE_BUTTON_THUMBR), InputConfig.Assignment.None),
            Input.PAUSE to Pair(InputConfig.Assignment.Key(null, KeyEvent.KEYCODE_BUTTON_MODE), InputConfig.Assignment.None),
        )

        _inputConfig.update { list ->
            list.map { cfg ->
                val mapped = standardMappings[cfg.input]
                if (mapped != null) {
                    cfg.copy(assignment = mapped.first, altAssignment = mapped.second)
                } else {
                    cfg.copy(assignment = InputConfig.Assignment.None, altAssignment = InputConfig.Assignment.None)
                }
            }.also { onConfigsChanged(it) }
        }
        _inputUnderAssignment.value = null
    }

    fun clearAllAssignments() {
        _inputConfig.update { list ->
            list.map { cfg ->
                cfg.copy(assignment = InputConfig.Assignment.None, altAssignment = InputConfig.Assignment.None)
            }.also { onConfigsChanged(it) }
        }
        _inputUnderAssignment.value = null
    }
}
