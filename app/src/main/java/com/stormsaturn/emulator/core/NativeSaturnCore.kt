package com.stormsaturn.emulator.core

import android.view.Surface

/**
 * Unified JNI bridge to libstormsaturn.so (C++20 Multi-Core Libretro Saturn Host +
 * Vulkan/GLES3/librashader/3D-Depth + Adrenotools + Oboe + rcheevos 12.5.0 + libchdr + Zstd Rewind).
 */
object NativeSaturnCore {

    @Volatile
    private var loaded = false

    @Synchronized
    fun ensureLoaded(): Boolean {
        if (loaded) return true
        return try {
            System.loadLibrary("stormsaturn")
            loaded = true
            true
        } catch (t: Throwable) {
            false
        }
    }

    // Core IDs matching storm_saturn_core.h
    const val CORE_EMIR = 0
    const val CORE_BEETLE = 1
    const val CORE_YABASANSHIRO = 2
    const val CORE_KRONOS = 3
    const val CORE_YABAUSE = 4
    const val CORE_YMIR_STANDALONE = 5
    const val CORE_UNIFIED = 6
    const val CORE_AUTO = 6

    // Saturn Console Models matching storm_saturn_core.h
    const val CONSOLE_SEGA_SATURN = 0
    const val CONSOLE_SEGA_STV = 2

    // Unified Execution Profiles matching storm_saturn_core.h
    const val EXEC_AUTO_HYBRID = 0
    const val EXEC_PERFORMANCE_HW = 1
    const val EXEC_ACCURACY_SW_JIT = 2
    const val EXEC_STORM_THREADED = 3
    const val EXEC_YMIR_THREADED = EXEC_STORM_THREADED

    // STORM Compiler Modes matching storm_saturn_core.h
    const val COMPILER_COMPATIBILITY = 0
    const val COMPILER_BALANCED = 1
    const val COMPILER_PERFORMANCE = 2
    const val COMPILER_ULTRA = 3
    const val COMPILER_AUTO = 4
    const val COMPILER_SAFE_INTERPRETER = COMPILER_COMPATIBILITY
    const val COMPILER_BALANCED_JIT = COMPILER_BALANCED
    const val COMPILER_TURBO_COMPILER = COMPILER_PERFORMANCE
    const val COMPILER_EXTREME_OVERCLOCK = COMPILER_ULTRA

    // Key bitmasks matching storm_saturn_core.h
    const val KEY_UP = 1 shl 0
    const val KEY_DOWN = 1 shl 1
    const val KEY_LEFT = 1 shl 2
    const val KEY_RIGHT = 1 shl 3
    const val KEY_A = 1 shl 4
    const val KEY_B = 1 shl 5
    const val KEY_C = 1 shl 6
    const val KEY_X = 1 shl 7
    const val KEY_Y = 1 shl 8
    const val KEY_Z = 1 shl 9
    const val KEY_L = 1 shl 10
    const val KEY_R = 1 shl 11
    const val KEY_START = 1 shl 12
    const val KEY_COIN = 1 shl 13
    const val KEY_SERVICE = 1 shl 14
    const val KEY_TEST = 1 shl 15

    // 3D Depth Modes
    const val DEPTH_3D_OFF = 0
    const val DEPTH_3D_GYRO_PARALLAX = 1
    const val DEPTH_3D_ANAGLYPH = 2
    const val DEPTH_3D_SBS_XR = 3
    const val DEPTH_3D_SBS_FULL = 4
    const val DEPTH_3D_INTERLACED = 5
    const val DEPTH_3D_CARDBOARD_VR = 6
    const val DEPTH_3D_REVERSE_INTERLACED = 7

