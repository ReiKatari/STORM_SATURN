package com.stormsaturn.emulator.domain.model

import android.content.Context
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.core.NativeSaturnCore

enum class SaturnConsoleSystem(
    val nativeId: Int,
    val prefValue: String,
    val badgeLabel: String,
    val displayName: String,
    val linkedGroup: String = "saturn_family",
) {
    AUTO(0, "auto", "Sega Saturn", "Auto (Detect from Disc)", "saturn_family"),
    SEGA_SATURN(1, "saturn", "Sega Saturn", "Sega Saturn", "saturn_family"),
    V_SATURN(2, "vsaturn", "JVC Victor V-Saturn", "JVC Victor V-Saturn", "saturn_family"),
    HI_SATURN(4, "hisaturn", "Hitachi Hi-Saturn", "Hitachi Hi-Saturn", "saturn_family"),
    SEGA_STV(3, "stv", "Sega ST-V", "Sega ST-V", "stv_arcade");

    fun matchesLinkedGroup(other: SaturnConsoleSystem): Boolean =
        this == other || linkedGroup == other.linkedGroup

    fun toNativeConsoleModel(): Int = when (this) {
        SEGA_STV -> NativeSaturnCore.CONSOLE_SEGA_STV
        else -> NativeSaturnCore.CONSOLE_SEGA_SATURN
    }

    fun localizedName(context: Context): String = when (this) {
        AUTO -> context.getString(R.string.saturn_console_auto)
        SEGA_SATURN -> context.getString(R.string.saturn_console_sega_saturn)
        V_SATURN -> "JVC Victor V-Saturn"
        HI_SATURN -> "Hitachi Hi-Saturn"
        SEGA_STV -> context.getString(R.string.saturn_console_sega_stv)
    }

    companion object {
        fun fromPreference(value: String?): SaturnConsoleSystem {
            val normalized = value?.trim()?.lowercase().orEmpty()
            if (normalized == "vsaturn" || normalized == "victor_vsaturn" || normalized == "v-saturn") return V_SATURN
            if (normalized == "hisaturn" || normalized == "hi-saturn" || normalized == "hitachi_hisaturn") return HI_SATURN
            return entries.firstOrNull {
                it.prefValue == normalized || it.name.equals(normalized, ignoreCase = true)
            } ?: AUTO
        }

        fun fromNativeId(id: Int?): SaturnConsoleSystem {
            if (id == 2) return V_SATURN
            return entries.firstOrNull { it.nativeId == id } ?: AUTO
        }

        fun detectForMetadata(
            fileName: String,
            romName: String,
            developerName: String = "",
            productId: String = "",
            format: String = "",
            overrideModel: SaturnConsoleSystem? = null,
            pathHint: String = "",
        ): SaturnConsoleSystem {
            if (overrideModel != null && overrideModel != AUTO) return overrideModel
            val combined = "$fileName $romName $developerName $productId $format $pathHint".lowercase()
            return when {
                combined.contains("st-v") ||
                    combined.contains("stv") ||
                    format.equals("STV", ignoreCase = true) ||
                    format.equals("ST-V", ignoreCase = true) ||
                    productId.startsWith("STV", ignoreCase = true) -> SEGA_STV
                combined.contains("v-saturn") ||
                    combined.contains("vsaturn") ||
                    combined.contains("victor") -> V_SATURN
                combined.contains("hi-saturn") ||
                    combined.contains("hisaturn") ||
                    combined.contains("hitachi") -> HI_SATURN
                else -> SEGA_SATURN
            }
        }
    }
}

enum class SaturnCoreEngine(
    val nativeId: Int,
    val preferenceValue: String,
    val displayName: String,
    val version: String,
    val soFileName: String,
    val userAgentToken: String,
) {
    UNIFIED(
        nativeId = NativeSaturnCore.CORE_UNIFIED,
        preferenceValue = "unified",
        displayName = "STORM CORE",
        version = "2.0.10",
        soFileName = "libstormsaturn.so",
        userAgentToken = "storm_saturn/2.0.10",
    ),
    EMIR(
        nativeId = NativeSaturnCore.CORE_EMIR,
        preferenceValue = "emir",
        displayName = "STORM CORE",
        version = "2.0.10",
        soFileName = "libstormsaturn.so",
        userAgentToken = "storm_saturn/2.0.10",
    ),
    BEETLE(
        nativeId = NativeSaturnCore.CORE_BEETLE,
        preferenceValue = "beetle",
        displayName = "STORM CORE",
        version = "2.0.10",
        soFileName = "libstormsaturn.so",
        userAgentToken = "storm_saturn/2.0.10",
    ),
    YABASANSHIRO(
        nativeId = NativeSaturnCore.CORE_YABASANSHIRO,
        preferenceValue = "yabasanshiro",
        displayName = "STORM CORE",
        version = "2.0.10",
        soFileName = "libstormsaturn.so",
        userAgentToken = "storm_saturn/2.0.10",
    ),
    YABAUSE(
        nativeId = NativeSaturnCore.CORE_YABAUSE,
        preferenceValue = "yabause",
        displayName = "STORM CORE",
        version = "2.0.10",
        soFileName = "libstormsaturn.so",
        userAgentToken = "storm_saturn/2.0.10",
    );

    companion object {
        fun fromPreference(value: String?): SaturnCoreEngine {
            val normalized = value?.trim()?.lowercase().orEmpty()
            if (normalized.isEmpty() || normalized == "auto" || normalized == "unified" || normalized == "emir") {
                return UNIFIED
            }
            return entries.firstOrNull {
                it.preferenceValue.equals(normalized, ignoreCase = true)
            } ?: UNIFIED
        }

        fun fromNativeId(id: Int?): SaturnCoreEngine {
            return entries.firstOrNull { it.nativeId == id } ?: UNIFIED
        }
    }
}

