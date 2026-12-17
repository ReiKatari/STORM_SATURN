package com.stormsaturn.emulator

import android.content.ContextWrapper
import android.content.SharedPreferences
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.stormsaturn.emulator.common.uridelegates.UriHandler
import com.stormsaturn.emulator.domain.model.ControllerConfiguration
import com.stormsaturn.emulator.domain.model.Rect
import com.stormsaturn.emulator.domain.model.RomFilter
import com.stormsaturn.emulator.domain.model.SaturnConsoleSystem
import com.stormsaturn.emulator.domain.model.SaturnCoreEngine
import com.stormsaturn.emulator.github.GitHubUpdateChannel
import com.stormsaturn.emulator.github.StormUpdateMirrorClient
import com.stormsaturn.emulator.impl.RetroArchShaderLibraryManager
import com.stormsaturn.emulator.impl.ScreenUnitsConverter
import com.stormsaturn.emulator.impl.SettingsBackupManager
import com.stormsaturn.emulator.impl.SharedPreferencesSettingsRepository
import com.stormsaturn.emulator.impl.input.ControllerConfigurationFactory
import com.stormsaturn.emulator.impl.layout.DefaultLayoutProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.InputStream
import kotlin.math.min

class StormSaturnParityRegressionTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun resolveAppFile(relativePath: String): File {
        val candidates = listOf(
            File(relativePath),
            File("app/$relativePath"),
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Could not locate $relativePath from ${File(".").absolutePath}")
    }

    private fun createTestSettingsRepository(prefs: InMemorySharedPreferences): SharedPreferencesSettingsRepository {
        val rootDir = tempFolder.newFolder("storm_test_${System.nanoTime()}")
        val context = object : ContextWrapper(null) {
            override fun getFilesDir(): File = rootDir
            override fun getExternalFilesDir(type: String?): File = rootDir
        }
        val factory = object : ControllerConfigurationFactory {
            override fun buildDefaultControllerConfiguration(): ControllerConfiguration =
                ControllerConfiguration(emptyList())
        }
        val uriHandler = object : UriHandler {
            override fun fileExists(uri: Uri): Boolean = false
            override fun createFileDocument(uri: Uri): DocumentFile? = null
            override fun getUriDocument(uri: Uri): DocumentFile? = null
            override fun getUriTreeDocument(uri: Uri): DocumentFile? = null
            override fun getUriInputStream(uri: Uri): InputStream? = null
        }
        val unsafeField = sun.misc.Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }
        val unsafe = unsafeField.get(null) as sun.misc.Unsafe
        val backupManager = unsafe.allocateInstance(SettingsBackupManager::class.java) as SettingsBackupManager
        val shaderManager = RetroArchShaderLibraryManager(context, prefs)
        return SharedPreferencesSettingsRepository(
            context = context,
            preferences = prefs,
            controllerConfigurationFactory = factory,
            json = Json { ignoreUnknownKeys = true },
            uriHandler = uriHandler,
            preferencesCoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            settingsBackupManager = backupManager,
            retroArchShaderLibraryManager = shaderManager,
        )
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val data = linkedMapOf<String, Any?>()
        private val listeners = linkedSetOf<SharedPreferences.OnSharedPreferenceChangeListener>()