    // STORM Compiler Performance Modes
    const val PERF_AUTO = 0
    const val PERF_BATTERY = 1
    const val PERF_BALANCED = 2
    const val PERF_PERFORMANCE = 3
    // Canonical 4 STORM Performance Mode profiles
    const val OPT_LITE = PERF_BATTERY
    const val OPT_BALANCED = PERF_BALANCED
    const val OPT_PERFORMANCE = PERF_PERFORMANCE
    const val OPT_HIGH_ACCURACY = PERF_AUTO

    const val ERR_HARDCORE_BLOCKED = -10

    // Lifecycle & Core Management
    external fun nativeVersion(): String
    external fun nativeCreate(): Long
    external fun nativeDestroy(handle: Long)
    external fun nativeReset(handle: Long)
    external fun nativeConfigure(
        handle: Long,
        coreId: Int,
        resolutionScale: Int,
        region: Int,
        cartridge: Int,
        padTypeP1: Int,
        hleBiosFallback: Boolean,
        deinterlace: Boolean,
        transparentMesh: Boolean,
        sh2Cache: Boolean,
        threadedVdp: Boolean,
        overscanCrop: Int,
        firstScanline: Int,
        lastScanline: Int,
        widescreen169: Boolean,
        frameSkip: Int,
        videoFilter: Int,
        depth3dMode: Int,
        depth3dStrength: Int,
        masterVolume: Float,
        audioInterpMode: Int,
        rewindEnabled: Boolean,
        rewindBufferMb: Int,
        coresDir: String,
        systemDir: String,
        saveDir: String
    ): Int

    external fun nativeIsCoreAvailable(coresDir: String, coreId: Int): Boolean
    external fun nativeGetCoreInfo(coresDir: String, coreId: Int): Array<String> // [name, version, hwRender("0"/"1")]
    external fun nativeInspectBios(systemDir: String): IntArray // [jp, jpValid, usEu, usEuValid, generic, kof95, ultraman, stv]
    external fun nativeSyncBiosAliases(systemDir: String): Int

    // Game & Multi-Disc
    external fun nativeLoadGame(handle: Long, discPath: String): Int
    external fun nativeUnloadGame(handle: Long)
    external fun nativeInspectDisc(discPath: String): Array<String> // [title, productId, version, date, region, maker, format, discNum, discTotal, raHash, recCart, supports3d]
    external fun nativeDiscGetCount(handle: Long): Int
    external fun nativeDiscGetIndex(handle: Long): Int
    external fun nativeDiscSwap(handle: Long, newIndex: Int): Int

    // Execution & Input
    external fun nativeSetKeys(handle: Long, port: Int, mask: Int)
    external fun nativeSetAnalog(handle: Long, port: Int, lx: Int, ly: Int, lTrig: Int, rTrig: Int)
    external fun nativeRunFrame(handle: Long): Int
    external fun nativeRunFrames(handle: Long, count: Int, skipIntermediateVideo: Int): Int
    external fun nativeSetFastForward(handle: Long, mult: Float)
    external fun nativeGetVideoInfo(handle: Long): FloatArray // [w, h, fps, aspect]
    external fun nativeGetVideoFps(handle: Long): Float
    external fun nativeGetVideoWidth(handle: Long): Int
    external fun nativeGetVideoHeight(handle: Long): Int
    external fun nativeCopyFrameRgba(handle: Long, dstPixels: IntArray, dstStride: Int): Int

    // Audio (Oboe)
    external fun nativeAudioStart(handle: Long): Boolean
    external fun nativeAudioStartWithLatency(handle: Long, latencyMode: Int): Boolean
    external fun nativeAudioStop()
    external fun nativeAudioPause(paused: Boolean)
    external fun nativeAudioCheckHealth()
    external fun nativeSetAudioStereoPanorama(handle: Long, level: Int)

    // Save States & Backup RAM
    external fun nativeSaveStateFile(handle: Long, path: String): Int
    external fun nativeLoadStateFile(handle: Long, path: String): Int
    external fun nativeSaveBackupRam(handle: Long, path: String): Int
    external fun nativeLoadBackupRam(handle: Long, path: String): Int

