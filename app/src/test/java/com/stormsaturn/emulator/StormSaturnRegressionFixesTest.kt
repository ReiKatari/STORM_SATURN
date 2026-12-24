package com.stormsaturn.emulator

import android.view.KeyEvent
import android.view.MotionEvent
import com.stormsaturn.emulator.common.romprocessors.SaturnRomFileProcessor
import com.stormsaturn.emulator.domain.model.ControllerConfiguration
import com.stormsaturn.emulator.domain.model.Input
import com.stormsaturn.emulator.domain.model.InputConfig
import com.stormsaturn.emulator.domain.model.SaturnRegion
import com.stormsaturn.emulator.impl.AndroidRetroAchievementsRepository
import com.stormsaturn.emulator.impl.FileSystemRomsRepository
import com.stormsaturn.emulator.impl.SaturnSaveFileResolver
import com.stormsaturn.emulator.sgw.SgwCatalogGame
import com.stormsaturn.emulator.sgw.SgwGameUpdateChecker
import com.stormsaturn.emulator.sgw.SgwStoreItem
import com.stormsaturn.emulator.sgw.SgwTranslationRelease
import com.stormsaturn.emulator.ui.romlist.boxart.BoxArtRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class StormSaturnRegressionFixesTest {

    private fun resolveAppFile(relativePath: String): File {
        val candidates = listOf(File(relativePath), File("app/$relativePath"))
        return candidates.firstOrNull { it.exists() }
            ?: error("Could not locate $relativePath from ${File(".").absolutePath}")
    }

    @Test
    fun `buildDownloadChoices collapses merged catalog and STORM TEAM release into single 1-tap choice`() {
        val sizeBytes = 352_867_328L
        val item = SgwStoreItem(
            key = "game_3498",
            gameId = 3498,
            title = "Albert Odyssey: Legend of Eldean",
            rawTitle = "Albert Odyssey - Legend of Eldean (1996) [JP] [MOD - M. RUS] (1.0 - T-1507G - 7ED6FDEB)",
            version = "1.0",
            sizeLabel = "336,52 МБ",
            fileSizeBytes = sizeBytes,
            regions = listOf("JPN", "RUS"),
            textLangs = listOf("RUS"),
            catalogGame = SgwCatalogGame(
                id = 3498,
                title = "Albert Odyssey: Legend of Eldean",
                version = "1.0",
                size = "336,52 МБ",
                fileSizeBytes = sizeBytes,
                fileExists = true,
                hasFile = true,
                textLangs = listOf("RUS"),
                isStormTeam = true,
            ),
            translations = listOf(
                SgwTranslationRelease(
                    id = 2001,
                    gameId = 3498,
                    version = "1.7",
                    author = "STORM TEAM",
                    fileSize = "336,52 МБ",
                    fileSizeBytes = sizeBytes,
                    isCurrent = true,
                ),
            ),
            isTranslationRus = true,
            translator = "STORM TEAM",
            translationVersion = "1.7",
            isStormTeam = true,
        )

        val choices = SgwGameUpdateChecker.buildDownloadChoices(item)
        assertEquals("Merged catalog+translation must download in 1 tap", 1, choices.size)
        val single = choices.first()
        assertNotNull(single.translationRelease)
        assertTrue(single.isCatalogDownload)
        assertEquals("1.7", single.version)
    }

    @Test
    fun `buildDownloadChoices preserves separate choices when untranslated catalog has distinct translation file`() {
        val item = SgwStoreItem(
            key = "game_4000",
            gameId = 4000,
            title = "Panzer Dragoon",
            rawTitle = "Panzer Dragoon (1995) [US] [ENG]",
            version = "1.0",
            regions = listOf("USA"),
            textLangs = listOf("ENG"),
            catalogGame = SgwCatalogGame(
                id = 4000,
                title = "Panzer Dragoon",
                version = "1.0",
                size = "350,00 МБ",
                fileSizeBytes = 367_001_600L,
                fileExists = true,
                hasFile = true,
                textLangs = listOf("ENG"),
                isStormTeam = false,
            ),
            translations = listOf(
                SgwTranslationRelease(
                    id = 2002,
                    gameId = 4000,
                    version = "1.2",
                    author = "FanTeam",
                    fileSize = "380,00 МБ",
                    fileSizeBytes = 398_458_880L,
                    isCurrent = true,
                ),
            ),
            isTranslationRus = false,
            isStormTeam = false,
        )

        val choices = SgwGameUpdateChecker.buildDownloadChoices(item)
        assertEquals(2, choices.size)
        assertNotNull(choices[0].translationRelease)
        assertTrue(choices[1].isCatalogDownload)
    }

    @Test
    fun `canonicalStorageKey unifies file URIs, sdcard paths, and SAF document URIs`() {
        val fileUri = "file:///storage/emulated/0/GAMES/Saturn/Albert%20Odyssey%20(1996).chd"
        val sdcardUri = "file:///sdcard/GAMES/Saturn/Albert%20Odyssey%20(1996).chd"
        val safTreeDocUri = "content://com.android.externalstorage.documents/tree/primary%3AGAMES%2FSaturn/document/primary%3AGAMES%2FSaturn%2FAlbert%20Odyssey%20(1996).chd"
        val safParentTreeDocUri = "content://com.android.externalstorage.documents/tree/primary%3AGAMES/document/primary%3AGAMES%2FSaturn%2FAlbert%20Odyssey%20(1996).chd"

        val expected = "primary:games/saturn/albert odyssey (1996).chd"
        assertEquals(expected, FileSystemRomsRepository.canonicalStorageKey(fileUri))
        assertEquals(expected, FileSystemRomsRepository.canonicalStorageKey(sdcardUri))
        assertEquals(expected, FileSystemRomsRepository.canonicalStorageKey(safTreeDocUri))
        assertEquals(expected, FileSystemRomsRepository.canonicalStorageKey(safParentTreeDocUri))
    }

    @Test
    fun `BoxArtRepository extracts clean title candidates, serial, and 8-hex CRC for Saturn mods`() {
        val fileName = "Albert Odyssey - Legend of Eldean (1996) [JP] [MOD - M. RUS] (1.0 - T-1507G - 7ED6FDEB) (1G+1M).chd"
        val candidates = BoxArtRepository.extractTitleCandidates(null, fileName, "Albert Odyssey")
        assertTrue(candidates.any { it.equals("Albert Odyssey - Legend of Eldean", ignoreCase = true) })
        assertEquals("albert odyssey legend of eldean", BoxArtRepository.normalizeTitle("Albert Odyssey - Legend of Eldean"))
        assertEquals("albert odyssey legend of eldean", BoxArtRepository.normalizeTitle("Albert Odyssey: Legend of Eldean"))

        val (serial, crc) = BoxArtRepository.extractSaturnSerialAndCrc("", fileName, "")
        assertEquals("T1507G", serial)
        assertEquals("7ED6FDEB", crc)
    }

    @Test
    fun `SaturnRomFileProcessor extracts productId and region fallback from filename`() {
        val fnJp = "Albert Odyssey - Legend of Eldean (1996) [JP] [MOD - M. RUS] (1.0 - T-1507G - 7ED6FDEB).chd"
        assertEquals("T-1507G", SaturnRomFileProcessor.extractProductIdFromText(fnJp))
        assertEquals("JPN" to SaturnRegion.JAPAN, SaturnRomFileProcessor.extractRegionFromText(fnJp))

        val fnUs = "Panzer Dragoon II Zwei (1996) [US] (MK-81305).chd"
        assertEquals("MK-81305", SaturnRomFileProcessor.extractProductIdFromText(fnUs))
        assertEquals("USA" to SaturnRegion.NORTH_AMERICA, SaturnRomFileProcessor.extractRegionFromText(fnUs))
    }

    @Test
    fun `pref_system and pref_general have zero unsafe percent summary patterns`() {
        val androidNs = "http://schemas.android.com/apk/res/android"
        val dbf = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        for (rel in listOf("src/main/res/xml/pref_system.xml", "src/main/res/xml/pref_general.xml")) {
            val xmlFile = resolveAppFile(rel)
            val doc = dbf.newDocumentBuilder().parse(xmlFile)
            val allNodes = doc.getElementsByTagName("*")
            for (i in 0 until allNodes.length) {
                val el = allNodes.item(i) as? org.w3c.dom.Element ?: continue
                val summary = el.getAttributeNS(androidNs, "summary")
                val key = el.getAttributeNS(androidNs, "key")
                assertFalse(
                    "$rel [$key] must not use literal android:summary=\"%s\"",
                    summary == "%s",
                )
            }
        }
    }

    @Test
    fun `SgwStoreScreen uses StormModalDialog AlertDialog wrapper instead of SettingsDialogScaffold`() {
        val screenFile = resolveAppFile("src/main/java/com/stormsaturn/emulator/sgw/SgwStoreScreen.kt")
        val content = screenFile.readText(Charsets.UTF_8)
        assertFalse("SgwStoreScreen must not use SettingsDialogScaffold", content.contains("SettingsDialogScaffold"))
        assertTrue("SgwStoreScreen must use StormModalDialog (E310 AlertDialog wrapper)", content.contains("StormModalDialog("))
        val modalFile = resolveAppFile("src/main/java/com/stormsaturn/emulator/ui/common/StormModalDialog.kt")
        assertTrue("StormModalDialog must wrap Material AlertDialog", modalFile.readText(Charsets.UTF_8).contains("AlertDialog("))
    }

    @Test
    fun `RA title fallback matches Albert Odyssey mod filename to Saturn RA game 14519`() {
        val sampleGamesList = mapOf(
            14519L to "Albert Odyssey: Legend of Eldean",
            25898L to "Dungeon Master Nexus",
            14520L to "Panzer Dragoon II Zwei",
        )
        val candidates = BoxArtRepository.extractTitleCandidates(
            null,
            "Albert Odyssey - Legend of Eldean (1996) [JP] [MOD - M. RUS] (1.0 - T-1507G - 7ED6FDEB) (1G+1M).chd",
            "ALBERT ODYSSEY GAIDEN",
        )
        assertEquals(
            14519L,
            AndroidRetroAchievementsRepository.matchRaGameIdByTitles(candidates, sampleGamesList),
        )
        assertEquals(
            null,
            AndroidRetroAchievementsRepository.matchRaGameIdByTitles(listOf("Completely Unrelated Game"), sampleGamesList),
        )
    }

    private fun resolveCoreFile(relativePath: String): File {
        val candidates = listOf(File(relativePath), File("../$relativePath"))
        return candidates.firstOrNull { it.exists() }
            ?: error("Could not locate $relativePath from ${File(".").absolutePath}")
    }

    @Test
    fun `SaturnSaveFileResolver preserves exact RetroArch filenames before legacy underscored names`() {
        val names = SaturnSaveFileResolver.buildCandidateFileNames(
            "Albert Odyssey - Legend of Eldean (USA).chd",
            "Albert Odyssey",
        )
        assertEquals("Albert Odyssey - Legend of Eldean (USA).srm", names[0])
        assertEquals("Albert Odyssey - Legend of Eldean (USA).bkr", names[1])
        assertTrue(names.indexOf("Albert Odyssey - Legend of Eldean (USA).srm") < names.indexOf("Albert_Odyssey_-_Legend_of_Eldean__USA_.bcr"))
        assertFalse(SaturnSaveFileResolver.isPlausibleInternalSaveFile("Game.bcr", 524_288L))
        assertTrue(SaturnSaveFileResolver.isPlausibleInternalSaveFile("Game.srm", 32_768L))
        assertTrue(SaturnSaveFileResolver.isPlausibleInternalSaveFile("Game.bkr", 65_536L))
    }

    @Test
    fun `SaturnSaveFileResolver discovers RetroArch saves in core subfolders and ignores 512KB cart bcr`() {
        val tempRoot = kotlin.io.path.createTempDirectory("saturn_ra_saves").toFile()
        try {
            val beetleSubdir = File(tempRoot, "Beetle Saturn").apply { mkdirs() }
            File(beetleSubdir, "Albert Odyssey (USA).bcr").writeBytes(ByteArray(524_288))
            val expectedSrm = File(beetleSubdir, "Albert Odyssey (USA).srm").apply {
                writeBytes(ByteArray(32_768) { 0x42 })
            }
            val found = SaturnSaveFileResolver.findExistingDirectSave(
                listOf(tempRoot),
                SaturnSaveFileResolver.buildCandidateFileNames("Albert Odyssey (USA).chd", "Albert Odyssey"),
            )
            assertNotNull(found)
            assertEquals(expectedSrm.absolutePath, found!!.absolutePath)
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `Native MTK audio, HW VDP rendering, SH2 JIT, and Backup RAM invariants hold`() {
        val oboe = resolveCoreFile("core/jni/storm_oboe_audio.cpp").readText(Charsets.UTF_8)
        assertTrue(oboe.contains("setFormatConversionAllowed(true)"))
        assertTrue(oboe.contains("oboe::Usage::Media"))
        assertTrue(oboe.contains("setMMapEnabled(false)"))
        assertTrue(oboe.contains("oboe::AudioApi::OpenSLES"))
        assertTrue(oboe.contains("android_audio_check_health"))

        val ymirCore = resolveCoreFile("core/src/storm_ymir_core.cpp").readText(Charsets.UTF_8)
        assertTrue(ymirCore.contains("is_interleaved_64k_bup"))
        assertTrue(ymirCore.contains("STORM_MEM_BACKUP_RAM"))
        assertTrue(ymirCore.contains("ctx->cfg.widescreen_16_9 != 0"))
        assertTrue(ymirCore.contains("rt.msh2_jit.set_enabled(jit_on)"))
        assertTrue(ymirCore.contains("ctx->hle_bios_active = !has_real_bios"))

        val perf = resolveCoreFile("core/src/storm_perf_policy.hpp").readText(Charsets.UTF_8)
        assertTrue(perf.contains("is_mediatek_soc"))
        assertTrue(perf.contains("big_count <= 2"))
    }

    private fun buildPacked32kInternalBup(payloadByte: Byte = 0x5A.toByte()): ByteArray {
        val buf = ByteArray(SaturnSaveFileResolver.INTERNAL_BUP_PACKED_SIZE_BYTES)
        val header = "BackUpRam Format".toByteArray(Charsets.US_ASCII)
        header.copyInto(buf, destinationOffset = 0)
        buf[0x40] = payloadByte
        buf[0x7FFF] = (payloadByte.toInt() xor 0x33).toByte()
        return buf
    }

    @Test
    fun `toYabaSanshiroBackupRam64k and fromYabaSanshiroBackupRamToPacked32k round-trip losslessly`() {
        val packed32k = buildPacked32kInternalBup(0x6C)
        val interleaved64k = SaturnSaveFileResolver.toYabaSanshiroBackupRam64k(packed32k)
        assertNotNull(interleaved64k)
        assertEquals(SaturnSaveFileResolver.INTERNAL_BUP_INTERLEAVED_SIZE_BYTES, interleaved64k!!.size)
        assertEquals(0xFF.toByte(), interleaved64k[0])
        assertEquals('B'.code.toByte(), interleaved64k[1])
        assertEquals(0xFF.toByte(), interleaved64k[0x40 * 2])
        assertEquals(0x6C.toByte(), interleaved64k[0x40 * 2 + 1])

        // Extended backup.bin (> 64 KB) still unpacks the 32 KB internal BUP losslessly.
        val extended512k = ByteArray(524_288)
        interleaved64k.copyInto(extended512k, destinationOffset = 0)
        val roundTrip = SaturnSaveFileResolver.fromYabaSanshiroBackupRamToPacked32k(extended512k)
        assertNotNull(roundTrip)
        assertTrue(packed32k.contentEquals(roundTrip!!))

        // 512 KB cartridge RAM must be rejected as internal Backup RAM.
        val cart512k = ByteArray(524_288) { 0x11 }
        assertEquals(null, SaturnSaveFileResolver.toYabaSanshiroBackupRam64k(cart512k))
    }

    @Test
    fun `stageYabaSanshiroBackupRam writes backup bin when save exists and clears stale file otherwise`() {
        val tempRoot = kotlin.io.path.createTempDirectory("yaba_stage_test").toFile()
        try {
            val packed32k = buildPacked32kInternalBup(0x3E)
            val srmFile = File(tempRoot, "Albert Odyssey (USA).srm").apply { writeBytes(packed32k) }
            val sessionWithSave = SaturnSaveFileResolver.SaveSession(
                nativeSaveDir = tempRoot,
                nativeInternalSaveFile = srmFile,
                externalDirectFile = null,
                externalTreeUri = null,
                externalFileName = null,
                hasExistingSave = true,
            )

            val staged = SaturnSaveFileResolver.stageYabaSanshiroBackupRam(sessionWithSave)
            assertTrue(staged.isFile)
            assertEquals(File(tempRoot, "yabasanshiro/backup.bin").absolutePath, staged.absolutePath)
            assertEquals(SaturnSaveFileResolver.INTERNAL_BUP_INTERLEAVED_SIZE_BYTES.toLong(), staged.length())
            val unpacked = SaturnSaveFileResolver.fromYabaSanshiroBackupRamToPacked32k(staged.readBytes())
            assertNotNull(unpacked)
            assertTrue(packed32k.contentEquals(unpacked!!))

            val missingSrmSession = SaturnSaveFileResolver.SaveSession(
                nativeSaveDir = tempRoot,
                nativeInternalSaveFile = File(tempRoot, "New Game (USA).srm"),
                externalDirectFile = null,
                externalTreeUri = null,
                externalFileName = null,
                hasExistingSave = false,
            )
            val cleared = SaturnSaveFileResolver.stageYabaSanshiroBackupRam(missingSrmSession)
            assertFalse(cleared.exists())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun `ControllerConfiguration deduplicates conflicting R3 binding and prefers explicit Quick Save`() {
        val base = listOf(
            InputConfig(
                Input.FAST_FORWARD,
                InputConfig.Assignment.Key(null, KeyEvent.KEYCODE_BUTTON_THUMBR),
            ),
            InputConfig(Input.QUICK_SAVE, InputConfig.Assignment.None),
        )
        val initialCfg = ControllerConfiguration(base)
        assertEquals(Input.FAST_FORWARD, initialCfg.keyToInput(KeyEvent.KEYCODE_BUTTON_THUMBR))

        val reboundList = ControllerConfiguration.applyUniqueAssignment(
            configs = initialCfg.inputMapper,
            targetInput = Input.QUICK_SAVE,
            assignment = InputConfig.Assignment.Key(null, KeyEvent.KEYCODE_BUTTON_THUMBR),
        )
        val reboundCfg = ControllerConfiguration(reboundList)
        assertEquals(Input.QUICK_SAVE, reboundCfg.keyToInput(KeyEvent.KEYCODE_BUTTON_THUMBR))
        assertTrue(reboundCfg.getInputAssignments(Input.FAST_FORWARD).isNullOrEmpty())

        // Legacy config where both FAST_FORWARD and QUICK_SAVE have R3 must still prefer QUICK_SAVE.
        val legacyColliding = ControllerConfiguration(
            listOf(
                InputConfig(Input.FAST_FORWARD, InputConfig.Assignment.Key(null, KeyEvent.KEYCODE_BUTTON_THUMBR)),
                InputConfig(Input.QUICK_SAVE, InputConfig.Assignment.Key(null, KeyEvent.KEYCODE_BUTTON_THUMBR)),
            ),
        )
        assertEquals(Input.QUICK_SAVE, legacyColliding.keyToInput(KeyEvent.KEYCODE_BUTTON_THUMBR))
    }

    @Test
    fun `ControllerConfiguration matchingAxisInputs triggers Rewind on right stick deflection`() {
        val cfg = ControllerConfiguration(
            listOf(
                InputConfig(
                    Input.REWIND,
                    InputConfig.Assignment.Axis(null, MotionEvent.AXIS_Z, InputConfig.Assignment.Axis.Direction.POSITIVE),
                ),
            ),
        )
        val neutral = cfg.matchingAxisInputs(axisValueProvider = { 0f })
        assertTrue(neutral.isEmpty())

        val rightStickRight = cfg.matchingAxisInputs(
            axisValueProvider = { axis -> if (axis == MotionEvent.AXIS_Z) 0.9f else 0f },
        )
        assertTrue(Input.REWIND in rightStickRight)

        val rightStickLeft = cfg.matchingAxisInputs(
            axisValueProvider = { axis -> if (axis == MotionEvent.AXIS_Z) -0.9f else 0f },
        )
        assertFalse(Input.REWIND in rightStickLeft)
    }

    @Test
    fun `Saturn A-B button mapping, full analog scale, and pause tile wrapping invariants hold`() {
        val coreSrc = resolveCoreFile("core/src/storm_ymir_core.cpp").readText(Charsets.UTF_8)
        assertTrue(coreSrc.contains("if (mask & STORM_SATURN_KEY_A)     pressed |= static_cast<uint16_t>(B::A);"))
        assertTrue(coreSrc.contains("if (mask & STORM_SATURN_KEY_B)     pressed |= static_cast<uint16_t>(B::B);"))
        assertTrue(coreSrc.contains("if (mask & STORM_SATURN_KEY_C)     pressed |= static_cast<uint16_t>(B::C);"))

        val pauseOverlay = resolveAppFile("src/main/java/com/stormsaturn/emulator/ui/emulator/ui/SaturnPauseMenuOverlay.kt").readText(Charsets.UTF_8)
        assertTrue(pauseOverlay.contains("else -> 720.dp"))
        assertTrue(pauseOverlay.contains(".heightIn(min = tileHeight)"))

        val activity = resolveAppFile("src/main/java/com/stormsaturn/emulator/ui/emulator/EmulatorActivity.kt").readText(Charsets.UTF_8)
        assertTrue(activity.contains("* 32767f"))
        assertTrue(activity.contains("matchingAxisInputs"))
    }

    @Test
    fun `STORM CORE 2_0_7 unifies into single libstormsaturn_so with HLE BIOS, A64 SH2 JIT, and HW VDP renderer`() {
        for (engine in com.stormsaturn.emulator.domain.model.SaturnCoreEngine.entries) {
            assertEquals("libstormsaturn.so", engine.soFileName)
            assertEquals("2.4.14", engine.version)
            assertTrue(engine.displayName.contains("STORM CORE"))
        }

        val header = resolveCoreFile("core/include/storm_saturn_core.h").readText(Charsets.UTF_8)
        assertTrue(header.contains("#define STORM_SATURN_VERSION_STRING \"2.4.14\""))
        assertTrue(header.contains("storm_saturn_set_rewind_active"))

        val cmake = resolveCoreFile("core/CMakeLists.txt").readText(Charsets.UTF_8)
        assertTrue(cmake.contains("ymir_core_android.cmake"))
        assertTrue(cmake.contains("storm_ymir_core.cpp"))
        assertTrue(cmake.contains("storm_sh2_jit_a64.cpp"))
        assertTrue(cmake.contains("storm_vdp_hw_renderer.cpp"))
        assertTrue(cmake.contains("storm_hle_bios.cpp"))

        val jniLibsDir = resolveAppFile("src/main/jniLibs/arm64-v8a")
        val legacyCores = jniLibsDir.listFiles { _, name ->
            name.contains("libretro", ignoreCase = true) ||
                name.contains("ymir", ignoreCase = true) ||
                name.contains("mednafen", ignoreCase = true) ||
                name.contains("yaba", ignoreCase = true)
        }?.toList().orEmpty()
        assertTrue("No external libretro .so cores may remain: $legacyCores", legacyCores.isEmpty())
    }

    @Test
    fun `SH2 JIT W^X safety, Ymir StormBusRead routing, HLE ISO boot filtering, and VDP mutex hold`() {
        val compilerSrc = resolveCoreFile("core/src/storm_compiler.cpp").readText(Charsets.UTF_8)
        assertFalse("WX_TOGGLE fallback must not be returned without RX verification", compilerSrc.contains("mode = RETRO_EXEC_MEM_MODE_WX_TOGGLE;"))
        assertTrue("WX probe must execute real machine code self-test", compilerSrc.contains("0x52800540u"))

        val jitSrc = resolveCoreFile("core/src/storm_sh2_jit_a64.cpp").readText(Charsets.UTF_8)
        assertTrue("JIT fastmem must guard upper address bits before fast_r/fast_w lookup", jitSrc.contains("ubfx_w(4, 0, 27, 5)"))
        assertTrue("JIT run loop must sync SR before StormCanRunJit", jitSrc.contains("sh2.StormSyncSR(regs.sr);"))
        assertTrue("JIT run loop must detect mid-block resets", jitSrc.contains("StormResetEpoch()"))

        val sh2Cpp = resolveCoreFile("third_party/ymir/libs/ymir-core/src/ymir/hw/sh2/sh2.cpp").readText(Charsets.UTF_8)
        assertTrue(sh2Cpp.contains("MemReadLong<false>(addr)"))
        assertTrue(sh2Cpp.contains("MemWriteLong<false, false>(addr, val)"))

        val hleSrc = resolveCoreFile("core/src/storm_hle_bios.cpp").readText(Charsets.UTF_8)
        assertTrue("HLE boot loader must skip metadata TXT files like ABS.TXT", hleSrc.contains("\".TXT\""))
        assertTrue("HLE IRQ default handler must use RTE (0x002B)", hleSrc.contains("0x002Bu"))

        val vdpSrc = resolveCoreFile("core/src/storm_vdp_hw_renderer.cpp").readText(Charsets.UTF_8)
        assertTrue("VDP HW renderer must guard draw_cmds_/display_cmds_ with cmds_mu_", vdpSrc.contains("std::lock_guard<std::mutex> lock(cmds_mu_);"))
        assertTrue("16:9 VDP pillarbox outside 4:3 bounds must fill black without edge smearing", vdpSrc.contains("dst_row[x] = 0xFF000000u;"))
        assertFalse("16:9 VDP pillarbox must not smear edge row0 pixels", vdpSrc.contains("xrgb_to_rgba_le(row0[cx])"))

        val ymirSrc = resolveCoreFile("core/src/storm_ymir_core.cpp").readText(Charsets.UTF_8)
        assertTrue("SMPC must enable Host RTC mode and STE=true by default to skip BIOS clock screen", ymirSrc.contains("Mode::Host"))
        assertTrue(ymirSrc.contains("pdata.STE = true"))
        assertTrue(ymirSrc.contains("LoadPersistentData(pdata)"))
        assertTrue(ymirSrc.contains("SetPersistDataCallback"))
        assertTrue("Default non-matching game_db cartridge must be NONE", ymirSrc.contains("cart_mode = STORM_SATURN_CART_NONE;"))
        assertTrue("storm_saturn_load_game must catch C++ exceptions safely", ymirSrc.contains("catch (const std::exception& ex)"))

        val gameDb = resolveCoreFile("third_party/ymir/libs/ymir-core/src/ymir/db/game_db.cpp").readText(Charsets.UTF_8)
        assertTrue("Dungeon Master Nexus must be registered in game_db", gameDb.contains("T-26104G"))
    }

    @Test
    fun `screen zoom scaling and keepHotkeysOnGamepad wiring are intact`() {
        val cfg = com.stormsaturn.emulator.domain.model.EmulatorConfiguration(
            rendererConfiguration = com.stormsaturn.emulator.domain.model.RendererConfiguration(
                renderer = com.stormsaturn.emulator.domain.model.VideoRenderer.VULKAN,
                videoFiltering = com.stormsaturn.emulator.domain.model.VideoFiltering.LINEAR,
                threadedRendering = true,
                vulkanPipelineProfile = com.stormsaturn.emulator.domain.model.VulkanPipelineProfile.FASTPATH,
                internalResolutionScaling = 2,
                retroArchShader = com.stormsaturn.emulator.domain.model.RetroArchShaderConfiguration(
                    presetPath = null,
                    sourceResolution = com.stormsaturn.emulator.domain.model.RetroArchShaderSourceResolution.VULKAN_IR,
                    passCount = 0,
                    sourceBytes = 0L,
                    parameterOverrides = emptyMap(),
                    clearHistory = false,
                ),
            ),
        )
        assertEquals(100, cfg.screenZoomPercent)
        assertEquals(100, cfg.screenWidthPercent)
        assertEquals(100, cfg.screenHeightPercent)
        assertEquals(0, cfg.screenOffsetXPercent)
        assertEquals(0, cfg.screenOffsetYPercent)
        assertFalse(cfg.fillFullscreen)

        val runtimeLayout = resolveAppFile("src/main/java/com/stormsaturn/emulator/ui/emulator/SaturnRuntimeLayoutView.kt").readText(Charsets.UTF_8)
        assertTrue(runtimeLayout.contains("keepHotkeysOnGamepad"))
        assertTrue(runtimeLayout.contains("hideGameplayByGamepad"))
    }

    @Test
    fun `v2_0_5 platform auto-discovery, STV classification, optimizations, SGW revision flow, and RU localization hold`() {
        assertEquals(
            listOf(
                "/storage/emulated/0/GAMES/CONSOLES/Sega Saturn",
                "/storage/emulated/0/GAMES/ARCADES/Sega ST-V",
            ),
            FileSystemRomsRepository.AUTO_DISCOVERY_PLATFORM_DIRS,
        )
        assertEquals(
            FileSystemRomsRepository.canonicalStorageKey("content://com.android.externalstorage.documents/tree/primary%3AGAMES%2FARCADES%2FSega%20ST-V"),
            FileSystemRomsRepository.canonicalStorageKey("file:///storage/emulated/0/GAMES/ARCADES/Sega ST-V"),
        )
        assertEquals(
            com.stormsaturn.emulator.domain.model.SaturnConsoleSystem.SEGA_STV,
            com.stormsaturn.emulator.domain.model.SaturnConsoleSystem.detectForMetadata(
                fileName = "Columns '97 (Japan).zip",
                romName = "Columns '97",
                format = "ZIP",
                pathHint = "/storage/emulated/0/GAMES/ARCADES/Sega ST-V/Columns '97 (Japan).zip",
            ),
        )

        val ymirSrc = resolveCoreFile("core/src/storm_ymir_core.cpp").readText(Charsets.UTF_8)
        assertTrue(ymirSrc.contains("s.configuration.audio.threadedSCSP ="))
        assertTrue(ymirSrc.contains("std::swap(ctx->frame_back_rgba, ctx->frame_front_rgba);"))
        assertTrue(ymirSrc.contains("serialize_saturn_state_raw(s, ctx->rewind_scratch)"))

        val jitSrc = resolveCoreFile("core/src/storm_sh2_jit_a64.cpp").readText(Charsets.UTF_8)
        assertTrue(jitSrc.contains("is_block_valid(blk, start_pc, regs.page_epochs, stats_.invalidations)"))
        assertTrue(jitSrc.contains("storm_test_sh2_smc_invalidation()"))

        val vdpSrc = resolveCoreFile("core/src/storm_vdp_hw_renderer.cpp").readText(Charsets.UTF_8)
        assertTrue(vdpSrc.contains("sw_->EnableThreadedVDP1("))
        assertTrue(vdpSrc.contains("sw_->EnableThreadedVDP2(false);"))
        assertTrue(vdpSrc.contains("sw_->EnableThreadedDeinterlacer(false);"))

        val emuAct = resolveAppFile("src/main/java/com/stormsaturn/emulator/ui/emulator/EmulatorActivity.kt").readText(Charsets.UTF_8)
        assertTrue(emuAct.contains("frameReadyToPresent"))
        assertTrue(emuAct.contains("StormSaturnPresentThread"))

        val sgwStore = resolveAppFile("src/main/java/com/stormsaturn/emulator/sgw/SgwInstalledIndexStore.kt").readText(Charsets.UTF_8)
        assertTrue(sgwStore.contains("val revisionFlow: StateFlow<Long>"))
        val romVm = resolveAppFile("src/main/java/com/stormsaturn/emulator/ui/romlist/RomListViewModel.kt").readText(Charsets.UTF_8)
        assertTrue(romVm.contains("SgwInstalledIndexStore.revisionFlow"))

        val ruSaturn = resolveAppFile("src/main/res/values-b+ru/strings_saturn.xml").readText(Charsets.UTF_8)
        assertTrue(ruSaturn.contains("<string name=\"update_dialog_update_now\">Обновить</string>"))
        assertFalse(ruSaturn.contains("макс."))
        assertFalse(ruSaturn.contains("мин."))
        assertFalse(ruSaturn.contains("диск."))
    }

    @Test
    fun `E242 smooth rewind mute-flush and WSOLA Fast-Forward audio invariants hold`() {
        val dspSrc = resolveCoreFile("core/src/storm_audio_dsp.cpp").readText(Charsets.UTF_8)
        assertTrue(dspSrc.contains("AudioDsp::wsola("))
        assertTrue(dspSrc.contains("AudioDsp::clear_ring()"))
        assertTrue(dspSrc.contains("fast_forward_mult > 4.0f"))
        assertTrue(dspSrc.contains("wsola_hann_in"))

        val ymirSrc = resolveCoreFile("core/src/storm_ymir_core.cpp").readText(Charsets.UTF_8)
        assertTrue(ymirSrc.contains("ctx->audio.clear_ring();"))
        assertTrue(ymirSrc.contains("storm_saturn_set_rewind_active"))

        val emuAct = resolveAppFile("src/main/java/com/stormsaturn/emulator/ui/emulator/EmulatorActivity.kt").readText(Charsets.UTF_8)
        assertTrue(emuAct.contains("nativeSetRewindActive"))
    }

    @Test
    fun `v2_1_1 SGW All default, BoxArt sanitization and ST-V MAME-FBNeo mapping, compact RA badge, and version parity hold`() {
        assertEquals(com.stormsaturn.emulator.sgw.SgwStoreTab.ALL, com.stormsaturn.emulator.sgw.SgwStoreTab.entries.first())
        assertEquals(com.stormsaturn.emulator.sgw.SgwStoreTab.ALL, com.stormsaturn.emulator.sgw.SgwStoreUiState().filter)

        assertEquals("Puzzle _ Action_ Sand-R", BoxArtRepository.sanitizeLibretroThumbnailName("Puzzle & Action: Sand-R"))
        assertEquals("A_B_C_D_E_F_G_H", BoxArtRepository.sanitizeLibretroThumbnailName("A&B*C/D:E?F<G>H"))

        val gridCard = resolveAppFile("src/main/java/com/stormsaturn/emulator/ui/romlist/composables/RomGridCard.kt").readText(Charsets.UTF_8)
        val listRow = resolveAppFile("src/main/java/com/stormsaturn/emulator/ui/romlist/composables/RomListRow.kt").readText(Charsets.UTF_8)
        val winLib = resolveCoreFile("windows/src/StormSaturn.UI/Views/Library/SaturnLibraryView.cs").readText(Charsets.UTF_8)
        val winSgw = resolveCoreFile("windows/src/StormSaturn.UI/Views/Sections/SgwStoreView.cs").readText(Charsets.UTF_8)
        assertFalse(gridCard.contains("text = \"RetroAchievements\""))
        assertFalse(listRow.contains("text = \"RetroAchievements\""))
        assertFalse(winLib.contains("MakeBadge(\"RetroAchievements\""))
        assertFalse(winSgw.contains("MakeBadge(\"RetroAchievements\""))
        assertTrue(gridCard.contains("text = \"RA\""))
        assertTrue(listRow.contains("text = \"RA\""))
        assertTrue(winLib.contains("MakeBadge(\"RA\""))
        assertTrue(winSgw.contains("MakeBadge(\"RA\""))

        val winLibSvc = resolveCoreFile("windows/src/StormSaturn.Core/Library/SaturnLibraryService.cs").readText(Charsets.UTF_8)
        assertTrue(winLibSvc.contains("FBNeo%20-%20Arcade%20Games"))
        assertTrue(winLibSvc.contains("SanitizeLibretroThumbnailName"))
        assertTrue(winLibSvc.contains("ResolveLibraryCoverFallbackUrls"))

        val boxArtRepo = resolveAppFile("src/main/java/com/stormsaturn/emulator/ui/romlist/boxart/BoxArtRepository.kt").readText(Charsets.UTF_8)
        assertTrue(boxArtRepo.contains("FBNeo_-_Arcade_Games"))
        assertTrue(boxArtRepo.contains("FBNeo%20-%20Arcade%20Games"))
        assertTrue(boxArtRepo.contains("sanitizeLibretroThumbnailName"))
    }

    @Test
    fun `v2_4_0 UI localization, full-screen dialogs, RA badges wording, and core-selector removal hold`() {
        val ruFixes = resolveAppFile("src/main/res/values-b+ru/strings_v820_settings_fixes.xml").readText(Charsets.UTF_8)
        assertTrue(ruFixes.contains("бейджи RetroAchievements"))
        assertFalse(ruFixes.contains("обложки RetroAchievements"))

        val layoutsScreen = resolveAppFile("src/main/java/com/stormsaturn/emulator/ui/layouts/ui/LayoutsScreen.kt").readText(Charsets.UTF_8)
        assertFalse(layoutsScreen.contains("name = \"Default\""))
        assertFalse(layoutsScreen.contains("name = \"Custom Layout\""))

        val videoPrefs = resolveAppFile("src/main/java/com/stormsaturn/emulator/ui/settings/fragments/VideoPreferencesFragment.kt").readText(Charsets.UTF_8)
        assertTrue(videoPrefs.contains("BezelRepository.resolveLocalizedTitle"))

        val bezelPicker = resolveAppFile("src/main/java/com/stormsaturn/emulator/ui/emulator/skin/SaturnBezelPickerDialog.kt").readText(Charsets.UTF_8)
        assertTrue(bezelPicker.contains("fullScreen = true"))
        assertTrue(bezelPicker.contains("saturn_image_bezel_none"))

        val layoutOverlay = resolveAppFile("src/main/java/com/stormsaturn/emulator/ui/emulator/ui/SaturnScreenLayoutOverlay.kt").readText(Charsets.UTF_8)
        assertTrue(layoutOverlay.contains("fullScreen: Boolean = true"))
        assertTrue(layoutOverlay.contains("IntrinsicSize.Max"))
        assertTrue(layoutOverlay.contains("fillMaxHeight()"))

        val winSettings = resolveCoreFile("windows/src/StormSaturn.UI/Views/Settings/SettingsView.cs").readText(Charsets.UTF_8)
        assertFalse(winSettings.contains("SaturnCoreCatalog.AllCores"))
        assertTrue(winSettings.contains("LocalizedDisplayName"))
    }
}
