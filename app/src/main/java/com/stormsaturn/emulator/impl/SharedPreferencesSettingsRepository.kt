package com.stormsaturn.emulator.impl

import android.content.Context
import android.content.SharedPreferences
import android.content.SharedPreferences.OnSharedPreferenceChangeListener
import android.net.Uri
import android.util.Log
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import com.stormsaturn.emulator.StormSaturnApplication
import com.stormsaturn.emulator.common.retroarch.RetroArchShaderPreset
import com.stormsaturn.emulator.common.retroarch.RetroArchShaderRootResolver
import com.stormsaturn.emulator.common.uridelegates.UriHandler
import com.stormsaturn.emulator.core.NativeSaturnCore
import com.stormsaturn.emulator.domain.model.*
import com.stormsaturn.emulator.domain.model.input.SoftInputBehaviour
import com.stormsaturn.emulator.domain.model.retroachievements.RetroAchievementsOfflineBackend
import com.stormsaturn.emulator.domain.model.rom.Rom
import com.stormsaturn.emulator.domain.model.rom.config.RomConfig
import com.stormsaturn.emulator.domain.repositories.SettingsRepository
import com.stormsaturn.emulator.impl.dtos.input.ControllerConfigurationDto
import com.stormsaturn.emulator.impl.input.ControllerConfigurationFactory
import com.stormsaturn.emulator.ui.Theme
import com.stormsaturn.emulator.utils.enumValueOfIgnoreCase
import com.stormsaturn.emulator.utils.getFloatCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.*
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.util.UUID

