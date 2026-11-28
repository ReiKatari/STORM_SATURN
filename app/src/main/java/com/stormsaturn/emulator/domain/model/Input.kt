package com.stormsaturn.emulator.domain.model

import com.stormsaturn.emulator.core.NativeSaturnCore

enum class Input(val keyCode: Int, val nativeMask: Int = 0) {
    A(0, NativeSaturnCore.KEY_A),
    B(1, NativeSaturnCore.KEY_B),
    C(2, NativeSaturnCore.KEY_C),
    X(3, NativeSaturnCore.KEY_X),
    Y(4, NativeSaturnCore.KEY_Y),
    Z(5, NativeSaturnCore.KEY_Z),
    L(6, NativeSaturnCore.KEY_L),
    R(7, NativeSaturnCore.KEY_R),
    START(8, NativeSaturnCore.KEY_START),
    UP(9, NativeSaturnCore.KEY_UP),
    DOWN(10, NativeSaturnCore.KEY_DOWN),
    LEFT(11, NativeSaturnCore.KEY_LEFT),
    RIGHT(12, NativeSaturnCore.KEY_RIGHT),

    PAUSE(-1),
    FAST_FORWARD(-1),
    RESET(-1),
    TOGGLE_SOFT_INPUT(-1),
    CYCLE_LAYOUT(-1),
    QUICK_SAVE(-1),
    QUICK_LOAD(-1),
    REWIND(-1),
    HOLD_FAST_FORWARD(-1),
    TRANSLATE(-1),
    TOGGLE_EXTRA_BUTTONS(-1),
    LOCK_ROTATION(-1),
    TOGGLE_ANALOG_STICK(-1),
    SLOW_MOTION(-1),
    FRAME_ADVANCE(-1),
    TAKE_SCREENSHOT(-1),
    TOGGLE_HARDWARE_TURBO(-1),
    DISC_SWAP(-1),
    COMBO_1(-1),
    COMBO_2(-1);

    val isSystemInput: Boolean
        get() = keyCode != -1

    companion object {
        val SYSTEM_BUTTONS = listOf(A, B, C, X, Y, Z, L, R, START, LEFT, RIGHT, UP, DOWN)
    }
}
