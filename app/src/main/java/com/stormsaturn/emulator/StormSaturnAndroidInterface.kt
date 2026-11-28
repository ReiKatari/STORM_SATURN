package com.stormsaturn.emulator

import com.stormsaturn.emulator.core.NativeSaturnCore
import com.stormsaturn.emulator.domain.model.VulkanDriverConfiguration

object StormSaturnAndroidInterface {

    @Volatile
    var activeVulkanDriverConfig: VulkanDriverConfiguration? = null
        private set

    fun configureVulkanDriver(config: VulkanDriverConfiguration) {
        activeVulkanDriverConfig = config
    }

    fun isVulkanRendererSupported(): Boolean {
        if (!NativeCoreLoader.load()) return false
        return runCatching { NativeSaturnCore.nativeVkProbeSupport() }.getOrDefault(false)
    }

    fun getVulkanGpuInfo(): VulkanGpuHardwareInfo? {
        if (!NativeCoreLoader.load()) return null
        val raw = runCatching { NativeSaturnCore.nativeVkProbeInfo() }.getOrNull()?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val parts = raw.split('|')
        return if (parts.size >= 4) {
            val vendor = parts[0].trim().removePrefix("0x").removePrefix("0X").toIntOrNull(16)
                ?: parts[0].trim().toIntOrNull()
                ?: 0
            VulkanGpuHardwareInfo(
                vendorId = vendor,
                deviceName = parts[1].trim(),
                apiVersion = parts[2].trim(),
                driverInfo = parts[3].trim(),
            )
        } else {
            VulkanGpuHardwareInfo(
                vendorId = 0,
                deviceName = raw.lineSequence().firstOrNull().orEmpty(),
                apiVersion = "",
                driverInfo = raw,
            )
        }
    }
}
