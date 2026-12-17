package com.stormsaturn.emulator.ui.inputsetup

import com.stormsaturn.emulator.extensions.applyImmersiveFullscreen
import com.stormsaturn.emulator.extensions.showImmersive

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.hardware.input.InputManager
import android.os.Bundle
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.model.InputConfig
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.extensions.applyImmersiveFullscreen
import com.stormsaturn.emulator.parcelables.RomParcelable
import com.stormsaturn.emulator.ui.inputsetup.ui.InputSetupScreen
import com.stormsaturn.emulator.ui.settings.dialogs.SettingsConfirmDialogContent
import com.stormsaturn.emulator.ui.settings.dialogs.showSettingsComposeDialog
import com.stormsaturn.emulator.ui.theme.StormTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

@AndroidEntryPoint
class InputSetupActivity : AppCompatActivity() {

    companion object {
        const val KEY_ROM = "rom"

        fun getGlobalIntent(context: Context): Intent {
            return Intent(context, InputSetupActivity::class.java)
        }

        fun getRomCustomIntent(context: Context, rom: Rom): Intent {
            return Intent(context, InputSetupActivity::class.java).apply {
                putExtra(KEY_ROM, RomParcelable(rom))
            }
        }
    }

    private val viewModel: InputSetupViewModel by viewModels()

    private val referenceAxisValues = mutableMapOf<Pair<Int, Int>, Float>()
    private var pendingChordModifierKey: Int? = null

    private fun MotionEvent.isControllerMotionEvent(): Boolean {
        return isFromSource(InputDevice.SOURCE_CLASS_JOYSTICK) ||
            isFromSource(InputDevice.SOURCE_JOYSTICK) ||
            isFromSource(InputDevice.SOURCE_GAMEPAD)
    }

    private fun InputDevice.MotionRange.isJoystickOrGamepadRange(): Boolean {
        return isFromSource(InputDevice.SOURCE_CLASS_JOYSTICK) ||
            isFromSource(InputDevice.SOURCE_JOYSTICK) ||
            isFromSource(InputDevice.SOURCE_GAMEPAD)
    }

