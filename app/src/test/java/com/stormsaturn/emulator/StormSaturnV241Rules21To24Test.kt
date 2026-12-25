package com.stormsaturn.emulator

import android.content.ContextWrapper
import android.content.SharedPreferences
import android.view.InputDevice
import com.stormsaturn.emulator.core.NativeSaturnCore
import com.stormsaturn.emulator.domain.model.Point
import com.stormsaturn.emulator.domain.model.SaturnConsoleSystem
import com.stormsaturn.emulator.domain.model.SaturnCoreEngine
import com.stormsaturn.emulator.domain.model.input.LeftControlMode
import com.stormsaturn.emulator.domain.model.layout.Insets
import com.stormsaturn.emulator.domain.model.layout.LayoutComponent
import com.stormsaturn.emulator.domain.model.layout.LayoutDisplay
import com.stormsaturn.emulator.domain.model.layout.LayoutDisplayPair
import com.stormsaturn.emulator.domain.model.layout.UILayoutVariant
import com.stormsaturn.emulator.domain.model.ui.Orientation
import com.stormsaturn.emulator.impl.ScreenUnitsConverter
import com.stormsaturn.emulator.impl.layout.DefaultLayoutProvider
import com.stormsaturn.emulator.ui.emulator.input.ConnectedControllerManager
import com.stormsaturn.emulator.ui.emulator.input.GamepadPortRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StormSaturnV241Rules21To24Test {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun resolveRepoFile(relativeFromRepo: String): File {
        val norm = relativeFromRepo.replace('/', File.separatorChar)
        val trimmed = norm.removePrefix("app${File.separatorChar}")
        return listOf(File(norm), File(trimmed), File("..${File.separatorChar}$norm"))
            .firstOrNull { it.exists() }
            ?: error("Missing file: $relativeFromRepo")
    }

    private fun fakeContext(): ContextWrapper {
        val dir = tempFolder.newFolder("v241_${System.nanoTime()}")
        return object : ContextWrapper(null) {
            override fun getPackageName(): String = "com.stormsaturn.emulator.test"
            override fun getFilesDir(): File = dir
            override fun getExternalFilesDir(type: String?): File = dir
            override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences =
                throw UnsupportedOperationException("unused")
        }
    }

    @Test
    fun version241_harmonizedAcrossAndroidCoreAndWindows() {
        val appCfg = resolveRepoFile("buildSrc/src/main/kotlin/AppConfig.kt").readText()
        assertTrue(appCfg.contains("versionCode = 20416"))
        assertTrue(appCfg.contains("""versionName = "2.4.16""""))

        for (engine in SaturnCoreEngine.entries) {
            assertEquals("2.4.16", engine.version)
        }

        val coreHeader = resolveRepoFile("core/include/storm_saturn_core.h").readText()
        assertTrue(coreHeader.contains("""#define STORM_SATURN_VERSION_STRING "2.4.16""""))
        val winCargo = resolveRepoFile("windows/Cargo.toml").readText()
        assertTrue(winCargo.contains("""version = "2.4.16""""))
        val winPs1 = resolveRepoFile("windows/Build_Installer.ps1").readText()
        assertTrue(winPs1.contains("Cargo.toml"))
        val winInstaller = resolveRepoFile("windows/installer/Program.cs").readText()
        assertTrue(winInstaller.contains("""AppVersion = "2.4.16""""))
    }

    @Test
    fun rule21_compactBackButtonAndFullHeightLandscapeSheets() {
        val backBtnSrc = resolveRepoFile("app/src/main/java/com/stormsaturn/emulator/ui/common/WatermelonComponents.kt").readText()
        assertTrue(backBtnSrc.contains("38.dp"))
        assertTrue(backBtnSrc.contains("42.dp"))

        val landFooter = resolveRepoFile("app/src/main/res/layout-land/watermelon_settings_footer.xml").readText()
        assertTrue(landFooter.contains("38dp"))

        for (rel in listOf(
            "app/src/main/java/com/stormsaturn/emulator/ui/emulator/ui/SaturnPauseMenuOverlay.kt",
            "app/src/main/java/com/stormsaturn/emulator/ui/emulator/ui/SaturnScreenLayoutOverlay.kt",
            "app/src/main/java/com/stormsaturn/emulator/ui/emulator/ui/SaturnQuickSlotsOverlay.kt",
            "app/src/main/java/com/stormsaturn/emulator/ui/emulator/ui/SaturnCheatsRamOverlay.kt",
            "app/src/main/java/com/stormsaturn/emulator/ui/emulator/ui/SaturnAchievementListDialog.kt",
            "app/src/main/java/com/stormsaturn/emulator/ui/emulator/ui/DiscSwapperDialog.kt",
            "app/src/main/java/com/stormsaturn/emulator/ui/settings/dialogs/SettingsComposeDialogs.kt",
        )) {
            val txt = resolveRepoFile(rel).readText()
            assertTrue("$rel must use fillMaxHeight/fillMaxSize in landscape", txt.contains("fillMaxHeight(") || txt.contains("fillMaxSize("))
        }
    }

    @Test
    fun rule22_arcadeStvOnlyTogglesEightWayLeverAndFloatingStick_neverDpad() {
        assertEquals(
            listOf(LeftControlMode.DPAD_OR_LEVER, LeftControlMode.FLOATING_STICK),
            LeftControlMode.allowedModes(isArcadeSystem = true),
        )
        assertEquals(LeftControlMode.DPAD_OR_LEVER, LeftControlMode.normalize(LeftControlMode.VIRTUAL_STICK, isArcadeSystem = true))
        assertEquals(LeftControlMode.FLOATING_STICK, LeftControlMode.cycleNext(LeftControlMode.DPAD_OR_LEVER, isArcadeSystem = true))
        assertEquals(LeftControlMode.DPAD_OR_LEVER, LeftControlMode.cycleNext(LeftControlMode.FLOATING_STICK, isArcadeSystem = true))
        assertEquals(LeftControlMode.VIRTUAL_STICK, LeftControlMode.cycleNext(LeftControlMode.DPAD_OR_LEVER, isArcadeSystem = false))

        val ctx = fakeContext()
        val provider = DefaultLayoutProvider(ctx, ScreenUnitsConverter(ctx, overrideDensity = 3.0f))
        for ((orient, size) in listOf(
            Orientation.PORTRAIT to Point(1080, 2400),
            Orientation.LANDSCAPE to Point(2400, 1080),
        )) {
            val layout = provider.buildDefaultLayout(
                UILayoutVariant(
                    uiSize = size,
                    uiInsets = Insets.Zero,
                    orientation = orient,
                    folds = emptyList(),
                    displays = LayoutDisplayPair(
                        LayoutDisplay(LayoutDisplay.DEFAULT_DISPLAY_ID, LayoutDisplay.Type.BUILT_IN, size.x, size.y),
                        null,
                    ),
                ),
                consoleSystem = SaturnConsoleSystem.SEGA_STV,
            )
            val types = layout.mainScreenLayout.components.orEmpty().map { it.component }.toSet()
            assertTrue("ST-V $orient must include left-control toggle hotkey", LayoutComponent.BUTTON_TOGGLE_ANALOG_STICK in types)
        }

        val runtimeViewSrc = resolveRepoFile("app/src/main/java/com/stormsaturn/emulator/ui/emulator/SaturnRuntimeLayoutView.kt").readText()
        assertTrue(runtimeViewSrc.contains("FloatingStickLayerView"))
        assertTrue(runtimeViewSrc.contains("stvArcadeMode && comp == LayoutComponent.BUTTON_TOGGLE_ANALOG_STICK"))
        val pickerSrc = resolveRepoFile("app/src/main/java/com/stormsaturn/emulator/ui/emulator/ui/SaturnOverlayPickerDialog.kt").readText()
        assertTrue(pickerSrc.contains("LeftControlMode.allowedModes(isArcadeSystem)"))
    }

    @Test
    fun rule23_singlePlayerTouchOnly_andSimultaneous2PLocalAndNetplay() {
        val pauseSrc = resolveRepoFile("app/src/main/java/com/stormsaturn/emulator/ui/emulator/ui/SaturnPauseMenuOverlay.kt").readText()
        assertFalse("Pause menu must NOT expose 1P/2P virtual port toggle", pauseSrc.contains("onToggleVirtualPort"))
        assertFalse("Pause menu must NOT take activeVirtualPort", pauseSrc.contains("activeVirtualPort"))

        val p1 = GamepadPortRouter.combineMasksForPort(
            port = 0,
            activeVirtualPort = 0,
            touchMask = NativeSaturnCore.KEY_A,
            physicalMaskP1 = NativeSaturnCore.KEY_B,
            physicalAxisMaskP1 = 0,
            physicalComboMaskP1 = 0,
            physicalMaskP2 = NativeSaturnCore.KEY_C,
            physicalAxisMaskP2 = 0,
            physicalComboMaskP2 = 0,
        )
        val p2 = GamepadPortRouter.combineMasksForPort(
            port = 1,
            activeVirtualPort = 0,
            touchMask = NativeSaturnCore.KEY_A,
            physicalMaskP1 = NativeSaturnCore.KEY_B,
            physicalAxisMaskP1 = 0,
            physicalComboMaskP1 = 0,
            physicalMaskP2 = NativeSaturnCore.KEY_C,
            physicalAxisMaskP2 = 0,
            physicalComboMaskP2 = 0,
        )
        assertEquals(NativeSaturnCore.KEY_A or NativeSaturnCore.KEY_B, p1)
        assertEquals(NativeSaturnCore.KEY_C, p2)

        val coreCpp = resolveRepoFile("core/src/storm_ymir_core.cpp").readText()
        assertTrue(coreCpp.contains("tl_np_remote_mask"))
        assertTrue(coreCpp.contains("np.mode != storm::STORM_MP_LOCAL"))

        val winWebRs = resolveRepoFile("windows/src/web.rs").readText()
        assertTrue(winWebRs.contains("/api/netplay/action"))
    }

    @Test
    fun rule24_hideTouchOnGamepadDefaultsTrue_andFiltersVirtualOrNonGamepadDevices() {
        val prefXml = resolveRepoFile("app/src/main/res/xml/pref_input.xml").readText()
        assertTrue(prefXml.contains("""android:key="input_hide_touch_on_gamepad""""))
        assertTrue(prefXml.contains("""android:defaultValue="true""""))

        val winModels = resolveRepoFile("windows/src/models.rs").readText()
        assertTrue(winModels.contains("pub skin3d_enabled: bool"))
        val winInput = resolveRepoFile("windows/src/input.rs").readText()
        assertTrue(winInput.contains("pub fn poll_all_ports"))

        assertFalse(ConnectedControllerManager.isRealPhysicalGamepad(true, true, InputDevice.SOURCE_GAMEPAD, "Virtual", true, true))
        assertFalse(ConnectedControllerManager.isRealPhysicalGamepad(true, false, InputDevice.SOURCE_GAMEPAD, "uinput-fpc", true, false))
        assertFalse(ConnectedControllerManager.isRealPhysicalGamepad(true, false, InputDevice.SOURCE_KEYBOARD, "USB Keyboard", false, false))
        assertTrue(ConnectedControllerManager.isRealPhysicalGamepad(true, false, InputDevice.SOURCE_GAMEPAD, "8BitDo M30", true, false))
        assertTrue(ConnectedControllerManager.isRealPhysicalGamepad(true, false, InputDevice.SOURCE_JOYSTICK, "Xbox Wireless Controller", true, true))
    }
}
