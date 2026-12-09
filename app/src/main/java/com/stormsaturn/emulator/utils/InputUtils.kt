package com.stormsaturn.emulator.utils

import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.domain.model.layout.LayoutComponent

fun getLayoutComponentName(layoutComponent: LayoutComponent): Int {
    return when (layoutComponent) {
        LayoutComponent.SATURN_SCREEN -> R.string.top_screen
        LayoutComponent.DPAD -> R.string.input_dpad
        LayoutComponent.ANALOG_STICK -> R.string.input_analog_stick
        LayoutComponent.RIGHT_STICK -> R.string.gamepad_tester_right_stick
        LayoutComponent.BUTTONS -> R.string.input_abxy_buttons
        LayoutComponent.BUTTON_L -> R.string.input_l
        LayoutComponent.BUTTON_R -> R.string.input_r
        LayoutComponent.BUTTON_START -> R.string.input_start
        LayoutComponent.BUTTON_PAUSE -> R.string.input_pause
        LayoutComponent.BUTTON_FAST_FORWARD_TOGGLE -> R.string.input_fast_forward
        LayoutComponent.BUTTON_TOGGLE_SOFT_INPUT -> R.string.input_toggle_soft_input
        LayoutComponent.BUTTON_RESET -> R.string.reset
        LayoutComponent.BUTTON_DISC_SWAP -> R.string.input_disc_swap
        LayoutComponent.BUTTON_QUICK_SAVE -> R.string.input_quick_save
        LayoutComponent.BUTTON_QUICK_LOAD -> R.string.input_quick_load
        LayoutComponent.BUTTON_REWIND -> R.string.rewind
        LayoutComponent.BUTTON_TRANSLATE -> R.string.input_translate
        LayoutComponent.BUTTON_SCREENSHOT -> R.string.input_take_screenshot
        LayoutComponent.BUTTON_TOGGLE_EXTRA_BUTTONS -> R.string.input_toggle_extra_buttons
        LayoutComponent.BUTTON_LOCK_ROTATION -> R.string.input_lock_rotation
        LayoutComponent.BUTTON_TOGGLE_ANALOG_STICK -> R.string.input_toggle_analog_stick
        LayoutComponent.SLIDER_3D_DEPTH -> R.string.input_slider_3d_depth
        LayoutComponent.BUTTON_COMBO_1 -> R.string.input_combo_1
        LayoutComponent.BUTTON_COMBO_2 -> R.string.input_combo_2
    }
}
