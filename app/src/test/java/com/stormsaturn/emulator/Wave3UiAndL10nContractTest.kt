package com.stormsaturn.emulator

import com.google.gson.JsonParser
import com.stormsaturn.emulator.ui.emulator.ui.FAST_FORWARD_RADIAL_SPEED_OPTIONS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class Wave3UiAndL10nContractTest {

    private fun resolveRepoFile(relativePath: String): File {
        val norm = relativePath.replace('/', File.separatorChar)
        val trimmed = norm.removePrefix("app${File.separatorChar}")
        return listOf(File(norm), File(trimmed), File("..${File.separatorChar}$norm"))
            .firstOrNull { it.exists() }
            ?: error("Missing file: $relativePath")
    }

    @Test
    fun hotkeyDockIs48dpWithHairlinesToggleAnalogAlwaysAccessibleAndA11y() {
        val dockSrc = resolveRepoFile("app/src/main/java/com/stormsaturn/emulator/ui/emulator/ui/SaturnHotkeyDockOverlay.kt").readText()
        assertTrue("Portrait hotkey dock must be canonical 48.dp", dockSrc.contains("val barH = 48.dp"))
        assertTrue("Portrait hotkey dock must draw top/bottom hairlines", dockSrc.contains("drawBehind"))
        assertTrue("Hotkey buttons must expose speed badges", dockSrc.contains("speedBadgeText"))
        assertTrue("Hotkey buttons must wire localized contentDescription", dockSrc.contains("R.string.a11y_hotkey_menu"))
        assertTrue("Hotkey buttons must wire localized FF a11y", dockSrc.contains("R.string.a11y_hotkey_ff"))
        assertTrue("Hotkey buttons must wire localized Rewind a11y", dockSrc.contains("R.string.a11y_hotkey_rewind"))
        assertTrue("ToggleAnalog must remain accessible alongside DiscSwap", dockSrc.contains("contentDescription = a11yMode"))

        val walkthroughSrc = resolveRepoFile("app/src/main/java/com/stormsaturn/emulator/ui/emulator/StormWalkthroughOverlay.kt").readText()
        assertTrue("Collapsed walkthrough pill must use TopCenter to avoid wing collision", walkthroughSrc.contains("Alignment.TopCenter"))
        assertTrue("Walkthrough overlay must support BackHandler and UnifiedBackButton", walkthroughSrc.contains("BackHandler") && walkthroughSrc.contains("UnifiedBackButton"))
    }

    @Test
    fun speedSpectrumCoversHalfToSixAndMaxAcrossAndroidCoreAndXml() {
        val mults = FAST_FORWARD_RADIAL_SPEED_OPTIONS.map { it.multiplier }.toSet()
        for (req in listOf(0.5f, 1.0f, 2.0f, 3.0f, 4.0f, 5.0f, 6.0f, -1.0f)) {
            assertTrue("Missing radial speed option $req", req in mults)
        }

        val audioDsp = resolveRepoFile("core/src/storm_audio_dsp.cpp").readText()
        assertFalse("Audio DSP must not hard-mute > 4.0f", audioDsp.contains("fast_forward_mult > 4.0f"))
        assertTrue("Audio DSP must support WSOLA up to 6.5x and at 0.5x", audioDsp.contains("fast_forward_mult <= 6.5f") && audioDsp.contains("fast_forward_mult <= 0.97f"))

        val coreCpp = resolveRepoFile("core/src/storm_ymir_core.cpp").readText()
        assertTrue("Core fast forward must allow 0.25f..16.0f", coreCpp.contains("std::clamp(mult, 0.25f, 16.0f)"))

        val oboeCpp = resolveRepoFile("core/jni/storm_oboe_audio.cpp").readText()
        assertTrue("Oboe check_health must consume pending_buf_frames_", oboeCpp.contains("pending_buf_frames_.exchange(0"))

        val jniCpp = resolveRepoFile("core/jni/storm_saturn_jni.cpp").readText()
        assertTrue("JNI FindClass must guard exceptions", jniCpp.contains("ExceptionCheck()") && jniCpp.contains("DeleteLocalRef(strCls)"))
    }

    @Test
    fun bottomCenterBackButtonsAndImmersiveGuardsAreWired() {
        val modalSrc = resolveRepoFile("app/src/main/java/com/stormsaturn/emulator/ui/common/StormModalDialog.kt").readText()
        assertTrue("StormModalDialog must render UnifiedBackButton and ApplyImmersiveDialogWindow", modalSrc.contains("UnifiedBackButton") && modalSrc.contains("ApplyImmersiveDialogWindow"))

        val editorSrc = resolveRepoFile("app/src/main/java/com/stormsaturn/emulator/ui/layouteditor/StormComposeLayoutEditor.kt").readText()
        assertTrue("Layout editor must include BackHandler and UnifiedBackButton", editorSrc.contains("BackHandler") && editorSrc.contains("UnifiedBackButton"))

        val emuSrc = resolveRepoFile("app/src/main/java/com/stormsaturn/emulator/ui/emulator/EmulatorActivity.kt").readText()
        assertTrue("EmulatorActivity must wire periodic auto-save", emuSrc.contains("getPeriodicAutoSaveIntervalMinutes"))
        assertTrue("EmulatorActivity onDestroy must run teardown off UI thread", emuSrc.contains("StormSaturnTeardown"))
    }

    @Test
    fun manifestsUseLandscapeAssetFilesAndLocalesHaveNoForeignLeaks() {
        val skinsJson = resolveRepoFile("app/src/main/assets/skins3d/skins3d_manifest.json").readText()
        val arr = JsonParser.parseString(skinsJson).asJsonObject.getAsJsonArray("skins")
        assertTrue(arr.size() >= 20)
        for (el in arr) {
            val obj = el.asJsonObject
            assertTrue("assetFile must point to landscape webp", obj.get("assetFile").asString.endsWith("_landscape.webp"))
            assertEquals(1600, obj.get("width").asInt)
            assertEquals(720, obj.get("portraitWidth").asInt)
        }

        val locales = listOf(
            "values", "values-b+ru", "values-b+es", "values-b+fr", "values-de",
            "values-b+it", "values-b+pt+BR", "values-b+id", "values-ja",
            "values-ko", "values-b+zh+Hans", "values-b+hi",
        )
        val reqKeys = listOf(
            "speed_0_5x", "speed_1x", "speed_2x", "speed_3x", "speed_4x",
            "speed_5x", "speed_6x", "speed_max", "rewind_speed_fmt",
            "a11y_hotkey_menu", "a11y_hotkey_ff", "a11y_hotkey_rewind",
        )
        val dbf = DocumentBuilderFactory.newInstance()
        for (loc in locales) {
            val strFile = resolveRepoFile("app/src/main/res/$loc/strings.xml")
            val txt = strFile.readText()
            assertFalse("Foreign DS key leaked in $loc", txt.contains("name=\"console_ds\"") || txt.contains("name=\"console_dsi\""))
            val doc = dbf.newDocumentBuilder().parse(strFile)
            val nodes = doc.getElementsByTagName("string")
            val keys = HashSet<String>()
            for (i in 0 until nodes.length) {
                val n = nodes.item(i)
                val name = n.attributes?.getNamedItem("name")?.nodeValue
                if (!name.isNullOrBlank()) keys.add(name)
            }
            for (k in reqKeys) {
                assertTrue("Missing Wave 3 key $k in $loc", k in keys)
            }
        }
    }
}
