package com.stormsaturn.emulator

import com.stormsaturn.emulator.core.NativeSaturnCore
import com.stormsaturn.emulator.ui.emulator.input.GamepadPortRouter
import com.stormsaturn.emulator.ui.emulator.input.RewindHoldDriver
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class StormSaturnV240DirectivesTest {

    private fun resolveRepoFile(relativePath: String): File {
        val trimmedApp = relativePath.removePrefix("app/")
        return listOf(File(relativePath), File(trimmedApp), File("../$relativePath"))
            .firstOrNull { it.exists() }
            ?: error("Could not locate $relativePath from ${File(".").absolutePath}")
    }

    @Test
    fun `rewindHoldDriver fractional accumulator steps accurately for 0_5x through 4x`() {
        fun countStepsForSpeed(speed: Float, frames: Int): Int {
            val driver = RewindHoldDriver()
            driver.setHoldActive(true)
            var avail = 200
            var steps = 0
            repeat(frames) {
                val action = driver.stepFrame(
                    hardcoreMode = false,
                    availableRewindFrames = { avail },
                    onRewindActiveChanged = {},
                    onRewindStep = {
                        avail--
                        steps++
                        true
                    },
                    speedMultiplier = speed,
                )
                assertEquals(RewindHoldDriver.FrameAction.STEP_REWIND, action)
            }
            return steps
        }

        assertEquals(5, countStepsForSpeed(0.5f, 10))
        assertEquals(10, countStepsForSpeed(1.0f, 10))
        assertEquals(15, countStepsForSpeed(1.5f, 10))
        assertEquals(20, countStepsForSpeed(2.0f, 10))
        assertEquals(30, countStepsForSpeed(3.0f, 10))
        assertEquals(40, countStepsForSpeed(4.0f, 10))
    }

    @Test
    fun `gamepadPortRouter routes second controller to port 1 and respects swap and virtual port`() {
        val devices = listOf(101, 202)
        assertEquals(0, GamepadPortRouter.resolvePortForDevice(101, devices, swapPorts = false))
        assertEquals(1, GamepadPortRouter.resolvePortForDevice(202, devices, swapPorts = false))
        assertEquals(1, GamepadPortRouter.resolvePortForDevice(101, devices, swapPorts = true))
        assertEquals(0, GamepadPortRouter.resolvePortForDevice(202, devices, swapPorts = true))

        val p1Mask = GamepadPortRouter.combineMasksForPort(
            port = 0,
            activeVirtualPort = 1,
            touchMask = NativeSaturnCore.KEY_A,
            physicalMaskP1 = NativeSaturnCore.KEY_B,
            physicalAxisMaskP1 = 0,
            physicalComboMaskP1 = 0,
            physicalMaskP2 = NativeSaturnCore.KEY_C,
            physicalAxisMaskP2 = 0,
            physicalComboMaskP2 = 0,
        )
        val p2Mask = GamepadPortRouter.combineMasksForPort(
            port = 1,
            activeVirtualPort = 1,
            touchMask = NativeSaturnCore.KEY_A,
            physicalMaskP1 = NativeSaturnCore.KEY_B,
            physicalAxisMaskP1 = 0,
            physicalComboMaskP1 = 0,
            physicalMaskP2 = NativeSaturnCore.KEY_C,
            physicalAxisMaskP2 = 0,
            physicalComboMaskP2 = 0,
        )
        assertEquals(NativeSaturnCore.KEY_B, p1Mask)
        assertEquals(NativeSaturnCore.KEY_A or NativeSaturnCore.KEY_C, p2Mask)
    }

    @Test
    fun `every shader catalog preset resolves to an existing slangp file including dot_glsl`() {
        val shadersRoot = resolveRepoFile("app/src/main/assets/shaders")
        val catalogFile = File(shadersRoot, "shaders_catalog.json")
        val arr = JsonParser.parseString(catalogFile.readText(Charsets.UTF_8)).asJsonArray
        assertTrue(arr.size() >= 45)

        var foundDotGlsl = false
        for (i in 0 until arr.size()) {
            val o = arr.get(i).asJsonObject
            val id = o.get("id").asString
            val presetPath = o.get("presetPath").asString
            assertTrue("Catalog entry $id must point to .slangp, got $presetPath", presetPath.endsWith(".slangp"))
            val f = File(shadersRoot, presetPath)
            assertTrue("Missing preset file for $id at ${f.absolutePath}", f.isFile)
            if (id == "dot_glsl") {
                foundDotGlsl = true
                assertEquals("handheld/dot.slangp", presetPath)
            }
        }
        assertTrue("dot_glsl entry must exist in shaders_catalog.json", foundDotGlsl)
    }

    @Test
    fun `retroArchShaderDialogs and picker screens have zero horizontal platform strips and clean source invariants`() {
        val bezelPicker = resolveRepoFile("app/src/main/java/com/stormsaturn/emulator/ui/emulator/skin/SaturnBezelPickerDialog.kt").readText()
        val skinPicker = resolveRepoFile("app/src/main/java/com/stormsaturn/emulator/ui/emulator/skin/SaturnSkinPickerDialog.kt").readText()
        val sgwStore = resolveRepoFile("app/src/main/java/com/stormsaturn/emulator/sgw/SgwStoreScreen.kt").readText()
        val shaderDialogs = resolveRepoFile("app/src/main/java/com/stormsaturn/emulator/ui/settings/RetroArchShaderDialogs.kt").readText()

        assertFalse(bezelPicker.contains("horizontalScroll"))
        assertTrue(bezelPicker.contains("StormPlatformDropdown"))
        assertFalse(skinPicker.contains("horizontalScroll"))
        assertTrue(skinPicker.contains("StormPlatformDropdown"))
        assertFalse(sgwStore.contains("LazyRow("))
        assertTrue(sgwStore.contains("StormPlatformDropdown"))
        assertFalse(shaderDialogs.contains("LazyRow("))
        assertFalse(shaderDialogs.contains("horizontalScroll"))
        assertTrue(shaderDialogs.contains("StormPlatformDropdown"))
    }
}
