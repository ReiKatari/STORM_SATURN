package com.stormsaturn.emulator.domain.model.input

enum class LeftControlMode(val prefValue: Int) {
    DPAD_OR_LEVER(0),
    VIRTUAL_STICK(1),
    FLOATING_STICK(2);

    companion object {
        const val PREF_KEY = "input_left_control_mode"

        fun fromPrefValue(value: Int): LeftControlMode =
            entries.firstOrNull { it.prefValue == value } ?: DPAD_OR_LEVER

        fun allowedModes(isArcadeSystem: Boolean): List<LeftControlMode> =
            if (isArcadeSystem) {
                listOf(DPAD_OR_LEVER, FLOATING_STICK)
            } else {
                listOf(DPAD_OR_LEVER, VIRTUAL_STICK, FLOATING_STICK)
            }

        fun normalize(mode: LeftControlMode, isArcadeSystem: Boolean): LeftControlMode =
            if (isArcadeSystem && mode == VIRTUAL_STICK) DPAD_OR_LEVER else mode

        fun cycleNext(current: LeftControlMode, isArcadeSystem: Boolean): LeftControlMode {
            val allowed = allowedModes(isArcadeSystem)
            val norm = normalize(current, isArcadeSystem)
            val idx = allowed.indexOf(norm)
            return if (idx < 0) allowed.first() else allowed[(idx + 1) % allowed.size]
        }
    }
}
