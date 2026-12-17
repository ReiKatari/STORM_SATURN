package com.stormsaturn.emulator.ui.emulator.input

import android.hardware.input.InputManager
import android.os.Build
import android.view.InputDevice
import android.view.KeyEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class ConnectedControllerManager : InputManager.InputDeviceListener {
    private val _managedControllers = MutableStateFlow<List<InputDevice>>(emptyList())
    val managedControllers: StateFlow<List<InputDevice>> = _managedControllers.asStateFlow()

    private val _hasPhysicalGamepad = MutableStateFlow(false)
    val hasPhysicalGamepad: StateFlow<Boolean> = _hasPhysicalGamepad.asStateFlow()

    var onControllerDisconnected: ((Int) -> Unit)? = null

    fun startTrackingControllers() {
        val list = mutableListOf<InputDevice>()
        InputDevice.getDeviceIds().forEach { id ->
            InputDevice.getDevice(id)?.let { dev ->
                if (isValidController(dev)) list.add(dev)
            }
        }
        _managedControllers.value = list
        _hasPhysicalGamepad.value = list.isNotEmpty()
    }

    fun stopTrackingControllers() {
        _managedControllers.value = emptyList()
        _hasPhysicalGamepad.value = false
        onControllerDisconnected?.invoke(-1)
    }

    override fun onInputDeviceAdded(deviceId: Int) {
        InputDevice.getDevice(deviceId)?.let { device ->
            if (isValidController(device)) {
                _managedControllers.update { cur ->
                    if (cur.any { it.id == device.id }) cur else cur + device
                }
                _hasPhysicalGamepad.value = true
            }
        }
    }

    override fun onInputDeviceRemoved(deviceId: Int) {
        _managedControllers.update { cur ->
            val next = cur.filterNot { it.id == deviceId }
            _hasPhysicalGamepad.value = next.isNotEmpty()
            next
        }
        onControllerDisconnected?.invoke(deviceId)
    }

    override fun onInputDeviceChanged(deviceId: Int) {
        _managedControllers.update { cur ->
            val base = cur.filterNot { it.id == deviceId }
            val dev = InputDevice.getDevice(deviceId)?.takeIf { isValidController(it) }
            val next = if (dev != null) base + dev else base
            _hasPhysicalGamepad.value = next.isNotEmpty()
            next
        }
    }

    private fun isValidController(device: InputDevice): Boolean {
        val enabled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) device.isEnabled else true
        val sources = device.sources
        val hasGamepadKeys = device.hasKeys(
            KeyEvent.KEYCODE_BUTTON_A,
            KeyEvent.KEYCODE_BUTTON_B,
            KeyEvent.KEYCODE_BUTTON_X,
            KeyEvent.KEYCODE_BUTTON_Y,
            KeyEvent.KEYCODE_BUTTON_START,
            KeyEvent.KEYCODE_BUTTON_L1,
            KeyEvent.KEYCODE_BUTTON_R1,
        ).any { it }
        val hasJoystickAxes = device.motionRanges.any { range ->
            (range.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK ||
                (range.source and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
        }
        return isRealPhysicalGamepad(
            enabled = enabled,
            isVirtual = device.isVirtual,
            sources = sources,
            name = device.name,
            hasGamepadKeys = hasGamepadKeys,
            hasJoystickAxes = hasJoystickAxes,
        )
    }

    companion object {
        private val IGNORED_DEVICE_KEYWORDS = listOf(
            "fingerprint",
            "uinput-fpc",
            "goodix",
            "gpio-keys",
            "qwerty",
        )

        fun isRealPhysicalGamepad(
            enabled: Boolean,
            isVirtual: Boolean,
            sources: Int,
            name: String?,
            hasGamepadKeys: Boolean,
            hasJoystickAxes: Boolean,
        ): Boolean {
            if (!enabled || isVirtual) return false
            val isGamepadExact = (sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
            val isJoystickExact = (sources and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
            if (!isGamepadExact && !isJoystickExact) return false

            val lowerName = name?.lowercase().orEmpty()
            if (IGNORED_DEVICE_KEYWORDS.any { it in lowerName }) {
                return false
            }
            return isGamepadExact || hasGamepadKeys || hasJoystickAxes
        }
    }
}