enum class SaturnRegion(val nativeId: Int, val code: String, val displayName: String) {
    AUTO(0, "AUTO", "Auto"),
    JAPAN(1, "JPN", "Japan (NTSC-J)"),
    NORTH_AMERICA(2, "USA", "North America (NTSC-U)"),
    EUROPE(3, "EUR", "Europe (PAL)"),
    TAIWAN_KOREA(4, "KOR", "Taiwan / Korea");

    fun localizedName(context: Context): String = when (this) {
        AUTO -> context.getString(R.string.saturn_region_auto)
        JAPAN -> context.getString(R.string.saturn_region_japan)
        NORTH_AMERICA -> context.getString(R.string.saturn_region_north_america)
        EUROPE -> context.getString(R.string.saturn_region_europe)
        TAIWAN_KOREA -> context.getString(R.string.saturn_region_taiwan_korea)
    }

    companion object {
        fun fromNativeId(id: Int?): SaturnRegion = entries.firstOrNull { it.nativeId == id } ?: AUTO
    }
}

enum class SaturnCartridge(val nativeId: Int, val shortLabel: String, val displayName: String) {
    AUTO(0, "", "Auto"),
    NONE(1, "", "None"),
    BACKUP_RAM(2, "BACKUP RAM", "Backup RAM (512 KB)"),
    RAM_1MB(3, "RAM 1MB", "Extended RAM 1 MB"),
    RAM_4MB(4, "RAM 4MB", "Extended RAM 4 MB"),
    KOF_95(5, "KoF95", "King of Fighters 95 ROM"),
    ULTRAMAN(6, "ULTRA", "Ultraman ROM");

    fun localizedName(context: Context): String = when (this) {
        AUTO -> context.getString(R.string.saturn_cart_auto)
        NONE -> context.getString(R.string.saturn_cart_none)
        BACKUP_RAM -> context.getString(R.string.saturn_cart_backup_ram)
        RAM_1MB -> context.getString(R.string.saturn_cart_ext_ram_1mb)
        RAM_4MB -> context.getString(R.string.saturn_cart_ext_ram_4mb)
        KOF_95 -> context.getString(R.string.saturn_cart_rom_kof95)
        ULTRAMAN -> context.getString(R.string.saturn_cart_rom_ultraman)
    }

    companion object {
        fun fromNativeId(id: Int?): SaturnCartridge = entries.firstOrNull { it.nativeId == id } ?: AUTO
        fun fromStringCode(code: String?): SaturnCartridge = when (code?.trim()?.lowercase()) {
            "none" -> NONE
            "backup", "bup", "backup_ram" -> BACKUP_RAM
            "1mb", "ram1mb", "ram_1mb" -> RAM_1MB
            "4mb", "ram4mb", "ram_4mb" -> RAM_4MB
            "kof95", "kof_95" -> KOF_95
            "ultraman" -> ULTRAMAN
            else -> AUTO
        }
    }
}

enum class SaturnPadType(val nativeId: Int, val displayName: String) {
    STANDARD_6BTN(0, "Standard 6-Button Pad"),
    CONTROL_PAD_3D(1, "3D Control Pad (Analog)"),
    MOUSE(2, "Saturn Shuttle Mouse");

    companion object {
        fun fromNativeId(id: Int?): SaturnPadType = entries.firstOrNull { it.nativeId == id } ?: STANDARD_6BTN
    }
}

enum class SaturnAspectRatio(val prefValue: String, val nativeAspectMode: Int, val ratio: Float?) {
    RATIO_4_3("4_3", 0, 4f / 3f),
    RATIO_16_9("16_9", 1, 16f / 9f),
    RATIO_16_10("16_10", 2, 16f / 10f),
    INTEGER("integer", 3, 4f / 3f),
    STRETCH("stretch", 4, null),
    CUSTOM("custom", 5, 4f / 3f);

