package com.stormsaturn.emulator.ui.common.views

import com.stormsaturn.emulator.domain.model.Input

interface IAnimatedInputView {
    fun updatePressedInputs(pressedInputs: Set<Input>)
}
