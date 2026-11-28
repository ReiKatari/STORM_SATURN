package com.stormsaturn.emulator.domain.model

import android.content.Context
import com.stormsaturn.emulator.R
import com.stormsaturn.emulator.core.NativeSaturnCore

enum class SaturnCoreEngine(
    val nativeId: Int,
    val preferenceValue: String,
    val displayName: String,
    val version: String,
    val soFileName: String,
    val userAgentToken: String,
) {
    EMIR(
        nativeId = NativeSaturnCore.CORE_EMIR,
        preferenceValue = "emir",
        displayName = "Emir (Ymir 0.4.0)",
        version = "0.4.0",
        soFileName = "libymir_libretro_android.so",
        userAgentToken = "emir_ymir/0.4.0",
    ),
    BEETLE(
        nativeId = NativeSaturnCore.CORE_BEETLE,
        preferenceValue = "beetle",
        displayName = "Beetle Saturn (1.32.1)",
        version = "1.32.1",
        soFileName = "libmednafen_saturn_libretro_android.so",
        userAgentToken = "beetle_saturn/1.32.1",
    ),
    YABASANSHIRO(
        nativeId = NativeSaturnCore.CORE_YABASANSHIRO,
        preferenceValue = "yabasanshiro",
        displayName = "YabaSanshiro (3.4.2)",
        version = "3.4.2",
        soFileName = "libyabasanshiro_libretro_android.so",
        userAgentToken = "yabasanshiro/3.4.2",
    ),
    YABAUSE(
        nativeId = NativeSaturnCore.CORE_YABAUSE,
        preferenceValue = "yabause",
        displayName = "Yabause (0.9.15)",
        version = "0.9.15",
        soFileName = "libyabause_libretro_android.so",
        userAgentToken = "yabause/0.9.15",
    );

    companion object {
        fun fromPreference(value: String?): SaturnCoreEngine {
            return entries.firstOrNull {
                it.preferenceValue.equals(value?.trim(), ignoreCase = true)
            } ?: EMIR
        }

        fun fromNativeId(id: Int?): SaturnCoreEngine {
            return entries.firstOrNull { it.nativeId == id } ?: EMIR
        }
    }
}

enum class SaturnRegion(val nativeId: Int, val code: String, val displayName: String) {
    AUTO(0, "AUTO", "Auto"),
    JAPAN(1, "JPN", "Japan (NTSC-J)"),
    NORTH_AMERICA(2, "USA", "North America (NTSC-U)"),
    EUROPE(3, "EUR", "Europe (PAL)"),
    TAIWAN_KOREA(4, "KOR", "Taiwan / Korea");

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

enum class SaturnDepth3dMode(val nativeId: Int, val displayName: String) {
    OFF(NativeSaturnCore.DEPTH_3D_OFF, "Off"),
    GYRO_PARALLAX(NativeSaturnCore.DEPTH_3D_GYRO_PARALLAX, "Gyro Parallax 3D"),
    ANAGLYPH(NativeSaturnCore.DEPTH_3D_ANAGLYPH, "Anaglyph 3D"),
    SBS_XR(NativeSaturnCore.DEPTH_3D_SBS_XR, "Side-by-Side XR"),
    SBS_FULL(NativeSaturnCore.DEPTH_3D_SBS_FULL, "Side-by-Side Full"),
    INTERLACED(NativeSaturnCore.DEPTH_3D_INTERLACED, "Interlaced 3D"),
    CARDBOARD_VR(NativeSaturnCore.DEPTH_3D_CARDBOARD_VR, "Cardboard VR"),
    REVERSE_INTERLACED(NativeSaturnCore.DEPTH_3D_REVERSE_INTERLACED, "Reverse Interlaced 3D");

    companion object {
        fun fromNativeId(id: Int?): SaturnDepth3dMode = entries.firstOrNull { it.nativeId == id } ?: OFF
    }
}

const val SCREEN_WIDTH = 320
const val SCREEN_HEIGHT = 240
const val consoleAspectRatio = 4f / 3f

object SaturnDisplay {
    const val SCREEN_WIDTH = 320
    const val SCREEN_HEIGHT = 240
    const val SCREEN_ASPECT_RATIO = 4f / 3f
}

