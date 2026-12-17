package com.stormsaturn.emulator.ui.emulator.input

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Pure frame-loop coordinator for continuous hold-rewind and latched toggle-rewind across Android emulation ticks.
 * Supports fractional rewind speed multipliers (0.5x..4x) via an accumulator while ensuring
 * holding or toggling rewind steps smoothly, auto-disables latched rewind when buffer empties,
 * and cleanly flushes audio on release.
 */
class RewindHoldDriver {
    val rewindHoldActive = AtomicBoolean(false)
    val rewindToggleActive = AtomicBoolean(false)
    @Volatile
    private var wasRewinding = false
    @Volatile
    private var stepAccumulator: Float = 0f

    enum class FrameAction {
        RUN_FORWARD,
        STEP_REWIND,
        HOLD_WAIT_EMPTY,
    }

    fun setHoldActive(active: Boolean) {
        rewindHoldActive.set(active)
    }

    fun isHoldActive(): Boolean = rewindHoldActive.get()

    fun setToggleActive(active: Boolean) {
        rewindToggleActive.set(active)
    }

    fun isToggleActive(): Boolean = rewindToggleActive.get()

    fun isAnyRewindActive(): Boolean = rewindHoldActive.get() || rewindToggleActive.get()

    fun stepFrame(
        hardcoreMode: Boolean,
        availableRewindFrames: () -> Int,
        onRewindActiveChanged: (Boolean) -> Unit,
        onRewindStep: () -> Boolean,
        onFlushAudioOnRelease: () -> Unit = {},
        speedMultiplier: Float = 1.0f,
        rewindInterval: Int = 1,
    ): FrameAction {
        if (rewindHoldActive.get() || rewindToggleActive.get()) {
            if (hardcoreMode) {
                rewindHoldActive.set(false)
                rewindToggleActive.set(false)
                stepAccumulator = 0f
                if (wasRewinding) {
                    wasRewinding = false
                    onRewindActiveChanged(false)
                    onFlushAudioOnRelease()
                }
                return FrameAction.RUN_FORWARD
            }
            if (availableRewindFrames() <= 0) {
                stepAccumulator = 0f
                if (!rewindHoldActive.get()) {
                    rewindToggleActive.set(false)
                    if (wasRewinding) {
                        wasRewinding = false
                        onRewindActiveChanged(false)
                        onFlushAudioOnRelease()
                    }
                    return FrameAction.RUN_FORWARD
                }
                if (!wasRewinding) {
                    wasRewinding = true
                    onRewindActiveChanged(true)
                }
                return FrameAction.HOLD_WAIT_EMPTY
            }
            if (!wasRewinding) {
                wasRewinding = true
                stepAccumulator = 0f
                onRewindActiveChanged(true)
            }
            val m = speedMultiplier.coerceIn(0.5f, 4.0f)
            val safeSpeed = (when { m <= 0.55f -> 0.20f; m <= 1.05f -> 0.50f; m <= 1.55f -> 1.00f; m <= 2.05f -> 1.50f; m <= 3.05f -> 2.50f; else -> 4.00f }) / rewindInterval.coerceIn(1, 16).toFloat()
            stepAccumulator += safeSpeed
            var steppedAny = false
            while (stepAccumulator >= 1.0f && availableRewindFrames() > 0) {
                stepAccumulator -= 1.0f
                if (onRewindStep()) {
                    steppedAny = true
                } else {
                    break
                }
            }
            if (!rewindHoldActive.get() && availableRewindFrames() <= 0) {
                rewindToggleActive.set(false)
                stepAccumulator = 0f
                if (wasRewinding) {
                    wasRewinding = false
                    onRewindActiveChanged(false)
                    onFlushAudioOnRelease()
                }
            }
            return if (steppedAny || stepAccumulator > 0f) {
                FrameAction.STEP_REWIND
            } else {
                FrameAction.HOLD_WAIT_EMPTY
            }
        }
        stepAccumulator = 0f
        if (wasRewinding) {
            wasRewinding = false
            onRewindActiveChanged(false)
            onFlushAudioOnRelease()
        }
        return FrameAction.RUN_FORWARD
    }

    fun reset(onRewindActiveChanged: (Boolean) -> Unit = {}, onFlushAudioOnRelease: () -> Unit = {}) {
        rewindHoldActive.set(false)
        rewindToggleActive.set(false)
        stepAccumulator = 0f
        if (wasRewinding) {
            wasRewinding = false
            onRewindActiveChanged(false)
            onFlushAudioOnRelease()
        }
    }
}
