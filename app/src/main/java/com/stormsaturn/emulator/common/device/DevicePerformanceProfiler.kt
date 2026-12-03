package com.stormsaturn.emulator.common.device

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Process
import com.stormsaturn.emulator.domain.model.VideoRenderer
import com.stormsaturn.emulator.impl.AdrenoVulkanDriverSupport
import java.io.File

data class CpuCoreSignature(
    val implementer: Int,
    val part: Int,
)

data class DeviceHardwareSnapshot(
    val is64BitProcess: Boolean,
    val gpuModel: String,
    val socModel: String,
    val glEsMajor: Int,
    val glEsMinor: Int,
    val totalRamMb: Long,
    val isLowRamDevice: Boolean,
    val sdkInt: Int,
    val cpuCoreCount: Int,
    val cpuCores: List<CpuCoreSignature> = emptyList(),
)

object DevicePerformanceProfiler {
    private val ARM_LITTLE_PARTS = setOf(0xd03, 0xd04, 0xd05, 0xc07, 0xc05, 0xc09)

    enum class DeviceTier {
        LEGACY_LOW,
        MID_RANGE,
        HIGH_END,
        FLAGSHIP,
    }

    data class DeviceProfile(
        val tier: DeviceTier,
        val totalRamMb: Int,
        val cpuCores: Int,
        val glesVersion: Int,
        val gpuVendorHint: String,
        val recommendedRenderer: VideoRenderer,
        val recommendedResolutionScale: Int,
        val recommendedDynarmicCacheMb: Int,
        val recommendedAsyncShaders: Boolean,
        val recommendedSkipSlowDraw: Boolean,
        val recommendedImageCachePercent: Int,
        val isLegacyOrLowEnd: Boolean,
        val supportsHighRefreshRate: Boolean,
    )

    @Volatile
    private var cachedProfile: DeviceProfile? = null

    private fun readFirstReadableText(paths: List<String>): String? {
        for (path in paths) {
            val text = runCatching {
                File(path)
                    .takeIf { it.isFile && it.canRead() }
                    ?.readText(Charsets.UTF_8)
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
            }.getOrNull()
            if (text != null) return text
        }
        return null
    }

    fun profile(context: Context, isVulkanSupported: Boolean): DeviceProfile {
        cachedProfile?.let { return it }

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        runCatching { am?.getMemoryInfo(memInfo) }
        val totalRamMb = (memInfo.totalMem / (1024L * 1024L)).toInt().coerceAtLeast(1024)
        val glesVersion = runCatching { am?.deviceConfigurationInfo?.reqGlEsVersion ?: 0 }.getOrDefault(0)
        val cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)

        val gpuCandidates = listOfNotNull(
            runCatching { AdrenoVulkanDriverSupport.getVulkanHardwareInfo()?.deviceName }.getOrNull(),
            runCatching { AdrenoVulkanDriverSupport.readSysfsGpuModel() }.getOrNull(),
            readFirstReadableText(
                listOf(
                    "/sys/class/misc/mali0/device/gpuinfo",
                    "/sys/devices/platform/mali.0/gpuinfo",
                    "/sys/kernel/gpu/gpu_model",
                ),
            ),
        ).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val gpuModel = gpuCandidates.joinToString(" | ")

        val hw = Build.HARDWARE.lowercase()
        val board = Build.BOARD.lowercase()
        val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.SOC_MODEL.lowercase() else ""
        val combined = "$hw $board $soc ${gpuModel.lowercase()}"

        val isLegacyGpu = combined.contains("powervr") ||
            combined.contains("mt673") ||
            combined.contains("mt675") ||
            combined.contains("mt65") ||
            combined.contains("mali-t") ||
            combined.contains("adreno 3") ||
            combined.contains("adreno 4") ||
            combined.contains("adreno 5") ||
            glesVersion < 0x30002

        val isFlagshipChip = combined.contains("sm8650") ||
            combined.contains("sm8750") ||
            combined.contains("sm8850") ||
            combined.contains("sm8550") ||
            combined.contains("sm8475") ||
            combined.contains("kalama") ||
            combined.contains("pineapple") ||
            combined.contains("sun") ||
            combined.contains("canoe") ||
            combined.contains("mt6989") ||
            combined.contains("mt6991") ||
            combined.contains("dimensity 93") ||
            combined.contains("dimensity 94") ||
            (totalRamMb >= 10000 && cpuCores >= 8 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)

        val cpuCoreSigs = readProcCpuInfoSignatures()
        val allCoresArmLittle = cpuCoreSigs.isNotEmpty() &&
            cpuCoreSigs.all { it.implementer == 0x41 && it.part in ARM_LITTLE_PARTS }
        val is64Bit = runCatching {
            Process.is64Bit() && Build.SUPPORTED_64_BIT_ABIS.orEmpty().isNotEmpty()
        }.getOrDefault(Build.SUPPORTED_64_BIT_ABIS.orEmpty().isNotEmpty())