    // Rewind
    external fun nativeRewindStep(handle: Long): Int
    external fun nativeRewindAvailableFrames(handle: Long): Int
    external fun nativeSetRewindActive(handle: Long, active: Boolean)

    // Cheats & RAM Search
    external fun nativeCheatsClear(handle: Long)
    external fun nativeCheatAdd(handle: Long, name: String, code: String, enabled: Boolean): Int
    external fun nativeReadMemory(handle: Long, region: Int, addr: Int, len: Int): ByteArray?
    external fun nativeWriteMemory(handle: Long, region: Int, addr: Int, data: ByteArray): Int
    external fun nativeMemSearchReset(handle: Long, region: Int, valueSizeBytes: Int): Int
    external fun nativeMemSearchFilter(handle: Long, cmpOp: Int, targetValue: Int): Int
    external fun nativeMemSearchGetResults(handle: Long, maxCount: Int): IntArray // interleaved [addr0, val0, addr1, val1, ...]

    // RetroAchievements (rcheevos 12.5.0, RC_CONSOLE_SATURN = 39)
    external fun nativeComputeRaHash(discPath: String): String
    external fun nativeGetLoadedRaHash(handle: Long): String
    external fun nativeSetHardcoreMode(handle: Long, enabled: Boolean): Int
    external fun nativeGetHardcoreMode(handle: Long): Boolean
    external fun nativeRaReset(handle: Long)
    external fun nativeRaClearAll(handle: Long)
    external fun nativeRaActivateAchievement(handle: Long, id: Int, memaddr: String): Int
    external fun nativeRaDeactivateAchievement(handle: Long, id: Int)
    external fun nativeRaActivateLeaderboard(handle: Long, id: Int, memaddr: String, format: String): Int
    external fun nativeRaDeactivateLeaderboard(handle: Long, id: Int)
    external fun nativeRaActivateRichPresence(handle: Long, script: String): Int
    external fun nativeRaPollEvent(handle: Long): Array<String>? // [type, id, value, target, formatted]
    external fun nativeRaGetRichPresence(handle: Long): String
    external fun nativeRaGetAchievementMeasured(handle: Long, id: Int): IntArray // [val, target]
    external fun nativeRaGetAchievementState(handle: Long, id: Int): Int
    external fun nativeRaSerializeProgress(handle: Long): ByteArray?
    external fun nativeRaDeserializeProgress(handle: Long, data: ByteArray): Int
    external fun nativeRaBuildLoginRequest(username: String, password: String, apiToken: String): Array<String>
    external fun nativeRaBuildStartSessionRequest(username: String, apiToken: String, gameId: Int, gameHash: String, hardcore: Boolean): Array<String>
    external fun nativeRaBuildAwardRequest(username: String, apiToken: String, achievementId: Int, hardcore: Boolean, gameHash: String): Array<String>
    external fun nativeRaBuildLboardRequest(username: String, apiToken: String, lboardId: Int, score: Int, gameHash: String): Array<String>
    external fun nativeRaBuildPingRequest(username: String, apiToken: String, gameId: Int, richPresence: String, gameHash: String, hardcore: Boolean): Array<String>

