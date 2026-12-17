package com.stormsaturn.emulator.sgw

import androidx.annotation.DrawableRes
import com.stormsaturn.emulator.R
import java.util.Locale

sealed interface SgwSourceFilter {
    data object All : SgwSourceFilter
    data object StormTeam : SgwSourceFilter
    data object Translations : SgwSourceFilter
    data object Installed : SgwSourceFilter
    data class Team(val teamName: String) : SgwSourceFilter
}

enum class SgwRegionFilter(val tag: String?, val labelRes: Int?) {
    ALL(null, R.string.sgw_filter_all_regions),
    USA("USA", null),
    EUR("EUR", null),
    JPN("JPN", null),
    WW("WW", null),
    BRA("BRA", null),
    KOR("KOR", null),
}

object SgwFilterIcons {

    @DrawableRes
    fun regionIconRes(regionCode: String?): Int {
        val norm = regionCode?.trim()?.uppercase(Locale.ROOT).orEmpty()
        return when {
            norm.isEmpty() || norm == "ALL" -> R.drawable.ic_reg_all
            norm == "USA" || norm == "US" -> R.drawable.ic_reg_usa
            norm == "EUR" || norm == "EU" -> R.drawable.ic_reg_eur
            norm == "JPN" || norm == "JP" -> R.drawable.ic_reg_jpn
            norm == "WW" || norm == "WORLD" -> R.drawable.ic_reg_ww
            norm == "BRA" || norm == "BR" || norm == "BRAZIL" -> R.drawable.ic_reg_bra
            norm == "KOR" || norm == "KR" || norm == "KOREA" -> R.drawable.ic_reg_kor
            else -> R.drawable.ic_reg_ww
        }
    }

    @DrawableRes
    fun regionIconRes(filter: SgwRegionFilter): Int = when (filter) {
        SgwRegionFilter.ALL -> R.drawable.ic_reg_all
        SgwRegionFilter.USA -> R.drawable.ic_reg_usa
        SgwRegionFilter.EUR -> R.drawable.ic_reg_eur
        SgwRegionFilter.JPN -> R.drawable.ic_reg_jpn
        SgwRegionFilter.WW -> R.drawable.ic_reg_ww
        SgwRegionFilter.BRA -> R.drawable.ic_reg_bra
        SgwRegionFilter.KOR -> R.drawable.ic_reg_kor
    }

    @DrawableRes
    fun sourceIconRes(filter: SgwSourceFilter): Int = when (filter) {
        SgwSourceFilter.All -> R.drawable.ic_src_all
        SgwSourceFilter.StormTeam -> R.drawable.ic_src_storm_team
        SgwSourceFilter.Translations -> R.drawable.ic_cat_translations
        SgwSourceFilter.Installed -> R.drawable.ic_src_installed
        is SgwSourceFilter.Team -> R.drawable.ic_src_other_team
    }

    @DrawableRes
    fun sourceIconRes(rawKey: String?): Int {
        val norm = rawKey?.trim().orEmpty()
        return when {
            norm.isEmpty() || norm.equals("ALL", ignoreCase = true) -> R.drawable.ic_src_all
            norm.equals("STORM TEAM", ignoreCase = true) || norm.equals("STORM_TEAM", ignoreCase = true) ->
                R.drawable.ic_src_storm_team
            norm.equals("TRANSLATIONS", ignoreCase = true) -> R.drawable.ic_cat_translations
            norm.equals("INSTALLED", ignoreCase = true) -> R.drawable.ic_src_installed
            else -> R.drawable.ic_src_other_team
        }
    }

    fun isStormTeamName(name: String?): Boolean {
        val norm = name?.trim().orEmpty()
        return norm.equals("STORM TEAM", ignoreCase = true) ||
            norm.equals("STORMTEAM", ignoreCase = true) ||
            norm.equals("STORM", ignoreCase = true)
    }

    fun extractOtherTranslationTeams(items: List<SgwStoreItem>): List<String> {
        val seen = LinkedHashMap<String, String>()
        for (item in items) {
            val candidates = buildList {
                if (item.translator.isNotBlank()) add(item.translator)
                for (rel in item.translations) {
                    if (rel.author.isNotBlank()) add(rel.author)
                }
            }
            for (raw in candidates) {
                val trimmed = raw.trim()
                if (trimmed.isEmpty() || isStormTeamName(trimmed)) continue
                val key = trimmed.lowercase(Locale.ROOT)
                if (key !in seen) {
                    seen[key] = trimmed
                }
            }
        }
        return seen.values.sortedBy { it.lowercase(Locale.ROOT) }
    }

    fun itemMatchesTeam(item: SgwStoreItem, teamName: String): Boolean {
        if (item.effectiveTranslator.equals(teamName, ignoreCase = true)) return true
        if (item.translator.equals(teamName, ignoreCase = true)) return true
        return item.translations.any { it.author.trim().equals(teamName, ignoreCase = true) }
    }
}
