package com.stormsaturn.emulator.domain.model

import android.view.MotionEvent

class ControllerConfiguration(
    configList: List<InputConfig>,
) {
    companion object {
        const val DEFAULT_AXIS_PRESS_THRESHOLD = 0.45f
        const val DEFAULT_AXIS_RELEASE_THRESHOLD = 0.30f

        val configurableInput = listOf(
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
            Input.TOGGLE_SOFT_INPUT,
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

        fun isTriggerAxis(axisCode: Int): Boolean {
            return axisCode == MotionEvent.AXIS_LTRIGGER ||
                axisCode == MotionEvent.AXIS_RTRIGGER ||
                axisCode == MotionEvent.AXIS_BRAKE ||
                axisCode == MotionEvent.AXIS_GAS
        }

        fun normalizeTriggerValue(
            rawValue: Float,
            minValue: Float = 0f,
            maxValue: Float = 1f,
        ): Float {
            return if (maxValue > minValue) {
                ((rawValue - minValue) / (maxValue - minValue)).coerceIn(0f, 1f)
            } else {
                rawValue.coerceIn(0f, 1f)
            }
        }

        fun applyUniqueAssignment(
            configs: List<InputConfig>,
            targetInput: Input,
            assignment: InputConfig.Assignment,
        ): List<InputConfig> {
            val targetIndex = configs.indexOfFirst { it.input == targetInput }
            if (targetIndex < 0) return configs
            return configs.mapIndexed { idx, cfg ->
                if (idx == targetIndex) {
                    when (assignment) {
                        InputConfig.Assignment.None -> cfg.copy(
                            assignment = InputConfig.Assignment.None,
                            altAssignment = InputConfig.Assignment.None,
                        )
                        else -> {
                            var primary = cfg.assignment
                            var secondary = cfg.altAssignment
                            if (primary == InputConfig.Assignment.None || primary == assignment) {
                                primary = assignment
                            } else {
                                secondary = assignment
                            }
                            cfg.copy(assignment = primary, altAssignment = secondary)
                        }
                    }
                } else if (assignment !is InputConfig.Assignment.None) {
                    val primaryMatches = cfg.assignment == assignment
                    val altMatches = cfg.altAssignment == assignment
                    when {
                        primaryMatches && altMatches -> cfg.copy(
                            assignment = InputConfig.Assignment.None,
                            altAssignment = InputConfig.Assignment.None,
                        )
                        primaryMatches -> cfg.copy(
                            assignment = cfg.altAssignment,
                            altAssignment = InputConfig.Assignment.None,
                        )
                        altMatches -> cfg.copy(altAssignment = InputConfig.Assignment.None)
                        else -> cfg
                    }
                } else {
                    cfg
                }
            }
        }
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
        val matches = inputMapper.filter { config ->
            val assignments = listOf(config.assignment, config.altAssignment)
            assignments.any { (it as? InputConfig.Assignment.Key)?.keyCode == key }
        }.map { it.input }
        return matches.firstOrNull { it != Input.FAST_FORWARD } ?: matches.firstOrNull()
    }

    fun matchingAxisInputs(
        axisValueProvider: (Int) -> Float,
        threshold: Float = DEFAULT_AXIS_PRESS_THRESHOLD,
    ): Set<Input> {
        val active = LinkedHashSet<Input>()
        for (config in inputMapper) {
            val assignments = listOf(config.assignment, config.altAssignment)
            val isTriggered = assignments.any { a ->
                val ax = a as? InputConfig.Assignment.Axis ?: return@any false
                isAxisTriggered(ax, axisValueProvider(ax.axisCode), threshold)
            }
            if (isTriggered) {
                active.add(config.input)
            }
        }
        return active
    }

    fun matchingAxisInputs(
        activeAxisAssignments: MutableSet<InputConfig.Assignment.Axis>,
        pressThreshold: Float = DEFAULT_AXIS_PRESS_THRESHOLD,
        releaseThreshold: Float = DEFAULT_AXIS_RELEASE_THRESHOLD,
        axisValueProvider: (Int) -> Float,
    ): Set<Input> {
        val nextAssignments = LinkedHashSet<InputConfig.Assignment.Axis>()
        val activeInputs = LinkedHashSet<Input>()
        for (config in inputMapper) {
            val assignments = listOf(config.assignment, config.altAssignment)
            var inputActive = false
            for (a in assignments) {
                val ax = a as? InputConfig.Assignment.Axis ?: continue
                val threshold = if (ax in activeAxisAssignments) releaseThreshold else pressThreshold
                if (isAxisTriggered(ax, axisValueProvider(ax.axisCode), threshold)) {
                    nextAssignments.add(ax)
                    inputActive = true
                }
            }
            if (inputActive) {
                activeInputs.add(config.input)
            }
        }
        activeAxisAssignments.clear()
        activeAxisAssignments.addAll(nextAssignments)
        return activeInputs
    }

    private fun isAxisTriggered(
        axis: InputConfig.Assignment.Axis,
        value: Float,
        threshold: Float,
    ): Boolean {
        return when (axis.direction) {
            InputConfig.Assignment.Axis.Direction.POSITIVE -> value >= threshold
            InputConfig.Assignment.Axis.Direction.NEGATIVE -> value <= -threshold
        }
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
