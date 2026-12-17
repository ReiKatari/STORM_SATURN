package com.stormsaturn.emulator.ui.emulator.input

import android.os.Handler
import android.os.Looper

/**
 * Unified 3-gesture state machine for Fast-Forward and Rewind hotkeys:
 * - Single short tap (< 260ms): toggle ON / OFF immediately on release.
 * - Press-and-hold (>= 260ms): momentary active while held, deactivates on release (never opens wheel).
 * - Fast double-tap (2nd down <= 280ms after 1st short tap up): restores pre-tap toggle state and opens radial wheel.
 */
class SpeedHotkeyGestureController(
    private val isCurrentlyActive: () -> Boolean,
    private val onSetActive: (Boolean) -> Unit,
    private val onOpenSpeedWheel: () -> Unit,
    private val scheduler: Scheduler = MainHandlerScheduler(),
) {
    interface Scheduler {
        fun postDelayed(delayMs: Long, action: Runnable): Any
        fun cancel(token: Any)
    }

    class MainHandlerScheduler : Scheduler {
        private val handler: Handler by lazy { Handler(Looper.getMainLooper()) }
        override fun postDelayed(delayMs: Long, action: Runnable): Any {
            handler.postDelayed(action, delayMs)
            return action
        }

        override fun cancel(token: Any) {
            if (token is Runnable) {
                handler.removeCallbacks(token)
            }
        }
    }

    companion object {
        const val HOLD_THRESHOLD_MS = 260L
        const val DOUBLE_TAP_WINDOW_MS = 280L
    }

    private var isPressed = false
    private var holdActivated = false
    private var awaitingSecondTap = false
    private var consumedAsDoubleTap = false
    private var preTapActive = false

    private var holdTimerToken: Any? = null
    private var doubleTapExpireToken: Any? = null

    fun onDown() {
        if (awaitingSecondTap) {
            cancelDoubleTapTimer()
            awaitingSecondTap = false
            consumedAsDoubleTap = true
            isPressed = true
            holdActivated = false
            onSetActive(preTapActive)
            onOpenSpeedWheel()
            return
        }

        preTapActive = isCurrentlyActive()
        isPressed = true
        holdActivated = false
        consumedAsDoubleTap = false
        cancelHoldTimer()

        holdTimerToken = scheduler.postDelayed(
            HOLD_THRESHOLD_MS,
            Runnable {
                holdTimerToken = null
                if (isPressed && !consumedAsDoubleTap) {
                    holdActivated = true
                    onSetActive(true)
                }
            },
        )
    }

    fun onUp(insideBounds: Boolean = true) {
        cancelHoldTimer()
        val wasPressed = isPressed
        isPressed = false

        if (consumedAsDoubleTap) {
            consumedAsDoubleTap = false
            return
        }
        if (!wasPressed) return

        if (holdActivated) {
            holdActivated = false
            awaitingSecondTap = false
            onSetActive(false)
            return
        }

        if (!insideBounds) {
            awaitingSecondTap = false
            return
        }

        val next = !preTapActive
        onSetActive(next)

        cancelDoubleTapTimer()
        awaitingSecondTap = true
        doubleTapExpireToken = scheduler.postDelayed(
            DOUBLE_TAP_WINDOW_MS,
            Runnable {
                doubleTapExpireToken = null
                awaitingSecondTap = false
            },
        )
    }

    fun onCancel() {
        cancelHoldTimer()
        cancelDoubleTapTimer()
        val wasHold = holdActivated
        isPressed = false
        holdActivated = false
        awaitingSecondTap = false
        consumedAsDoubleTap = false
        if (wasHold) {
            onSetActive(false)
        }
    }

    private fun cancelHoldTimer() {
        holdTimerToken?.let { scheduler.cancel(it) }
        holdTimerToken = null
    }

    private fun cancelDoubleTapTimer() {
        doubleTapExpireToken?.let { scheduler.cancel(it) }
        doubleTapExpireToken = null
    }
}
