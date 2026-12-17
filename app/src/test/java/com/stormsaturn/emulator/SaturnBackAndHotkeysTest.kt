package com.stormsaturn.emulator

import android.view.MotionEvent
import com.stormsaturn.emulator.domain.model.ControllerConfiguration
import com.stormsaturn.emulator.domain.model.Input
import com.stormsaturn.emulator.domain.model.InputConfig
import com.stormsaturn.emulator.ui.emulator.input.RewindHoldDriver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SaturnBackAndHotkeysTest {

    private fun resolveAppFile(relativePath: String): File {
        val candidates = listOf(File(relativePath), File("app/$relativePath"))
        return candidates.firstOrNull { it.exists() }
            ?: error("Could not locate $relativePath from ${File(".").absolutePath}")
    }

    @Test
    fun `continuous rewindHoldActive steps rewind every frame while RS Right held steady and stops cleanly on release`() {
        val rsRight = InputConfig.Assignment.Axis(
            deviceId = null,
            axisCode = MotionEvent.AXIS_Z,
            direction = InputConfig.Assignment.Axis.Direction.POSITIVE,
        )
        val cfg = ControllerConfiguration(
            listOf(InputConfig(Input.REWIND, assignment = rsRight)),
        )
        val activeAssignments = LinkedHashSet<InputConfig.Assignment.Axis>()
        val driver = RewindHoldDriver()

        // Single ACTION_MOVE deflecting Right Stick Right past press threshold (>= 0.45f)
        val pressedInputs = cfg.matchingAxisInputs(activeAssignments) { axis ->
            if (axis == MotionEvent.AXIS_Z) 0.85f else 0f
        }
        assertTrue(Input.REWIND in pressedInputs)
        driver.setHoldActive(true)

        var availFrames = 50
        var rewindSteps = 0
        var forwardRuns = 0
        var audioFlushes = 0
        val activeTransitions = mutableListOf<Boolean>()

        // Simulate 12 emulation loop frames with ZERO new MotionEvent.ACTION_MOVE events
        repeat(12) {
            val action = driver.stepFrame(
                hardcoreMode = false,
                availableRewindFrames = { availFrames },
                onRewindActiveChanged = { active -> activeTransitions.add(active) },
                onRewindStep = {
                    availFrames--
                    rewindSteps++
                    true
                },
                onFlushAudioOnRelease = { audioFlushes++ },
            )
            assertEquals(RewindHoldDriver.FrameAction.STEP_REWIND, action)
        }
        assertEquals(12, rewindSteps)
        assertEquals(listOf(true), activeTransitions)
        assertEquals(0, audioFlushes)

        // Release RS Right below release threshold (< 0.30f)
        val releasedInputs = cfg.matchingAxisInputs(activeAssignments) { axis ->
            if (axis == MotionEvent.AXIS_Z) 0.12f else 0f
        }
        assertFalse(Input.REWIND in releasedInputs)
        driver.setHoldActive(false)

        // Next emulation frame must deactivate rewind, flush audio, and resume forward execution
        val nextAction = driver.stepFrame(
            hardcoreMode = false,
            availableRewindFrames = { availFrames },
            onRewindActiveChanged = { active -> activeTransitions.add(active) },
            onRewindStep = {
                rewindSteps++
                true
            },
            onFlushAudioOnRelease = { audioFlushes++ },
        )
        if (nextAction == RewindHoldDriver.FrameAction.RUN_FORWARD) {
            forwardRuns++
        }
        assertEquals(1, forwardRuns)
        assertEquals(12, rewindSteps)
        assertEquals(listOf(true, false), activeTransitions)
        assertEquals(1, audioFlushes)

        // Verify reset() on pause/disconnect also clears hold state cleanly
        driver.setHoldActive(true)
        driver.stepFrame(
            hardcoreMode = false,
            availableRewindFrames = { availFrames },
            onRewindActiveChanged = { active -> activeTransitions.add(active) },
            onRewindStep = { true },
            onFlushAudioOnRelease = { audioFlushes++ },
        )
        assertTrue(driver.isHoldActive())
        driver.reset(
            onRewindActiveChanged = { active -> activeTransitions.add(active) },
            onFlushAudioOnRelease = { audioFlushes++ },
        )
        assertFalse(driver.isHoldActive())
        assertEquals(listOf(true, false, true, false), activeTransitions)
        assertEquals(2, audioFlushes)
    }

    @Test
    fun `every configurableInput hotkey has a non-stubbed handler and TOGGLE_SOFT_INPUT is present`() {
        assertTrue(
            "Input.TOGGLE_SOFT_INPUT must be in ControllerConfiguration.configurableInput",
            Input.TOGGLE_SOFT_INPUT in ControllerConfiguration.configurableInput,
        )

        val setupScreenSrc = resolveAppFile("src/main/java/com/stormsaturn/emulator/ui/inputsetup/ui/InputSetupScreen.kt")
            .readText(Charsets.UTF_8)
        assertTrue(
            "InputSetupScreen must expose Input.TOGGLE_SOFT_INPUT label",
            setupScreenSrc.contains("Input.TOGGLE_SOFT_INPUT -> R.string.input_toggle_soft_input"),
        )

        val activitySrc = resolveAppFile("src/main/java/com/stormsaturn/emulator/ui/emulator/EmulatorActivity.kt")
            .readText(Charsets.UTF_8)
        val fnStart = activitySrc.indexOf("private fun handlePhysicalFrontendInput(")
        assertTrue("handlePhysicalFrontendInput not found", fnStart >= 0)
        val fnEnd = activitySrc.indexOf("\n    private fun reloadControllerConfiguration(", startIndex = fnStart)
        assertTrue("handlePhysicalFrontendInput end marker not found", fnEnd > fnStart)
        val fnBody = activitySrc.substring(fnStart, fnEnd)

        assertFalse(
            "handlePhysicalFrontendInput must not contain stub else -> Unit",
            fnBody.contains("else -> Unit") || fnBody.contains("else -> {}"),
        )

        val nonSystemHotkeys = ControllerConfiguration.configurableInput.filter { !it.isSystemInput }
        assertTrue(nonSystemHotkeys.size >= 18)
        for (hotkey in nonSystemHotkeys) {
            val branchMarker = "Input.${hotkey.name} ->"
            assertTrue("Missing handler branch for $branchMarker", fnBody.contains(branchMarker))
            assertFalse(
                "Handler for $branchMarker must not be a Unit stub",
                fnBody.contains("$branchMarker Unit"),
            )
        }

        // BUG 1 invariants: OnBackPressedCallback registered in onCreate, KEYCODE_BACK handled, no double-toggle
        val onCreateBody = activitySrc.substring(
            activitySrc.indexOf("override fun onCreate("),
            activitySrc.indexOf("private fun initializeSessionWithRom("),
        )
        assertTrue(onCreateBody.contains("onBackPressedDispatcher.addCallback"))
        assertTrue(activitySrc.contains("code == KeyEvent.KEYCODE_BACK"))
        assertTrue(activitySrc.contains("onBackPressedDispatcher.onBackPressed()"))

        val pauseOverlaySrc = resolveAppFile("src/main/java/com/stormsaturn/emulator/ui/emulator/ui/SaturnPauseMenuOverlay.kt")
            .readText(Charsets.UTF_8)
        assertFalse(
            "SaturnPauseMenuOverlay onPreviewKeyEvent must not intercept Key.Back alongside BackHandler",
            pauseOverlaySrc.contains("Key.Back"),
        )
    }

    @Test
    fun `axis edge tracking hysteresis and trigger normalization handle resting -1_0f triggers`() {
        val rsRight = InputConfig.Assignment.Axis(null, MotionEvent.AXIS_Z, InputConfig.Assignment.Axis.Direction.POSITIVE)
        val lsLeft = InputConfig.Assignment.Axis(null, MotionEvent.AXIS_X, InputConfig.Assignment.Axis.Direction.NEGATIVE)
        val lTrig = InputConfig.Assignment.Axis(null, MotionEvent.AXIS_LTRIGGER, InputConfig.Assignment.Axis.Direction.POSITIVE)

        val cfg = ControllerConfiguration(
            listOf(
                InputConfig(Input.REWIND, assignment = rsRight),
                InputConfig(Input.LEFT, assignment = lsLeft),
                InputConfig(Input.L, assignment = lTrig),
            ),
        )
        val activeAssignments = LinkedHashSet<InputConfig.Assignment.Axis>()

        // Below press threshold (0.45f): must NOT trigger
        var active = cfg.matchingAxisInputs(activeAssignments) { axis ->
            when (axis) {
                MotionEvent.AXIS_Z -> 0.40f
                MotionEvent.AXIS_X -> -0.40f
                else -> 0f
            }
        }
        assertTrue(active.isEmpty())
        assertTrue(activeAssignments.isEmpty())

        // Crosses press threshold (>= 0.45f): triggers
        active = cfg.matchingAxisInputs(activeAssignments) { axis ->
            when (axis) {
                MotionEvent.AXIS_Z -> 0.45f
                MotionEvent.AXIS_X -> -0.50f
                else -> 0f
            }
        }
        assertEquals(setOf(Input.REWIND, Input.LEFT), active)
        assertEquals(setOf(rsRight, lsLeft), activeAssignments)

        // Drops into hysteresis band [0.30f, 0.45f): MUST STAY ACTIVE
        active = cfg.matchingAxisInputs(activeAssignments) { axis ->
            when (axis) {
                MotionEvent.AXIS_Z -> 0.31f
                MotionEvent.AXIS_X -> -0.30f
                else -> 0f
            }
        }
        assertEquals(setOf(Input.REWIND, Input.LEFT), active)

        // Drops below release threshold (< 0.30f): MUST RELEASE
        active = cfg.matchingAxisInputs(activeAssignments) { axis ->
            when (axis) {
                MotionEvent.AXIS_Z -> 0.29f
                MotionEvent.AXIS_X -> -0.29f
                else -> 0f
            }
        }
        assertTrue(active.isEmpty())
        assertTrue(activeAssignments.isEmpty())

        // Trigger normalization for controllers whose triggers rest at -1.0f (range [-1.0f, 1.0f])
        assertTrue(ControllerConfiguration.isTriggerAxis(MotionEvent.AXIS_LTRIGGER))
        assertTrue(ControllerConfiguration.isTriggerAxis(MotionEvent.AXIS_RTRIGGER))
        assertTrue(ControllerConfiguration.isTriggerAxis(MotionEvent.AXIS_BRAKE))
        assertTrue(ControllerConfiguration.isTriggerAxis(MotionEvent.AXIS_GAS))
        assertFalse(ControllerConfiguration.isTriggerAxis(MotionEvent.AXIS_Z))

        assertEquals(0.0f, ControllerConfiguration.normalizeTriggerValue(-1.0f, -1.0f, 1.0f), 0.001f)
        assertEquals(0.5f, ControllerConfiguration.normalizeTriggerValue(0.0f, -1.0f, 1.0f), 0.001f)
        assertEquals(1.0f, ControllerConfiguration.normalizeTriggerValue(1.0f, -1.0f, 1.0f), 0.001f)

        // Normalized trigger resting at -1.0f -> 0.0f does not fire; half-pressed 0.0f -> 0.5f fires L
        active = cfg.matchingAxisInputs(activeAssignments) { axis ->
            if (axis == MotionEvent.AXIS_LTRIGGER) {
                ControllerConfiguration.normalizeTriggerValue(-1.0f, -1.0f, 1.0f)
            } else {
                0f
            }
        }
        assertTrue(active.isEmpty())

        active = cfg.matchingAxisInputs(activeAssignments) { axis ->
            if (axis == MotionEvent.AXIS_LTRIGGER) {
                ControllerConfiguration.normalizeTriggerValue(0.0f, -1.0f, 1.0f)
            } else {
                0f
            }
        }
        assertEquals(setOf(Input.L), active)
    }
}
