package com.stormsaturn.emulator.domain.model.layout

import com.stormsaturn.emulator.domain.model.Input

enum class LayoutComponent(val matchingInputs: List<Input>) {
    SATURN_SCREEN(emptyList()),
    DPAD(listOf(Input.UP, Input.DOWN, Input.LEFT, Input.RIGHT)),
    BUTTONS(listOf(Input.A, Input.B, Input.C, Input.X, Input.Y, Input.Z)),
    ANALOG_STICK(emptyList()),
    RIGHT_STICK(emptyList()),
    BUTTON_START(listOf(Input.START)),
    BUTTON_L(listOf(Input.L)),
    BUTTON_R(listOf(Input.R)),
    SLIDER_3D_DEPTH(emptyList()),
    BUTTON_COMBO_1(listOf(Input.COMBO_1)),
    BUTTON_COMBO_2(listOf(Input.COMBO_2)),
    BUTTON_FAST_FORWARD_TOGGLE(listOf(Input.FAST_FORWARD)),
    BUTTON_TOGGLE_SOFT_INPUT(listOf(Input.TOGGLE_SOFT_INPUT)),
    BUTTON_RESET(listOf(Input.RESET)),
    BUTTON_PAUSE(listOf(Input.PAUSE)),
    BUTTON_DISC_SWAP(listOf(Input.DISC_SWAP)),
    BUTTON_QUICK_SAVE(listOf(Input.QUICK_SAVE)),
    BUTTON_QUICK_LOAD(listOf(Input.QUICK_LOAD)),
    BUTTON_REWIND(listOf(Input.REWIND)),
    BUTTON_TRANSLATE(listOf(Input.TRANSLATE)),
    BUTTON_SCREENSHOT(listOf(Input.TAKE_SCREENSHOT)),
    BUTTON_TOGGLE_EXTRA_BUTTONS(listOf(Input.TOGGLE_EXTRA_BUTTONS)),
    BUTTON_LOCK_ROTATION(listOf(Input.LOCK_ROTATION)),
    BUTTON_TOGGLE_ANALOG_STICK(listOf(Input.TOGGLE_ANALOG_STICK));

    fun isScreen(): Boolean = this == SATURN_SCREEN
}