        override fun getAll(): MutableMap<String, *> = data.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = data[key] as? String ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? {
            @Suppress("UNCHECKED_CAST")
            return (data[key] as? Set<String>)?.toMutableSet() ?: defValues
        }
        override fun getInt(key: String?, defValue: Int): Int = data[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = data[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = data[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = data[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = data.containsKey(key)

        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {
            if (listener != null) listeners.add(listener)
        }

        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {
            if (listener != null) listeners.remove(listener)
        }

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = linkedMapOf<String, Any?>()
            private var clearAll = false

            override fun putString(key: String?, value: String?) = apply { if (key != null) pending[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) pending[key] = values?.toSet() }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }
            override fun remove(key: String?) = apply { if (key != null) pending[key] = REMOVE_SENTINEL }
            override fun clear() = apply { clearAll = true }

            override fun commit(): Boolean {
                val changedKeys = mutableListOf<String>()
                if (clearAll) {
                    changedKeys.addAll(data.keys)
                    data.clear()
                }
                pending.forEach { (k, v) ->
                    if (v === REMOVE_SENTINEL) data.remove(k) else data[k] = v
                    changedKeys.add(k)
                }
                val snapshot = listeners.toList()
                changedKeys.forEach { key ->
                    snapshot.forEach { it.onSharedPreferenceChanged(this@InMemorySharedPreferences, key) }
                }
                return true
            }

            override fun apply() {
                commit()
            }
        }

        private companion object {
            val REMOVE_SENTINEL = Any()
        }
    }

    private fun intersects(a: Rect, b: Rect): Boolean {
        return a.x < b.x + b.width &&
            a.x + a.width > b.x &&
            a.y < b.y + b.height &&
            a.y + a.height > b.y
    }

    @Test
    fun updateChannel_fromPreference_honorsSavedChannel() {
        assertEquals(GitHubUpdateChannel.STABLE, GitHubUpdateChannel.fromPreference("stable"))
        // Beta/prerelease update channel was intentionally removed ecosystem-wide (Stable only).
        assertEquals(
            GitHubUpdateChannel.STABLE,
            GitHubUpdateChannel.fromPreference("STABLE_AND_PRERELEASE"),
        )
        assertEquals(GitHubUpdateChannel.STABLE, GitHubUpdateChannel.fromPreference(null))
    }

    @Test
    fun normalizeStormGamesWorldDownloadUrl_handlesRelativeAndLoopbackUrls() {
        val rel = StormUpdateMirrorClient.normalizeStormGamesWorldDownloadUrl(
            rawDownloadUrl = "/uploads/programs/storm_saturn/STORM_SATURN_1.11.0.apk",
            fileName = "STORM_SATURN_1.11.0.apk",
            isAltHost = false,
        )
        assertEquals("https://stormgamesworld.ru/uploads/programs/storm_saturn/STORM_SATURN_1.11.0.apk", rel)

        val local = StormUpdateMirrorClient.normalizeStormGamesWorldDownloadUrl(
            rawDownloadUrl = "http://0.0.0.0:3000/uploads/programs/storm_saturn/STORM_SATURN_1.11.0.apk",
            fileName = "STORM_SATURN_1.11.0.apk",
            isAltHost = false,
        )
        assertEquals("https://stormgamesworld.ru/uploads/programs/storm_saturn/STORM_SATURN_1.11.0.apk", local)

        val alt = StormUpdateMirrorClient.normalizeStormGamesWorldDownloadUrl(
            rawDownloadUrl = "STORM_SATURN_1.11.0.apk",
            fileName = "STORM_SATURN_1.11.0.apk",
            isAltHost = true,
        )
        assertEquals("https://storm-games.world/uploads/programs/storm_saturn/STORM_SATURN_1.11.0.apk", alt)
    }

    @Test
    fun portraitLayout_comboButtonsDoNotOverlapDpadOrFaceButtons() {
        val profiles = listOf(
            Triple(1080, 2340, 3.0f),  // 360dp phone
            Triple(1440, 3120, 3.5f),  // 411dp flagship
        )
        for ((width, height, density) in profiles) {
            val dp: (Float) -> Int = { v -> (v * density).toInt() }
            val safeLeft = dp(10f)
            val safeRight = dp(10f)
            val safeBottom = dp(4f)
            val availableWidth = width - safeLeft - safeRight
            val narrow = availableWidth < dp(380f)
            val deckTopY = (height * 0.42f).toInt()
            val bottomAnchor = height - safeBottom
            val dpadSize = dp(if (narrow) 126f else 142f)
            val faceButtonsWidth = dp(if (narrow) 162f else 182f)
            val faceButtonsHeight = dp(if (narrow) 116f else 130f)
            val dpadY = bottomAnchor - dpadSize
            val faceButtonsY = bottomAnchor - faceButtonsHeight
            val controlsTop = min(dpadY, faceButtonsY)
            val centerX = safeLeft + availableWidth / 2
            val utilSize = dp(if (narrow) 34f else 36f)
            val extraBarY = deckTopY + dp(48f)

            val geom = DefaultLayoutProvider.computePortraitShoulderAndComboRects(
                width = width,
                safeLeft = safeLeft,
                safeRight = safeRight,
                centerX = centerX,
                availableWidth = availableWidth,
                controlsTop = controlsTop,
                extraBarY = extraBarY,
                utilSize = utilSize,
                lrWidth = dp(if (narrow) 64f else 74f),
                lrHeight = dp(38f),
                comboWidth = dp(if (narrow) 42f else 46f),
                baseComboHeight = dp(30f),
                startWidth = dp(72f),
                startHeight = dp(34f),
                baseStartY = bottomAnchor - dp(34f),
                dp = dp,
            )

            val dpadRect = Rect(safeLeft, dpadY, dpadSize, dpadSize)
            val faceButtonsRect = Rect(width - safeRight - faceButtonsWidth, faceButtonsY, faceButtonsWidth, faceButtonsHeight)

            assertFalse("C1 must not intersect DPAD at ${width}x$height", intersects(geom.combo1, dpadRect))
            assertFalse("C2 must not intersect DPAD at ${width}x$height", intersects(geom.combo2, dpadRect))
            assertFalse("C1 must not intersect BUTTONS at ${width}x$height", intersects(geom.combo1, faceButtonsRect))
            assertFalse("C2 must not intersect BUTTONS at ${width}x$height", intersects(geom.combo2, faceButtonsRect))
            assertTrue("C1/C2 must sit above BUTTONS/DPAD top edge", geom.combo2.y + geom.combo2.height <= controlsTop)
        }
    }

    @Test
    fun romListViewModel_declaresAllFieldsBeforeInitBlocks() {
        val candidates = listOf(
            java.io.File("src/main/java/com/stormsaturn/emulator/ui/romlist/RomListViewModel.kt"),
            java.io.File("app/src/main/java/com/stormsaturn/emulator/ui/romlist/RomListViewModel.kt"),
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: error("Could not locate RomListViewModel.kt from ${java.io.File(".").absolutePath}")
        val lines = file.readLines()
        val firstInitIdx = lines.indexOfFirst { it.startsWith("    init {") }
        assertTrue("Expected init block in RomListViewModel", firstInitIdx > 0)
        val fieldRegex = Regex("""^\s{4}(?:private\s+|internal\s+|protected\s+|override\s+)?(?:val|var)\s+(\w+)\s*[:=]""")
        val lateFields = lines.drop(firstInitIdx).mapIndexedNotNull { offset, line ->
            fieldRegex.find(line)?.groupValues?.getOrNull(1)?.let { name -> "L${firstInitIdx + offset + 1}:$name" }
        }
        assertTrue("No fields may be declared after init block (caused 1.8.0 startup NPE): $lateFields", lateFields.isEmpty())
    }

    @Test
    fun legacyCoreEnginePreferencesAutoMigrateToUnified() {
        for (legacyEngine in listOf("emir", "beetle", "yabasanshiro", "kronos", "yabause")) {
            val prefs = InMemorySharedPreferences()
            prefs.edit().putString("saturn_core_engine", legacyEngine).commit()

            val repo = createTestSettingsRepository(prefs)
            assertEquals("unified", prefs.getString("saturn_core_engine", null))
            assertEquals(SaturnCoreEngine.UNIFIED, repo.getSaturnCoreEngine())

            // Even if written again later, getSaturnCoreEngine normalizes back to unified
            prefs.edit().putString("saturn_core_engine", legacyEngine).commit()
            assertEquals(SaturnCoreEngine.UNIFIED, repo.getSaturnCoreEngine())
            assertEquals("unified", prefs.getString("saturn_core_engine", null))
        }

        // SettingsBackupManager.restoreSettingsEntries also normalizes saturn_core_engine
        val restoredPrefs = InMemorySharedPreferences()
        SettingsBackupManager.restoreSettingsEntries(
            restoredPrefs,
            mapOf("saturn_core_engine" to "emir", "theme" to "dark"),
            includeLocalKeys = true,
        )
        assertEquals("unified", restoredPrefs.getString("saturn_core_engine", null))
    }

    @Test
    fun allTenFixedPreferenceKeysSyncCleanlyWithSettingsRepository() = runBlocking {
        // 1. Canonical XML keys read directly
        val canonicalPrefs = InMemorySharedPreferences()
        canonicalPrefs.edit()
            .putBoolean("audio_mute_on_fast_forward", true)
            .putBoolean("enable_sustained_performance", true)
            .putBoolean("extended_pause_menu_enabled", true)
            .putString("periodic_auto_save_interval_minutes", "15")
            .putBoolean("input_touch_haptic_feedback_enabled", false)
            .putInt("input_touch_haptic_feedback_strength", 77)
            .putBoolean("input_turbo_macros_enabled", false)
            .putBoolean("cheats_enabled", false)
            .putBoolean("ra_rich_presence", false)
            .putBoolean("ra_active_challenge_indicators", false)
            .commit()

        val canonicalRepo = createTestSettingsRepository(canonicalPrefs)
        assertTrue(canonicalRepo.isMuteOnFastForwardEnabled())
        assertTrue(canonicalRepo.isSustainedPerformanceModeEnabled())
        assertTrue(canonicalRepo.isExtendedPauseMenuEnabled())
        assertEquals(15, canonicalRepo.getPeriodicAutoSaveIntervalMinutes())
        assertFalse(canonicalRepo.isTouchHapticFeedbackEnabled().first())
        assertEquals(77, canonicalRepo.getTouchHapticFeedbackStrength())
        assertFalse(canonicalRepo.isTurboMacrosEnabled())
        assertFalse(canonicalRepo.areCheatsEnabled())
        assertFalse(canonicalRepo.isRetroAchievementsRichPresenceEnabled())
        assertFalse(canonicalRepo.areRetroAchievementsActiveChallengeIndicatorsEnabled())

        // 2. Legacy keys migrate automatically on init and write cleanly via setters
        val legacyPrefs = InMemorySharedPreferences()
        legacyPrefs.edit()
            .putBoolean("mute_on_fast_forward", true)
            .putBoolean("sustained_performance_mode", true)
            .putBoolean("extended_pause_menu", true)
            .putString("periodic_autosave_minutes", "10")
            .putBoolean("input_touch_haptic_feedback", false)
            .putInt("touch_haptic_strength", 65)
            .putBoolean("turbo_macros_enabled", false)
            .putBoolean("enable_cheats", false)
            .putBoolean("ra_rich_presence_enabled", false)
            .putBoolean("ra_challenge_indicators", false)
            .commit()

        val legacyRepo = createTestSettingsRepository(legacyPrefs)
        assertTrue(legacyRepo.isMuteOnFastForwardEnabled())
        assertTrue(legacyRepo.isSustainedPerformanceModeEnabled())
        assertTrue(legacyRepo.isExtendedPauseMenuEnabled())
        assertEquals(10, legacyRepo.getPeriodicAutoSaveIntervalMinutes())
        assertFalse(legacyRepo.isTouchHapticFeedbackEnabled().first())
        assertEquals(65, legacyRepo.getTouchHapticFeedbackStrength())
        assertFalse(legacyRepo.isTurboMacrosEnabled())
        assertFalse(legacyRepo.areCheatsEnabled())
        assertFalse(legacyRepo.isRetroAchievementsRichPresenceEnabled())
        assertFalse(legacyRepo.areRetroAchievementsActiveChallengeIndicatorsEnabled())

        // Canonical keys were populated by migration
        assertEquals(true, legacyPrefs.getBoolean("audio_mute_on_fast_forward", false))
        assertEquals("10", legacyPrefs.getString("periodic_auto_save_interval_minutes", null))
        assertEquals(65, legacyPrefs.getInt("input_touch_haptic_feedback_strength", -1))

        // Setters write canonical keys and clear legacy keys
        legacyRepo.setExtendedPauseMenuEnabled(false)
        assertFalse(legacyRepo.isExtendedPauseMenuEnabled())
        assertFalse(legacyPrefs.contains("extended_pause_menu"))

        legacyRepo.setCheatsEnabled(true)
        assertTrue(legacyRepo.areCheatsEnabled())
        assertFalse(legacyPrefs.contains("enable_cheats"))

        // Rewind defaults (disabled by default on mobile for smooth speed) and seconds normalization
        assertFalse(createTestSettingsRepository(InMemorySharedPreferences()).isRewindEnabled())
        assertEquals(60, createTestSettingsRepository(InMemorySharedPreferences()).getRewindWindowSeconds())
    }

    @Test
    fun preferenceXmlScreensReflectConsolidatedAndMovedKeys() {
        val prefInput = resolveAppFile("src/main/res/xml/pref_input.xml").readText()
        assertTrue(prefInput.contains("android:key=\"input_combo_config\""))
        assertFalse(prefInput.contains("input_combo_1_config"))
        assertFalse(prefInput.contains("input_combo_2_config"))
        assertTrue(prefInput.contains("android:key=\"saturn_pad_type_p1\""))

        val prefRoms = resolveAppFile("src/main/res/xml/pref_roms.xml").readText()
        assertTrue(prefRoms.contains("android:key=\"rom_card_style\""))
        assertFalse(prefRoms.contains("rom_cache_max_size"))

        val prefVideo = resolveAppFile("src/main/res/xml/pref_video.xml").readText()
        assertTrue(prefVideo.contains("android:key=\"saturn_frame_skip\""))
        assertTrue(prefVideo.contains("android:key=\"saturn_widescreen_16_9\""))
        assertTrue(prefVideo.contains("android:key=\"console_skin_enabled\""))

        val prefSystem = resolveAppFile("src/main/res/xml/pref_system.xml").readText()
        assertFalse(prefSystem.contains("saturn_frame_skip"))
        assertFalse(prefSystem.contains("saturn_pad_type_p1"))
        assertFalse(prefSystem.contains("saturn_core_engine"))
        assertTrue(prefSystem.contains("android:key=\"storm_unified_core_info\""))
        for (legacyCore in listOf("Ymir", "Emir", "Beetle", "Mednafen", "Kronos", "YabaSanshiro", "Yabause")) {
            assertFalse("pref_system.xml must not mention '$legacyCore'", prefSystem.contains(legacyCore, ignoreCase = true))
        }

        val prefGeneral = resolveAppFile("src/main/res/xml/pref_general.xml").readText()
        assertTrue(prefGeneral.contains("android:key=\"manage_setting_snapshots\""))
        assertTrue(prefGeneral.contains("android:key=\"settings_export_json\""))
        assertTrue(prefGeneral.contains("android:key=\"settings_import_json\""))
        assertTrue(prefGeneral.contains("android:key=\"settings_reset_defaults\""))
        assertFalse(prefGeneral.contains("frame_limit_speed_multiplier"))
        assertFalse(prefGeneral.contains("rom_card_style"))
        assertFalse(prefGeneral.contains("backup_settings"))
        assertFalse(prefGeneral.contains("restore_settings"))
        assertFalse(prefGeneral.contains("import_storm_folder_settings"))
        assertFalse(prefGeneral.contains("export_import_stormlayout"))

        val prefAudio = resolveAppFile("src/main/res/xml/pref_audio.xml").readText()
        assertFalse(prefAudio.contains("pref_cat_dsp_effects"))
        assertFalse(prefAudio.contains("audio_soft_limiter_enabled"))

        val prefCheats = resolveAppFile("src/main/res/xml/pref_cheats.xml").readText()
        assertFalse(prefCheats.contains("cheats_download_online"))
        assertFalse(prefCheats.contains("cheats_download_mirror"))

        val prefSaveFiles = resolveAppFile("src/main/res/xml/pref_save_files.xml").readText()
        assertTrue(prefSaveFiles.contains("android:key=\"save_next_to_rom_file\""))
        assertTrue(prefSaveFiles.contains("android:key=\"save_file_dir\""))

        val prefAbout = resolveAppFile("src/main/res/xml/pref_about.xml").readText()
        assertTrue(prefAbout.contains("android:key=\"credits_unified_core\""))
        assertFalse(prefAbout.contains("android:key=\"credits_ymir\""))

        assertFalse(File("src/main/res/xml/pref_rewind.xml").exists())
        assertFalse(File("app/src/main/res/xml/pref_rewind.xml").exists())
    }

    @Test
    fun romFilterAndSaturnSystemParityMatchesStormDsStructure() {
        assertEquals(
            listOf(
                RomFilter.ALL,
                RomFilter.FAVORITES,
                RomFilter.RECENTLY_PLAYED,
                RomFilter.UNPLAYED,
                RomFilter.HAS_SAVES,
                RomFilter.SATURN_ONLY,
                RomFilter.VSATURN_ONLY,
                RomFilter.HISATURN_ONLY,
                RomFilter.STV_ONLY,
                RomFilter.MULTI_DISC,
                RomFilter.TRANSLATED_RUS,
                RomFilter.WITH_RETRO_ACHIEVEMENTS,
            ),
            RomFilter.entries.toList(),
        )

        assertEquals(
            SaturnConsoleSystem.SEGA_SATURN,
            SaturnConsoleSystem.detectForMetadata("Panzer Dragoon (USA).chd", "PANZER DRAGOON"),
        )
        assertEquals(
            SaturnConsoleSystem.SEGA_STV,
            SaturnConsoleSystem.detectForMetadata("Radiant Silvergun (ST-V).zip", "RADIANT", format = "STV"),
        )
        assertEquals(
            SaturnConsoleSystem.SEGA_STV,
            SaturnConsoleSystem.detectForMetadata(
                fileName = "Normal Game.chd",
                romName = "NORMAL",
                overrideModel = SaturnConsoleSystem.SEGA_STV,
            ),
        )

        val menuXml = resolveAppFile("src/main/res/menu/rom_list_menu.xml").readText()
        assertFalse(menuXml.contains("action_view_toggle"))

        val pauseOverlayKt = resolveAppFile("src/main/java/com/stormsaturn/emulator/ui/emulator/ui/SaturnPauseMenuOverlay.kt").readText()
        assertTrue(pauseOverlayKt.contains("WatermelonRomArt("))
        assertTrue(pauseOverlayKt.contains("navigationBarsPadding()"))
        assertTrue(pauseOverlayKt.contains("BoxArtEntryPoint"))
    }

    @Test
    fun defaultLayoutProvider_consoleSkinEnabledDefaultsToFalse() {
        val prefs = InMemorySharedPreferences()
        val context = object : ContextWrapper(null) {
            override fun getPackageName(): String = "com.stormsaturn.emulator.test"
            override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs
        }
        val provider = DefaultLayoutProvider(context, ScreenUnitsConverter(context))
        assertFalse(provider.isConsoleSkinEnabled())

        prefs.edit().putBoolean("console_skin_enabled", true).commit()
        assertTrue(provider.isConsoleSkinEnabled())
    }
}
