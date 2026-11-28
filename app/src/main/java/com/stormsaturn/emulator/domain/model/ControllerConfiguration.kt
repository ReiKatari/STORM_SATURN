package com.stormsaturn.emulator.domain.model

class ControllerConfiguration(
    configList: List<InputConfig>,
) {
    companion object {
        private val configurableInput = listOf(
            Input.A,
            Input.B,
            Input.C,
            Input.X,
            Input.Y,
            Input.Z,
            Input.L,
            Input.R,
            Input.START,
            Input.LEFT,
            Input.RIGHT,
            Input.UP,
            Input.DOWN,
            Input.PAUSE,
            Input.FAST_FORWARD,
            Input.HOLD_FAST_FORWARD,
            Input.RESET,
            Input.DISC_SWAP,
            Input.COMBO_1,
            Input.COMBO_2,
            Input.CYCLE_LAYOUT,
            Input.QUICK_SAVE,
            Input.QUICK_LOAD,
            Input.REWIND,
            Input.TRANSLATE,
            Input.LOCK_ROTATION,
            Input.TOGGLE_EXTRA_BUTTONS,
            Input.TOGGLE_ANALOG_STICK,
            Input.SLOW_MOTION,
            Input.FRAME_ADVANCE,
            Input.TAKE_SCREENSHOT,
            Input.TOGGLE_HARDWARE_TURBO,
        )
    }

    val inputMapper: List<InputConfig> = configurableInput.map { input ->
        configList.firstOrNull { it.input == input } ?: InputConfig(input)
    }

    fun getInputAssignments(input: Input): List<InputConfig.Assignment>? {
        return inputMapper.firstOrNull { it.input == input && it.hasKeyAssigned() }?.let {
            listOfNotNull(
                it.assignment.takeIf { a -> a != InputConfig.Assignment.None },
                it.altAssignment.takeIf { a -> a != InputConfig.Assignment.None },
            )
        }
    }

    fun keyToInput(key: Int): Input? {
        for (config in inputMapper) {
            val assignments = listOf(config.assignment, config.altAssignment)
            if (assignments.any { (it as? InputConfig.Assignment.Key)?.keyCode == key }) {
                return config.input
            }
        }
        return null
    }

    fun axisToInput(axis: Int, direction: InputConfig.Assignment.Axis.Direction): Input? {
        return inputMapper.firstOrNull { config ->
            val assignments = listOf(config.assignment, config.altAssignment)
            assignments.any {
                (it as? InputConfig.Assignment.Axis)?.let { ax ->
                    ax.axisCode == axis && ax.direction == direction
                } ?: false
            }
        }?.input
    }

    fun chordToInput(modifierKey: Int, triggerKey: Int): Input? {
        for (config in inputMapper) {
            val assignments = listOf(config.assignment, config.altAssignment)
            for (assignment in assignments) {
                if (assignment is InputConfig.Assignment.Chord &&
                    assignment.modifierKeyCode == modifierKey &&
                    assignment.triggerKeyCode == triggerKey
                ) {
                    return config.input
                }
            }
        }
        return null
    }

    fun copy(): ControllerConfiguration {
        return ControllerConfiguration(
            configList = inputMapper.map { it.copy() },
        )
    }
}