    override fun onResume() {
        super.onResume()
        window.applyImmersiveFullscreen()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            window.applyImmersiveFullscreen()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        com.stormsaturn.emulator.ui.theme.AppThemeManager.applyEdgeToEdgeTheme(this)
        super.onCreate(savedInstanceState)
        window.applyImmersiveFullscreen()

        setContent {
            StormTheme {
                var connectedDevices by remember { mutableStateOf(queryConnectedGamepadNames()) }
                DisposableEffect(Unit) {
                    val im = getSystemService(Context.INPUT_SERVICE) as? InputManager
                    val listener = object : InputManager.InputDeviceListener {
                        override fun onInputDeviceAdded(deviceId: Int) {
                            connectedDevices = queryConnectedGamepadNames()
                        }
                        override fun onInputDeviceRemoved(deviceId: Int) {
                            connectedDevices = queryConnectedGamepadNames()
                        }
                        override fun onInputDeviceChanged(deviceId: Int) {
                            connectedDevices = queryConnectedGamepadNames()
                        }
                    }
                    im?.registerInputDeviceListener(listener, null)
                    onDispose {
                        im?.unregisterInputDeviceListener(listener)
                    }
                }
                InputSetupScreen(
                    viewModel = viewModel,
                    connectedControllerNames = connectedDevices,
                    onBackClick = { onBackPressedDispatcher.onBackPressed() },
                    onAutoMapClick = ::autoMapStandardGamepadWithFeedback,
                    onClearAllClick = ::showClearAllConfirmDialog,
                )
            }
        }

        lifecycleScope.launch {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.inputUnderAssignment.collect { pending ->
                    if (pending != null) {
                        referenceAxisValues.clear()
                    }
                }
            }
        }
    }

    private fun queryConnectedGamepadNames(): List<String> {
        val names = mutableListOf<String>()
        for (id in InputDevice.getDeviceIds()) {
            val dev = InputDevice.getDevice(id) ?: continue
            if (dev.isVirtual) continue
            val sources = dev.sources
            val isGamepad = (sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
                (sources and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
            if (isGamepad) {
                names += dev.name?.takeIf { it.isNotBlank() } ?: "Gamepad $id"
            }
        }
        return names
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        val inputAssignment = viewModel.inputUnderAssignment.value
        if (inputAssignment != null && event.isControllerMotionEvent()) {
            if (event.action == MotionEvent.ACTION_MOVE) {
                val deviceAxes = event.device?.motionRanges
                    ?.asSequence()
                    ?.filter { it.isJoystickOrGamepadRange() }
                    ?.map { it.axis }
                    ?.toList()
                    ?: emptyList()
                val fallbackAxes = listOf(
                    MotionEvent.AXIS_Z,
                    MotionEvent.AXIS_RZ,
                    MotionEvent.AXIS_RX,
                    MotionEvent.AXIS_RY,
                    MotionEvent.AXIS_X,
                    MotionEvent.AXIS_Y,
                    MotionEvent.AXIS_HAT_X,
                    MotionEvent.AXIS_HAT_Y,
                    MotionEvent.AXIS_LTRIGGER,
                    MotionEvent.AXIS_RTRIGGER,
                    MotionEvent.AXIS_BRAKE,
                    MotionEvent.AXIS_GAS,
                )
                val joystickAxes = (deviceAxes + fallbackAxes).distinct()
                var initializedBaseline = false
                for (axis in joystickAxes) {
                    val key = event.deviceId to axis
                    if (!referenceAxisValues.containsKey(key)) {
                        referenceAxisValues[key] = event.getAxisValue(axis)
                        initializedBaseline = true
                    }
                }
                if (initializedBaseline) {
                    return true
                }
                val detectedAxis = joystickAxes.firstOrNull { axis ->
                    val key = event.deviceId to axis
                    val baseline = referenceAxisValues[key] ?: 0f
                    val currentValue = event.getAxisValue(axis)
                    (currentValue - baseline).absoluteValue >= 0.5f
                }

                if (detectedAxis != null) {
                    val initialValue = referenceAxisValues[event.deviceId to detectedAxis] ?: 0f
                    val currentValue = event.getAxisValue(detectedAxis)
                    val delta = currentValue - initialValue
                    val direction = if (delta > 0f) {
                        InputConfig.Assignment.Axis.Direction.POSITIVE
                    } else {
                        InputConfig.Assignment.Axis.Direction.NEGATIVE
                    }
                    viewModel.updateInputAssignedAxis(detectedAxis, direction)
                }
                return true
            }
        }

        return super.onGenericMotionEvent(event)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (viewModel.inputUnderAssignment.value != null) {
            @SuppressLint("GestureBackNavigation")
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                pendingChordModifierKey = null
                return super.dispatchKeyEvent(event)
            }

            if (event.action == KeyEvent.ACTION_DOWN) {
                if (event.repeatCount > 0) return true
                val heldMod = pendingChordModifierKey
                if (heldMod == null) {
                    pendingChordModifierKey = event.keyCode
                    return true
                } else if (heldMod != event.keyCode) {
                    pendingChordModifierKey = null
                    viewModel.updateInputAssignedChord(heldMod, event.keyCode)
                    return true
                }
            } else if (event.action == KeyEvent.ACTION_UP) {
                val heldMod = pendingChordModifierKey
                if (heldMod != null && heldMod == event.keyCode) {
                    pendingChordModifierKey = null
                    viewModel.updateInputAssignedKey(heldMod)
                    return true
                }
            }
        } else {
            pendingChordModifierKey = null
        }
        return super.dispatchKeyEvent(event)
    }

    fun autoMapStandardGamepadWithFeedback() {
        viewModel.autoMapStandardGamepad()
        Toast.makeText(this, R.string.v780_input_auto_map_success, Toast.LENGTH_SHORT).show()
    }

    fun showClearAllConfirmDialog() {
        showSettingsComposeDialog(this) { dismiss ->
            SettingsConfirmDialogContent(
                title = getString(R.string.v780_input_clear_all_title),
                message = getString(R.string.v780_input_clear_all_confirm_message),
                confirmText = getString(R.string.v780_input_clear_all_action),
                cancelText = getString(R.string.cancel),
                icon = Icons.Filled.DeleteForever,
                isDestructive = true,
                onConfirm = {
                    viewModel.clearAllAssignments()
                    Toast.makeText(this, R.string.v780_input_clear_all_success, Toast.LENGTH_SHORT).show()
                },
                onDismiss = dismiss,
            )
        }
    }
}