        val tier = when {
            !is64Bit || isLegacyGpu || allCoresArmLittle || totalRamMb <= 3500 || Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q -> DeviceTier.LEGACY_LOW
            isFlagshipChip -> DeviceTier.FLAGSHIP
            totalRamMb >= 7000 && cpuCores >= 8 -> DeviceTier.HIGH_END
            else -> DeviceTier.MID_RANGE
        }

        val gpuVendorHint = when {
            gpuModel.isNotBlank() -> gpuModel
            combined.contains("qcom") || combined.contains("adreno") || combined.contains("sm8") -> "Adreno / Qualcomm"
            combined.contains("exynos") || combined.contains("s5e") || combined.contains("xclipse") -> "Exynos / Xclipse"
            combined.contains("mt") || combined.contains("dimensity") || combined.contains("mali") || combined.contains("immortalis") -> "MediaTek / Mali"
            combined.contains("powervr") -> "PowerVR"
            else -> Build.HARDWARE.ifBlank { "Standard GPU" }
        }

        val recommendedRenderer = when {
            !isVulkanSupported -> VideoRenderer.OPENGL
            tier == DeviceTier.LEGACY_LOW -> if (glesVersion >= 0x30002) VideoRenderer.OPENGL else VideoRenderer.VULKAN
            else -> VideoRenderer.VULKAN
        }

        val recommendedRes = when (tier) {
            DeviceTier.LEGACY_LOW -> 1
            DeviceTier.MID_RANGE -> 1
            DeviceTier.HIGH_END -> 2
            DeviceTier.FLAGSHIP -> 2
        }

        val recommendedJitMb = when (tier) {
            DeviceTier.LEGACY_LOW -> 48
            DeviceTier.MID_RANGE -> 96
            DeviceTier.HIGH_END -> 128
            DeviceTier.FLAGSHIP -> 192
        }

        val imageCachePct = when (tier) {
            DeviceTier.LEGACY_LOW -> 10
            DeviceTier.MID_RANGE -> 15
            DeviceTier.HIGH_END -> 20
            DeviceTier.FLAGSHIP -> 25
        }

        return DeviceProfile(
            tier = tier,
            totalRamMb = totalRamMb,
            cpuCores = cpuCores,
            glesVersion = glesVersion,
            gpuVendorHint = gpuVendorHint,
            recommendedRenderer = recommendedRenderer,
            recommendedResolutionScale = recommendedRes,
            recommendedDynarmicCacheMb = recommendedJitMb,
            recommendedAsyncShaders = true,
            recommendedSkipSlowDraw = (tier == DeviceTier.LEGACY_LOW),
            recommendedImageCachePercent = imageCachePct,
            isLegacyOrLowEnd = (tier == DeviceTier.LEGACY_LOW),
            supportsHighRefreshRate = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && tier != DeviceTier.LEGACY_LOW,
        ).also { cachedProfile = it }
    }

    internal fun parseProcCpuInfoSignatures(cpuInfoText: String): List<CpuCoreSignature> {
        val result = ArrayList<CpuCoreSignature>(8)
        var currentImplementer: Int? = null
        var currentPart: Int? = null

        fun flushPending() {
            val impl = currentImplementer
            val part = currentPart
            if (impl != null && part != null) {
                result.add(CpuCoreSignature(impl, part))
            }
            currentImplementer = null
            currentPart = null
        }

        cpuInfoText.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) {
                flushPending()
                return@forEach
            }
            val colonIdx = line.indexOf(':')
            if (colonIdx <= 0) return@forEach
            val key = line.substring(0, colonIdx).trim().lowercase()
            val value = line.substring(colonIdx + 1).trim()
            when (key) {
                "processor" -> {
                    if (currentImplementer != null && currentPart != null) {
                        flushPending()
                    }
                }
                "cpu implementer" -> currentImplementer = parseHexOrInt(value)
                "cpu part" -> currentPart = parseHexOrInt(value)
            }
        }
        flushPending()
        return result
    }

    private fun readProcCpuInfoSignatures(): List<CpuCoreSignature> {
        return runCatching {
            val file = File("/proc/cpuinfo")
            if (!file.canRead()) return emptyList()
            parseProcCpuInfoSignatures(file.readText())
        }.getOrDefault(emptyList())
    }

    private fun parseHexOrInt(raw: String): Int? {
        val trimmed = raw.trim().lowercase()
        return if (trimmed.startsWith("0x")) {
            trimmed.removePrefix("0x").toIntOrNull(16)
        } else {
            trimmed.toIntOrNull()
        }
    }
}
