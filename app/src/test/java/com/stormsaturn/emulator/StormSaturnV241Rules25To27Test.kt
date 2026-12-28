package com.stormsaturn.emulator

import com.google.gson.JsonParser
import com.stormsaturn.emulator.domain.model.SaturnCoreEngine
import com.stormsaturn.emulator.sgw.SgwFilterIcons
import com.stormsaturn.emulator.sgw.SgwPlatform
import com.stormsaturn.emulator.sgw.SgwRegionFilter
import com.stormsaturn.emulator.sgw.SgwSourceFilter
import com.stormsaturn.emulator.sgw.SgwStoreItem
import com.stormsaturn.emulator.sgw.SgwTranslationRelease
import com.stormsaturn.emulator.sgw.SgwVersionComparator
import com.stormsaturn.emulator.ui.emulator.input.RewindHoldDriver
import com.stormsaturn.emulator.ui.emulator.input.SpeedHotkeyGestureController
import com.stormsaturn.emulator.ui.emulator.ui.FAST_FORWARD_RADIAL_SPEED_OPTIONS
import com.stormsaturn.emulator.ui.emulator.ui.REWIND_RADIAL_SPEED_OPTIONS
import com.stormsaturn.emulator.ui.settings.RetroArchShaderDialogs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class StormSaturnV241Rules25To27Test {

    private fun resolveRepoFile(relativeFromRepo: String): File {
        val norm = relativeFromRepo.replace('/', File.separatorChar)
        val trimmed = norm.removePrefix("app${File.separatorChar}")
        return listOf(File(norm), File(trimmed), File("..${File.separatorChar}$norm"))
            .firstOrNull { it.exists() }
            ?: error("Missing file: $relativeFromRepo")
    }

    private class FakeScheduler : SpeedHotkeyGestureController.Scheduler {
        private data class ScheduledTask(val runAtMs: Long, val id: Long, val action: Runnable)
        private val tasks = ArrayList<ScheduledTask>()
        private var nextId = 1L
        var nowMs = 0L
            private set

        override fun postDelayed(delayMs: Long, action: Runnable): Any {
            val task = ScheduledTask(nowMs + delayMs, nextId++, action)
            tasks.add(task)
            return task
        }

        override fun cancel(token: Any) {
            tasks.removeAll { it === token }
        }

        fun advanceBy(deltaMs: Long) {
            val target = nowMs + deltaMs
            while (true) {
                val due = tasks.filter { it.runAtMs <= target }.minWithOrNull(compareBy({ it.runAtMs }, { it.id }))
                    ?: break
                tasks.remove(due)
                nowMs = due.runAtMs
                due.action.run()
            }
            nowMs = target
        }
    }

    @Test
    fun version241_remainsHarmonizedWithoutVPrefix() {
        val appCfg = resolveRepoFile("buildSrc/src/main/kotlin/AppConfig.kt").readText()
        assertTrue(appCfg.contains("versionCode = 20419"))
        assertTrue(appCfg.contains("""versionName = "2.4.19""""))

        for (engine in SaturnCoreEngine.entries) {
            assertEquals("2.4.19", engine.version)
        }

        val winCargo = resolveRepoFile("windows/Cargo.toml").readText()
        assertTrue(winCargo.contains("""version = "2.4.19""""))
        val winInstaller = resolveRepoFile("windows/installer/Program.cs").readText()
        assertTrue(winInstaller.contains("""AppVersion = "2.4.19""""))
    }

    @Test
    fun rule25_all11SgwIconsDeployedAndMappedForRegionsAndSources() {
        val requiredIcons = listOf(
            "ic_reg_all.png",
            "ic_reg_usa.png",
            "ic_reg_eur.png",
            "ic_reg_jpn.png",
            "ic_reg_ww.png",
            "ic_reg_bra.png",
            "ic_reg_kor.png",
            "ic_src_all.png",
            "ic_src_storm_team.png",
            "ic_src_installed.png",
            "ic_src_other_team.png",
            "ic_cat_translations.png",
        )
        for (name in requiredIcons) {
            assertTrue("Missing Android icon $name", resolveRepoFile("app/src/main/res/drawable-nodpi/$name").isFile)
        }
        assertTrue("Missing Windows icon.png", resolveRepoFile("windows/assets/icon.png").isFile)
        assertTrue("Missing Windows tv_card_indian_head.png", resolveRepoFile("windows/assets/tv_card_indian_head.png").isFile)

        assertEquals(R.drawable.ic_reg_all, SgwFilterIcons.regionIconRes(SgwRegionFilter.ALL))
        assertEquals(R.drawable.ic_reg_usa, SgwFilterIcons.regionIconRes(SgwRegionFilter.USA))
        assertEquals(R.drawable.ic_reg_eur, SgwFilterIcons.regionIconRes(SgwRegionFilter.EUR))
        assertEquals(R.drawable.ic_reg_jpn, SgwFilterIcons.regionIconRes(SgwRegionFilter.JPN))
        assertEquals(R.drawable.ic_reg_ww, SgwFilterIcons.regionIconRes(SgwRegionFilter.WW))
        assertEquals(R.drawable.ic_reg_bra, SgwFilterIcons.regionIconRes(SgwRegionFilter.BRA))
        assertEquals(R.drawable.ic_reg_kor, SgwFilterIcons.regionIconRes(SgwRegionFilter.KOR))
        assertEquals(R.drawable.ic_reg_ww, SgwFilterIcons.regionIconRes("UNKNOWN_REG"))

        assertEquals("BRA", SgwVersionComparator.canonicalRegion("Brazil"))
        assertEquals("KOR", SgwVersionComparator.canonicalRegion("Korea"))

        assertEquals(R.drawable.ic_src_all, SgwFilterIcons.sourceIconRes(SgwSourceFilter.All))
        assertEquals(R.drawable.ic_src_storm_team, SgwFilterIcons.sourceIconRes(SgwSourceFilter.StormTeam))
        assertEquals(R.drawable.ic_cat_translations, SgwFilterIcons.sourceIconRes(SgwSourceFilter.Translations))
        assertEquals(R.drawable.ic_src_installed, SgwFilterIcons.sourceIconRes(SgwSourceFilter.Installed))
        assertEquals(R.drawable.ic_src_other_team, SgwFilterIcons.sourceIconRes(SgwSourceFilter.Team("Chief-Net")))

        val sampleItems = listOf(
            SgwStoreItem(
                key = "1",
                gameId = 1,
                title = "Game A",
                rawTitle = "Game A",
                platform = SgwPlatform.SATURN,
                translator = "STORM TEAM",
                isStormTeam = true,
            ),
            SgwStoreItem(
                key = "2",
                gameId = 2,
                title = "Game B",
                rawTitle = "Game B",
                platform = SgwPlatform.SATURN,
                translator = "Chief-Net",
                translations = listOf(SgwTranslationRelease(author = "Vector")),
            ),
        )
        assertEquals(listOf("Chief-Net", "Vector"), SgwFilterIcons.extractOtherTranslationTeams(sampleItems))

        val winAppJs = resolveRepoFile("windows/ui/app.js").readText()
        val winSgwRs = resolveRepoFile("windows/src/sgw.rs").readText()
        assertTrue(winAppJs.contains("sgwPlatform") && winAppJs.contains("sgwLang") && winAppJs.contains("sgwSort"))
        assertTrue(winSgwRs.contains("fetch_platforms") && winSgwRs.contains("fetch_games"))
    }

    @Test
    fun rule26_shaderCatalogDeduplicatedAndSelectionStrictlySingleRow() {
        val androidCatalog = resolveRepoFile("app/src/main/assets/shaders/shaders_catalog.json").readText()
        val winCatalog = resolveRepoFile("windows/assets/shaders/shaders_catalog.json").readText()
        assertEquals("Android and Windows shaders_catalog.json must match", androidCatalog, winCatalog)

        val arr = JsonParser.parseString(androidCatalog).asJsonArray
        val ids = HashSet<String>()
        val presetPaths = HashSet<String>()
        for (el in arr) {
            val obj = el.asJsonObject
            val id = obj.get("id").asString
            val presetPath = obj.get("presetPath").asString
            assertTrue("Duplicate shader id: $id", ids.add(id))
            assertTrue("Duplicate shader presetPath: $presetPath", presetPaths.add(presetPath.lowercase()))
        }
        assertFalse(ids.contains("dot_matrix_slang"))
        assertFalse(ids.contains("ds_builtin_lcd"))
        assertFalse(ids.contains("ds_builtin_scanlines"))
        assertFalse(ids.contains("ds_builtin_hq4x"))
        assertFalse(ids.contains("ds_builtin_ai_upscale"))

        val rawCandidates = listOf(
            "saturn-presets/dot.glsl",
            "saturn-presets/dot.glslp",
            "saturn-presets/dot.slang",
            "saturn-presets/dot.slangp",
            "saturn-presets/handheld/dot.glsl",
            "saturn-presets/handheld/dot.glslp",
            "saturn-presets/handheld/dot.slangp",
            "saturn-presets/handheld/shaders/dot.glsl",
            "saturn-presets/handheld/lcd3x.slangp",
            "saturn-presets/lcd3x-sharp.slangp",
            "saturn-presets/crt-lottes.slangp",
            "saturn-presets/crt/crt-lottes.slangp",
            "saturn-presets/crt/shaders/crt-lottes.slang",
            "custom/my_custom.slangp",
        )
        val deduped = RetroArchShaderDialogs.deduplicatePresetPaths(rawCandidates, presetPaths)
        assertEquals(1, deduped.count { it.contains("dot", ignoreCase = true) })
        assertTrue(deduped.contains("saturn-presets/handheld/dot.slangp"))
        assertEquals(1, deduped.count { it.contains("crt-lottes", ignoreCase = true) })
        assertTrue(deduped.contains("saturn-presets/crt/crt-lottes.slangp"))
        assertTrue(deduped.contains("saturn-presets/handheld/lcd3x.slangp"))
        assertTrue(deduped.contains("saturn-presets/lcd3x-sharp.slangp"))
        assertTrue(deduped.contains("custom/my_custom.slangp"))
        assertFalse(deduped.any { it.contains("/shaders/") })

        // Strictly single-row selection guarantee
        val selectedDot = RetroArchShaderDialogs.resolveSelectedRowKey("dot.glsl", deduped, allowUseGlobal = false)
        assertEquals("saturn-presets/handheld/dot.slangp", selectedDot)
        assertEquals(1, deduped.count { it == selectedDot })

        val selectedNone = RetroArchShaderDialogs.resolveSelectedRowKey("", deduped, allowUseGlobal = false)
        assertEquals("preset_none", selectedNone)
        assertEquals(0, deduped.count { it == selectedNone })

        val selectedGlobal = RetroArchShaderDialogs.resolveSelectedRowKey(null, deduped, allowUseGlobal = true)
        assertEquals("use_global", selectedGlobal)
        assertEquals(0, deduped.count { it == selectedGlobal })

        val winShadersJs = resolveRepoFile("windows/ui/shaders.js").readText()
        assertTrue(winShadersJs.contains("FRAG_PROGRAMS") && winShadersJs.contains("SHADER_LIST") && winShadersJs.contains("window.STORM_SHADERS"))
        assertTrue(resolveRepoFile("windows/assets/shaders/handheld/dot.slangp").isFile)
    }

    @Test
    fun rule27_unifiedTapToggleHoldMomentaryDoubleTapRadialWheel() {
        val scheduler = FakeScheduler()
        var active = false
        var wheelOpens = 0
        val controller = SpeedHotkeyGestureController(
            isCurrentlyActive = { active },
            onSetActive = { active = it },
            onOpenSpeedWheel = { wheelOpens++ },
            scheduler = scheduler,
        )

        // 1. Short tap (< 260ms) toggles ON, and second standalone tap toggles OFF
        controller.onDown()
        scheduler.advanceBy(80L)
        controller.onUp(insideBounds = true)
        assertTrue("Short tap must toggle ON", active)
        assertEquals(0, wheelOpens)

        scheduler.advanceBy(500L) // past 280ms double-tap window
        controller.onDown()
        scheduler.advanceBy(90L)
        controller.onUp(insideBounds = true)
        assertFalse("Second standalone short tap must toggle OFF", active)
        assertEquals(0, wheelOpens)

        scheduler.advanceBy(500L)

        // 2. Press-and-hold (>= 260ms) activates momentarily and turns OFF on release; never opens wheel
        controller.onDown()
        scheduler.advanceBy(259L)
        assertFalse("Hold must not activate before 260ms", active)
        scheduler.advanceBy(2L)
        assertTrue("Hold must activate at >= 260ms", active)
        assertEquals(0, wheelOpens)
        scheduler.advanceBy(500L)
        controller.onUp(insideBounds = true)
        assertFalse("Hold must deactivate on release", active)
        assertEquals(0, wheelOpens)

        scheduler.advanceBy(500L)

        // 3. Double-tap (2nd down <= 280ms after 1st up) when OFF restores OFF and opens radial wheel
        assertFalse(active)
        controller.onDown()
        scheduler.advanceBy(70L)
        controller.onUp(insideBounds = true)
        assertTrue(active) // toggled on 1st tap
        scheduler.advanceBy(140L) // <= 280ms
        controller.onDown()
        assertFalse("Double-tap must restore pre-tap OFF state", active)
        assertEquals(1, wheelOpens)
        scheduler.advanceBy(50L)
        controller.onUp(insideBounds = true)
        assertFalse(active)
        assertEquals(1, wheelOpens)

        // 4. Double-tap when initially ON restores ON and opens radial wheel
        active = true
        controller.onDown()
        scheduler.advanceBy(70L)
        controller.onUp(insideBounds = true)
        assertFalse(active) // temporarily toggled on 1st tap
        scheduler.advanceBy(140L)
        controller.onDown()
        assertTrue("Double-tap must restore pre-tap ON state", active)
        assertEquals(2, wheelOpens)
        controller.onUp(insideBounds = true)
        assertTrue(active)

        // 5. Latched Rewind driver auto-disables cleanly when buffer empties or on pause
        val driver = RewindHoldDriver()
        var avail = 2
        val transitions = ArrayList<Boolean>()
        driver.setToggleActive(true)
        assertEquals(
            RewindHoldDriver.FrameAction.STEP_REWIND,
            driver.stepFrame(
                hardcoreMode = false,
                availableRewindFrames = { avail },
                onRewindActiveChanged = { transitions.add(it) },
                onRewindStep = { avail--; true },
                speedMultiplier = 2.0f,
            ),
        )
        assertTrue(driver.isToggleActive())
        assertEquals(
            RewindHoldDriver.FrameAction.STEP_REWIND,
            driver.stepFrame(
                hardcoreMode = false,
                availableRewindFrames = { avail },
                onRewindActiveChanged = { transitions.add(it) },
                onRewindStep = { avail--; true },
                speedMultiplier = 2.0f,
            ),
        )
        assertFalse("Latched rewind must auto-disable once buffer empties", driver.isToggleActive())
        assertEquals(listOf(true, false), transitions)

        // Radial wheel options match canonical 0.5x..6x + MAX for FF and 0.5x..4x for Rewind
        assertTrue(FAST_FORWARD_RADIAL_SPEED_OPTIONS.any { it.multiplier == 0.5f })
        assertTrue(FAST_FORWARD_RADIAL_SPEED_OPTIONS.any { it.multiplier == 6.0f })
        assertTrue(FAST_FORWARD_RADIAL_SPEED_OPTIONS.any { it.multiplier == -1.0f })
        assertFalse(FAST_FORWARD_RADIAL_SPEED_OPTIONS.any { it.multiplier == 1.5f || it.multiplier == 8.0f })
        assertTrue(REWIND_RADIAL_SPEED_OPTIONS.any { it.multiplier == 0.5f })
        assertTrue(REWIND_RADIAL_SPEED_OPTIONS.any { it.multiplier == 4.0f })
    }
}