    // Video Renderers (Vulkan + Adrenotools + OpenGL ES 3.2 + librashader + FSR + 3D Depth)
    external fun nativeSetPostProcess(
        fsrMode: Int,
        rcasSharpness: Float,
        fsrQuality: Int,
        frameGenEnabled: Boolean,
        frameGenAlpha: Float,
        depth3dMode: Int,
        depth3dFactor: Float
    )
    external fun nativeSetDepth3dAdvanced(convergence: Float, gyroSensitivity: Float)
    external fun nativeSetCompilerOptions(handle: Long, enabled: Boolean, perfMode: Int, sh2OverclockPct: Int): Int
    external fun nativeSetConsoleModel(handle: Long, consoleModel: Int): Int
    external fun nativeSetCompilerConfig(
        handle: Long,
        compilerMode: Int,
        cacheMb: Int,
        sh2OverclockPct: Int,
        threadedVdp: Boolean,
        threadedScsp: Boolean,
        rbgCompute: Boolean,
        fastCd: Boolean,
        execProfile: Int,
    ): Int
    external fun nativeGetCompilerTelemetry(handle: Long): String
    external fun nativeVkConfigureDriver(mode: Int, driverPath: String, hookDir: String, tmpDir: String): Int
    external fun nativeVkSetPipelineCacheFile(path: String)
    external fun nativeSetShaderCacheDir(dir: String)
    external fun nativeSetGyroTilt(tiltX: Float, tiltY: Float)
    external fun nativeSetRetroArchShader(presetPath: String): Boolean
    external fun nativeSetRetroArchShaderParam(paramName: String, value: Float)
    external fun nativeClearRetroArchShaderParams()
    external fun nativeIsLibrashaderAvailable(): Boolean

    // Vulkan + Custom GPU Driver (Adrenotools / Turnip / PanVK)
    external fun nativeVkProbeSupport(): Boolean
    external fun nativeVkProbeInfo(): String
    external fun nativeVkSupportsCustomDriver(): Boolean
    external fun nativeVkSetAdrenoTurbo(enabled: Boolean)
    external fun nativeVkInit(surface: Surface, customDriverPath: String, nativeLibDir: String, tmpDir: String): Boolean
    external fun nativeVkResize(width: Int, height: Int)
    external fun nativeVkRender(handle: Long, filterMode: Int, aspectMode: Int): Boolean
    external fun nativeVkDestroy()

    // OpenGL ES 3.2 Renderer
    external fun nativeGlesInit(): Boolean
    external fun nativeGlesResize(width: Int, height: Int)
    external fun nativeGlesRender(handle: Long, filterMode: Int, aspectMode: Int)
    external fun nativeSetViewportRect(x: Int, y: Int, width: Int, height: Int, rootWidth: Int, rootHeight: Int)
    external fun nativeGlesDestroy()

    // Unified Netplay (Local / LAN / Internet / Local-over-Internet) matching storm_saturn_core.h
    const val NETPLAY_MODE_NONE = 0
    const val NETPLAY_MODE_LOCAL = 1
    const val NETPLAY_MODE_LAN_HOST = 2
    const val NETPLAY_MODE_LAN_CLIENT = 3
    const val NETPLAY_MODE_INTERNET_HOST = 4
    const val NETPLAY_MODE_INTERNET_CLIENT = 5
    const val NETPLAY_MODE_LOCAL_NET_HOST = 6
    const val NETPLAY_MODE_LOCAL_NET_CLIENT = 7

    external fun nativeNetplayStartLocal(handle: Long, gameTitle: String): Int
    external fun nativeNetplayStartLanHost(handle: Long, gameTitle: String, roomName: String, tcpPort: Int): Int
    external fun nativeNetplayStartLanClient(handle: Long, hostIp: String, tcpPort: Int): Int
    external fun nativeNetplayStartInternet(handle: Long, mode: Int, roomCode: String, playerSlot: Int, gameTitle: String): Int
    external fun nativeNetplayDiscoverLan(timeoutMs: Int): Array<String>
    external fun nativeNetplayPushRelayPacket(handle: Long, frame: Int, channel: Int, playerSlot: Int, flags: Int, payload: ByteArray?): Int
    external fun nativeNetplaySendInput(handle: Long, frame: Int, playerSlot: Int, padMask: Int): Int
    external fun nativeNetplayPollInput(handle: Long): IntArray?
    external fun nativeNetplaySetRelayInfo(handle: Long, playerCount: Int, pingMs: Int): Int
    external fun nativeNetplayGetStatus(handle: Long): String
    external fun nativeNetplayStop(handle: Long)
}