class SharedPreferencesSettingsRepository(
    private val context: Context,
    private val preferences: SharedPreferences,
    private val controllerConfigurationFactory: ControllerConfigurationFactory,
    private val json: Json,
    private val uriHandler: UriHandler,
    preferencesCoroutineScope: CoroutineScope,
    private val settingsBackupManager: SettingsBackupManager,
    private val retroArchShaderLibraryManager: RetroArchShaderLibraryManager,
) : SettingsRepository, OnSharedPreferenceChangeListener {

    companion object {
        private const val TAG = "SPSettingsRepository"
        private const val CONTROLLER_CONFIG_FILE = "controller_config.json"
        private const val CONTROLLER_CONFIG_P2_FILE = "controller_config_p2.json"
        private const val PREF_PLAYER_PORTS_SWAPPED = "input_player_ports_swapped"
        private const val PREF_REWIND_SPEED_MULTIPLIER = "rewind_speed_multiplier"
        private val EmptyShaderConfig = RetroArchShaderConfiguration(
            presetPath = null,
            sourceResolution = RetroArchShaderSourceResolution.VULKAN_IR,
            passCount = 0,
            sourceBytes = 0,
            parameterOverrides = emptyMap(),
            clearHistory = false,
        )

        private val driverJson = Json { ignoreUnknownKeys = true }

        internal fun parseAndRepairInstalledVulkanDriversJson(raw: String): Pair<List<VulkanDriverInfo>, Boolean> {
            val arr = runCatching { driverJson.parseToJsonElement(raw).jsonArray }.getOrNull()
                ?: return emptyList<VulkanDriverInfo>() to false
            var needsRepair = false
            val parsed = buildList {
                for (el in arr) {
                    val obj = (el as? JsonObject) ?: continue
                    val id = obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val rawDriverDir = obj["driverDir"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val rawDriverName = obj["driverName"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    val rawDisplayName = obj["displayName"]?.jsonPrimitive?.contentOrNull.orEmpty()

                    // Auto-repair entries corrupted by positional-arg permutation in 1.7.0/1.8.0:
                    // (id, driverDir, driverName, displayName) stored as (displayName=driverDir, driverDir=driverName, driverName=displayName)
                    val isSwappedCorruption = rawDisplayName.startsWith("/") &&
                        (rawDriverDir.endsWith(".so", ignoreCase = true) || !rawDriverDir.startsWith("/"))
                    val fixedDriverDir: String
                    val fixedDriverName: String
                    val fixedDisplayName: String
                    if (isSwappedCorruption) {
                        fixedDriverDir = rawDisplayName
                        fixedDriverName = rawDriverDir
                        fixedDisplayName = rawDriverName.ifBlank { rawDriverDir }
                        needsRepair = true
                    } else {
                        fixedDriverDir = rawDriverDir
                        fixedDriverName = rawDriverName
                        fixedDisplayName = rawDisplayName
                    }

                    add(
                        VulkanDriverInfo(
                            id = id,
                            displayName = fixedDisplayName,
                            driverDir = fixedDriverDir,
                            driverName = fixedDriverName,
                            author = obj["author"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
                            vendor = obj["vendor"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
                            driverVersion = obj["driverVersion"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
                            description = obj["description"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
                            minApi = obj["minApi"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 },
                            sourceRepo = obj["sourceRepo"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
                            assetFileName = obj["assetFileName"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
                            installedAtEpochMs = obj["installedAtEpochMs"]?.jsonPrimitive?.longOrNull ?: 0L,
                        )
                    )
                }
            }
            return parsed to needsRepair
        }

        internal fun serializeInstalledVulkanDriversJson(drivers: List<VulkanDriverInfo>): String {
            val arr: JsonArray = buildJsonArray {
                drivers.forEach { d ->
                    add(
                        buildJsonObject {
                            put("id", d.id)
                            put("driverDir", d.driverDir)
                            put("driverName", d.driverName)
                            put("displayName", d.displayName)
                            d.author?.let { put("author", it) }
                            d.vendor?.let { put("vendor", it) }
                            d.driverVersion?.let { put("driverVersion", it) }
                            d.description?.let { put("description", it) }
                            d.minApi?.let { put("minApi", it) }
                            d.sourceRepo?.let { put("sourceRepo", it) }
                            d.assetFileName?.let { put("assetFileName", it) }
                            put("installedAtEpochMs", d.installedAtEpochMs)
                        }
                    )
                }
            }
            return arr.toString()
        }

        internal fun readAndRepairInstalledDrivers(preferences: SharedPreferences): List<VulkanDriverInfo> {
            val raw = preferences.getString("installed_vulkan_drivers_json", null) ?: return emptyList()
            val (parsed, needsRepair) = parseAndRepairInstalledVulkanDriversJson(raw)
            if (needsRepair) {
                preferences.edit {
                    putString("installed_vulkan_drivers_json", serializeInstalledVulkanDriversJson(parsed))
                }
            }
            return parsed
        }

        internal fun writeCustomDriverEntry(
            preferences: SharedPreferences,
            info: VulkanDriverInfo,
        ) {
            val existing = readAndRepairInstalledDrivers(preferences).filterNot { it.id == info.id } + info
            val serialized = serializeInstalledVulkanDriversJson(existing)
            preferences.edit(commit = true) {
                putString("installed_vulkan_drivers_json", serialized)
                putString("selected_vulkan_driver_id", info.id)
                putString("vulkan_driver_mode", "custom")
            }
        }

        internal fun removeCustomDriverEntry(
            preferences: SharedPreferences,
            id: String,
        ) {
            val remaining = readAndRepairInstalledDrivers(preferences).filterNot { it.id == id }
            val serialized = serializeInstalledVulkanDriversJson(remaining)
            preferences.edit {
                putString("installed_vulkan_drivers_json", serialized)
                if (preferences.getString("selected_vulkan_driver_id", null) == id) {
                    remove("selected_vulkan_driver_id")
                    putString("vulkan_driver_mode", "system")
                }
            }
        }
    }

    private val preferenceChangedFlow = MutableSharedFlow<String?>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    private val controllerConfigurationState = MutableStateFlow(loadControllerConfiguration(CONTROLLER_CONFIG_FILE))
    private val controllerConfigurationP2State = MutableStateFlow(loadControllerConfiguration(CONTROLLER_CONFIG_P2_FILE))

    init {
        migrateLegacyPreferences()
        preferences.registerOnSharedPreferenceChangeListener(this)
    }

    private fun migrateLegacyPreferences() {
        preferences.edit {
            if (preferences.contains("soft_input_opacity") && !preferences.contains("input_opacity")) {
                val legacyOpacity = preferences.getInt("soft_input_opacity", 75).coerceIn(15, 100)
                putInt("input_opacity", legacyOpacity)
            }
            if (preferences.contains("saturn_core_engine")) {
                val rawEngine = preferences.getString("saturn_core_engine", null)
                if (rawEngine != "unified") {
                    putString("saturn_core_engine", "unified")
                }
            }
            if (preferences.contains("rewind_window")) {
                val rawWindow = runCatching { preferences.getInt("rewind_window", 60) }.getOrNull()
                if (rawWindow != null && rawWindow in 1..9) {
                    putInt("rewind_window", rawWindow * 10)
                }
            }
            val booleanMigrations = listOf(
                "audio_mute_on_fast_forward" to "mute_on_fast_forward",
                "enable_sustained_performance" to "sustained_performance_mode",
                "extended_pause_menu_enabled" to "extended_pause_menu",
                "input_touch_haptic_feedback_enabled" to "input_touch_haptic_feedback",
                "input_turbo_macros_enabled" to "turbo_macros_enabled",
                "cheats_enabled" to "enable_cheats",
                "ra_rich_presence" to "ra_rich_presence_enabled",
                "ra_active_challenge_indicators" to "ra_challenge_indicators",
                "save_next_to_rom_file" to "use_rom_dir",
            )
            for ((canonical, legacy) in booleanMigrations) {
                if (!preferences.contains(canonical) && preferences.contains(legacy)) {
                    runCatching { preferences.getBoolean(legacy, false) }.getOrNull()?.let {
                        putBoolean(canonical, it)
                    }
                }
            }
            if (!preferences.getBoolean("migrated_saturn_res_207", false)) {
                val curRes = preferences.getString("video_internal_resolution", null)
                if (curRes == null || curRes == "2") {
                    putString("video_internal_resolution", "1")
                }
                putBoolean("migrated_saturn_res_207", true)
            }
            if (preferences.contains("storm_compiler_mode")) {
                when (preferences.getString("storm_compiler_mode", null)?.trim()?.lowercase()) {
                    "0" -> putString("storm_compiler_mode", "compatibility")
                    "1" -> putString("storm_compiler_mode", "balanced")
                    "2" -> putString("storm_compiler_mode", "auto")
                    "3" -> putString("storm_compiler_mode", "ultra")
                }
            }
            if (preferences.getString("saturn_exec_profile", null) == "ymir_threaded") {
                putString("saturn_exec_profile", "storm_threaded")
            }
            if (!preferences.getBoolean("saturn_pad_type_migrated_1153", false)) {
                if (preferences.getString("saturn_pad_type_p1", "0") == SaturnPadType.CONTROL_PAD_3D.nativeId.toString()) {
                    putString("saturn_pad_type_p1", SaturnPadType.STANDARD_6BTN.nativeId.toString())
                }
                putBoolean("saturn_pad_type_migrated_1153", true)
            }
            if (!preferences.contains("input_touch_haptic_feedback_strength") && preferences.contains("touch_haptic_strength")) {
                runCatching { preferences.getInt("touch_haptic_strength", 40) }.getOrNull()?.let {
                    putInt("input_touch_haptic_feedback_strength", it)
                }
            }
            if (!preferences.contains("periodic_auto_save_interval_minutes") && preferences.contains("periodic_autosave_minutes")) {
                runCatching { preferences.getString("periodic_autosave_minutes", "0") }.getOrNull()?.let {
                    putString("periodic_auto_save_interval_minutes", it)
                }
            }
            if (!preferences.contains("save_file_dir") && preferences.contains("sram_dir")) {
                readPreferenceUriString("sram_dir")?.let {
                    putStringSet("save_file_dir", setOf(it))
                }
            }
        }
    }

    private fun readPreferenceUriString(key: String): String? {
        return when (val value = preferences.all[key]) {
            is String -> value.takeIf { it.isNotBlank() }
            is Set<*> -> value.firstOrNull()?.toString()?.takeIf { it.isNotBlank() }
            else -> runCatching { preferences.getString(key, null) }.getOrNull()?.takeIf { it.isNotBlank() }
        }
    }

    private fun readBooleanWithFallback(canonical: String, legacy: String, default: Boolean): Boolean = when {
        preferences.contains(canonical) -> preferences.getBoolean(canonical, default)
        preferences.contains(legacy) -> preferences.getBoolean(legacy, default)
        else -> default
    }

    private fun readIntWithFallback(canonical: String, legacy: String, default: Int): Int = when {
        preferences.contains(canonical) -> preferences.getInt(canonical, default)
        preferences.contains(legacy) -> preferences.getInt(legacy, default)
        else -> default
    }

    private fun readStringWithFallback(canonical: String, legacy: String, default: String): String = when {
        preferences.contains(canonical) -> preferences.getString(canonical, default) ?: default
        preferences.contains(legacy) -> preferences.getString(legacy, default) ?: default
        else -> default
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        preferenceChangedFlow.tryEmit(key)
        runCatching { settingsBackupManager.requestMirrorWrite() }
    }

    private fun <T> observePreference(vararg keys: String, reader: () -> T): Flow<T> = flow {
        emit(reader())
        preferenceChangedFlow
            .filter { changed -> changed == null || changed in keys }
            .collect { emit(reader()) }
    }.distinctUntilChanged()

    private inline fun <reified T : Enum<T>> getEnumPreference(key: String, default: T): T {
        val value = preferences.getString(key, default.name.lowercase()) ?: return default
        return runCatching { enumValueOfIgnoreCase<T>(value) }.getOrDefault(default)
    }

    override suspend fun getEmulatorConfiguration(): EmulatorConfiguration {
        return getEmulatorConfiguration(RomConfig.default())
    }

    override suspend fun getEmulatorConfiguration(romConfig: RomConfig): EmulatorConfiguration {
        val renderer = getEffectiveVideoRenderer(romConfig)
        val resScale = romConfig.internalResolutionScaling ?: getCurrentInternalResolutionScaling()
        val filtering = getEffectiveVideoFiltering(romConfig)
        val presetPath = romConfig.retroArchShaderPresetPath ?: getSaturnShaderPreset()
        val shaderConfig = EmptyShaderConfig.copy(presetPath = presetPath)

        return EmulatorConfiguration(
            coreEngine = romConfig.coreEngine ?: getSaturnCoreEngine(),
            region = romConfig.region ?: getSaturnRegion(),
            cartridge = romConfig.cartridge ?: getSaturnCartridge(),
            padTypeP1 = romConfig.padTypeP1 ?: getSaturnPadTypeP1(),
            hleBiosFallback = romConfig.hleBiosFallback ?: isHleBiosFallbackEnabled(),
            sh2Cache = romConfig.sh2Cache ?: isSh2CacheEnabled(),
            threadedVdp = romConfig.threadedVdp ?: isThreadedVdpEnabled(),
            showBootScreen = showBootScreen(),
            internalDirectory = StormSaturnApplication.resolveSaturnRootDir(context).absolutePath,
            fastForwardSpeedMultiplier = romConfig.fastForwardSpeedMultiplier ?: getFastForwardSpeedMultiplier(),
            rewindSpeedMultiplier = getRewindSpeedMultiplier(),
            frameLimitSpeedMultiplier = getFrameLimitSpeedMultiplier(),
            rewindEnabled = isRewindEnabled(),
            rewindPeriodSeconds = getRewindPeriodSeconds(),
            rewindWindowSeconds = getRewindWindowSeconds(),
            soundEnabled = isSoundEnabled(),
            audioInterpolation = getAudioInterpolation(),
            volume = getAudioVolume(),
            audioStereoPanorama = getAudioStereoPanorama(),
            deinterlace = romConfig.deinterlace ?: isDeinterlaceEnabled(),
            transparentMesh = romConfig.transparentMesh ?: isTransparentMeshEnabled(),
            widescreen169 = romConfig.widescreen169 ?: isWidescreen169Enabled(),
            aspectRatio = romConfig.aspectRatio ?: getSaturnAspectRatio(),
            overscanCrop = romConfig.overscanCrop ?: getOverscanCrop(),
            screenZoomPercent = getScreenZoomPercent(),
            screenWidthPercent = getScreenWidthPercent(),
            screenHeightPercent = getScreenHeightPercent(),
            screenOffsetXPercent = getScreenOffsetXPercent(),
            screenOffsetYPercent = getScreenOffsetYPercent(),
            fillFullscreen = isFillFullscreenEnabled(),
            fsrMode = getFsrMode(),
            fsrQualityMode = getFsrQualityMode(),
            fsrSharpness = getFsrSharpness(),
            frameGenEnabled = isFrameGenEnabled(),
            depth3dMode = romConfig.depth3dMode ?: getDepth3dMode(),
            depth3dStrength = romConfig.depth3dStrength ?: getDepth3dStrength(),
            depth3dConvergence = getDepth3dConvergence(),
            depth3dGyroSensitivity = getDepth3dGyroSensitivity(),
            depth3dInvertGyro = isDepth3dInvertGyroEnabled(),
            stormCompilerEnabled = isStormCompilerEnabled(),
            performanceMode = getPerformanceMode(),
            sh2OverclockPct = getSh2OverclockPct(),
            frameSkip = getSaturnFrameSkip(),
            rendererConfiguration = RendererConfiguration(
                renderer = renderer,
                videoFiltering = filtering,
                threadedRendering = true,
                vulkanPipelineProfile = VulkanPipelineProfile.FASTPATH,
                internalResolutionScaling = resScale,
                retroArchShader = shaderConfig,
            ),
        )
    }

    override fun getTheme(): Theme =
        Theme.fromPreference(preferences.getString("theme", "dark"))

    override fun getThemeAccentColor(): String =
        preferences.getString("theme_accent_color", "theme_default") ?: "theme_default"

    override fun getRomCardStyle(): String =
        preferences.getString("rom_card_style", "glassmorphism") ?: "glassmorphism"

    override fun observeTheme(): Flow<Theme> = observePreference("theme") { getTheme() }

    override fun getSaturnCoreEngine(): SaturnCoreEngine {
        val raw = preferences.getString("saturn_core_engine", "unified")
        if (raw != "unified") {
            preferences.edit { putString("saturn_core_engine", "unified") }
        }
        return SaturnCoreEngine.UNIFIED
    }

    override fun setSaturnCoreEngine(engine: SaturnCoreEngine) {
        preferences.edit { putString("saturn_core_engine", "unified") }
    }

    override fun getSaturnRegion(): SaturnRegion =
        SaturnRegion.fromNativeId(preferences.getString("saturn_region", "0")?.toIntOrNull())

    override fun setSaturnRegion(region: SaturnRegion) {
        preferences.edit { putString("saturn_region", region.nativeId.toString()) }
    }

    override fun getSaturnCartridge(): SaturnCartridge =
        SaturnCartridge.fromNativeId(preferences.getString("saturn_cartridge", "0")?.toIntOrNull())

    override fun setSaturnCartridge(cartridge: SaturnCartridge) {
        preferences.edit { putString("saturn_cartridge", cartridge.nativeId.toString()) }
    }

    override fun getSaturnPadTypeP1(): SaturnPadType =
        SaturnPadType.fromNativeId(preferences.getString("saturn_pad_type_p1", "0")?.toIntOrNull())

    override fun setSaturnPadTypeP1(padType: SaturnPadType) {
        preferences.edit { putString("saturn_pad_type_p1", padType.nativeId.toString()) }
    }

    override fun getSaturnPadTypeP2(): SaturnPadType =
        SaturnPadType.fromNativeId(preferences.getString("saturn_pad_type_p2", "0")?.toIntOrNull())

    override fun setSaturnPadTypeP2(padType: SaturnPadType) {
        preferences.edit { putString("saturn_pad_type_p2", padType.nativeId.toString()) }
    }

    override fun isHleBiosFallbackEnabled(): Boolean =
        preferences.getBoolean("saturn_hle_bios_fallback", true)

    override fun setHleBiosFallbackEnabled(enabled: Boolean) {
        preferences.edit { putBoolean("saturn_hle_bios_fallback", enabled) }
    }

    override fun isSh2CacheEnabled(): Boolean =
        preferences.getBoolean("saturn_sh2_cache", false)

    override fun isThreadedVdpEnabled(): Boolean =
        preferences.getBoolean("saturn_threaded_vdp", true)

    override fun showBootScreen(): Boolean =
        preferences.getBoolean("show_boot_screen", false)

    override fun getBiosDirectory(): Uri? =
        preferences.getString("saturn_bios_dir", null)?.takeIf { it.isNotBlank() }?.toUri()

    override fun setBiosDirectory(directoryUri: Uri) {
        preferences.edit { putString("saturn_bios_dir", directoryUri.toString()) }
    }

    override fun clearBiosDirectory() {
        preferences.edit { remove("saturn_bios_dir") }
    }

    override fun getFastForwardSpeedMultiplier(): Float {
        return preferences.getString("fast_forward_speed_multiplier", "-1.0")?.toFloatOrNull() ?: -1f
    }

    override fun setFastForwardSpeedMultiplier(multiplier: Float) {
        preferences.edit().putString("fast_forward_speed_multiplier", multiplier.toString()).apply()
    }

    override fun getRewindSpeedMultiplier(): Float {
        val raw = runCatching { preferences.getString(PREF_REWIND_SPEED_MULTIPLIER, null)?.toFloatOrNull() }.getOrNull()
            ?: runCatching { preferences.getFloat(PREF_REWIND_SPEED_MULTIPLIER, 1.0f) }.getOrNull()
            ?: 1.0f
        return raw.coerceIn(0.5f, 4.0f)
    }

    override fun setRewindSpeedMultiplier(multiplier: Float) {
        preferences.edit().putString(PREF_REWIND_SPEED_MULTIPLIER, multiplier.coerceIn(0.5f, 4.0f).toString()).apply()
    }

    override fun getFrameLimitSpeedMultiplier(): Float = 1f

    override fun isMuteOnFastForwardEnabled(): Boolean =
        readBooleanWithFallback("audio_mute_on_fast_forward", "mute_on_fast_forward", false)

    override fun isRewindEnabled(): Boolean =
        preferences.getBoolean("enable_rewind", false)

    override fun getRewindPeriodSeconds(): Int =
        preferences.getInt("rewind_period", 5).coerceIn(1, 60)

    override fun getRewindWindowSeconds(): Int {
        val raw = preferences.getInt("rewind_window", 60)
        return (if (raw in 1..9) raw * 10 else raw).coerceIn(10, 300)
    }

    override fun isSustainedPerformanceModeEnabled(): Boolean =
        readBooleanWithFallback("enable_sustained_performance", "sustained_performance_mode", false)

    override fun getSlowMotionSpeed(): Float =
        preferences.getFloatCompat("slow_motion_speed", 0.5f).coerceIn(0.1f, 0.9f)

    override fun setSlowMotionSpeed(speed: Float) {
        preferences.edit { putFloat("slow_motion_speed", speed.coerceIn(0.1f, 0.9f)) }
    }

    override fun isAppLogFileEnabled(): Boolean =
        preferences.getBoolean("app_log_file_enabled", false)

    override fun observeAppLogFileEnabled(): Flow<Boolean> =
        observePreference("app_log_file_enabled") { isAppLogFileEnabled() }

    override fun isTouchScreenSystemGestureExclusionEnabled(): Boolean =
        preferences.getBoolean("touch_gesture_exclusion", true)

    override fun observeTouchScreenSystemGestureExclusionEnabled(): Flow<Boolean> =
        observePreference("touch_gesture_exclusion") { isTouchScreenSystemGestureExclusionEnabled() }

    override fun shouldIgnoreDisplayCutoutInLayouts(): Boolean =
        preferences.getBoolean("ignore_display_cutout", false)

    override fun getRomSearchDirectories(): Array<Uri> {
        val raw = preferences.getStringSet("rom_search_dirs", emptySet()) ?: emptySet()
        return raw.mapNotNull { runCatching { it.toUri() }.getOrNull() }.toTypedArray()
    }

    override fun addRomSearchDirectory(directoryUri: Uri) {
        val existing = preferences.getStringSet("rom_search_dirs", emptySet())?.toMutableSet() ?: mutableSetOf()
        existing.add(directoryUri.toString())
        preferences.edit { putStringSet("rom_search_dirs", existing) }
    }

    override fun clearRomSearchDirectories() {
        preferences.edit { remove("rom_search_dirs") }
    }

    override fun observeRomSearchDirectories(): Flow<Array<Uri>> =
        observePreference("rom_search_dirs") { getRomSearchDirectories() }

    override fun getRomIconFiltering(): RomIconFiltering =
        getEnumPreference("rom_icon_filtering", RomIconFiltering.LINEAR)

    override fun observeRomIconFiltering(): Flow<RomIconFiltering> =
        observePreference("rom_icon_filtering") { getRomIconFiltering() }

    override fun getRomCacheMaxSize(): SizeUnit = SizeUnit.MB(512)

    override fun getRomViewMode(): RomViewMode =
        getEnumPreference("rom_view_mode", RomViewMode.LIST)

    override fun setRomViewMode(viewMode: RomViewMode) {
        preferences.edit { putString("rom_view_mode", viewMode.name.lowercase()) }
    }

    override fun observeRomViewMode(): Flow<RomViewMode> =
        observePreference("rom_view_mode") { getRomViewMode() }

    override fun getRomSortingMode(): SortingMode =
        getEnumPreference("rom_sorting_mode", SortingMode.ALPHABETICALLY)

    override fun setRomSortingMode(sortingMode: SortingMode) {
        preferences.edit { putString("rom_sorting_mode", sortingMode.name.lowercase()) }
    }

    override fun getRomSortingOrder(): SortingOrder =
        getEnumPreference("rom_sorting_order", SortingOrder.ASCENDING)

    override fun setRomSortingOrder(sortingOrder: SortingOrder) {
        preferences.edit { putString("rom_sorting_order", sortingOrder.name.lowercase()) }
    }

    override fun isBoxArtEnabled(): Boolean =
        preferences.getBoolean("rom_libretro_covers_enabled", true)

    override fun observeBoxArtEnabled(): Flow<Boolean> =
        observePreference("rom_libretro_covers_enabled") { isBoxArtEnabled() }

    override fun isRaCoverEnabled(): Boolean =
        preferences.getBoolean("rom_ra_covers_enabled", true)

    override fun observeRaCoverEnabled(): Flow<Boolean> =
        observePreference("rom_ra_covers_enabled") { isRaCoverEnabled() }

    override fun isRaBadgesEnabled(): Boolean =
        preferences.getBoolean("rom_ra_badges_enabled", true)

    override fun observeRaBadgesEnabled(): Flow<Boolean> =
        observePreference("rom_ra_badges_enabled") { isRaBadgesEnabled() }

    override fun isSgwDirectPlayEnabled(): Boolean =
        preferences.getBoolean("sgw_direct_play_enabled", false)

    override fun setSgwDirectPlayEnabled(enabled: Boolean) {
        preferences.edit { putBoolean("sgw_direct_play_enabled", enabled) }
    }

    override fun observeSgwDirectPlayEnabled(): Flow<Boolean> =
        observePreference("sgw_direct_play_enabled") { isSgwDirectPlayEnabled() }

    override fun getCurrentVideoRenderer(): VideoRenderer {
        val defaultRenderer = if (runCatching { NativeSaturnCore.nativeVkProbeSupport() }.getOrDefault(true)) {
            "vulkan"
        } else {
            "opengl"
        }
        val raw = preferences.getString("video_renderer", defaultRenderer) ?: defaultRenderer
        return runCatching { enumValueOfIgnoreCase<VideoRenderer>(raw) }.getOrDefault(VideoRenderer.VULKAN)
    }

    override fun getEffectiveVideoRenderer(romConfig: RomConfig): VideoRenderer =
        romConfig.videoRenderer ?: getCurrentVideoRenderer()

    override fun setCurrentVideoRenderer(renderer: VideoRenderer) {
        preferences.edit { putString("video_renderer", renderer.name.lowercase()) }
    }

    override fun getVideoRenderer(): Flow<VideoRenderer> =
        observePreference("video_renderer") { getCurrentVideoRenderer() }

    override fun getVideoInternalResolutionScaling(): Flow<Int> =
        observePreference("video_internal_resolution") { getCurrentInternalResolutionScaling() }

    override fun getCurrentInternalResolutionScaling(): Int =
        (preferences.getString("video_internal_resolution", "1")?.toIntOrNull() ?: 1).coerceIn(1, 16)

    override fun getCurrentVideoFiltering(): VideoFiltering =
        getEnumPreference("video_filtering", VideoFiltering.LINEAR)

    override fun getEffectiveVideoFiltering(romConfig: RomConfig): VideoFiltering =
        romConfig.videoFiltering ?: getCurrentVideoFiltering()

    override fun getVideoFiltering(): Flow<VideoFiltering> =
        observePreference("video_filtering") { getCurrentVideoFiltering() }

    override fun isDeinterlaceEnabled(): Boolean =
        preferences.getBoolean("saturn_deinterlace", true)

    override fun isTransparentMeshEnabled(): Boolean =
        preferences.getBoolean("saturn_transparent_mesh", true)

    override fun isWidescreen169Enabled(): Boolean =
        preferences.getBoolean("saturn_widescreen_16_9", false)

    override fun getSaturnAspectRatio(): SaturnAspectRatio =
        SaturnAspectRatio.fromPreference(preferences.getString("saturn_aspect_ratio", "4_3"))

    override fun setSaturnAspectRatio(aspectRatio: SaturnAspectRatio) {
        preferences.edit { putString("saturn_aspect_ratio", aspectRatio.prefValue) }
    }

    override fun getOverscanCrop(): Int =
        preferences.getInt("saturn_overscan_crop", 0).coerceIn(0, 40)

    override fun setOverscanCrop(lines: Int) {
        preferences.edit { putInt("saturn_overscan_crop", lines.coerceIn(0, 40)) }
    }

    override fun getScreenZoomPercent(): Int =
        preferences.getInt("video_screen_zoom_percent", 100).coerceIn(50, 150)

    override fun setScreenZoomPercent(percent: Int) {
        preferences.edit { putInt("video_screen_zoom_percent", percent.coerceIn(50, 150)) }
    }

    override fun getScreenWidthPercent(): Int =
        preferences.getInt("video_screen_width_percent", 100).coerceIn(70, 130)

    override fun setScreenWidthPercent(percent: Int) {
        preferences.edit { putInt("video_screen_width_percent", percent.coerceIn(70, 130)) }
    }

    override fun getScreenHeightPercent(): Int =
        preferences.getInt("video_screen_height_percent", 100).coerceIn(70, 130)

    override fun setScreenHeightPercent(percent: Int) {
        preferences.edit { putInt("video_screen_height_percent", percent.coerceIn(70, 130)) }
    }

    override fun getScreenOffsetXPercent(): Int =
        preferences.getInt("video_screen_offset_x_percent", 0).coerceIn(-25, 25)

    override fun setScreenOffsetXPercent(percent: Int) {
        preferences.edit { putInt("video_screen_offset_x_percent", percent.coerceIn(-25, 25)) }
    }

    override fun getScreenOffsetYPercent(): Int =
        preferences.getInt("video_screen_offset_y_percent", 0).coerceIn(-25, 25)

    override fun setScreenOffsetYPercent(percent: Int) {
        preferences.edit { putInt("video_screen_offset_y_percent", percent.coerceIn(-25, 25)) }
    }

    override fun isFillFullscreenEnabled(): Boolean =
        preferences.getBoolean("video_fill_fullscreen", false)

    override fun setFillFullscreenEnabled(enabled: Boolean) {
        preferences.edit { putBoolean("video_fill_fullscreen", enabled) }
    }

    override fun getSaturnShaderPreset(): String? =
        preferences.getString("saturn_shader_preset", "")?.takeIf { it.isNotBlank() }

    override fun setSaturnShaderPreset(preset: String?) {
        preferences.edit { putString("saturn_shader_preset", preset.orEmpty()) }
    }

    override fun getFsrMode(): Int =
        (preferences.getString("video_fsr_mode", "0")?.toIntOrNull() ?: 0).coerceIn(0, 2)

    override fun setFsrMode(mode: Int) {
        preferences.edit { putString("video_fsr_mode", mode.coerceIn(0, 2).toString()) }
    }

    override fun getFsrQualityMode(): SaturnFsrQuality =
        SaturnFsrQuality.fromPreference(preferences.getString("video_fsr_quality_mode", "1"))

    override fun setFsrQualityMode(quality: SaturnFsrQuality) {
        preferences.edit { putString("video_fsr_quality_mode", quality.prefValue) }
    }

    override fun getFsrSharpness(): Int =
        preferences.getInt("video_fsr_sharpness", 30).coerceIn(0, 100)

    override fun setFsrSharpness(percent: Int) {
        preferences.edit { putInt("video_fsr_sharpness", percent.coerceIn(0, 100)) }
    }

    override fun isFrameGenEnabled(): Boolean =
        preferences.getBoolean("video_frame_gen", false)

    override fun setFrameGenEnabled(enabled: Boolean) {
        preferences.edit { putBoolean("video_frame_gen", enabled) }
    }

    override fun getDepth3dMode(): SaturnDepth3dMode =
        SaturnDepth3dMode.fromNativeId(preferences.getString("video_depth_3d_mode", "0")?.toIntOrNull())

    override fun setDepth3dMode(mode: SaturnDepth3dMode) {
        preferences.edit { putString("video_depth_3d_mode", mode.nativeId.toString()) }
    }

    override fun getDepth3dStrength(): Int =
        preferences.getInt("video_depth_3d_strength", 35).coerceIn(0, 100)

    override fun setDepth3dStrength(strength: Int) {
        preferences.edit { putInt("video_depth_3d_strength", strength.coerceIn(0, 100)) }
    }

    override fun getDepth3dConvergence(): Float {
        val raw = preferences.getInt("video_depth_3d_convergence", 50).coerceIn(0, 100)
        return (raw - 50) / 100f
    }

    override fun getDepth3dGyroSensitivity(): Float {
        val raw = preferences.getInt("video_depth_3d_gyro_sensitivity", 100).coerceIn(50, 250)
        return raw / 100f
    }

    override fun isDepth3dInvertGyroEnabled(): Boolean =
        preferences.getBoolean("video_depth_3d_invert_gyro", false)

    override fun isStormCompilerEnabled(): Boolean =
        preferences.getBoolean("enable_storm_compiler", true)

    override fun getPerformanceMode(): Int = when (preferences.getString("performance_mode", "balanced")?.lowercase()) {
        "lite", "battery" -> com.stormsaturn.emulator.core.NativeSaturnCore.OPT_LITE
        "balanced" -> com.stormsaturn.emulator.core.NativeSaturnCore.OPT_BALANCED
        "performance" -> com.stormsaturn.emulator.core.NativeSaturnCore.OPT_PERFORMANCE
        "accuracy", "high_accuracy", "auto" -> com.stormsaturn.emulator.core.NativeSaturnCore.OPT_HIGH_ACCURACY
        else -> com.stormsaturn.emulator.core.NativeSaturnCore.OPT_BALANCED
    }

    override fun getSh2OverclockPct(): Int =
        (preferences.getString("saturn_sh2_overclock", "100")?.toIntOrNull() ?: 100).coerceIn(50, 200)

    override fun getSaturnFrameSkip(): Int =
        (preferences.getString("saturn_frame_skip", "0")?.toIntOrNull() ?: 0).coerceIn(0, 3)

    override fun isAdrenoTurboEnabled(): Boolean =
        preferences.getBoolean("video_vulkan_adreno_turbo", false)

    override fun setAdrenoTurboEnabled(enabled: Boolean) {
        preferences.edit { putBoolean("video_vulkan_adreno_turbo", enabled) }
    }

    override fun getSelectedSkinTheme(): String =
        preferences.getString("console_skin_theme", "aurora_auto_theme") ?: "aurora_auto_theme"

    override fun setSelectedSkinTheme(themeKey: String) {
        preferences.edit { putString("console_skin_theme", themeKey) }
    }

    override fun getSkinBrightness(): Int =
        preferences.getInt("console_skin_brightness", 85).coerceIn(30, 100)

    override fun setSkinBrightness(percent: Int) {
        preferences.edit { putInt("console_skin_brightness", percent.coerceIn(30, 100)) }
    }

    override fun isAutoSkinBezelOrientationEnabled(): Boolean =
        preferences.getBoolean("auto_skin_bezel_orientation", false)

    override fun setAutoSkinBezelOrientationEnabled(enabled: Boolean) {
        setAutoSkinBezelOrientation(enabled)
    }

    fun setAutoSkinBezelOrientation(enabled: Boolean) {
        preferences.edit {
            putBoolean("auto_skin_bezel_orientation", enabled)
            if (!enabled) {
                val skinEnabledOff = false
                val bezelEnabledOff = false
                putBoolean("console_skin_enabled", skinEnabledOff)
                putBoolean("video_console_skin_enabled", skinEnabledOff)
                putBoolean(com.stormsaturn.emulator.data.BezelRepository.PREF_IMAGE_BEZEL_ENABLED, bezelEnabledOff)
                putBoolean("video_bezel_enabled", bezelEnabledOff)
            } else {
                putBoolean("console_skin_enabled", true)
                putBoolean("video_console_skin_enabled", true)
                putBoolean(com.stormsaturn.emulator.data.BezelRepository.PREF_IMAGE_BEZEL_ENABLED, true)
                putBoolean("video_bezel_enabled", true)
                val curBezel = preferences.getString(com.stormsaturn.emulator.data.BezelRepository.PREF_IMAGE_BEZEL_ID, null)
                    ?.trim()
                    .orEmpty()
                if (curBezel.isEmpty() || curBezel.equals(com.stormsaturn.emulator.data.BezelRepository.BEZEL_ID_NONE, ignoreCase = true)) {
                    putString(com.stormsaturn.emulator.data.BezelRepository.PREF_IMAGE_BEZEL_ID, "hardware_art")
                }
                val curSkin = preferences.getString("console_skin_theme", null)?.trim().orEmpty()
                if (curSkin.isEmpty() || curSkin.equals("none", ignoreCase = true)) {
                    putString("console_skin_theme", "aurora_auto_theme")
                }
            }
        }
    }

    override fun getFpsCounterPosition(): FpsCounterPosition =
        getEnumPreference("fps_counter_position", FpsCounterPosition.HIDDEN)

    override fun getVulkanDriverConfiguration(nativeLibraryDir: String): VulkanDriverConfiguration {
        val mode = getVulkanDriverMode()
        val selectedId = getSelectedVulkanDriverId()
        val driver = getInstalledVulkanDrivers().firstOrNull { it.id == selectedId }
        val tmpDir = File(context.cacheDir, "adrenotools/tmp").apply { mkdirs() }.absolutePath
        return if (mode == VulkanDriverMode.CUSTOM && driver != null && File(driver.driverDir).isDirectory) {
            val driverDirWithSlash = if (driver.driverDir.endsWith(File.separator)) {
                driver.driverDir
            } else {
                driver.driverDir + File.separator
            }
            VulkanDriverConfiguration(
                mode = VulkanDriverMode.CUSTOM,
                tmpLibDir = tmpDir,
                hookLibDir = nativeLibraryDir,
                customDriverDir = driverDirWithSlash,
                customDriverName = driver.driverName,
                customDriverDisplayName = driver.displayName,
            )
        } else {
            VulkanDriverConfiguration(
                mode = VulkanDriverMode.SYSTEM,
                tmpLibDir = tmpDir,
                hookLibDir = nativeLibraryDir,
                customDriverDir = null,
                customDriverName = null,
                customDriverDisplayName = null,
            )
        }
    }

    override fun getVulkanDriverConfigurationForRom(
        nativeLibraryDir: String,
        customDriverName: String?,
    ): VulkanDriverConfiguration {
        val defaultConfiguration = getVulkanDriverConfiguration(nativeLibraryDir)
        if (customDriverName == null) {
            return defaultConfiguration
        }
        val tmpDir = File(context.cacheDir, "adrenotools/tmp").apply { mkdirs() }.absolutePath
        if (customDriverName == "__SYSTEM__") {
            return VulkanDriverConfiguration(
                mode = VulkanDriverMode.SYSTEM,
                tmpLibDir = tmpDir,
                hookLibDir = nativeLibraryDir,
                customDriverDir = null,
                customDriverName = null,
                customDriverDisplayName = null,
            )
        }
        val installedDrivers = getInstalledVulkanDrivers()
        val matchingDriver = installedDrivers.firstOrNull {
            it.id == customDriverName || it.displayName == customDriverName || it.driverName == customDriverName
        }
        if (matchingDriver != null && AdrenoVulkanDriverSupport.isSupported(context)) {
            val resolvedDriver = if (File(matchingDriver.driverDir, matchingDriver.driverName).isFile) {
                matchingDriver
            } else {
                File(context.filesDir, "adreno-drivers")
                    .walkTopDown()
                    .firstOrNull { it.isFile && it.name == matchingDriver.driverName }
                    ?.let { matchingDriver.copy(driverDir = it.parentFile?.absolutePath ?: matchingDriver.driverDir) }
                    ?: matchingDriver
            }
            val driverDirWithSlash = if (resolvedDriver.driverDir.endsWith(File.separator)) {
                resolvedDriver.driverDir
            } else {
                resolvedDriver.driverDir + File.separator
            }
            return VulkanDriverConfiguration(
                mode = VulkanDriverMode.CUSTOM,
                tmpLibDir = tmpDir,
                hookLibDir = nativeLibraryDir,
                customDriverDir = driverDirWithSlash,
                customDriverName = resolvedDriver.driverName,
                customDriverDisplayName = resolvedDriver.displayName,
            )
        }
        return defaultConfiguration
    }

    override fun getVulkanDriverMode(): VulkanDriverMode =
        if (preferences.getString("vulkan_driver_mode", "system") == "custom") VulkanDriverMode.CUSTOM else VulkanDriverMode.SYSTEM

    override fun setVulkanDriverMode(mode: VulkanDriverMode) {
        preferences.edit(commit = true) { putString("vulkan_driver_mode", if (mode == VulkanDriverMode.CUSTOM) "custom" else "system") }
    }

    override fun getInstalledVulkanDrivers(): List<VulkanDriverInfo> =
        readAndRepairInstalledDrivers(preferences)

    override fun getSelectedVulkanDriverId(): String? =
        preferences.getString("selected_vulkan_driver_id", null)?.takeIf { it.isNotBlank() }

    override fun setSelectedVulkanDriver(id: String) {
        preferences.edit(commit = true) {
            putString("selected_vulkan_driver_id", id)
            putString("vulkan_driver_mode", "custom")
        }
    }

    override fun getCustomVulkanDriverDisplayName(): String? {
        val id = getSelectedVulkanDriverId() ?: return null
        val drv = getInstalledVulkanDrivers().firstOrNull { it.id == id } ?: return null
        val ver = drv.driverVersion?.trim()?.removePrefix("v")?.removePrefix("V")?.takeIf { it.isNotBlank() && !it.equals("unknown", ignoreCase = true) }
        val withVer = if (ver != null && !drv.displayName.contains(ver, ignoreCase = true)) "${drv.displayName} ($ver)" else drv.displayName
        val author = drv.author?.trim()?.takeIf { it.isNotBlank() }
        return if (author != null && !withVer.contains(author, ignoreCase = true)) "$withVer - $author" else withVer
    }

    override fun setCustomVulkanDriver(
        id: String,
        driverDir: String,
        driverName: String,
        displayName: String,
        author: String?,
        vendor: String?,
        driverVersion: String?,
        description: String?,
        minApi: Int?,
        sourceRepo: String?,
        assetFileName: String?,
        installedAtEpochMs: Long,
    ) {
        writeCustomDriverEntry(
            preferences = preferences,
            info = VulkanDriverInfo(
                id = id,
                displayName = displayName,
                driverDir = driverDir,
                driverName = driverName,
                author = author,
                vendor = vendor,
                driverVersion = driverVersion,
                description = description,
                minApi = minApi,
                sourceRepo = sourceRepo,
                assetFileName = assetFileName,
                installedAtEpochMs = installedAtEpochMs,
            ),
        )
    }

    override fun removeCustomVulkanDriver(id: String) {
        removeCustomDriverEntry(preferences, id)
    }

    override fun clearCustomVulkanDrivers() {
        preferences.edit(commit = true) {
            remove("installed_vulkan_drivers_json")
            remove("selected_vulkan_driver_id")
            putString("vulkan_driver_mode", "system")
        }
    }

    override fun observeRetroArchShaderRootValid(): Flow<Boolean> =
        observePreference("retroarch_shader_root") { true }

    override fun observeRetroArchShaderPresetPath(): Flow<String?> =
        observePreference("saturn_shader_preset") { getSaturnShaderPreset() }

    override fun observeRetroArchShaderParametersText(): Flow<String?> =
        observePreference("retroarch_shader_params") { preferences.getString("retroarch_shader_params", null) }

    override fun observeRenderConfiguration(): Flow<RendererConfiguration> =
        observeRenderConfiguration(RomConfig.default())

    override fun observeRenderConfiguration(romConfig: RomConfig): Flow<RendererConfiguration> =
        observePreference("video_renderer", "video_internal_resolution", "video_filtering", "saturn_shader_preset") {
            RendererConfiguration(
                renderer = getEffectiveVideoRenderer(romConfig),
                videoFiltering = getEffectiveVideoFiltering(romConfig),
                threadedRendering = true,
                vulkanPipelineProfile = VulkanPipelineProfile.FASTPATH,
                internalResolutionScaling = romConfig.internalResolutionScaling ?: getCurrentInternalResolutionScaling(),
                retroArchShader = EmptyShaderConfig.copy(presetPath = romConfig.retroArchShaderPresetPath ?: getSaturnShaderPreset()),
            )
        }

    override fun isSoundEnabled(): Boolean = preferences.getBoolean("sound_enabled", true)
    override fun getAudioInterpolation(): AudioInterpolation = getEnumPreference("audio_interpolation", AudioInterpolation.LINEAR)
    override fun getAudioVolume(): Int = preferences.getInt("audio_volume", 100).coerceIn(0, 200)
    override fun getAudioLatency(): AudioLatency = getEnumPreference("audio_latency", AudioLatency.MEDIUM)
    override fun getAudioStereoPanorama(): Int =
        preferences.getString("audio_stereo_panorama", "0")?.toIntOrNull()?.coerceIn(0, 12) ?: 0

    override fun saveNextToRomFile(): Boolean =
        readBooleanWithFallback("save_next_to_rom_file", "use_rom_dir", false)
    override fun useSrmExtensionForSaveFiles(): Boolean = preferences.getBoolean("use_srm_extension", false)
    override fun isAutoSaveStateOnExitEnabled(): Boolean = preferences.getBoolean("auto_save_state_on_exit", false)
    override fun isAutoLoadStateOnLaunchEnabled(): Boolean = preferences.getBoolean("auto_load_state_on_launch", false)
    override fun getPeriodicAutoSaveIntervalMinutes(): Int =
        readStringWithFallback("periodic_auto_save_interval_minutes", "periodic_autosave_minutes", "0").toIntOrNull() ?: 0
    override fun getActiveQuickSlot(): Int = preferences.getInt("active_quick_slot", 1).coerceIn(1, 11)
    override fun setActiveQuickSlot(slot: Int) {
        preferences.edit { putInt("active_quick_slot", slot.coerceIn(1, 11)) }
    }

    override fun getSaveFileDirectory(): Uri? =
        (readPreferenceUriString("save_file_dir") ?: readPreferenceUriString("sram_dir"))?.toUri()

    override fun getSaveFileDirectory(rom: Rom): Uri {
        getSaveFileDirectory()?.let { return it }
        val savesDir = File(StormSaturnApplication.resolveSaturnRootDir(context), "saves").apply { mkdirs() }
        return Uri.fromFile(savesDir)
    }

    override fun getSaveStateLocation(rom: Rom): SaveStateLocation =
        getEnumPreference("save_state_location", SaveStateLocation.SAVE_DIR)

    override fun getSaveStateCustomDirectory(): Uri? =
        readPreferenceUriString("save_state_custom_dir")?.toUri()

    override fun getSaveStateDirectory(rom: Rom): Uri? {
        val dir = File(StormSaturnApplication.resolveSaturnRootDir(context), "quicksaves").apply { mkdirs() }
        return Uri.fromFile(dir)
    }

    @OptIn(ExperimentalSerializationApi::class)
    private fun loadControllerConfiguration(fileName: String): ControllerConfiguration {
        val file = File(File(StormSaturnApplication.resolveSaturnRootDir(context), "settings"), fileName)
        if (file.isFile) {
            runCatching {
                file.inputStream().use { stream ->
                    return json.decodeFromStream<ControllerConfigurationDto>(stream).toControllerConfiguration()
                }
            }
        }
        return controllerConfigurationFactory.buildDefaultControllerConfiguration()
    }

    override fun getControllerConfiguration(): ControllerConfiguration = controllerConfigurationState.value
    override fun observeControllerConfiguration(): StateFlow<ControllerConfiguration> = controllerConfigurationState.asStateFlow()

    @OptIn(ExperimentalSerializationApi::class)
    override fun setControllerConfiguration(controllerConfiguration: ControllerConfiguration) {
        controllerConfigurationState.value = controllerConfiguration
        runCatching {
            val dir = File(StormSaturnApplication.resolveSaturnRootDir(context), "settings").apply { mkdirs() }
            File(dir, CONTROLLER_CONFIG_FILE).outputStream().use { stream ->
                json.encodeToStream(ControllerConfigurationDto.fromControllerConfiguration(controllerConfiguration), stream)
            }
        }
    }

    override fun getControllerConfigurationP2(): ControllerConfiguration = controllerConfigurationP2State.value
    override fun observeControllerConfigurationP2(): StateFlow<ControllerConfiguration> = controllerConfigurationP2State.asStateFlow()

    @OptIn(ExperimentalSerializationApi::class)
    override fun setControllerConfigurationP2(controllerConfiguration: ControllerConfiguration) {
        controllerConfigurationP2State.value = controllerConfiguration
        runCatching {
            val dir = File(StormSaturnApplication.resolveSaturnRootDir(context), "settings").apply { mkdirs() }
            File(dir, CONTROLLER_CONFIG_P2_FILE).outputStream().use { stream ->
                json.encodeToStream(ControllerConfigurationDto.fromControllerConfiguration(controllerConfiguration), stream)
            }
        }
    }

    override fun isPlayerPortsSwapped(): Boolean =
        preferences.getBoolean(PREF_PLAYER_PORTS_SWAPPED, false)

    override fun setPlayerPortsSwapped(swapped: Boolean) {
        preferences.edit().putBoolean(PREF_PLAYER_PORTS_SWAPPED, swapped).apply()
    }

    override fun swapPlayerConfigurations() {
        val curP1 = controllerConfigurationState.value.copy()
        val curP2 = controllerConfigurationP2State.value.copy()
        setControllerConfiguration(curP2)
        setControllerConfigurationP2(curP1)
        setPlayerPortsSwapped(!isPlayerPortsSwapped())
    }

    override fun getSelectedLayoutId(): UUID {
        val defaultId = com.stormsaturn.emulator.domain.model.layout.LayoutConfiguration.DEFAULT_ID
        val raw = preferences.getString("selected_layout_id", null)
        val parsed = runCatching { UUID.fromString(raw) }.getOrElse { defaultId }
        return if (parsed == com.stormsaturn.emulator.domain.model.layout.LayoutConfiguration.EVEN_LANDSCAPE_ID) {
            defaultId
        } else {
            parsed
        }
    }

    override fun setSelectedLayoutId(layoutId: UUID) {
        preferences.edit { putString("selected_layout_id", layoutId.toString()) }
    }

    override fun observeSelectedLayoutId(): Flow<UUID> =
        observePreference("selected_layout_id") { getSelectedLayoutId() }

    override fun getSoftInputBehaviour(): Flow<SoftInputBehaviour> =
        observePreference("soft_input_behaviour") { getEnumPreference("soft_input_behaviour", SoftInputBehaviour.ALWAYS_VISIBLE) }

    override fun isTouchHapticFeedbackEnabled(): Flow<Boolean> =
        observePreference("input_touch_haptic_feedback_enabled", "input_touch_haptic_feedback") {
            readBooleanWithFallback("input_touch_haptic_feedback_enabled", "input_touch_haptic_feedback", true)
        }

    override fun getTouchHapticFeedbackStrength(): Int =
        readIntWithFallback("input_touch_haptic_feedback_strength", "touch_haptic_strength", 40).coerceIn(1, 100)

    override fun getSoftInputOpacity(): Flow<Int> =
        observePreference("soft_input_opacity", "input_opacity") {
            val raw = when {
                preferences.contains("input_opacity") -> preferences.getInt("input_opacity", 75)
                preferences.contains("soft_input_opacity") -> preferences.getInt("soft_input_opacity", 75)
                else -> 75
            }
            raw.coerceIn(15, 100)
        }

    override fun getConsoleModel(): String =
        preferences.getString("saturn_console_model", "auto") ?: "auto"

    fun setConsoleModel(model: String) {
        preferences.edit { putString("saturn_console_model", model) }
    }

    override fun getStormCompilerMode(): String = when (
        val raw = preferences.getString("storm_compiler_mode", "auto")?.trim()?.lowercase() ?: "auto"
    ) {
        "0", "compatibility", "safe" -> "compatibility"
        "1", "balanced" -> "balanced"
        "2", "performance", "turbo" -> "performance"
        "3", "ultra", "extreme" -> "ultra"
        "auto" -> "auto"
        else -> raw
    }

    fun setStormCompilerMode(mode: String) {
        preferences.edit { putString("storm_compiler_mode", mode) }
    }

    override fun getStormJitCacheMb(): Int =
        preferences.getInt("storm_jit_cache_mb", 64).coerceIn(16, 512)

    fun setStormJitCacheMb(mb: Int) {
        preferences.edit { putInt("storm_jit_cache_mb", mb.coerceIn(16, 512)) }
    }

    fun setThreadedVdpEnabled(enabled: Boolean) {
        preferences.edit { putBoolean("saturn_threaded_vdp", enabled) }
    }

    override fun isThreadedScspEnabled(): Boolean =
        preferences.getBoolean("saturn_threaded_scsp", true)

    fun setThreadedScspEnabled(enabled: Boolean) {
        preferences.edit { putBoolean("saturn_threaded_scsp", enabled) }
    }

    override fun isRbgComputeEnabled(): Boolean =
        preferences.getBoolean("saturn_rbg_compute", true)

    fun setRbgComputeEnabled(enabled: Boolean) {
        preferences.edit { putBoolean("saturn_rbg_compute", enabled) }
    }

    override fun isFastCdEnabled(): Boolean =
        preferences.getBoolean("saturn_fast_cd", false)

    fun setFastCdEnabled(enabled: Boolean) {
        preferences.edit { putBoolean("saturn_fast_cd", enabled) }
    }

    override fun getExecProfile(): String =
        preferences.getString("saturn_exec_profile", "auto") ?: "auto"

    fun setExecProfile(profile: String) {
        preferences.edit { putString("saturn_exec_profile", profile) }
    }

    fun shouldHideSkinInFullscreen(): Boolean =
        preferences.getBoolean("hide_skin_in_fullscreen", false)

    fun setHideSkinInFullscreen(hide: Boolean) {
        preferences.edit { putBoolean("hide_skin_in_fullscreen", hide) }
    }

    override fun isSaturn3dAnalogOverlayEnabled(): Boolean =
        preferences.getBoolean("saturn_3d_analog_overlay", false)

    override fun setSaturn3dAnalogOverlayEnabled(enabled: Boolean) {
        preferences.edit { putBoolean("saturn_3d_analog_overlay", enabled) }
    }

    override fun isRightStickEnabled(): Boolean =
        preferences.getBoolean("input_right_stick_enabled", false)

    override fun setRightStickEnabled(enabled: Boolean) {
        preferences.edit { putBoolean("input_right_stick_enabled", enabled) }
    }

    override fun getRightStickMapping(): RightStickMapping =
        RightStickMapping.fromPreference(preferences.getString("input_right_stick_mapping", "analog_3d"))

    override fun isTurboMacrosEnabled(): Boolean =
        readBooleanWithFallback("input_turbo_macros_enabled", "turbo_macros_enabled", true)
    override fun isTranslatorFloatingButtonEnabled(): Boolean =
        preferences.getBoolean("translator_show_floating_button", false)

    override fun setTranslatorFloatingButtonEnabled(enabled: Boolean) {
        preferences.edit { putBoolean("translator_show_floating_button", enabled) }
    }

    override fun isExtendedPauseMenuEnabled(): Boolean =
        readBooleanWithFallback("extended_pause_menu_enabled", "extended_pause_menu", false)
    override fun setExtendedPauseMenuEnabled(enabled: Boolean) {
        preferences.edit {
            putBoolean("extended_pause_menu_enabled", enabled)
            remove("extended_pause_menu")
        }
    }

    override fun isRetroAchievementsRichPresenceEnabled(): Boolean =
        readBooleanWithFallback("ra_rich_presence", "ra_rich_presence_enabled", true)
    override fun isRetroAchievementsEnabled(): Boolean = preferences.getBoolean("ra_enabled", true)
    override fun observeRetroAchievementsEnabled(): Flow<Boolean> = observePreference("ra_enabled") { isRetroAchievementsEnabled() }
    override fun isRetroAchievementsHardcoreEnabled(): Boolean = preferences.getBoolean("ra_hardcore_enabled", false)
    override fun setRetroAchievementsHardcoreEnabled(enabled: Boolean) {
        preferences.edit { putBoolean("ra_hardcore_enabled", enabled) }
    }

    override fun isRetroAchievementsOfflineSoftcoreEnabled(): Boolean = preferences.getBoolean("ra_offline_softcore_enabled", true)
    override fun getRetroAchievementsOfflineBackend(): RetroAchievementsOfflineBackend =
        RetroAchievementsOfflineBackend.fromPreference(preferences.getString("ra_offline_backend", "built_in"))

    override fun observeRetroAchievementsOfflineBackend(): Flow<RetroAchievementsOfflineBackend> =
        observePreference("ra_offline_backend") { getRetroAchievementsOfflineBackend() }

    override fun areRetroAchievementsUnofficialAchievementsEnabled(): Boolean = preferences.getBoolean("ra_unofficial_enabled", false)
    override fun isRetroAchievementsEncoreModeEnabled(): Boolean = preferences.getBoolean("ra_encore_enabled", false)
    override fun isRaSpectatorModeEnabled(): Boolean = preferences.getBoolean("ra_spectator_mode", false)
    override fun observeRaSpectatorModeEnabled(): Flow<Boolean> = observePreference("ra_spectator_mode") { isRaSpectatorModeEnabled() }
    override fun areRetroAchievementsActiveChallengeIndicatorsEnabled(): Boolean =
        readBooleanWithFallback("ra_active_challenge_indicators", "ra_challenge_indicators", true)
    override fun areRetroAchievementsProgressIndicatorsEnabled(): Boolean = preferences.getBoolean("ra_progress_indicators", true)
    override fun areRetroAchievementsLeaderboardIndicatorsEnabled(): Boolean = preferences.getBoolean("ra_leaderboard_indicators", true)
    override fun getRetroAchievementsNotificationPosition(): String = preferences.getString("ra_notification_position", "top") ?: "top"
    override fun observeRetroAchievementsNotificationPosition(): Flow<String> = observePreference("ra_notification_position") { getRetroAchievementsNotificationPosition() }
    override fun getRetroAchievementsNotificationStyle(): String = preferences.getString("ra_notification_style", "storm") ?: "storm"
    override fun observeRetroAchievementsNotificationStyle(): Flow<String> = observePreference("ra_notification_style") { getRetroAchievementsNotificationStyle() }
    override fun getRetroAchievementsNotificationSound(): String = preferences.getString("ra_notification_sound", "default") ?: "default"
    override fun observeRetroAchievementsNotificationSound(): Flow<String> = observePreference("ra_notification_sound") { getRetroAchievementsNotificationSound() }

    override fun areCheatsEnabled(): Boolean =
        readBooleanWithFallback("cheats_enabled", "enable_cheats", true)
    override fun setCheatsEnabled(enabled: Boolean) {
        preferences.edit {
            putBoolean("cheats_enabled", enabled)
            remove("enable_cheats")
        }
    }
}
