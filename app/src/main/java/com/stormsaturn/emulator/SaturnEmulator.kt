package com.stormsaturn.emulator

import android.graphics.Bitmap
import com.stormsaturn.emulator.core.NativeSaturnCore
import com.stormsaturn.emulator.impl.emulator.SaturnRuntimeBridge
import java.io.File

data class VulkanGpuHardwareInfo(
    val vendorId: Int = 0,
    val deviceName: String = "",
    val apiVersion: String = "",
    val driverInfo: String = "",
)

data class PerfStatsSnapshot(
    val fps: Float = 0f,
    val speedPercent: Float = 100f,
    val frameTimeMs: Float = 16.6f,
)

object SaturnEmulator {
    enum class LoadResult {
        SUCCESS,
        ERROR_NOT_FOUND,
        ERROR_UNSUPPORTED,
        ERROR_BIOS_MISSING,
        ERROR_NATIVE_FAILED,
    }

    enum class FirmwareLoadResult {
        SUCCESS,
        ERROR_BIOS_MISSING,
        ERROR_NATIVE_FAILED,
    }

    data class RetroArchShaderParam(
        val name: String,
        val description: String,
        val initial: Float,
        val minimum: Float,
        val maximum: Float,
        val step: Float,
    )

    @Volatile
    var isRetroAchievementsHardcoreActive: Boolean = false

    @Volatile
    var activeVulkanPipelineCachePath: String? = null
        private set

    @Volatile
    var activeVulkanCompositorMode: Int = 0
        private set

    @Volatile
    var activeVulkanThickEdges: Boolean = false
        private set

    fun consumeLatestScreenshotBitmap(): Bitmap? {
        val handle = SaturnRuntimeBridge.activeHandle
        if (handle == 0L) return null
        val info = runCatching { NativeSaturnCore.nativeGetVideoInfo(handle) }.getOrNull() ?: return null
        val w = info.getOrNull(0)?.toInt()?.coerceIn(64, 4096) ?: return null
        val h = info.getOrNull(1)?.toInt()?.coerceIn(64, 4096) ?: return null
        val pixels = IntArray(w * h)
        val copied = runCatching { NativeSaturnCore.nativeCopyFrameRgba(handle, pixels, w) }.getOrDefault(-1)
        if (copied < 0) return null
        // Native frame RGBA -> Android ARGB_8888
        for (i in pixels.indices) {
            val abgr = pixels[i]
            val r = abgr and 0xFF
            val g = (abgr shr 8) and 0xFF
            val b = (abgr shr 16) and 0xFF
            pixels[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    fun getCurrentTitleId(): Long = SaturnRuntimeBridge.activeGameId

    fun setVulkanPipelineCacheFile(path: String) {
        activeVulkanPipelineCachePath = path
        if (NativeCoreLoader.load()) {
            runCatching { NativeSaturnCore.nativeVkSetPipelineCacheFile(path) }
        }
    }

    fun setVulkanCompositorMode(mode: Int) {
        activeVulkanCompositorMode = mode
    }

    fun setVulkanThickHighResEdges(enabled: Boolean) {
        activeVulkanThickEdges = enabled
    }

    fun setConsoleModel(consoleModel: Int): Int {
        val handle = SaturnRuntimeBridge.activeHandle
        if (handle == 0L || !NativeCoreLoader.load()) return -1
        return runCatching { NativeSaturnCore.nativeSetConsoleModel(handle, consoleModel) }.getOrDefault(-1)
    }

    fun setCompilerConfig(
        compilerMode: Int,
        cacheMb: Int,
        sh2OverclockPct: Int,
        threadedVdp: Boolean,
        threadedScsp: Boolean,
        rbgCompute: Boolean,
        fastCd: Boolean,
        execProfile: Int,
    ): Int {
        val handle = SaturnRuntimeBridge.activeHandle
        if (handle == 0L || !NativeCoreLoader.load()) return -1
        return runCatching {
            NativeSaturnCore.nativeSetCompilerConfig(
                handle = handle,
                compilerMode = compilerMode,
                cacheMb = cacheMb,
                sh2OverclockPct = sh2OverclockPct,
                threadedVdp = threadedVdp,
                threadedScsp = threadedScsp,
                rbgCompute = rbgCompute,
                fastCd = fastCd,
                execProfile = execProfile,
            )
        }.getOrDefault(-1)
    }

    fun getCompilerTelemetry(): String {
        val handle = SaturnRuntimeBridge.activeHandle
        if (handle == 0L || !NativeCoreLoader.load()) return ""
        return runCatching { NativeSaturnCore.nativeGetCompilerTelemetry(handle) }.getOrDefault("")
    }

    fun queryRetroArchShaderParameters(presetPath: String): List<RetroArchShaderParam> {
        val presetFile = File(presetPath)
        if (!presetFile.isFile) return emptyList()
        val seen = LinkedHashMap<String, RetroArchShaderParam>()
        val filesToScan = mutableSetOf(presetFile)
        val presetText = runCatching { presetFile.readText(Charsets.UTF_8) }.getOrNull().orEmpty()
        val shaderRegex = Regex("""shader\d+\s*=\s*"?([^"\r\n]+)"?""")
        shaderRegex.findAll(presetText).forEach { match ->
            val rel = match.groupValues[1].trim()
            val child = File(rel).let { if (it.isAbsolute) it else File(presetFile.parentFile, rel) }
            if (child.isFile) filesToScan.add(child)
        }
        val paramRegex = Regex(
            """^\s*#pragma\s+parameter\s+([A-Za-z0-9_]+)\s+"([^"]*)"\s+([-+]?\d*\.?\d+)\s+([-+]?\d*\.?\d+)\s+([-+]?\d*\.?\d+)\s*([-+]?\d*\.?\d+)?"""
        )
        for (f in filesToScan) {
            runCatching {
                f.forEachLine(Charsets.UTF_8) { line ->
                    val m = paramRegex.find(line) ?: return@forEachLine
                    val name = m.groupValues[1]
                    if (seen.containsKey(name)) return@forEachLine
                    val desc = m.groupValues[2].ifBlank { name }
                    val initVal = m.groupValues[3].toFloatOrNull() ?: 0f
                    val minVal = m.groupValues[4].toFloatOrNull() ?: 0f
                    val maxVal = m.groupValues[5].toFloatOrNull() ?: 1f
                    val stepVal = m.groupValues[6].toFloatOrNull()?.takeIf { it > 0f } ?: 0.05f
                    seen[name] = RetroArchShaderParam(name, desc, initVal, minVal, maxVal, stepVal)
                }
            }
        }
        return seen.values.toList()
    }
}
