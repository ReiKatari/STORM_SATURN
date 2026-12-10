package com.stormsaturn.emulator.domain.model

enum class RomFilter(
    val targetSystem: SaturnConsoleSystem? = null,
    val linkedGroup: String? = null,
) {
    ALL,
    FAVORITES,
    RECENTLY_PLAYED,
    UNPLAYED,
    HAS_SAVES,
    SATURN_ONLY(SaturnConsoleSystem.SEGA_SATURN, "saturn_family"),
    VSATURN_ONLY(SaturnConsoleSystem.V_SATURN, "saturn_family"),
    HISATURN_ONLY(SaturnConsoleSystem.HI_SATURN, "saturn_family"),
    STV_ONLY(SaturnConsoleSystem.SEGA_STV, "stv_arcade"),
    MULTI_DISC,
    TRANSLATED_RUS,
    WITH_RETRO_ACHIEVEMENTS;

    fun matchesSystem(system: SaturnConsoleSystem): Boolean {
        val target = targetSystem ?: return true
        return if (!linkedGroup.isNullOrEmpty()) {
            linkedGroup == system.linkedGroup
        } else {
            system == target
        }
    }
}