    fun displayLabel(context: Context): String = when (this) {
        RATIO_4_3 -> context.getString(R.string.saturn_aspect_4_3)
        RATIO_16_9 -> context.getString(R.string.saturn_aspect_16_9)
        RATIO_16_10 -> context.getString(R.string.saturn_aspect_16_10)
        INTEGER -> context.getString(R.string.saturn_aspect_integer)
        STRETCH -> context.getString(R.string.saturn_aspect_stretch)
        CUSTOM -> context.getString(R.string.saturn_aspect_custom)
    }

    companion object {
        fun fromPreference(value: String?): SaturnAspectRatio {
            return entries.firstOrNull { it.prefValue.equals(value?.trim(), ignoreCase = true) } ?: RATIO_4_3
        }
    }
}

enum class SaturnDepth3dMode(val nativeId: Int, val labelResId: Int) {
    OFF(NativeSaturnCore.DEPTH_3D_OFF, R.string.saturn_depth_3d_mode_off),
    GYRO_PARALLAX(NativeSaturnCore.DEPTH_3D_GYRO_PARALLAX, R.string.saturn_depth_3d_mode_gyro_parallax),
    ANAGLYPH(NativeSaturnCore.DEPTH_3D_ANAGLYPH, R.string.saturn_depth_3d_mode_anaglyph),
    SBS_XR(NativeSaturnCore.DEPTH_3D_SBS_XR, R.string.saturn_depth_3d_mode_sbs_xr),
    SBS_FULL(NativeSaturnCore.DEPTH_3D_SBS_FULL, R.string.saturn_depth_3d_mode_sbs_full),
    INTERLACED(NativeSaturnCore.DEPTH_3D_INTERLACED, R.string.saturn_depth_3d_mode_interlaced),
    CARDBOARD_VR(NativeSaturnCore.DEPTH_3D_CARDBOARD_VR, R.string.saturn_depth_3d_mode_cardboard_vr),
    REVERSE_INTERLACED(NativeSaturnCore.DEPTH_3D_REVERSE_INTERLACED, R.string.saturn_depth_3d_mode_reverse_interlaced);

    fun localizedName(context: Context): String = context.getString(labelResId)

    companion object {
        fun fromNativeId(id: Int?): SaturnDepth3dMode = entries.firstOrNull { it.nativeId == id } ?: OFF
    }
}

enum class SaturnFsrQuality(
    val prefValue: String,
    val nativeId: Int,
    val defaultSharpnessPct: Int,
    val labelResId: Int,
) {
    NATIVE_AA("0", 0, 15, R.string.vid_fsr_q_native),
    SUPER_QUALITY("1", 1, 30, R.string.vid_fsr_q_super),
    QUALITY("2", 2, 50, R.string.vid_fsr_q_quality),
    BALANCED("3", 3, 65, R.string.vid_fsr_q_balanced),
    PERFORMANCE("4", 4, 80, R.string.vid_fsr_q_performance),
    ULTRA_PERFORMANCE("5", 5, 90, R.string.vid_fsr_q_ultra_perf);

    fun effectiveSharpnessFactor(customSharpnessPct: Int): Float =
        customSharpnessPct.coerceIn(0, 100) / 100f

    fun localizedName(context: Context): String = context.getString(labelResId)

    companion object {
        fun fromPreference(value: String?): SaturnFsrQuality {
            return when (value?.trim()?.lowercase()) {
                "0", "native_aa" -> NATIVE_AA
                "1", "super_quality", "ultra_quality" -> SUPER_QUALITY
                "2", "quality" -> QUALITY
                "3", "balanced" -> BALANCED
                "4", "performance" -> PERFORMANCE
                "5", "ultra_performance" -> ULTRA_PERFORMANCE
                "custom" -> SUPER_QUALITY
                else -> SUPER_QUALITY
            }
        }
    }
}

enum class RightStickMapping(val prefValue: String) {
    ANALOG_3D("analog_3d"),
    CAMERA_XYZ("camera_xyz"),
    L_R("l_r"),
    DPAD("dpad");

    companion object {
        fun fromPreference(value: String?): RightStickMapping {
            val normalized = value?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.prefValue == normalized || it.name.equals(normalized, ignoreCase = true) }
                ?: ANALOG_3D
        }
    }
}

const val SCREEN_WIDTH = 320
const val SCREEN_HEIGHT = 240
const val consoleAspectRatio = 4f / 3f

object SaturnDisplay {
    enum class RightStickMapping(val prefValue: String) {
    ANALOG_3D("analog_3d"),
    CAMERA_XYZ("camera_xyz"),
    L_R("l_r"),
    DPAD("dpad");

    companion object {
        fun fromPreference(value: String?): RightStickMapping {
            val normalized = value?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.prefValue == normalized || it.name.equals(normalized, ignoreCase = true) }
                ?: ANALOG_3D
        }
    }
}

const val SCREEN_WIDTH = 320
    const val SCREEN_HEIGHT = 240
    const val SCREEN_ASPECT_RATIO = 4f / 3f
}

